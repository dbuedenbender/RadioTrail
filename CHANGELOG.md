# Changelog

All notable changes to RadioTrail are documented here. The format is based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Changed

- Renamed the project to RadioTrail.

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
