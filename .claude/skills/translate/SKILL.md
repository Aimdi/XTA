---
name: translate
description: Load this skill every time the user asks for translation work, and whenever you add, change or remove text the reader sees in XTA Native (the app's Compose resources, a plugin's strings, or what the Android shell shows)
---

# translate skill

How to add, change or remove the text the reader sees in XTA Native
(`native/`), in all of its 29 languages. `native/SCREENS.md` ("Text") and
`native/PLUGINS.md` (a plugin module) are the references this follows.

## When this skill applies

Any time a change touches text that appears on screen or is read out by a
screen reader: a label, a button, an error, a content description, a plural,
copy that changes, a string that goes, or code that calls
`stringResource(Res.string.…)`, `pluralStringResource(Res.plurals.…)`,
`getString(…)` or a plugin's `pluginString(Strings.…)` /
`pluginPlural(Strings.…)`.

## Where text lives and how it is read

| Part | English | Other languages | Read with |
|---|---|---|---|
| The screens (`:ui`) | `native/ui/src/commonMain/composeResources/values/strings_<area>.xml` (shared shapes in `strings.xml`) | `values-<qualifier>/strings_<area>.xml`, same file name | `stringResource(Res.string.x, args…)`, `pluralStringResource(Res.plurals.x, count, args…)` in a composable; `getString(Res.string.x, args…)` outside one (a suspend call) |
| A plugin | `native/plugins/<id>/strings/values/strings.xml` (with `plugin_name`, `plugin_description`) | `strings/values-<qualifier>/strings.xml` | `pluginString(Strings.x, args…)`, `pluginPlural(Strings.x, count, args…)`; `Strings` is generated into the entry class's package |
| The Android shell (`:app`) | `native/app/src/main/res/values/strings.xml` | `res/values-<qualifier>/` | only what Android itself shows (launcher label, shortcuts, the text-selection entry) |

Names in `:ui` start with their area (`saved_empty`, not `empty`), so areas
never collide. A plugin's names are its own and need no prefix. A plugin
cannot read `:ui`'s resources: it keeps its own copy of any shared wording
(`move_up`, `move_down`), worded as the app's, and writes a label with its
value as one string of its own ("Post: %1$s").

## Rules

### 1. No UI text in Kotlin

`CLAUDE.md`'s hard rule: every string the reader sees is a resource,
translated into all 29 languages.

```kotlin
// Wrong
Text("Subscribe")
Text(label + ": " + value)

// Right
Text(stringResource(Res.string.profile_subscribe))
Text(stringResource(Res.string.pattern_label_value, label, value))
```

Brand names (X, Pixiv, Mastodon) and what a network sends (a handle, a post's
text) are data, not UI text.

### 2. Never join translated pieces in Kotlin

Each language orders and punctuates a sentence its own way. A sentence with
something in it is **one string with placeholders**:
`posts_replying_to_handle` is "Replying to %1$s", and Korean and Turkish
put the handle first. To colour or link the inserted part, find it in the
formatted text and style it (`buildAnnotatedString` with `addStyle`, as
`PostCard.kt` does).

A label and its value use the shared shapes in `:ui`'s `strings.xml`:

| Name | English | Used for |
|---|---|---|
| `pattern_label_value` | `%1$s: %2$s` | "Sort: Newest" |
| `pattern_label_count` | `%1$s (%2$s)` | "Filters (3)" |
| `pattern_label_comma_value` | `%1$s, %2$s` | two parts read together |
| `pattern_sentences` | `%1$s %2$s` | two sentences shown as one paragraph |

French, Chinese, Japanese and Arabic punctuate them their own way (Chinese
and Japanese join two sentences without a space), so never write the colon,
brackets, comma or space yourself. A " · " list of metadata is not a
sentence and stays as it is.

A name the languages decline goes into the string, not into a placeholder:
Reddit's `menu_settings` is "Reddit settings", so Czech can write
"Nastavení Redditu". A plugin, which cannot read these patterns, writes each
such string as its own, with that language's punctuation.

### 3. Placeholders

Placeholders are positional: `%1$s` for text, `%1$d` for a whole number,
`%2$s` for the second argument, and so on. Every translation keeps the same
set as the English (the numbers may move to wherever the language wants
them); a plural form `zero`, `one` or `two` may say a number in words and
leave its placeholder out ("dein einziges Abo" for one subscription).
Numbers shown with grouping or short forms ("1.2K") are formatted in Kotlin
for the reader's locale and passed as `%1$s`.

Write apostrophes plainly (`l'accès`, `can't`): Compose's resources need no
backslash. Escape `&` and `<` as `&amp;` and `&lt;`, as in any XML.

### 4. Add the English first, then every language

The 29 languages and their folders (the same in `:ui`, in every plugin's
`strings/`, and in `:app`'s `res/`):

| Language | Folder |
|---|---|
| English | `values` |
| ar be ca cs de eo es et eu fr hi id it ja ko nl pl pt ro ru tr uk vi | `values-<same>` |
| Norwegian Bokmål | `values-nb-rNO` |
| Brazilian Portuguese | `values-pt-rBR` |
| Simplified / Traditional Chinese | `values-zh-rCN` / `values-zh-rTW` |
| Belarusian in Latin script | `values-be-rXL` (generated, rule 9) |

`ui/.../composeResources/values-in` is a **symlink** to `values-id` (Android
names Indonesian `in`, the desktop's Java `id`): edit `values-id` only, and a
script that walks the `values-*` folders must skip links. Plugins keep
`values-id` alone; `:app`'s Android resources use a real `values-in`.

Put each new string in the same file and at the same place in every
language, so the files stay line-for-line comparable.

### 5. Translate naturally

For each translation ask "would a native speaker write this?", not "does it
match the English word for word?". Keep the register the language already
uses in XTA (German and Dutch say *du*/*je*; French *vous*), and the length
a button or chip can hold.

Where the Flutter app already had the text, reuse its wording, matched by
meaning, not only by words: `native/tool/l10n/` keeps its English and both
Belarusian files, and the other languages are in git history,
`git show fab7619b:lib/l10n/intl_<lang>.arb` (`intl_de.arb`,
`intl_nb_NO.arb`, `intl_pt_BR.arb`, `intl_zh_Hans.arb`, `intl_zh_Hant.arb`).

### 6. Keep terms consistent

Before translating a term (post, repost, subscription, group, saved,
account, plugin, source), read how that locale already says it:

```bash
cd native/ui/src/commonMain/composeResources
grep -n '>Subscriptions<' values/*.xml            # find the English name
grep -n 'name="home_subscriptions"' values-*/*.xml  # read it in every language
```

Use the locale's existing word, even where a synonym reads as well; a plugin
uses the app's words too.

### 7. Punctuation per script

The existing strings are the model; match them:

- **French**: a space before `:`, `;`, `?`, `!` and inside `« … »`.
  `pattern_label_value` uses a no-break space (U+00A0, `%1$s : %2$s`) so
  the colon never starts a line; use it wherever a colon could wrap.
- **Chinese**: full-width `，` `、` `。` `：` `（）` `！` `？`, no spaces
  around them. **Japanese**: `、` `。` `：` `（）` `！` `？` (its list comma
  is `、`, not `，`). **Korean** uses Latin punctuation with spaces.
- **Arabic**: the Arabic comma `،` and question mark `؟`; the text runs
  right to left, so never build a sentence in Kotlin that assumes an order.

### 8. Plurals: `<plurals>`, each language's categories

```xml
<plurals name="saved_items">
    <item quantity="one">%1$d item</item>
    <item quantity="other">%1$d items</item>
</plurals>
```

```kotlin
pluralStringResource(Res.plurals.saved_items, count, count)  // count picks the form, then fills %1$d
```

Use `<plurals>` whenever a number is counted, even where English happens to
read the same, and never put a plain string beside a number ("1 accounts").
A string that takes a count takes the number, not its text, so the call
picks the form. Each language lists the categories the repo already uses for
it (CLDR's, as `ui/.../plugins/Plurals.kt` picks them):

| Categories | Languages |
|---|---|
| `other` only | ja ko zh-rCN zh-rTW id vi |
| `one`, `other` | en de eo et eu hi nb-rNO nl tr |
| `one`, `many`, `other` | fr es it ca pt pt-rBR (`many` is whole millions: "1 000 000 de …") |
| `one`, `few`, `other` | ro |
| `one`, `few`, `many`, `other` | ru uk be be-rXL pl cs (Czech's `many` is for fractions; write it like `other`) |
| `zero`, `one`, `two`, `few`, `many`, `other` | ar |

French, Hindi and Brazilian Portuguese count 0 as `one`, so keep the number
in their `one` form. `other` is required in every language.

### 9. Belarusian in Latin script is generated

Write `values-be` (Cyrillic) and leave `values-be-rXL` to the tool:

```bash
python3 -I native/tool/belarusian_latin.py   # --dry-run to preview
```

It adds what `values-be-rXL` lacks, in the app and every plugin, and lists
what a person should read over (Russian it found in `values-be`, text kept
as it is). It only adds: a changed string must be deleted from
`values-be-rXL` first, or corrected there by hand. `LatinBelarusianTest`
fails while a string is missing.

### 10. Stop and ask when the string is ambiguous

Ask the user before translating when it is unclear what is counted or
described (plural, grammatical gender), whether a word is a verb or a noun
("Follow", "Save"), which register is meant, or where the text appears
(button, title, body, error, screen reader). A wrong translation ships
silently to every reader of that language.

### 11. Changing or removing a string

Changing the English meaning means changing every language, and deleting
the string from `values-be-rXL` so the tool writes it again. Removing a
string removes it from `values/` and every `values-*` folder (`values-be-rXL`
included) in the same change, along with its last caller.

## How to check

- **Compile.** Gradle: `./gradlew :ui:desktopTest` (and `:plugins:test` for
  a plugin). Without Gradle's network, `native/tool/uicheck.sh` generates
  `Res` from the resources and compiles `:ui`, and `tool/plugincheck.sh <id>`
  generates a plugin's `Strings` and compiles it (`native/tool/README.md`): a
  name used in Kotlin but missing from `values/` fails there.
- **Tests.** `HomeStringsTest` checks several areas' files in every
  language; `LatinBelarusianTest`, `PluginStringsTest`, `PluralTextsTest` and
  `LegacyLanguageFoldersTest` (the `values-in` link) run with
  `:ui:desktopTest`.
- **Every name and placeholder, everywhere.** What a reviewer checks, for
  the app and every plugin; run from `native/`, it prints `problems: 0`:

```bash
python3 -I - <<'EOF'
import glob, os, re, xml.etree.ElementTree as ET
P = re.compile(r'%\d\$[sd]')
def entries(f):
    return {e.get('name'): {i.get('quantity'): ''.join(i.itertext()) for i in e} if e.tag == 'plurals'
            else {'': ''.join(e.itertext())} for e in ET.parse(f).getroot() if e.get('name') != 'app_name'}
bad = 0
for en in glob.glob('ui/src/commonMain/composeResources/values/*.xml') + glob.glob('plugins/*/strings/values/strings.xml'):
    base, top = entries(en), os.path.dirname(os.path.dirname(en))
    for d in sorted(x for x in glob.glob(top + '/values-*') if not os.path.islink(x)):
        f = os.path.join(d, os.path.basename(en))
        tr = entries(f) if os.path.isfile(f) else {}
        for k in sorted(set(base) ^ set(tr)): bad += 1; print(f, k, 'missing' if k in base else 'not in English')
        for k in sorted(set(base) & set(tr)):
            want = set(P.findall(base[k].get('other', base[k].get(''))))
            for q, t in tr[k].items():
                got = set(P.findall(t))
                if got != want and not (q in ('zero', 'one', 'two') and got <= want):
                    bad += 1; print(f, k, q, sorted(got), 'instead of', sorted(want))
print('problems:', bad)
EOF
```

## Checklist

- [ ] No UI text in Kotlin, and no translated pieces joined in Kotlin
- [ ] English added first, in the right `strings_<area>.xml` (or the plugin's `strings.xml`)
- [ ] The same name in all 28 other folders, worded naturally, with the locale's existing terms
- [ ] `values-id` edited, never the `values-in` link
- [ ] Placeholders the same in every language; plurals with each language's categories
- [ ] Punctuation as the script writes it (French spaces, CJK full-width, Arabic `،`)
- [ ] Ambiguous context asked about
- [ ] `belarusian_latin.py` run and its list read
- [ ] Compiled (`uicheck.sh` / `plugincheck.sh` or Gradle), the check above prints `problems: 0`
