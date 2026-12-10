$ErrorActionPreference = 'Stop'
$path = Join-Path (Split-Path -Parent $PSScriptRoot) '.env'
if (!(Test-Path -LiteralPath $path)) { throw 'Run initialize-local-env.ps1 first.' }
$content = [IO.File]::ReadAllText($path)
if ($content -match '(?m)^STREAMING_INTERNAL_PASSWORD=') {
    Write-Host 'Existing streaming secret preserved.'
    exit 0
}
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
# Hex avoids Docker Compose JSON and .env quoting ambiguity.
$secret = -join ($bytes | ForEach-Object { $_.ToString('x2') })
[IO.File]::AppendAllText($path, "`nSTREAMING_INTERNAL_PASSWORD=$secret`n", [Text.UTF8Encoding]::new($false))
Write-Host 'Appended streaming secret. Existing database password and camera key preserved.'
