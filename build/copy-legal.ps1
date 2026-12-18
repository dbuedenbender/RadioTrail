# Copies license and third-party notices next to RadioTrail.exe, so the ZIP and installer both contain them.
param(
    [Parameter(Mandatory = $true)]
    [string] $BaseDir,
    [Parameter(Mandatory = $true)]
    [string] $DistDir,
    [Parameter(Mandatory = $true)]
    [string] $AppName
)
$ErrorActionPreference = 'Stop'
$target = Join-Path $DistDir $AppName
Copy-Item -LiteralPath (Join-Path $BaseDir 'LICENSE'), (Join-Path $BaseDir 'NOTICE'), (Join-Path $BaseDir 'THIRD-PARTY-NOTICES.md') -Destination $target -Force
Copy-Item -LiteralPath (Join-Path $BaseDir 'licenses') -Destination $target -Recurse -Force
$openjdk = Join-Path $target 'licenses/openjdk'
New-Item -ItemType Directory -Force -Path $openjdk | Out-Null
Copy-Item -Path (Join-Path $target 'runtime/legal/*') -Destination $openjdk -Recurse -Force
