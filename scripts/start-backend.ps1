$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $projectRoot '.env'
$allowedNames = @('DB_URL', 'DB_USERNAME', 'DB_PASSWORD', 'CAMERA_ENCRYPTION_KEY', 'CORS_ALLOWED_ORIGINS', 'SERVER_PORT', 'STREAMING_API_URL', 'STREAMING_HLS_URL', 'STREAMING_WEBRTC_URL', 'STREAMING_RTSP_PORT', 'STREAMING_MONITOR_TRANSPORT', 'STREAMING_POSE_MODEL', 'STREAMING_INTERNAL_PASSWORD', 'CAMERA_ALLOWED_IPS', 'CAMERA_ALLOWED_PORTS', 'MONITOR_CAMERA_ID', 'MONITOR_KEY', 'MONITOR_ALLOW_REPLAY', 'MONITOR_VOICE_MODE', 'MONITOR_MOCK_CALLBACK_KEY')
if (Test-Path -LiteralPath $envPath) {
    foreach ($line in Get-Content -LiteralPath $envPath -Encoding UTF8) {
        $trimmed = $line.Trim()
        if ($trimmed.Length -eq 0 -or $trimmed.StartsWith('#')) { continue }
        $separator = $trimmed.IndexOf('=')
        if ($separator -lt 1) { throw 'Invalid .env line; use NAME=value.' }
        $name = $trimmed.Substring(0, $separator).Trim()
        $value = $trimmed.Substring($separator + 1).Trim()
        if ($allowedNames -notcontains $name) { throw ('Unsupported .env variable: ' + $name) }
        if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or
                ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        [Environment]::SetEnvironmentVariable($name, $value, 'Process')
    }
}
foreach ($required in @('DB_PASSWORD', 'CAMERA_ENCRYPTION_KEY')) {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($required, 'Process'))) {
        throw ('Missing ' + $required + '. Run scripts/initialize-local-env.ps1 and configure PostgreSQL first.')
    }
}
Push-Location -LiteralPath $projectRoot
try {
    $maven = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if ($null -ne $maven) { & $maven.Source spring-boot:run }
    else { & (Join-Path $projectRoot 'mvnw.cmd') spring-boot:run }
    $runExit = $LASTEXITCODE
} finally { Pop-Location }
exit $runExit
