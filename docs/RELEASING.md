# Releasing RadioTrail

This is the maintainer checklist for a public release. The release workflow in
[`.github/workflows/release.yml`](../.github/workflows/release.yml) builds the
portable ZIP, the per-user EXE installer and the per-machine MSI, signs them,
verifies the signatures and creates a **draft** GitHub release.

## 1. Prerequisites

| Item | Notes |
|---|---|
| JDK 25 | `JAVA_HOME` must point to it. |
| Maven | Use the bundled wrapper (`mvnw.cmd`); Maven 3.9+ is downloaded on first use. |
| WiX Toolset 3.14 | Needed for `-Pinstaller` and `-Pmsi`. The build looks in `%LOCALAPPDATA%\WixToolset314`; use `-Dwix.home=<dir>` otherwise. |
| Code-signing certificate | OV/EV certificate or Azure Trusted Signing. See [`CODE-SIGNING.md`](CODE-SIGNING.md). |
| GitHub repository | The working copy must have `.git`; releases are triggered by tags. |
| GitHub secrets | `WINDOWS_SIGNING_PFX_BASE64` + `WINDOWS_SIGNING_PFX_PASSWORD`, `WINDOWS_SIGNING_THUMBPRINT` or `WINDOWS_SIGNING_COMMAND`. |
| Clean test machines | Windows 10 and Windows 11 x64, ideally a VM without a JDK or developer tools. |

The release workflow stops before building if no signing credentials are
configured. An unsigned release must not be published as the official build.

## 2. Prepare the version

1. Set the new version in [`pom.xml`](../pom.xml) (`<version>`). The app version
   and the installer version come from this single value.
2. Update the version in [`README.md`](../README.md) if it is mentioned.
3. Add a section for the version to [`CHANGELOG.md`](../CHANGELOG.md):

   ```markdown
   ## [0.2.0] - 2026-12-11

   ### Added
   - ...
   ```

4. Commit the changes and push them to the release branch.
5. Create the tag **after** the version commit:

   ```powershell
   git tag v0.2.0
   git push origin v0.2.0
   ```

The workflow refuses to run if the tag does not match `pom.xml`
(`v0.2.0` <-> `0.2.0`).

## 3. Preflight

Run the local checks before tagging:

```powershell
.\build\release-check.ps1 -Tag v0.2.0
.\mvnw.cmd -B clean test
```

`release-check.ps1` verifies:

- JDK 25 is configured,
- the working tree is clean and `.git` exists,
- the tag matches `pom.xml` and the tag exists,
- signing credentials are present,
- WiX is on the `PATH`.

Then build the packages locally:

```powershell
.\mvnw.cmd -B -DskipTests install -Pinstaller
.\mvnw.cmd -B -DskipTests install -Pmsi
```

The local artifacts are unsigned unless you also pass `-Psign` and have
credentials. Never upload locally built unsigned artifacts as a release.

## 4. Clean-machine test matrix

Test the **signed** artifacts from the workflow, not the local unsigned ones:

- [ ] Windows 11 x64: EXE installer per user, start, scan, export, uninstall.
- [ ] Windows 11 x64: MSI per machine, start, uninstall.
- [ ] Windows 10 x64: portable ZIP, start without an installed JDK.
- [ ] Upgrade: install the previous version, then install the new version over it.
- [ ] No administrator rights for the normal EXE/portable paths.
- [ ] Location permission denied: the app still starts and shows a useful message.
- [ ] Machine without Bluetooth/Wi-Fi/GNSS/mobile modem: missing hardware is skipped.
- [ ] Bluetooth scan for at least 30 minutes (regression test for the JNA callback lifetime fix).
- [ ] German and English UI, including a language switch while measuring.
- [ ] Map, tile cache, GPX and CSV export.
- [ ] "Restart as administrator" keeps the recorded points.
- [ ] `Get-AuthenticodeSignature` and `signtool verify /pa /all` show `Valid` for the EXE and MSI.
- [ ] `SHA256SUMS.txt` matches the downloaded files.

## 5. Run the release workflow

Pushing a `v*` tag starts the workflow. You can also start it manually with
**Actions > Release > Run workflow** and enter the tag (for example `v0.2.0`);
the tag must already exist.

The workflow:

1. checks the tag against `pom.xml`,
2. builds and signs the EXE installer and the portable ZIP,
3. builds and signs the MSI,
4. stages the artifacts, including the CycloneDX SBOM, and writes `SHA256SUMS.txt`,
5. attests build provenance for the EXE, MSI and portable ZIP,
6. verifies every signature and checksum with `build/verify-release.ps1`,
7. creates a **draft** GitHub release.

## 5a. Unsigned pre-release

Before code signing is configured, an unsigned pre-release can be published
with the **Prerelease (unsigned)** workflow (`workflow_dispatch`, input `tag`,
for example `v0.1.0`). It creates the tag if it does not exist, runs the tests,
builds the portable ZIP, the EXE installer and the MSI without signing, verifies
the archive contents and checksums, and publishes a GitHub **pre-release** that
is explicitly marked as unsigned. It never replaces the signed release flow
above and does not set the release as "latest".

## 6. Publish the draft

1. Open the draft release on GitHub.
2. Check the title, the notes from `CHANGELOG.md`, the assets and the checksums.
3. Mark it as a pre-release if the version is still `0.x`.
4. Publish it.
5. Download the published assets once more and verify the signatures and
   checksums, so you test the same files users receive.

## 7. If something is wrong

- If the workflow fails before creating a release, fix the problem and push a
  new tag (for example `v0.2.1`); do not move a published tag.
- If a release is already public but broken, delete the release and the tag
  only if nobody could have downloaded it yet; otherwise publish a fixed
  version and mark the broken one clearly in the release notes.
- Keep the signing certificate and its password out of the repository, logs and
  issue reports.

## 8. Optional distribution channels

The current workflow publishes GitHub releases. Additional channels need extra
work:

- **winget / Chocolatey / Scoop**: publish a manifest after the first stable
  GitHub release.
- **Microsoft Store / MSIX**: needs a Store identity, MSIX packaging, a privacy
  policy and age rating.
- **Auto-update**: intentionally not implemented; the app does not check for
  updates. If this changes, add a signed update manifest and document the
  privacy impact.

## 9. Screenshots and personal data

Before adding or replacing screenshots in `docs/images/`, check them for
coordinates, map areas, SSIDs/BSSIDs, Bluetooth names and addresses, IMEI,
phone numbers and any other personal data. Convert screenshots to WebP and keep
the file size reasonable.
