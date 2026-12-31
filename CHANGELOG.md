# Changelog

All notable changes to RadioTrail are documented here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.2.0] - 2026-12-31

### Added

- Analysis: open saved measurements (GPX from any program, CSV with measurement points from RadioTrail) and view them on the Analysis and Map pages.
- Analysis: comparison of two measurements with key figures and curves.
- Map: the track can be coloured by the signal of the PC's own Wi-Fi connection.
- Continuous recording to CSV files in `%LOCALAPPDATA%\RadioTrail\recordings` (Linux: `~/.radiotrail/recordings`). A measurement point is written when one of its values changes, and additionally every 10 minutes of the clock. Off by default; the files stay until you delete them.
- Waypoints with an optional note (`Ctrl+M`), shown on the map and included in GPX and CSV exports. "Reset track" deletes them as well.
- Events: hints and a list for a lost position, an accuracy worse than a chosen limit, and Wi-Fi connection changes.

- Bluetooth: radar with all devices in range at their estimated distance. New devices are highlighted; every device can be named and followed.
- Bluetooth: chart with the signal of all devices over 5, 15 or 60 minutes.
- Bluetooth: log of devices that appear, disappear, return or change their address, with CSV export. "Save log" also writes it to `%LOCALAPPDATA%\RadioTrail\bluetooth`; off by default.
- Bluetooth: optional notices about new devices, shown only on the Bluetooth page and off after every start.
- Bluetooth: a device that changes its address keeps its entry if it can be recognized by beacon identifier or name. Without either, the new address is linked only if exactly one device matches, and the link is marked as assumed.
- Wi-Fi: radar and list of the networks in range with their estimated distance. A card explains the selected access point in plain words: signal, frequency band, security, manufacturer.
- Wi-Fi: *Find* shows "warmer" or "colder" while you walk towards an access point.
- Wi-Fi: rating of your own connection with hints on what could improve it.
- Wi-Fi: recommendation of a channel for the router.
- Wi-Fi: chart with the signal of all access points over 5, 15 or 60 minutes.

### Changed

- New logo for the app window, the Windows program file and the README.
- Bluetooth page: reorganized into radar, device search, signal history, log and further data.
- Wi-Fi page: reorganized into radar, own connection, channels, signal history and further data. The table with all values is now under *Further data*. "Export CSV" always saves all access points of the latest scan, sorted by signal.
- CSV exports of measurement points have one more column at the end for waypoints. Times in UTC always have at least milliseconds. GPX exports also contain accuracy, speed, Wi-Fi signal and other values as extensions.
- Suggested export file names contain the date in ISO format and the time to the minute, e.g. `radiotrail_2026-12-23_1643.csv`.

### Fixed

- Help: the path of the log folder was shown without backslashes.
- Exporting to a file that is open in another program showed the path of a temporary file instead of the cause.
- The status bar was cut off at the minimum window height.
- Position corrections after the start were counted as distance (over 100 m at standstill). They are now checked against the speed measured by the receiver; a few metres can still remain.
- Bluetooth: an implausible beacon level at 1 m (e.g. +11 dBm) is no longer shown; the distance already ignored it.

## [0.1.1] - 2026-12-19

### Added

- Wi-Fi: manufacturer of each access point from a built-in list, plus its name or model if it broadcasts one.
- GDOP and TDOP, if Windows and the GNSS receiver report them.
- BTHome sensors: energy, power, current, UV index, door, opening and motion.

### Changed

- Renamed the project to RadioTrail.
- CSV exports of access points and samples have two more columns at the end.
- Build: `mvnw verify` enforces JaCoCo coverage and SpotBugs (now including medium-priority findings); the coverage gate also covers the Bluetooth, cellular, GNSS, Wi-Fi, admin and sighting packages. CI runs CodeQL, GitHub Actions are pinned to commit SHAs, and releases include a CycloneDX SBOM and a build provenance attestation.
- The session handoff for "Restart as administrator" uses a versioned binary format instead of Java serialization, so format changes can be recognized and migrated.
- Architecture: view loading and navigation moved from static `App` state into an instance-based `Navigator`; service wake-ups use a condition instead of polling, listener failures are isolated, FX model updates are coalesced, snapshot records defensively copy their collections, and map JS/HTML escaping lives in a testable `MapBridge`.
- Architecture: services share a `ServiceHost` lifecycle and `HistoryBuffer`; controllers use model command/query facades instead of reaching into services; GATT decoding moved to `GattCodec`; native WinRT scopes are managed by `WinRtScope`.
- Build: translations and locale-bound number formatting are handled by an immutable `Translator` without changing the JVM-wide default locale; ArchUnit enforces layer boundaries and packaging PowerShell snippets were moved to `build/*.ps1`.
- Build: SpotBugs exclusions are narrowed to documented single classes/methods; the remaining mutable getters were encapsulated (`Translator.bundle`, `ExportDialog.Format`, removed unused `MapService.cache`).
- Map: tile requests no longer copy image bytes multiple times between cache, tile source and HTTP handler; the byte arrays have a documented read-only ownership contract.
- Linux: added a Linux x64 preview bundle (`build/package-linux.sh`, Linux JavaFX natives + `bin/RadioTrail`), run and install tasks/scripts (`build/run-linux.sh`, `build/install-linux.sh`, IntelliJ run configurations `RadioTrail [linux-run]`/`[linux-install]`) and a Linux CI workflow; Windows packaging steps are skipped automatically on non-Windows hosts. Hardware backends remain Windows-only for now.
- Cellular page without a SIM card: the hint no longer claims that the modem reports no cells, and the cell summary appears below it whenever the modem reports cells.

### Fixed

- Bluetooth live signal shows fractional packet rates instead of rounding active slow devices down to zero.
- Restarting as administrator lost the recorded samples and sightings and left their backup in the temp folder.
- Bluetooth and cellular sightings were stored at the last known place after the position was lost.
- BTHome values after an unknown object type were dropped.
- Layout of the cellular page, the satellite hint and the satellite legend.
- The log file could grow without limit; positioning, satellite and map server errors were missing from it.
- The SNTP request counter is atomic, so the status cannot lose a request.
- Export could replace an existing file without asking when RadioTrail added the file extension itself.
- Satellites page: a received satellite without a known position was drawn on the horizon in the north; long values in the reception card were cut off; an empty hint left a gap above the tabs.
- Satellites page: after an error or while waiting for data all live views (table, sky plot including the obstruction mask, summary, system table and bars) are cleared and the state mapping is covered by presenter tests.
- Satellite trend: compares the last two minutes, so a satellite past its highest point shows as setting.
- Unsigned pre-release workflow: an existing tag is now built from the tag, not from the current branch.
- Cellular: placeholder values from the modem (positive signal levels, all-ones cell IDs and area codes, maximum timing advance) are shown as unknown instead of as measurements and a distance of millions of kilometres.
- Bluetooth: packets without a level (-127 dBm) no longer pull down the signal, and beacons with an implausible calibration no longer appear kilometres away.

## [0.1.0] - 2026-12-11

### Added

- GNSS, Wi-Fi, Bluetooth LE and cellular signal surveying in one Windows app.
- Map with track, accuracy colouring and best-signal sightings, plus an offline tile cache.
- Bluetooth live signal tracking, beacon detection and GATT device information.
- Wi-Fi channel usage for 2.4, 5 and 6 GHz, security and roaming details.
- GNSS sky plot, satellite table, DOP/accuracy metrics and an optional NTP time service.
- GPX and CSV export.
- German and English UI with runtime language switching.
- Portable ZIP, per-user EXE installer and per-machine MSI.
- Local diagnostic log and a "Copy diagnostics" support report.

### Fixed

- Native crash in the Bluetooth LE scanner when the JNA callbacks or the COM vtable were garbage-collected.
