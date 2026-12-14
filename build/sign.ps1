[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string[]] $Path,

    [string] $Description = 'RadioTrail',
    [string] $Url = 'https://github.com/dbuedenbender/RadioTrail',
    [string] $TimestampUrl = $env:SIGNING_TIMESTAMP_URL,

    # Skip files that do not exist (used for the optional installer step).
    [switch] $Optional,

    # Only for local tests with a self-signed certificate.
    [switch] $SkipVerify
)

$ErrorActionPreference = 'Stop'

function Find-SignTool {
    $command = Get-Command signtool.exe -ErrorAction SilentlyContinue
    if ($command) {
        return $command.Source
    }

    $roots = @(
        "${env:ProgramFiles(x86)}\Windows Kits\10\bin",
        "$env:ProgramFiles\Windows Kits\10\bin"
    )
    foreach ($root in $roots) {
        if (-not (Test-Path -LiteralPath $root)) {
            continue
        }
        $candidate = Get-ChildItem -LiteralPath $root -Filter signtool.exe -Recurse -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName -match '\\x64\\signtool\.exe$' } |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($candidate) {
            return $candidate.FullName
        }
    }

    throw 'signtool.exe not found. Install the Windows SDK signing tools or add signtool.exe to PATH.'
}

$files = @()
foreach ($item in $Path) {
    if (Test-Path -LiteralPath $item -PathType Leaf) {
        $files += (Resolve-Path -LiteralPath $item).Path
    } elseif ($Optional) {
        Write-Warning "Skipping missing file: $item"
    } else {
        throw "File to sign not found: $item"
    }
}

if ($files.Count -eq 0) {
    Write-Host 'Nothing to sign.'
    exit 0
}

$signTool = Find-SignTool
$timestamp = if ([string]::IsNullOrWhiteSpace($TimestampUrl)) {
    'http://timestamp.digicert.com'
} else {
    $TimestampUrl
}

$mode = if ($env:SIGNING_COMMAND) {
    'command'
} elseif ($env:SIGNING_PFX) {
    'pfx'
} elseif ($env:SIGNING_THUMBPRINT) {
    'thumbprint'
} else {
    throw 'No signing credentials configured. Set SIGNING_PFX (+ SIGNING_PFX_PASSWORD), SIGNING_THUMBPRINT or SIGNING_COMMAND.'
}

if ($mode -eq 'pfx' -and [string]::IsNullOrEmpty($env:SIGNING_PFX_PASSWORD)) {
    throw 'SIGNING_PFX_PASSWORD is required when SIGNING_PFX is set (use a non-empty password to avoid an interactive prompt).'
}

foreach ($file in $files) {
    Write-Host "Signing $file ($mode)"

    # jpackage marks the app EXE read-only; SignTool needs write access.
    $item = Get-Item -LiteralPath $file
    if ($item.IsReadOnly) {
        $item.IsReadOnly = $false
    }

    if ($mode -eq 'command') {
        # SIGNING_COMMAND is the path to a wrapper script that accepts one file path.
        & $env:SIGNING_COMMAND $file
        if ($LASTEXITCODE -ne 0) {
            throw "Signing command failed for $file (exit $LASTEXITCODE)"
        }
    } else {
        $signArguments = @(
            'sign', '/fd', 'sha256',
            '/tr', $timestamp, '/td', 'sha256',
            '/d', $Description, '/du', $Url
        )
        if ($mode -eq 'pfx') {
            $signArguments += @('/f', $env:SIGNING_PFX)
            if ($env:SIGNING_PFX_PASSWORD) {
                $signArguments += @('/p', $env:SIGNING_PFX_PASSWORD)
            }
        } else {
            $signArguments += @('/sha1', $env:SIGNING_THUMBPRINT)
            if ($env:SIGNING_MACHINE_STORE -in @('1', 'true', 'TRUE')) {
                $signArguments += '/sm'
            }
        }
        $signArguments += $file
        & $signTool @signArguments
        if ($LASTEXITCODE -ne 0) {
            throw "signtool failed for $file (exit $LASTEXITCODE)"
        }
    }

    if (-not $SkipVerify) {
        $verifyArguments = @('verify', '/pa', '/all', $file)
        if ($mode -eq 'thumbprint' -and $env:SIGNING_MACHINE_STORE -in @('1', 'true', 'TRUE')) {
            $verifyArguments += '/sm'
        }
        & $signTool @verifyArguments
        if ($LASTEXITCODE -ne 0) {
            throw "Signature verification failed for $file"
        }
    }
}
