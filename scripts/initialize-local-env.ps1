$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $projectRoot '.env'
if (Test-Path -LiteralPath $envPath) {
    Write-Host '.env already exists; existing keys and passwords were preserved.'
    exit 0
}
$random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    $keyBytes = New-Object byte[] 32
    $passwordBytes = New-Object byte[] 24
    $random.GetBytes($keyBytes)
    $random.GetBytes($passwordBytes)
    $cameraKey = [Convert]::ToBase64String($keyBytes)
    $databasePassword = [Convert]::ToBase64String($passwordBytes)
    $lines = @(
        'DB_URL=jdbc:postgresql://localhost:5432/shealthy_db'
        'DB_USERNAME=shealthy'
        ('DB_PASSWORD=' + $databasePassword)
        ('CAMERA_ENCRYPTION_KEY=' + $cameraKey)
        'CORS_ALLOWED_ORIGINS=http://localhost:5173'
        'SERVER_PORT=8080'
    )
    [System.IO.File]::WriteAllLines($envPath, $lines, [System.Text.UTF8Encoding]::new($false))
    Write-Host 'Created .env with random database password and camera key. Keep this file private.'
} finally { $random.Dispose() }
