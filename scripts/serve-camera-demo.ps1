$ErrorActionPreference = 'Stop'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
& $java (Join-Path $PSScriptRoot 'camera-demo/CameraDemoLauncher.java') (Join-Path $PSScriptRoot 'camera-demo/camera-demo.html')
exit $LASTEXITCODE
