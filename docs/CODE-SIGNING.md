# Code signing

> The project's public [code signing policy](../CODE_SIGNING_POLICY.md)
> describes the intended SignPath Foundation setup and who approves it.
> RadioTrail's application to the SignPath Foundation was not approved at
> this time, so current releases are unsigned. The project may reapply once
> it has gained broader public recognition.

RadioTrail is a Windows desktop application. Signing the binaries with
Authenticode protects users against tampered downloads and avoids the worst
SmartScreen/Defender warnings.

## What gets signed

| File | When |
|---|---|
| `target\dist\RadioTrail\RadioTrail.exe` | before the portable ZIP is created and before jpackage builds the installer |
| `target\installer\RadioTrail-<version>.exe` or `.msi` | after jpackage has created the installer |

The JDK/JavaFX DLLs inside the runtime are not re-signed. They are unmodified
third-party binaries; see [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md).

## Certificate

You need a code-signing certificate that Windows trusts:

- **OV/EV code-signing certificate** from a public CA (DigiCert, Sectigo,
  SSL.com, Certum, GlobalSign, …). Since 2023 the CA/Browser Forum requires
  the private key to live in an HSM/token or a cloud signing service, so a
  plain exportable PFX is often no longer available. Use the certificate-store
  or `SIGNING_COMMAND` option in that case.
- **Azure Trusted Signing** (Microsoft) is the cheapest CI-friendly option and
  works with a wrapper script via `SIGNING_COMMAND`.
- **Self-signed certificate** only for testing the pipeline. Windows does not
  trust it, so SmartScreen will still warn and users must not rely on it.

Useful starting points:

- Azure Trusted Signing: https://learn.microsoft.com/azure/trusted-signing/
- DigiCert KeyLocker: https://www.digicert.com/signing/code-signing-certificates
- SSL.com eSigner: https://www.ssl.com/esigner/
- Certum code signing: https://certum.store/

EV certificates and a growing download reputation improve SmartScreen results;
a new certificate does not remove warnings immediately.

## Local usage

Signing is enabled with the Maven profile `sign` (`-Psign`). Without it, the
build stays unsigned and does not need SignTool.

```powershell
# PFX file
$env:SIGNING_PFX = 'C:\path\to\codesigning.pfx'
$env:SIGNING_PFX_PASSWORD = '...'
.\mvnw.cmd clean install -Pinstaller -Psign

# Certificate in CurrentUser\My (or LocalMachine\My with SIGNING_MACHINE_STORE=1)
$env:SIGNING_THUMBPRINT = '0123456789ABCDEF0123456789ABCDEF01234567'
.\mvnw.cmd clean install -Pmsi -Psign

# Any cloud signing service: path to a wrapper that accepts one file path
$env:SIGNING_COMMAND = 'C:\path\to\my-signing-wrapper.ps1'
.\mvnw.cmd clean install -Pinstaller -Psign
```

The build signs the application EXE, then the installer. `SIGNING_COMMAND` has
precedence over PFX, which has precedence over the thumbprint.

### Environment variables

| Variable | Meaning |
|---|---|
| `SIGNING_PFX` | Path to a PFX/P12 code-signing certificate. |
| `SIGNING_PFX_PASSWORD` | Password for `SIGNING_PFX`. |
| `SIGNING_THUMBPRINT` | SHA-1 thumbprint of a certificate in the Windows store. |
| `SIGNING_MACHINE_STORE` | `1`/`true` to use `LocalMachine\My` instead of `CurrentUser\My`. |
| `SIGNING_COMMAND` | Path to an executable/script that accepts one file path and signs it (for Azure Trusted Signing, KeyLocker, eSigner, …). Must exit with code 0 on success. |
| `SIGNING_TIMESTAMP_URL` | RFC 3161 timestamp server; defaults to `http://timestamp.digicert.com`. |

Never commit a PFX or its password. Prefer a certificate store/HSM or a cloud
signing service for CI, especially with an EV certificate.

## SignTool

`build/sign.ps1` looks for `signtool.exe` on `PATH` and then in the Windows SDK
(`%ProgramFiles(x86)%\Windows Kits\10\bin\*\x64\signtool.exe`). Install the
Windows SDK "Signing Tools" if needed. The release workflow uses the Windows
SDK that is preinstalled on the GitHub Windows runner.

The script signs with SHA-256, timestamps with RFC 3161 and verifies every
signature with `signtool verify /pa /all`. It fails the build if signing or
verification fails.

## GitHub Actions

The release workflow expects at least one of these repository secrets:

| Secret | Meaning |
|---|---|
| `WINDOWS_SIGNING_PFX_BASE64` | Base64-encoded PFX file (for example `[Convert]::ToBase64String([IO.File]::ReadAllBytes('codesigning.pfx'))`). |
| `WINDOWS_SIGNING_PFX_PASSWORD` | Password for the PFX. |
| `WINDOWS_SIGNING_THUMBPRINT` | Thumbprint of a certificate installed on the runner (usually not available on hosted runners). |
| `WINDOWS_SIGNING_COMMAND` | Path/command for a cloud signing wrapper, prepared by your workflow. |

If none is configured, the release job stops before building so an unsigned
installer cannot be published accidentally. For Azure Trusted Signing, add a
step that installs the Trusted Signing dlib and write a small wrapper script
that calls `signtool sign /dlib ... /dmdf ... <file>`; point
`WINDOWS_SIGNING_COMMAND` at that wrapper.

## Verify manually

```powershell
Get-AuthenticodeSignature .\target\dist\RadioTrail\RadioTrail.exe | Format-List
Get-AuthenticodeSignature .\target\installer\RadioTrail-0.1.0.exe | Format-List
signtool verify /pa /all .\target\installer\RadioTrail-0.1.0.exe
```

Both files should show `Status: Valid` and a timestamp. An unsigned file shows
`NotSigned`.

## Troubleshooting

- **`signtool.exe not found`** – install the Windows SDK Signing Tools or add
  the `x64` SDK bin directory to `PATH`.
- **`No signing credentials configured`** – set one of the variables above;
  `-Psign` alone does not contain a certificate.
- **`The signature is timestamped` / timestamp errors** – the timestamp server
  may be unreachable from your network; set `SIGNING_TIMESTAMP_URL` to another
  RFC 3161 server (for example your CA's).
- **Certificate chain errors** – the PFX must contain the intermediate
  certificates; install the CA chain if using the certificate store.
- **MSI is not signed** – the `sign-installer` step only signs if an installer
  was built; use `-Pinstaller` or `-Pmsi` together with `-Psign`.

## Testing with a self-signed certificate

For local pipeline tests only:

```powershell
$cert = New-SelfSignedCertificate `
  -Type CodeSigningCert `
  -Subject 'CN=RadioTrail Test' `
  -CertStoreLocation 'Cert:\CurrentUser\My'
$env:SIGNING_THUMBPRINT = $cert.Thumbprint

# Build normally, then test the signing step directly:
.\mvnw.cmd clean install -Pinstaller
.\build\sign.ps1 `
  -Path .\target\dist\RadioTrail\RadioTrail.exe `
  -SkipVerify
Get-AuthenticodeSignature .\target\dist\RadioTrail\RadioTrail.exe | Format-List
```

The signature is created but not trusted by Windows, so the Maven build's
`signtool verify /pa /all` step would fail. To test only the signing step, call
the script directly with `-SkipVerify`:

```powershell
.\build\sign.ps1 `
  -Path .\target\dist\RadioTrail\RadioTrail.exe `
  -SkipVerify
Get-AuthenticodeSignature .\target\dist\RadioTrail\RadioTrail.exe | Format-List
```

Remove the test certificate afterwards:

```powershell
Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)"
```
