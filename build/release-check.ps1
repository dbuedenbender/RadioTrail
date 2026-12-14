[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string] $Tag
)

$ErrorActionPreference = 'Stop'

# --- JDK 25 -----------------------------------------------------------------
if ([string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    throw 'JAVA_HOME is not set. Point it to a JDK 25 installation.'
}
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
if (-not (Test-Path -LiteralPath $java)) {
    throw "java.exe not found under JAVA_HOME: $env:JAVA_HOME"
}
$previousErrorAction = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$javaOutput = & $java -version 2>&1
$ErrorActionPreference = $previousErrorAction
$javaVersion = ($javaOutput | Select-Object -First 1).ToString()
Write-Host "JDK: $javaVersion"
if ($javaVersion -notmatch 'version "(\d+)') {
    throw "Could not read the Java version from: $javaVersion"
}
if ([int]$Matches[1] -lt 25) {
    throw "RadioTrail needs JDK 25 or newer; found $javaVersion"
}

# --- Git, version and tag ---------------------------------------------------
if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw 'git is not available on PATH.'
}
if (-not (Test-Path -LiteralPath '.git')) {
    throw 'This working copy is not a git repository (no .git).'
}
$status = git status --porcelain
if ($status) {
    throw "The working tree is not clean:`n$status"
}
$pomVersion = [string]([xml](Get-Content -LiteralPath 'pom.xml')).project.version
if ($Tag -ne "v$pomVersion") {
    throw "Tag $Tag does not match pom.xml version $pomVersion."
}
$existingTag = git tag --list $Tag
if (-not $existingTag) {
    throw "Git tag $Tag does not exist."
}
Write-Host "Version/tag: $Tag (pom.xml $pomVersion)"

# --- Signing ----------------------------------------------------------------
$modes = @()
if ($env:SIGNING_PFX) { $modes += 'PFX' }
if ($env:SIGNING_THUMBPRINT) { $modes += 'thumbprint' }
if ($env:SIGNING_COMMAND) { $modes += 'command' }
if ($modes.Count -eq 0) {
    throw 'No signing credentials configured (SIGNING_PFX, SIGNING_THUMBPRINT or SIGNING_COMMAND).'
}
Write-Host "Signing: $($modes -join ', ')"
if ($env:SIGNING_PFX -and [string]::IsNullOrEmpty($env:SIGNING_PFX_PASSWORD)) {
    throw 'SIGNING_PFX_PASSWORD is required when SIGNING_PFX is set.'
}

# --- WiX --------------------------------------------------------------------
foreach ($tool in @('candle.exe', 'light.exe')) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "$tool not found on PATH. Install WiX Toolset 3.14 or add its bin directory to PATH."
    }
}
Write-Host 'WiX: OK'

Write-Host ''
Write-Host 'Release preflight passed. Next:'
Write-Host "  .\mvnw.cmd -B clean test"
Write-Host "  git push origin $Tag"
