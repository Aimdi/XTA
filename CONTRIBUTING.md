# Contributing to XTA

Contributions are welcome — bug reports, fixes, improvements, documentation, and translations all help.

All app code lives under [`native/`](native) (Kotlin & Compose Multiplatform for Android and Linux).

## Reporting Bugs

Before opening an issue:

1. Check if the same issue happens on [x.com](https://x.com) (or the relevant network's website) in a browser — upstream outages aren't app bugs.
2. Search [existing issues](https://github.com/Aimdi/XTA/issues) to avoid duplicates.

When filing an issue, please include:

- Steps to reproduce and what happened vs. what you expected
- XTA version (from **Settings**), platform (Android version or Linux distro), and the plugin name/version if applicable
- Relevant screenshots or output from **Settings → Diagnostics**

## Feature Requests

Open an issue describing what you want and why. XTA is strictly **read-only** and privacy-focused — features that post, like, or follow back on external networks (or add tracking) won't be accepted.

## Pull Requests

1. Fork the repo and branch from the default branch.
2. Read [`CLAUDE.md`](CLAUDE.md) first for project rules (read-only contract, pinned dependencies, plugin API compatibility, and 29-language string resources).
3. Keep commits focused and run the test suite from `native/`:
   ```bash
   ./gradlew :core:test :networks:test :store:test :services:test :plugin-host:test :plugins:test :ui:desktopTest
   ```
4. Test your change on a device/emulator or the Linux desktop, then open a PR explaining what changed and why.

## License

By contributing, you agree to license your contributions under the [MIT License](LICENSE).
