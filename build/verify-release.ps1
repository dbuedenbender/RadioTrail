[CmdletBinding()]
param(
    [string] $Directory = 'staging',

    # Only for local dry runs with unsigned artifacts.
    [switch] $SkipSignature
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path -LiteralPath $Directory -PathType Container)) {
    throw "Release directory not found: $Directory"
}
$directory = (Resolve-Path -LiteralPath $Directory).Path
$artifacts = @(Get-ChildItem -LiteralPath $directory -File |
    Where-Object { $_.Extension -in '.exe', '.msi', '.zip' })
if ($artifacts.Count -eq 0) {
    throw "No release artifacts found in $directory"
}

if (-not $SkipSignature) {
    foreach ($file in ($artifacts | Where-Object { $_.Extension -in '.exe', '.msi' })) {
        $signature = Get-AuthenticodeSignature -LiteralPath $file.FullName
        if ($signature.Status -ne 'Valid') {
            throw "Signature is not valid for $($file.Name): $($signature.Status)"
        }
        Write-Host "Signature OK: $($file.Name)"
    }
}

# The portable ZIP must contain the executable and the legal notices.
Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($zip in ($artifacts | Where-Object { $_.Extension -eq '.zip' })) {
    $archive = [System.IO.Compression.ZipFile]::OpenRead($zip.FullName)
    try {
        $names = @($archive.Entries | ForEach-Object { $_.FullName -replace '\\', '/' })
        foreach ($required in @('RadioTrail.exe', 'LICENSE', 'NOTICE', 'THIRD-PARTY-NOTICES.md', 'licenses/README.md')) {
            if ($names -notcontains $required) {
                throw "ZIP $($zip.Name) is missing $required"
            }
        }
    } finally {
        $archive.Dispose()
    }
    Write-Host "Contents OK: $($zip.Name)"
}

$checksums = Join-Path $directory 'SHA256SUMS.txt'
if (-not (Test-Path -LiteralPath $checksums)) {
    throw 'SHA256SUMS.txt is missing'
}
$checked = 0
foreach ($line in Get-Content -LiteralPath $checksums) {
    if ($line -match '^([0-9a-fA-F]{64})\s{2}(.+)$') {
        $expected = $Matches[1].ToLowerInvariant()
        $name = $Matches[2].Trim()
        if ($name -eq 'SHA256SUMS.txt') {
            continue
        }
        $file = Join-Path $directory $name
        if (-not (Test-Path -LiteralPath $file)) {
            throw "Checksum entry without file: $name"
        }
        $actual = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($actual -ne $expected) {
            throw "Checksum mismatch for $name"
        }
        $checked++
        Write-Host "Checksum OK: $name"
    }
}
if ($checked -eq 0) {
    throw 'SHA256SUMS.txt does not contain any checksum entries'
}

Write-Host "Release artifacts verified in $directory"
