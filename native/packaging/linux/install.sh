#!/bin/sh
# Adds XTA Native, unpacked from its prerelease tarball, to this user's
# application menu, or removes it again with --uninstall, as XTA's
# packaging/linux/install.sh does for XTA. Nothing outside the user's own data
# folder is touched, but for XTA Native's line among the user's default apps
# (mimeapps.list) for pixiv:// links, so no root is needed.
set -eu

app=com.aimdi.xtanative
here=$(cd "$(dirname "$0")" && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
config=${XDG_CONFIG_HOME:-$HOME/.config}
# Pixiv's sign-in in the browser ends at pixiv://account/login?code=…, which the browser hands to the app
# (the menu entry's MimeType names it, as the Arch package's does).
scheme=x-scheme-handler/pixiv

# Menus watch these folders themselves; a cache already there is brought up
# to date, and none is made where there was none.
refresh_caches() {
  if [ -f "$data/applications/mimeinfo.cache" ] && command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database -q "$data/applications" || true
  fi
  # The backup's file type (share/mime/packages) is known only once the database is built again.
  if [ -d "$data/mime/packages" ] && command -v update-mime-database >/dev/null 2>&1; then
    update-mime-database "$data/mime" >/dev/null 2>&1 || true
  fi
  if [ -f "$data/icons/hicolor/icon-theme.cache" ] && command -v gtk-update-icon-cache >/dev/null 2>&1; then
    gtk-update-icon-cache -q -t "$data/icons/hicolor" || true
  fi
}

# The browser finds the app for pixiv:// through the menus' cache of file types, which is made here
# when there is none (the Arch package's is pacman's), and through the default apps where none was chosen yet.
register_scheme() {
  if command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database -q "$data/applications" || true
  fi
  if command -v xdg-mime >/dev/null 2>&1 && [ -z "$(xdg-mime query default "$scheme" 2>/dev/null || true)" ]; then
    xdg-mime default "$app.desktop" "$scheme" >/dev/null 2>&1 || true
  fi
}

# Only XTA Native's own line for pixiv:// goes; another app chosen for it stays.
unregister_scheme() {
  list=$config/mimeapps.list
  [ -f "$list" ] || return 0
  grep -qx "$scheme=$app.desktop;\{0,1\}" "$list" || return 0
  grep -vx "$scheme=$app.desktop;\{0,1\}" "$list" >"$list.xta-native" || true
  mv "$list.xta-native" "$list"
}

install_entry() {
  # The menu entry runs the app from here, so a path the desktop entry format
  # would have to escape is refused rather than written wrongly (a % would read as a field code, as %U).
  case "$here" in
    *[\"\`\$\\%]*)
      echo "Move XTA Native to a folder whose path has no quotes, backslashes, \$ or % signs, then run this again." >&2
      exit 1
      ;;
  esac
  mkdir -p "$data/applications"
  # The launcher that gives starts their class-data archive (xta-native-launch), where the tarball has it.
  launcher=$here/bin/xta-native-launch
  [ -x "$launcher" ] || launcher=$here/bin/xta-native
  while IFS= read -r line; do
    case "$line" in
      # The app's own name becomes its path here, the rest of the line (%U, an action's link) kept.
      Exec=xta-native*) printf 'Exec="%s"%s\n' "$launcher" "${line#Exec=xta-native}" ;;
      Exec=*) printf 'Exec="%s" %%U\n' "$launcher" ;;
      *) printf '%s\n' "$line" ;;
    esac
  done <"$here/share/applications/$app.desktop" >"$data/applications/$app.desktop"
  (cd "$here/share" && find icons metainfo mime -type f) | while IFS= read -r file; do
    mkdir -p "$data/$(dirname "$file")"
    cp "$here/share/$file" "$data/$file"
  done
  refresh_caches
  register_scheme
  echo "XTA Native is in your application menu. Remove it with: $here/install.sh --uninstall"
}

uninstall_entry() {
  rm -f "$data/applications/$app.desktop" "$data/metainfo/$app.metainfo.xml" "$data/mime/packages/$app.xml"
  # The SVG, the PNG of each size and the symbolic icon.
  for icon in "$data"/icons/hicolor/*/apps/"$app".svg "$data"/icons/hicolor/*/apps/"$app".png "$data"/icons/hicolor/*/apps/"$app"-symbolic.svg; do
    rm -f "$icon"
  done
  unregister_scheme
  refresh_caches
  echo "XTA Native is no longer in your application menu. Your data in $data/xta-native is kept."
}

case "${1:-}" in
  "") install_entry ;;
  --uninstall) uninstall_entry ;;
  *)
    echo "Usage: $0 [--uninstall]" >&2
    exit 2
    ;;
esac
