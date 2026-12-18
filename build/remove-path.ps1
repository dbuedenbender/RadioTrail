# Removes a file or directory with retries for briefly locked Windows files; a missing path is fine.
param(
    [Parameter(Mandatory = $true)]
    [string] $Path
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Path)) {
    exit 0
}
for ($i = 0; $i -lt 20; $i++) {
    try {
        Remove-Item -LiteralPath $Path -Recurse -Force -ErrorAction Stop
        break
    } catch {
        if ($i -eq 19) { throw }
        Start-Sleep -Milliseconds 500
    }
}
