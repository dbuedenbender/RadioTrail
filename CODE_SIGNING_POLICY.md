# Code signing policy

Status: the application to the SignPath Foundation open source program was not approved at this time. RadioTrail does not currently hold a SignPath Foundation certificate, and current releases are unsigned; Windows SmartScreen may warn when you run them. The project may reapply once it has gained broader public recognition.

If the project is accepted in a future application, Windows releases will carry this notice:

> Free code signing provided by [SignPath.io](https://about.signpath.io/), certificate by [SignPath Foundation](https://signpath.org/).

The certificate is issued to SignPath Foundation, so signed files show "SignPath Foundation" as the publisher.

## Scope

This policy covers the release artifacts built from the public repository [dbuedenbender/RadioTrail](https://github.com/dbuedenbender/RadioTrail):

| Artifact | Description |
| --- | --- |
| `RadioTrail-<version>.exe` | Per-user installer |
| `RadioTrail-<version>.msi` | Per-machine MSI |
| `RadioTrail.exe` inside `RadioTrail-<version>-windows-x64.zip` | Portable build |

The project signs only its own binaries. Bundled third-party components (the Java runtime, JavaFX, JNA and others listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)) keep their original signatures, or stay unsigned if they ship that way. The project does not re-sign them.

## Build and signing process

This is the intended process if RadioTrail is accepted into the SignPath Foundation program in a future application:

1. Releases start from a `v*` tag on the `main` branch.
2. The `Release` workflow (`.github/workflows/release.yml`) builds every artifact on a GitHub-hosted Windows runner. No artifact built on a local machine is ever submitted for signing.
3. The workflow sends the unsigned artifacts to SignPath with the official SignPath GitHub Action. SignPath checks that the build came from this repository, the expected branch and a GitHub Actions run.
4. An approver reviews and approves each signing request in SignPath.
5. The workflow attaches the signed artifacts to the GitHub release.

## Team roles

| Role | Members |
| --- | --- |
| Committers and reviewers | [Daniel Büdenbender (@dbuedenbender)](https://github.com/dbuedenbender) |
| Approvers | [Daniel Büdenbender (@dbuedenbender)](https://github.com/dbuedenbender) |

RadioTrail currently has one maintainer. Contributions from other people arrive as pull requests and are merged only after the maintainer has reviewed them, including any change to build scripts and workflows.

Every team member uses multi-factor authentication for GitHub and SignPath.

## Privacy

RadioTrail has no telemetry, no user account and no automatic update check. While it runs, it connects to these services:

| Service | Purpose | Data sent |
| --- | --- | --- |
| Microsoft location service, via the Windows Location API | Position fix, also indoors | Visible Wi-Fi BSSIDs and signal strengths |
| Esri map tiles (`server.arcgisonline.com`) | Map display | Tile coordinates and your IP address |
| A local NTP server (optional, off by default) | Time synchronization | Standard NTP requests |

The app sends no other data to any networked system unless you ask it to. Measurements stay on your computer.

RadioTrail keeps measurement points and waypoints in memory while it runs. It writes them to disk only in these cases:

- You export them as GPX or CSV.
- You switch on continuous recording. It is off by default, and the choice is kept for the next start. Every changed measurement point, the current values every 10 minutes and every waypoint are then written, including position and time, to a CSV file in `%LOCALAPPDATA%\RadioTrail\recordings` (Linux: `~/.radiotrail/recordings`). RadioTrail never deletes or uploads these files.
- You restart it as administrator. They are then written to a file in the temp folder, which the new instance deletes after reading it.

Two kinds of Bluetooth data are stored in `%LOCALAPPDATA%\RadioTrail\bluetooth` (Linux: `~/.radiotrail/bluetooth`): names and marks you give to devices, and the Bluetooth log. The log is off by default, and the choice is kept for the next start. It contains device addresses, names, readings and your position. RadioTrail never deletes or uploads these files.

## Verifying a signature

In PowerShell:

```powershell
Get-AuthenticodeSignature .\RadioTrail-<version>.exe | Format-List Status, SignerCertificate, TimeStamperCertificate
```

Currently released files show `Status: NotSigned`. If the project is accepted into the SignPath Foundation program in the future, a correctly signed file will show `Status: Valid` and SignPath Foundation in the signer certificate.

## Reporting problems

Report a suspicious or wrongly signed file as described in [SECURITY.md](SECURITY.md).
