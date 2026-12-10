<#
.SYNOPSIS
    Read-only ESP-IDF v5.4.4 toolchain and serial port check for NOVA ESP32-S3 Robot.
.DESCRIPTION
    Checks ESP-IDF v5.4.4 installation, Python venv, esptool, and detects active
    CH343 / USB-Serial COM ports without flashing or modifying hardware.
#>
[CmdletBinding()]
param(
    [string]$IdfPath = "D:\esp\v5.4.4\esp-idf",
    [string]$IdfToolsPath = "D:\Espressif",
    [string]$IdfPythonVenv = "D:\Espressif\tools\python\v5.4.4\venv"
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")

Write-Host "=== NOVA AIoT — Phase 4 Firmware Environment Check (Read-Only) ===" -ForegroundColor Cyan

$checks = @(
    @{ Name = "ESP-IDF v5.4.4 directory"; Path = $IdfPath },
    @{ Name = "ESP-IDF idf.py"; Path = (Join-Path $IdfPath "tools\idf.py") },
    @{ Name = "ESP-IDF Python venv"; Path = (Join-Path $IdfPythonVenv "Scripts\python.exe") },
    @{ Name = "ESP-IDF tools directory"; Path = (Join-Path $IdfToolsPath "tools") },
    @{ Name = "Firmware project CMakeLists"; Path = (Join-Path $RepoRoot "firmware\robot\CMakeLists.txt") }
)

$allOk = $true
foreach ($c in $checks) {
    if (Test-Path $c.Path) {
        Write-Host "[OK]   $($c.Name): $($c.Path)" -ForegroundColor Green
    } else {
        Write-Host "[FAIL] $($c.Name) missing: $($c.Path)" -ForegroundColor Red
        $allOk = $false
    }
}

$esptoolVenv = Join-Path $RepoRoot ".venv-tools\Scripts\esptool.exe"
if (Test-Path $esptoolVenv) {
    $espVer = & $esptoolVenv version 2>&1 | Select-Object -First 1
    Write-Host "[OK]   Repo esptool: $espVer ($esptoolVenv)" -ForegroundColor Green
} else {
    Write-Host "[WARN] Repo .venv-tools esptool not found; ESP-IDF venv esptool will be used." -ForegroundColor Yellow
}

$ports = Get-CimInstance Win32_PnPEntity -Filter "Name LIKE '%(COM%'" -ErrorAction SilentlyContinue |
    Select-Object Name, Status
if ($ports) {
    Write-Host "[OK]   Detected serial ports:" -ForegroundColor Green
    foreach ($p in $ports) {
        Write-Host "       - $($p.Name) [$($p.Status)]"
    }
} else {
    Write-Host "[WARN] No active COM ports detected (board may be disconnected)." -ForegroundColor Yellow
}

if (-not $allOk) {
    exit 1
}

Write-Host "=== Firmware Environment Check PASSED ===" -ForegroundColor Green
exit 0
