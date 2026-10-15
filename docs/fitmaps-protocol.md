# FitMaps protocol for Galaxy Fit3

FitMaps is split into a phone navigation engine and a native Application Hub renderer. The phone performs GPS, geocoding, route retrieval, maneuver selection, local projection, resampling and quantization. The Fit3 performs no geographic calculations and stores no tiles.

The confirmed `R390XXU0AZA3` firmware exposes its writable application file service over Bluetooth Classic SPP UUID `db764ac8-4b08-7f25-aafe-59d03c27bae3`; it does not expose a custom writable BLE GATT channel. FitMaps therefore uses the hardware's available SPP transport while preserving the supplied phone-as-brain architecture.

## Files and atomicity

Two alternating files are used for each record type. The sequence number selects slot `sequence & 1`, and the band accepts only the newest CRC-valid record.

| Record | Paths | Size | Normal frequency |
|---|---|---:|---:|
| Geometry | `/user/fitmapg0.dat`, `/user/fitmapg1.dat` | 1,024 B | Start, reroute, or after moving about 120 m |
| Live state | `/user/fitmaps0.dat`, `/user/fitmaps1.dat` | 96 B | Coalesced to at most once per 3 s |
| Text fallback | `/user/fitnav0.dat`, `/user/fitnav1.dat` | 128 B | Google Maps notification change |

All integers are little-endian. Every record ends in IEEE CRC-32 over all preceding bytes.

## Geometry record (`FMG2`, 1,024 bytes)

- `u32 magic`, `u32 version`, `u32 sequence`, `u32 flags`
- `u8 route_point_count` (0–115), `u8 road_line_count` (0–24), `u16 road_point_count` (0–361)
- 115 active-route `(u8 x, u8 y)` point slots
- 24 road-line length bytes and 24 road-class bytes
- 361 surrounding-road `(u8 x, u8 y)` point slots
- `u32 crc32`

The phone projects the route and nearby drivable OpenStreetMap ways into the 240 × 240 map card, clips them, removes unsupported road types and prioritizes major roads nearest the current position. The band renders native LVGL polylines: muted two/four-pixel roads, an eight-pixel blue route and a separate completed-route overlay. It performs no floating-point work.

## Live-state record (`FMS1`, 96 bytes)

- `u32 magic`, `u32 version`, `u32 sequence`, `u32 flags`, `u32 geometry_sequence`
- `u8 x`, `u8 y`, `u8 heading_0_to_255`, `u8 maneuver`
- NUL-terminated ASCII: next-turn distance (12), remaining distance (12), ETA (12), instruction (28)
- `u32 phone_epoch`, `u32 crc32`

Flags are active `0x01`, stale GPS `0x02`, and recalculating `0x04`. Maneuvers are straight `1`, left `2`, right `3`, U-turn `4`, arrive `5`, and roundabout `6`.

## Resource report

- Compiled `.f3x`: 6,082 bytes total; 3,876-byte Thumb-2 image; 26 relocations.
- Fixed application state: exactly 2,156 bytes on ARM (compile-time asserted), including fixed route/road point arrays.
- Render objects: 26 native line objects at a verified 52-byte instance size, ten 44-byte boxes, four 88-byte labels, plus one timer. Known object/state memory is 4,300 bytes before allocator metadata and the timer object.
- Peak geometry payload: 1,024 bytes; live update: 96 bytes.
- Typical live transport at one update per three seconds: 32 payload bytes/s, excluding SPP framing. A geometry refresh adds 1,024 bytes and normally occurs only after about 120 m of movement.

The band has 16 MB RAM, a 32 KB maximum F3X image, a 256 × 402 display, and 16 Application Hub slots. The app stays well inside those bounds.
