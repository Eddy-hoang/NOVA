<#
.SYNOPSIS
    Creates a full 16MB read-only Flash backup of the original Xiaozhi firmware.
.DESCRIPTION
    NEVER flashes or erases ESP32-S3 Flash. Requires explicit -ConfirmBackup flag
    AND interactive 'YES' confirmation before reading 0x0..0x1000000 (16,777,216 bytes)
    to d:\AIOT\backups\esp32-xiaozhi\ (gitignored), writing a SHA-256 checksum and
    backup-metadata.json, and optionally copying to an independent backup directory.
#>
[CmdletBinding()]
param(
    [string]$Port = "",
    [int]$Baud = 460800,
    [string]$SecondCopyDir = "",
    [switch]$ConfirmBackup
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$BackupDir = Join-Path $RepoRoot "backups\esp32-xiaozhi"
$ExpectedBytes = 16777216 # 16MB (0x1000000)

if (-not $ConfirmBackup) {
    Write-Host "SAFETY GUARD: This script reads the full 16MB SPI Flash from ESP32-S3." -ForegroundColor Yellow
    Write-Host "Pass -ConfirmBackup when you explicitly intend to run the backup." -ForegroundColor Yellow
    Write-Host "Example: .\scripts\firmware-backup.ps1 -Port COM11 -ConfirmBackup [-SecondCopyDir D:\ExternalBackup\nova-xiaozhi]"
    exit 2
}

if (-not $Port) {
    $ch343 = Get-CimInstance Win32_PnPEntity -Filter "Name LIKE '%CH343%(COM%' OR Name LIKE '%USB-Enhanced-SERIAL%(COM%'" -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($ch343 -and $ch343.Name -match '\((COM\d+)\)') {
        $Port = $Matches[1]
    }
}

if (-not $Port) {
    Write-Error "No COM port specified and no CH343 device detected. Pass -Port COM11."
    exit 1
}

$esptool = Join-Path $RepoRoot ".venv-tools\Scripts\esptool.exe"
if (-not (Test-Path $esptool)) {
    $esptool = "D:\Espressif\tools\python\v5.4.4\venv\Scripts\esptool.exe"
}
if (-not (Test-Path $esptool)) {
    Write-Error "esptool.exe not found in .venv-tools or ESP-IDF venv."
    exit 1
}

Write-Host "Target Port : $Port ($Baud baud)" -ForegroundColor Cyan
Write-Host "Operation   : READ-ONLY 16MB Flash Dump (0x0 .. 0x1000000)" -ForegroundColor Cyan
Write-Host "Destination : $BackupDir" -ForegroundColor Cyan
if ($SecondCopyDir) {
    Write-Host "Second Copy : $SecondCopyDir" -ForegroundColor Cyan
}
$answer = Read-Host "Type YES to start read-only 16MB Flash backup"
if ($answer -ne "YES") {
    Write-Host "Backup cancelled by user." -ForegroundColor Yellow
    exit 0
}

New-Item -ItemType Directory -Force -Path $BackupDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$outFile = Join-Path $BackupDir "xiaozhi-backup-$stamp.bin"
$shaFile = "$outFile.sha256"
$metaFile = Join-Path $BackupDir "backup-metadata.json"

# Capture non-destructive chip-id and flash-id info for recovery traceability
$chipInfo = @()
$flashInfo = @()
try {
    $chipInfo = (& $esptool --chip esp32s3 --port $Port chip-id 2>&1) | ForEach-Object { "$_" }
} catch {
    $chipInfo = @("chip-id capture unavailable: $($_.Exception.Message)")
}
try {
    $flashInfo = (& $esptool --chip esp32s3 --port $Port flash-id 2>&1) | ForEach-Object { "$_" }
} catch {
    $flashInfo = @("flash-id capture unavailable: $($_.Exception.Message)")
}

& $esptool --chip esp32s3 --port $Port --baud $Baud read-flash 0x0 0x1000000 $outFile
if ($LASTEXITCODE -ne 0) {
    Write-Error "esptool read-flash failed with exit code $LASTEXITCODE"
    exit $LASTEXITCODE
}

$actualBytes = (Get-Item $outFile).Length
if ($actualBytes -ne $ExpectedBytes) {
    Write-Error "Backup size mismatch! Expected $ExpectedBytes bytes, got $actualBytes bytes."
    exit 1
}

$hash = (Get-FileHash -Path $outFile -Algorithm SHA256).Hash
"$hash  $(Split-Path $outFile -Leaf)" | Set-Content -Path $shaFile -Encoding ascii

$restoreCommand = "$esptool --chip esp32s3 --port $Port --baud $Baud write-flash 0x0 `"$outFile`""
$secondaryCopyStatus = "Not requested"
$secondaryCopyPath = $null

if ($SecondCopyDir) {
    New-Item -ItemType Directory -Force -Path $SecondCopyDir | Out-Null
    $secondBin = Join-Path $SecondCopyDir (Split-Path $outFile -Leaf)
    $secondSha = Join-Path $SecondCopyDir (Split-Path $shaFile -Leaf)
    Copy-Item -Path $outFile -Destination $secondBin -Force
    Copy-Item -Path $shaFile -Destination $secondSha -Force
    $secondHash = (Get-FileHash -Path $secondBin -Algorithm SHA256).Hash
    if ($secondHash -ne $hash) {
        Write-Error "Secondary backup copy SHA-256 mismatch!"
        exit 1
    }
    $secondaryCopyStatus = "Verified"
    $secondaryCopyPath = $secondBin
}

$metadata = [ordered]@{
    timestamp           = (Get-Date).ToString("o")
    port                = $Port
    baud                = $Baud
    chip                = "esp32s3"
    expectedBytes       = $ExpectedBytes
    actualBytes         = $actualBytes
    backupFile          = $outFile
    sha256              = $hash
    sha256File          = $shaFile
    restoreCommand      = $restoreCommand
    secondaryCopyStatus = $secondaryCopyStatus
    secondaryCopyPath   = $secondaryCopyPath
    chipIdOutput        = $chipInfo
    flashIdOutput       = $flashInfo
}

$metadata | ConvertTo-Json -Depth 4 | Set-Content -Path $metaFile -Encoding utf8

Write-Host "[OK] Full 16MB backup verified: $outFile ($actualBytes bytes)" -ForegroundColor Green
Write-Host "[OK] SHA-256: $hash" -ForegroundColor Green
Write-Host "[OK] Checksum written to: $shaFile" -ForegroundColor Green
Write-Host "[OK] Metadata written to: $metaFile" -ForegroundColor Green
if ($secondaryCopyPath) {
    Write-Host "[OK] Independent copy verified: $secondaryCopyPath" -ForegroundColor Green
}
exit 0
