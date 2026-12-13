<#
.SYNOPSIS
    Compiles the NOVA ESP32-S3 robot firmware using ESP-IDF v5.4.4.
.DESCRIPTION
    Builds firmware/robot/ for esp32s3 without flashing or touching connected hardware.
#>
[CmdletBinding()]
param(
    [string]$IdfPath = "D:\esp\v5.4.4\esp-idf",
    [string]$IdfToolsPath = "D:\Espressif",
    [string]$IdfPythonVenv = "D:\Espressif\tools\python\v5.4.4\venv",
    [switch]$Clean,
    [ValidateRange(1, 16)][int]$Jobs = 1
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$FwDir = Join-Path $RepoRoot "firmware\robot"
$Py = Join-Path $IdfPythonVenv "Scripts\python.exe"

if (-not (Test-Path $Py)) {
    Write-Error "ESP-IDF Python venv not found at $Py"
    exit 1
}

$env:IDF_PATH = $IdfPath
$env:IDF_TOOLS_PATH = $IdfToolsPath
$env:IDF_PYTHON_ENV_PATH = $IdfPythonVenv
$env:IDF_PYTHON_CHECK_CONSTRAINTS = "0"

$kv = & $Py "$IdfPath\tools\idf_tools.py" export --format=key-value
if ($LASTEXITCODE -ne 0) {
    Write-Error "idf_tools.py export failed with exit code $LASTEXITCODE"
    exit $LASTEXITCODE
}

foreach ($line in $kv) {
    if ($line -match '^([A-Za-z0-9_]+)=(.*)$') {
        $k = $Matches[1]
        $v = $Matches[2]
        if ($k -eq "PATH") {
            $env:PATH = $v.Replace("%PATH%", $env:PATH)
        } else {
            [Environment]::SetEnvironmentVariable($k, $v, "Process")
        }
    }
}

Push-Location $FwDir
try {
    if ($Clean) {
        & $Py "$IdfPath\tools\idf.py" fullclean
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }

    if (-not (Test-Path (Join-Path $FwDir "sdkconfig"))) {
        Write-Host "Setting ESP-IDF target to esp32s3..." -ForegroundColor Cyan
        & $Py "$IdfPath\tools\idf.py" set-target esp32s3
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }

    Write-Host "Building NOVA ESP32-S3 firmware (ESP-IDF v5.4.4, ninja -j $Jobs)..." -ForegroundColor Cyan
    if (-not (Test-Path (Join-Path $FwDir "build\build.ninja"))) {
        & $Py "$IdfPath\tools\idf.py" reconfigure
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    }
    & ninja -C (Join-Path $FwDir "build") -j $Jobs all
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    $binPath = Join-Path $FwDir "build\nova_robot.bin"
    if (-not (Test-Path $binPath)) {
        Write-Error "Expected binary not found: $binPath"
        exit 1
    }
    $binSize = (Get-Item $binPath).Length
    Write-Host "[OK] Build succeeded: $binPath ($binSize bytes)" -ForegroundColor Green
}
finally {
    Pop-Location
}
exit 0
