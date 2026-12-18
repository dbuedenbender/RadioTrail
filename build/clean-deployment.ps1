# Removes packaging output; Windows (Defender/indexer) can briefly lock a freshly built EXE, so retry.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$paths = @(
    (Join-Path $root 'target/dist'),
    (Join-Path $root 'target/installer')
)
foreach ($path in $paths) {
    if (-not (Test-Path -LiteralPath $path)) {
        continue
    }
    for ($i = 0; $i -lt 20; $i++) {
        try {
            Remove-Item -LiteralPath $path -Recurse -Force -ErrorAction Stop
            break
        } catch {
            if ($i -eq 19) { throw }
            Start-Sleep -Milliseconds 500
        }
    }
}
