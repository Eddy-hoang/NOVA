<#
.SYNOPSIS
    Read-only serial monitor for NOVA ESP32-S3 robot (never flashes).
#>
[CmdletBinding()]
param(
    [string]$Port = "",
    [int]$Baud = 115200,
    [string]$IdfPath = "D:\esp\v5.4.4\esp-idf",
    [string]$IdfToolsPath = "D:\Espressif",
    [string]$IdfPythonVenv = "D:\Espressif\tools\python\v5.4.4\venv"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$FwDir = Join-Path $RepoRoot "firmware\robot"
$Py = Join-Path $IdfPythonVenv "Scripts\python.exe"

if (-not $Port) {
    $ch343 = Get-CimInstance Win32_PnPEntity -Filter "Name LIKE '%CH343%(COM%' OR Name LIKE '%USB-Enhanced-SERIAL%(COM%'" -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($ch343 -and $ch343.Name -match '\((COM\d+)\)') {
        $Port = $Matches[1]
    }
}

if (-not $Port) {
    Write-Error "No COM port specified and no CH343 serial port detected. Pass -Port COM11."
    exit 1
}

$env:IDF_PATH = $IdfPath
$env:IDF_TOOLS_PATH = $IdfToolsPath
$env:IDF_PYTHON_ENV_PATH = $IdfPythonVenv
$env:IDF_PYTHON_CHECK_CONSTRAINTS = "0"

$kv = & $Py "$IdfPath\tools\idf_tools.py" export --format=key-value
foreach ($line in $kv) {
    if ($line -match '^([A-Za-z0-9_]+)=(.*)$') {
        $k = $Matches[1]; $v = $Matches[2]
        if ($k -eq "PATH") { $env:PATH = $v.Replace("%PATH%", $env:PATH) }
        else { [Environment]::SetEnvironmentVariable($k, $v, "Process") }
    }
}

Write-Host "Opening READ-ONLY serial monitor on $Port ($Baud baud). Press Ctrl+] to exit." -ForegroundColor Cyan
Push-Location $FwDir
try {
    & $Py "$IdfPath\tools\idf.py" -p $Port -b $Baud monitor
}
finally {
    Pop-Location
}
