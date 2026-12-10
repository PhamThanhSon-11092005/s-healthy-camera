[CmdletBinding()]
param(
    [string]$Executable = 'target/camera-tools/mediamtx/mediamtx.exe'
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
if (![IO.Path]::IsPathRooted($Executable)) {
    $Executable = Join-Path $projectRoot $Executable
}
if (!(Test-Path -LiteralPath $Executable -PathType Leaf)) {
    throw 'Provide the Windows MediaMTX 1.15.4 executable with -Executable.'
}

$streamSettings = @{}
$envFile = Join-Path $projectRoot '.env'
if (Test-Path -LiteralPath $envFile) {
    foreach ($line in Get-Content -LiteralPath $envFile -Encoding UTF8) {
        if ($line -match '^\s*(STREAMING_INTERNAL_PASSWORD|STREAMING_RTSP_PORT|STREAMING_MONITOR_TRANSPORT)\s*=(.*)$') {
            $name, $value = $Matches[1], $Matches[2].Trim()
            if ($value -match '^"([^"]*)"$' -or $value -match "^'([^']*)'$") { $value = $Matches[1] }
            $streamSettings[$name] = $value
        }
    }
}
$secret = $streamSettings['STREAMING_INTERNAL_PASSWORD']
if ($null -eq $secret) { $secret = $env:STREAMING_INTERNAL_PASSWORD }
if ([string]::IsNullOrWhiteSpace($secret)) {
    throw 'Set STREAMING_INTERNAL_PASSWORD or run scripts/initialize-streaming-env.ps1.'
}

$config = Join-Path $projectRoot 'deploy/mediamtx.yml'
$startInfo = [Diagnostics.ProcessStartInfo]::new()
$startInfo.FileName = (Resolve-Path -LiteralPath $Executable).Path
$startInfo.Arguments = '"' + $config + '"'
$startInfo.UseShellExecute = $false
# Run exactly the project configuration, without inheriting unrelated MediaMTX overrides.
foreach ($name in @($startInfo.EnvironmentVariables.Keys)) {
    if ($name -like 'MTX_*') { $startInfo.EnvironmentVariables.Remove($name) }
}
$startInfo.EnvironmentVariables['MTX_APIADDRESS'] = '127.0.0.1:9997'
$startInfo.EnvironmentVariables['MTX_HLSADDRESS'] = '127.0.0.1:8888'
$startInfo.EnvironmentVariables['MTX_WEBRTCADDRESS'] = '127.0.0.1:8889'
$startInfo.EnvironmentVariables['MTX_WEBRTCLOCALUDPADDRESS'] = '127.0.0.1:8189'
$startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_0_USER'] = 'shealthy'
$startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_0_PASS'] = $secret
$startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_0_PERMISSIONS_0_ACTION'] = 'api'
$startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_0_PERMISSIONS_1_ACTION'] = 'read'
$transport = if ($env:STREAMING_MONITOR_TRANSPORT) { $env:STREAMING_MONITOR_TRANSPORT } else { $streamSettings['STREAMING_MONITOR_TRANSPORT'] }
$rtspPort = if ($env:STREAMING_RTSP_PORT) { $env:STREAMING_RTSP_PORT } else { $streamSettings['STREAMING_RTSP_PORT'] }
if (!$rtspPort) { $rtspPort = '8554' }
if ((!$transport -or $transport -eq 'rtsp') -and $rtspPort -match '^[0-9]{1,5}$' -and
    [int]$rtspPort -ge 1 -and [int]$rtspPort -le 65535 -and [int]$rtspPort -notin @(9997,8888,8889)) {
    $hmac = [Security.Cryptography.HMACSHA256]::new([Text.Encoding]::UTF8.GetBytes($secret))
    try {
        $readerPassword = -join ($hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes('shealthy-rtsp-reader-v1')) |
            ForEach-Object { $_.ToString('x2') })
    } finally { $hmac.Dispose() }
    $startInfo.EnvironmentVariables['MTX_RTSP'] = 'yes'
    $startInfo.EnvironmentVariables['MTX_RTSPADDRESS'] = '127.0.0.1:' + $rtspPort
    $startInfo.EnvironmentVariables['MTX_RTSPTRANSPORTS'] = 'tcp'
    $startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_1_USER'] = 'shealthy-monitor'
    $startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_1_PASS'] = $readerPassword
    $startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_1_IPS'] = '127.0.0.1'
    $startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_1_PERMISSIONS_0_ACTION'] = 'read'
    $startInfo.EnvironmentVariables['MTX_AUTHINTERNALUSERS_1_PERMISSIONS_0_PATH'] = '~^camera-[0-9a-f-]{36}$'
}

Write-Host 'Starting MediaMTX on loopback. API 9997, HLS 8888, WebRTC signaling 8889, media UDP 8189. Ctrl+C stops it.'
$process = [Diagnostics.Process]::Start($startInfo)
try {
    while (!$process.WaitForExit(500)) { }
    if ($process.ExitCode -ne 0) {
        throw ('MediaMTX exited with code ' + $process.ExitCode + '. Check the executable and local ports.')
    }
} finally {
    if (!$process.HasExited) {
        $process.Kill()
        $process.WaitForExit()
    }
    $process.Dispose()
}
