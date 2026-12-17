# File Explorer (personal fork)

A small file explorer for Android, kept compatible with very old devices (Android 1.0+) and modern ones.

This is a personal fork, restyled and extended for my own devices. It is not the original project and is not
affiliated with it.

## Credit and license

Based on *Little File Explorer* by martinmimigames. The original work is licensed under the
GNU General Public License v3.0, and so is this fork. The full license text and the original copyright
notices are kept in `LICENSE.md` and in the source files.

## Building

Every push builds a debug APK with GitHub Actions. Open the **Actions** tab, pick the latest run, and download
`debug-apk` from its artifacts. The build needs Java 17 and the Android SDK (platform 33); the helper code in
`app/src/main/java/mg/utils` is a git submodule, so clone with `--recurse-submodules`.
