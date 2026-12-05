# FitNav Link firmware versions

FitNav Link is the name of the modified band firmware. Fit Nav is the Android companion and native band app.

## Download names

`FitNav-Link-v<firmware-version>-<Samsung-base-version>.bin`

- `FitNav-Link`: firmware name.
- `v0.8.7`: this FitNav Link build's version.
- `R390XXU0AZA3`: required Samsung base firmware, on SM-R390 only.
- `.bin`: complete firmware package for Fit3 Manager's firmware screen.

## Available versions

| FitNav Link version | Required Samsung base | Release |
|---|---|---|
| 0.8.7 | R390XXU0AZA3 | [Download firmware](https://github.com/StevenSteel7/FitNav/releases/download/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin) |

Version 0.8.7 is the existing validated firmware previously called Triple5. Its package bytes and checksum are unchanged. It includes the F3A Apps loader, metadata-driven icons and configurable triple press.

Firmware SHA-256: `32d19fd22ed6174e488e96c33a845d3ebfda953bfbd2633ec2b70ac45afba2cd`.

## Future builds

Each changed firmware build gets its own version and filename, for example `FitNav-Link-v0.8.8-R390XXU0AZA3.bin` or `FitNav-Link-v0.9.0-R390XXU0AZA3.bin`. Those names are examples, not published builds. Android-only updates may continue to use an unchanged firmware version. Keep the Samsung base suffix in every filename so device compatibility remains visible.
