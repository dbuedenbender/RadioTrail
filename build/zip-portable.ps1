# Creates the portable ZIP next to the packaged app image.
param(
    [Parameter(Mandatory = $true)]
    [string] $DistDir,
    [Parameter(Mandatory = $true)]
    [string] $AppName,
    [Parameter(Mandatory = $true)]
    [string] $Version
)
$ErrorActionPreference = 'Stop'
$source = Join-Path $DistDir "$AppName/*"
$destination = Join-Path $DistDir "$AppName-$Version-windows-x64.zip"
Compress-Archive -Path $source -DestinationPath $destination -Force
