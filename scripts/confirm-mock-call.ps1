param(
    [Parameter(Mandatory)] [guid] $CallId,
    [ValidatePattern('^[0-9]$')] [string] $Digit = '1',
    [string] $BackendUrl = 'http://127.0.0.1:8080'
)
$ErrorActionPreference = 'Stop'
$origin = [uri]$BackendUrl
if ($origin.Scheme -ne 'http' -or !$origin.IsLoopback -or $origin.AbsolutePath -ne '/' -or
        $origin.Query -or $origin.Fragment -or $origin.UserInfo) {
    throw 'Use a local HTTP backend origin for the mock provider.'
}
$key = $env:MONITOR_MOCK_CALLBACK_KEY
if ([string]::IsNullOrEmpty($key) -or $key.Length -lt 32) {
    throw 'Set MONITOR_MOCK_CALLBACK_KEY to the mock provider key in this terminal.'
}
$bytes = [Text.Encoding]::UTF8.GetBytes($key)
$mac = [Security.Cryptography.HMACSHA256]::new($bytes)
try {
    $payload = [Text.Encoding]::UTF8.GetBytes("${CallId}:$Digit")
    $signature = [BitConverter]::ToString($mac.ComputeHash($payload)).Replace('-', '').ToLowerInvariant()
} finally {
    $mac.Dispose()
}
$uri = $origin.GetLeftPart([UriPartial]::Authority) + "/api/internal/monitor/mock-voice/$CallId" + "?digit=$Digit"
$response = Invoke-WebRequest -UseBasicParsing -Method Post -Uri $uri -MaximumRedirection 0 -Headers @{
    'X-Mock-Signature' = $signature
}
Write-Output "Mock voice callback HTTP $($response.StatusCode)."

