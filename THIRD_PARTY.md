# Third-party source and assets

- `third_party/fit3-toolkit`: [yksen/fit3-toolkit](https://github.com/yksen/fit3-toolkit), based on commit `c9ecea8a3278553c3e768d648dc090fc4725de4f`. Apache-2.0; its LICENSE is preserved. The local export changes firmware generation, the loader, triple-press settings, icons, Bluetooth integration and emulator checks. Vendored files include local modifications, not a claim of sole authorship.
- `third_party/fit3-store-apps-games`: the apps SDK/catalog from [Musicalista/fit3-store-apps-games](https://github.com/Musicalista/fit3-store-apps-games), commit `635b020b86bfd20867e0279347c6e1621f7cde02`, plus the local `android-manager/legacy` compatibility helpers. Upstream README and NOTICE.md are preserved. This snapshot has no standalone license grant; do not assume the Apache license of the other toolkit covers it.
- Manrope: bundled font, with its OFL notice at `app/src/main/assets/licenses/manrope-OFL.txt`.
- Roboto glyphs: generated native font table; notice at `native/Roboto-OFL.txt`.
- Samsung's original firmware is not part of the source tree. A user-owned R390XXU0AZA3 package is required to rebuild the firmware. The private release carries the user's prepared modified package.

No new blanket license is assigned to the original Fit Nav source by this export.
