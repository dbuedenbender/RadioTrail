<p align="center">
  <img src="docs/images/banner.svg" alt="RadioTrail: every signal around your laptop on one map" width="100%">
</p>

<p align="center">
  <a href="../../releases"><img src="https://img.shields.io/github/v/release/dbuedenbender/RadioTrail?include_prereleases&label=download&color=2563eb" alt="Latest release"></a>
  <a href="../../actions/workflows/build.yml"><img src="https://github.com/dbuedenbender/RadioTrail/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <img src="https://img.shields.io/badge/platform-Windows%2010%20%7C%2011-0b1220" alt="Windows 10 and 11">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache%202.0-16a34a" alt="Apache License 2.0"></a>
</p>

# RadioTrail

<img src="docs/images/radiotrail-icon.png" width="72" align="right" alt="RadioTrail icon">

**Your laptop is surrounded by radio signals. RadioTrail shows you all of them.**

GNSS satellites overhead, the Wi-Fi networks next door, Bluetooth beacons and trackers in the room, the cell towers your modem talks to: RadioTrail picks them up with the hardware your Windows laptop already has, shows them live, and remembers on a map where each one was strongest. No extra hardware, no account, no cloud.

<p align="center">
  <img src="docs/images/features.svg" alt="GNSS, Wi-Fi, Bluetooth LE and cellular in one app" width="100%">
</p>

## A look inside

<p align="center">
  <img src="docs/images/map.webp" alt="Map: recorded walk through Cologne, coloured by accuracy, with cellular and Bluetooth sightings" width="100%">
  <br><sub><b>Map</b> – a walk through Cologne. The track is coloured by accuracy; orange dots mark cellular cells (large = serving cell), violet dots beacons and trackers, teal dots other Bluetooth devices – each where it was received best.</sub>
</p>

<table>
  <tr>
    <td width="50%"><img src="docs/images/bluetooth.webp" alt="Bluetooth: radar with all devices in range, two new ones highlighted and one followed"></td>
    <td width="50%"><img src="docs/images/wifi.webp" alt="Wi-Fi: radar and list of the networks in range"></td>
  </tr>
  <tr>
    <td><sub><b>Bluetooth</b> – radar of the devices around the laptop (invented examples): yellow = new, blue = followed.</sub></td>
    <td><sub><b>Wi-Fi</b> – the networks around you with estimated distance; the card explains the selected one.</sub></td>
  </tr>
</table>

### Satellites and time

<p align="center">
  <img src="docs/images/satellites.png" alt="Satellites page: sky plot with GPS, Galileo, GLONASS and BeiDou satellites, the reception summary and the signal-to-noise ratio of every satellite" width="100%">
  <br><sub><b>Sky</b> – the sky above you, north up, the horizon at the edge. Dot size follows signal strength; filled dots are used for the fix, rings are only seen. Shaded sectors show where buildings or trees keep blocking satellites: red = never received, yellow = partly, green = mostly. The panel on the right has the plain numbers: visible / received / used, the best four signal strengths, DOP, position, altitude, speed and the error ellipse.</sub>
</p>

<table>
  <tr>
    <td width="60%"><img src="docs/images/satellites-table.png" alt="Satellite table with system, orbit, elevation, azimuth and signal-to-noise ratio, plus a summary per system" width="100%"></td>
    <td width="40%"><img src="docs/images/satellites-time.png" alt="GNSS time next to the PC clock, and the switch for the built-in NTP service" width="100%"></td>
  </tr>
  <tr>
    <td><sub><b>Table</b> – every satellite with system, orbit, elevation, azimuth and signal-to-noise ratio, sortable by any column; below it a summary per system.</sub></td>
    <td><sub><b>Time</b> – GNSS time next to your PC's clock, including the offset – and the switch that turns RadioTrail into an NTP server for your network.</sub></td>
  </tr>
</table>

<table>
  <tr>
    <td width="37%"><img src="docs/images/detail-dop.png" alt="DOP: PDOP 1.0, HDOP 0.7, VDOP 0.7 in the green, very good range" width="100%"></td>
    <td width="26%"><img src="docs/images/detail-motion.png" alt="Motion: speed, heading and distance" width="100%"></td>
    <td width="37%"><img src="docs/images/detail-altitude.png" alt="Altitude above mean sea level and the local time with UTC offset" width="100%"></td>
  </tr>
  <tr>
    <td><sub><b>How good is the fix?</b> – DOP rates the satellite geometry: green is very good, red is poor.</sub></td>
    <td><sub><b>Motion</b> – speed, heading and distance covered.</sub></td>
    <td><sub><b>Altitude and time</b> – above mean sea level, in your time zone.</sub></td>
  </tr>
</table>

## What you can do with it

| | |
|---|---|
| **See which Bluetooth devices are around you** | The radar shows every device at its estimated distance. New ones are highlighted; you can name them, follow them and compare their signals in one chart. A log records when each device came and went. |
| **Find a lost tracker or beacon** | Pick a Bluetooth device and walk around: the live signal tells you *warmer* or *colder*, like the children's game. |
| **Check GNSS reception at a site** | The sky plot shows every satellite and, over time, which part of the sky is blocked by buildings or trees. |
| **Understand your own Wi-Fi** | The Wi-Fi page says in plain words how good your connection is, which channels are busy and which one suits your router. A radar shows the networks around you at their estimated distance. |
| **Find an access point** | Select it, choose *Find* and walk around in steps: the display says *warmer* or *colder*. |
| **Plan a Wi-Fi installation** | See every access point, channel usage on 2.4, 5 and 6 GHz, and which networks support Wi-Fi 6/7 or roaming. |
| **Map coverage along a route** | Drive or walk a route and RadioTrail marks where each beacon, each Bluetooth device with a fixed address and each cell was received best. Export as GPX for Google Earth or QGIS, or as CSV for Excel. |
| **Check Wi-Fi coverage on site** | Walk through the area while connected: the map colours your track by the signal of your own Wi-Fi connection. |
| **Compare two measurements** | Open two GPX or CSV files, or one next to the running measurement, for example to compare two receivers. |
| **Get a time source without internet** | RadioTrail can serve the GNSS time as an NTP server to other computers on your network. |

## Highlights

- **Works with what you have.** Uses the GNSS module, Wi-Fi and Bluetooth adapters and the mobile broadband modem built into many business laptops. Whatever is missing is simply skipped.
- **Measures, does not guess.** Accuracy, DOP, CEP50 and 2DRMS show how reliable a position is; jitter while standing still is not counted as distance.
- **Offline map.** Every map tile you have viewed is cached for 30 days, so the map keeps working in the field. Without any cached tiles a built-in world map is shown.
- **Private by design.** Measurements stay in memory unless you export them or switch on continuous recording or the Bluetooth log. Both are off by default and write to a local folder. No telemetry, no update check, no account.
- **German and English**, switchable at any time while measuring.

## Get started

1. Download the installer, the MSI or the portable ZIP from [Releases](../../releases):

   | Package | Use |
   |---|---|
   | `RadioTrail-<version>.exe` | Installer for end users (per user, no administrator rights needed) |
   | `RadioTrail-<version>.msi` | Managed rollout via Intune, GPO or SCCM (per machine) |
   | `RadioTrail-<version>-windows-x64.zip` | Portable: unzip and run `RadioTrail.exe`; no installation |

2. Enable *Settings > Privacy & security > Location*, including location access for desktop apps.
3. Start RadioTrail. Positioning starts immediately; go near a window for the first satellite fix.
4. For the individual satellites, click **Restart as administrator** on the *Satellites* page. Windows only hands satellite data to elevated programs; your measurement points, waypoints and sightings are kept.

On Linux, build and run the preview bundle described in [Linux (preview)](#linux-preview).

The official release builds are currently unsigned: the application to the SignPath Foundation was not approved at this time (see [Code signing policy](#code-signing-policy)). Local builds without `-Psign` are unsigned as well, so Windows SmartScreen may warn on the first start.

**Project status:** version 0.2.0, early public release. Windows 10/11 on x64 is fully supported; a Linux x64 preview bundle is available (see [Linux (preview)](#linux-preview)). Feedback and bug reports are welcome, see [Support](#support).

The user interface is German on Windows systems whose display language is German and English on all others. The language can be switched in the application; that choice is saved and wins over the system language.

## Wi-Fi page

- **Radar:** shows each network once, in the picture and in the list: your own with the access point you are connected to, the others with their strongest one. *All access points* and *My network* change the selection. Click an entry to see its signal, frequency band, security and manufacturer.
- **My connection:** rates your own connection in plain words and says what could improve it.
- **Channels:** shows which channels are busy and which one to choose in the router.
- **Signal history:** shows the signal of all access points over the last 5, 15 or 60 minutes.
- **Further data:** contains all technical values and the number of access points. *Export CSV* saves the complete latest scan from every tab.

Limits:

- The distance is a rough estimate from the signal. Walls, furniture and antennas can change it a lot.
- A laptop cannot measure the direction of a signal. The angle of a mark on the radar has no meaning.
- RadioTrail starts a scan every 10 seconds. *Find* therefore reacts slowly: walk a few steps, then stand still for about 20 seconds.
- Names, manufacturers and other values that an access point does not send are shown as unknown or left empty.

## Recording, waypoints and comparison

- **Waypoints:** *Add waypoint* on the *Overview* and *Map* pages, or `Ctrl+M` in every view, marks the current position with an optional note. Waypoints appear on the map and in GPX and CSV exports. *Reset track* deletes them together with the track.
- **Continuous recording:** *Record continuously* on the *Overview* page writes to a CSV file immediately whenever a value of the measurement changes, and every waypoint, so a crash does not lose the measurement. Every 10 minutes of the clock (10:00, 10:10 …) it also writes the current values with exactly that time, as long as there is a current position. It is off by default; see [Data](#data) for the folder.
- **Events:** the *Overview* page lists a lost position, an accuracy worse than a limit you set, and changes of the Wi-Fi connection. A hint also appears briefly in the window. Only *Position lost* is on by default.
- **Opening files:** *Open…* on the *Analysis* page shows a saved measurement on the *Analysis* and *Map* pages while the running one continues in the background.
- **Comparison:** the *Comparison* tab on the *Analysis* page puts the measurement shown next to a second one from a file.
- **Wi-Fi coverage:** *Wi-Fi signal* next to *Track colour* on the *Map* page colours the track by signal strength.

Limits:

- RadioTrail opens GPX files from any program and its own CSV files with measurement points, up to 200 MB and 250,000 points. Other CSV files, including its exports of access points and sightings, cannot be opened.
- Coverage uses the signal of the PC's own Wi-Fi connection. It does not map the other visible networks, and places without a connection or with an unknown signal are grey.
- If an opened GPX file contains several tracks or segments, the map connects their ends with straight lines, even across gaps. The distance does not include these gaps.
- The running measurement keeps the latest 7200 measurement points (2 hours at one per second) and 1000 waypoints. Recordings do not have this limit, but they only contain what was measured while recording was on.

---

## Requirements

| Purpose | What | Notes |
|---|---|---|
| Running the application | Windows 10 or 11 (x64) | The installed application ships its own Java runtime. |
| Running the application | Linux x64 (preview) | Requires Java 25 or newer installed; radio hardware backends (GNSS, Wi-Fi, Bluetooth, cellular) are not yet available on Linux. |
| Building | JDK 25 or newer | `JAVA_HOME` must point to it. With an older JDK the build stops right at the start. |
| Building | Maven 3.9 or newer | Not needed when you use the bundled wrapper (`mvnw.cmd` or `./mvnw`), which downloads Maven on first use. |
| Installer (`-Pinstaller` or `-Pmsi`) | WiX Toolset | WiX 3.14, or `wix.exe` 4 or newer with the UI and Util extensions. The build prepends `%LOCALAPPDATA%\WixToolset314` to the `PATH`; use `-Dwix.home=<dir>` for a different location. |
| Code signing (`-Psign`) | Windows SDK SignTool and a trusted code-signing certificate | OV/EV certificate, certificate in the Windows store or a cloud signing service. See `docs/CODE-SIGNING.md`. |

The full feature set requires Windows because the radio backends call Windows APIs (WinRT, WLAN API, Bluetooth API, SetupAPI) through JNA. The Linux preview bundle runs the UI, map and exports with Linux JavaFX natives; see [Linux (preview)](#linux-preview).

## Build and run

Run all commands in the project folder, in PowerShell or `cmd`:

```bat
mvnw.cmd clean test                                     :: compile and run the unit tests
mvnw.cmd clean javafx:run                               :: start the application from source
mvnw.cmd clean package                                  :: compile, run the tests and build the jar
mvnw.cmd clean install                                  :: portable app + ZIP, no WiX needed
mvnw.cmd clean install -Pinstaller                      :: installer EXE (per user)
mvnw.cmd clean install -Pmsi                            :: MSI for managed deployment (per machine)
mvnw.cmd clean install -Pinstaller -Psign                :: signed app EXE and signed installer
mvnw.cmd clean install -Pmsi -Psign                      :: signed app EXE and signed MSI
```

In Git Bash the wrapper is `./mvnw` instead of `mvnw.cmd`.

- `clean install` writes the portable app to `target\dist\RadioTrail\` and the ZIP to `target\dist\RadioTrail-<version>-windows-x64.zip`.
- `clean install -Pinstaller` additionally writes the installer to `target\installer\`. The `installer` profile is optional: without it the build never needs WiX.

`verify` is the CI gate: it runs the tests, the JaCoCo coverage checks and SpotBugs. Reports end up in `target\site\jacoco\index.html` and `target\spotbugsXml.xml`; the CycloneDX SBOM is `target\bom.json`. CI also runs CodeQL, and the release workflow publishes the SBOM and a build provenance attestation next to the installers.

IntelliJ IDEA, NetBeans and VS Code open the project directly as a Maven project. Run `mvnw.cmd javafx:run` (or the Maven `javafx:run` goal) to start it from source; the installer profiles are the commands listed above.

## Linux (preview)

A portable Linux x64 bundle can be assembled with the bundled script (works on Linux and under Git Bash on Windows):

```bash
./mvnw verify                 # compile and run tests; Windows packaging is skipped on non-Windows hosts
bash build/package-linux.sh   # writes target/dist/RadioTrail-<version>-linux-x64.tar.gz
```

To build and start the preview bundle directly, use the Linux run task/script (passes any application arguments through):

```bash
bash build/run-linux.sh
```

The same task is available in IntelliJ IDEA as the run configuration `RadioTrail [linux-run]`. Set `SKIP_BUILD=1` to reuse an existing bundle without rebuilding it.

To install the bundle for the current user (no root required, IntelliJ task `RadioTrail [linux-install]`):

```bash
bash build/install-linux.sh
```

It copies the bundle to `~/.local/share/RadioTrail`, creates the launcher `~/.local/bin/RadioTrail` and adds the desktop entry `~/.local/share/applications/radiotrail.desktop` with its icon. Use `PREFIX=/usr/local bash build/install-linux.sh` for a system-wide install (needs write permissions) and `bash build/install-linux.sh --uninstall` to remove it again.

The archive contains the application jar, the Linux JavaFX natives, JNA, the legal notices and a launcher. It does not bundle a Java runtime, so Linux users need Java 25 or newer installed. Extract it and start it with `./bin/RadioTrail`. The `Linux build` GitHub Actions workflow runs the same steps on `ubuntu-latest` and uploads the bundle as an artifact.

**Scope:** on Linux the UI, map, exports, opening and comparing saved measurements, language switching and diagnostics work. The radio hardware backends (GNSS, Wi-Fi, Bluetooth, cellular) currently call Windows APIs, so those pages report that their source is unavailable until Linux backends are implemented (see [issue #7](https://github.com/dbuedenbender/RadioTrail/issues/7)).

## Code signing

Current releases are unsigned (see [Code signing policy](#code-signing-policy)). With `-Psign`, the build uses the Windows SDK SignTool: it signs `RadioTrail.exe` before it is put into the portable ZIP and the installer, then signs the installer EXE or MSI itself.

`-Psign` needs credentials in the environment:

```powershell
# Certificate file (PFX)
$env:SIGNING_PFX = 'C:\path\to\codesigning.pfx'
$env:SIGNING_PFX_PASSWORD = '...'
.\mvnw.cmd clean install -Pinstaller -Psign

# Or a certificate in the Windows certificate store
$env:SIGNING_THUMBPRINT = '0123456789ABCDEF...'
.\mvnw.cmd clean install -Pmsi -Psign
```

A self-signed certificate is only useful for testing; Windows SmartScreen requires a certificate from a trusted CA or a cloud signing service. Details, CI secrets and the `SIGNING_COMMAND` hook for Azure Trusted Signing/KeyLocker are in [`docs/CODE-SIGNING.md`](docs/CODE-SIGNING.md).

For a new installer that replaces an installed version, increase `app.version` in `pom.xml`. Never change `app.upgradeUuid` next to it: Windows uses it to recognise that the new setup replaces the older version.

## Installation and deployment

Common ways to ship a Windows desktop application and what this project provides:

| Format | Typical use | In this project |
|---|---|---|
| EXE installer (jpackage/WiX) | End users: double-click to install, uninstall via *Settings > Apps* | `-Pinstaller`, `target\installer\RadioTrail-<version>.exe` |
| MSI | Managed rollout via Intune, GPO or SCCM (per machine) | `-Pmsi`, `target\installer\RadioTrail-<version>.msi` |
| Portable ZIP | No installation, USB stick, quick testing | `clean install`, `target\dist\RadioTrail-<version>-windows-x64.zip` |
| MSIX / Microsoft Store | Store distribution and automatic updates | Not included: needs a signed MSIX and a Store identity |
| winget / Chocolatey / Scoop | Distribution through package managers | Not included: needs a published manifest |

The EXE installer installs per user (`--win-per-user-install`), so no administrator rights are needed; the MSI installs per machine for managed environments. The installer lets the user pick a target folder and creates Start menu and desktop shortcuts. Uninstalling works through *Settings > Apps* like any other Windows application. The portable ZIP only needs to be unpacked; `RadioTrail.exe` in its root starts the app.

For a per-machine EXE installer (requires administrator rights), remove `--win-per-user-install` from the `jpackage-installer` execution in `pom.xml`.

The application itself runs without administrator rights. Only the satellite view needs them: Windows hands out individual satellites only to programs running as administrator; without that you get position and DOP only. "Restart as administrator" relaunches the application elevated and keeps measurement points, waypoints and sightings.

Position and Wi-Fi scanning require location access for desktop apps to be enabled under *Privacy & security > Location* in Windows settings.

## Data

| What | Where |
|---|---|
| Map tile cache | `%LOCALAPPDATA%\RadioTrail\tiles` (Linux: `~/.radiotrail/tiles`) |
| Diagnostic log | `%LOCALAPPDATA%\RadioTrail\logs` (Linux: `~/.radiotrail/logs`) |
| Continuous recordings (optional, off by default) | `%LOCALAPPDATA%\RadioTrail\recordings\radiotrail_*.csv` (Linux: `~/.radiotrail/recordings`), kept until you delete them |
| Recording and event settings | Registry, `track` and `events` under `HKCU\Software\JavaSoft\Prefs\io\github\dbuedenbender\radiotrail` (Linux: Java Preferences under `~/.java/.userPrefs/`) |
| Names and marks of Bluetooth devices | `%LOCALAPPDATA%\RadioTrail\bluetooth\names.properties` (Linux: `~/.radiotrail/bluetooth`), only for devices that can be recognized again |
| Bluetooth log (optional, off by default) | `%LOCALAPPDATA%\RadioTrail\bluetooth\bluetooth_*.csv` (Linux: `~/.radiotrail/bluetooth`), kept until you delete them |
| Language setting | Registry, `HKCU\Software\JavaSoft\Prefs\io\github\dbuedenbender\radiotrail\i18n` (Linux: Java Preferences under `~/.java/.userPrefs/`) |
| Session handoff on *Restart as administrator* | `%TEMP%\radiotrail-session-*.bin`, deleted by the elevated instance after reading (Windows only) |

Measurement points and waypoints are kept in memory. They are written to disk only in these cases:

- You export them. For more than 10,000 points, the export is first prepared in a temporary file (`%TEMP%\radiotrail-export-*`), which is deleted afterwards.
- You switch on *Record continuously*. Every changed measurement point, the current values every 10 minutes and every waypoint are then written to the recordings folder, including position and time. The setting is kept for the next start, and the status bar shows the state of the recording. Each program start, each time you switch it on and each *Reset track* begins a new file. A long recording continues in a new file after 24 hours or 200,000 entries, so that RadioTrail can open each of them. RadioTrail never deletes these files.
- You restart the application as administrator. The session handoff file (see above) also contains the sightings. If recording is on, the elevated instance continues it in a new file in the same folder, even if you confirm with a different administrator account. The same applies to the Bluetooth names and log. The settings of that account do not change.

With *Save log* on the Bluetooth page, RadioTrail writes when each device appeared, disappeared or changed its address, plus the readings of all visible devices every minute. The file contains your own position as well as device addresses and transmitted names, which can be personal data of other people. The setting is kept for the next start, and RadioTrail never deletes these files.

The diagnostic log contains only lifecycle and error messages; no measurement data is written to it.

### Recognizing Bluetooth devices

Phones and many trackers replace their Bluetooth address regularly, often every 15 minutes, so that nobody can follow them. RadioTrail cannot undo that. It recognizes a device by the best feature it transmits:

| Recognized by | How reliable |
|---|---|
| Fixed address | Reliable, also after a restart of the app |
| Beacon identifier (iBeacon, AltBeacon, Eddystone) | Reliable, even with a new address |
| Transmitted name | Two devices with the same name can be mixed up |
| None of these | A new address is linked only if exactly one similar device fell silent at the same moment. The app marks this link as assumed. |

## Exported altitudes

Every position source reports the reference system of its altitude. CSV exports contain it in the column *Altitude reference*; GPX tracks name the references used in the track's `<desc>` element, because GPX itself does not define what `<ele>` refers to. The Win32 location API reports heights above the WGS84 ellipsoid, which in Germany are about 36–50 m higher than heights above mean sea level. Many GPX tools assume mean sea level, so convert ellipsoidal heights before comparing them with map or survey altitudes.

## Data and network access

RadioTrail has no account, no telemetry and no automatic update check. It does contact network services:

| Purpose | Service | Data |
|---|---|---|
| Positioning indoors | Microsoft location service (via the Windows Location API) | Visible Wi-Fi networks (BSSIDs, signal strengths) |
| Map | Esri World Street Map via `server.arcgisonline.com` | Tile coordinates for the shown map area and the IP address |
| Time service (opt-in) | Local NTP/SNTP server in the app | Incoming time requests from the local network |

The map is cached locally (see *Data*); the time service is off by default. No location or measurement data is sent anywhere else. On first start, Windows may ask for location access under *Privacy & security > Location*.

## Code signing policy

RadioTrail's application to the [SignPath Foundation](https://signpath.org) open source program was not approved at this time. The program requires a higher level of public visibility than the project currently has; the project may reapply once it has gained broader recognition. Current releases are unsigned. The full policy – scope, intended build and signing process, team roles, privacy and signature verification – is in [`CODE_SIGNING_POLICY.md`](CODE_SIGNING_POLICY.md).

- **What is signed:** Nothing at present. If the project is accepted into the SignPath Foundation program in a future application, `RadioTrail.exe`, the installer (`RadioTrail-<version>.exe`) and the MSI (`RadioTrail-<version>.msi`) will be signed, with the same signed executable inside the portable ZIP. Bundled third-party binaries keep their own signatures; see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
- **Where and how:** If accepted, only the [Release workflow](.github/workflows/release.yml) will sign, on GitHub-hosted runners (`windows-latest`), for a `v*` tag that matches `pom.xml`. Local builds never receive a SignPath signature.
- **Status:** Application to the SignPath Foundation was declined; current releases are unsigned. Build-side details for contributors and maintainers are in [`docs/CODE-SIGNING.md`](docs/CODE-SIGNING.md).
- **Verify a download:** `Get-AuthenticodeSignature .\RadioTrail.exe | Format-List Status, SignerCertificate` in PowerShell. Current downloads show `Status: NotSigned`; if the project is accepted into the SignPath Foundation program in the future, signed files will show `Status: Valid` and SignPath Foundation as the signer.

## Support

Open an issue in this repository. Include the Windows version, the affected hardware (GNSS, Wi-Fi, Bluetooth), the steps to reproduce, and – for GNSS problems – the text from *GNSS module > Copy to clipboard*.

Do not report security problems in a public issue; use the private channel described in [SECURITY.md](SECURITY.md).

If RadioTrail misbehaves, open **Help** and click **Copy diagnostics**. The report contains the version, the Windows/Java environment and the local log; check it for personal data before pasting it into an issue.

## License

Copyright 2026 dbuedenbender.

RadioTrail is licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for attribution and [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) for the bundled components (JavaFX, JNA, Leaflet, Natural Earth, …). The full license texts and third-party notices are in [`licenses/`](licenses/); [`licenses/SOURCE-OFFER.md`](licenses/SOURCE-OFFER.md) contains the written offer for the source code of the GPL-licensed runtime components. They are copied next to `RadioTrail.exe` in the ZIP and in the installed application. The maps and map data also ship with their own license files under `src/main/resources/io/github/dbuedenbender/radiotrail/leaflet/`.