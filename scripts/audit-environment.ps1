<#
.SYNOPSIS
    Non-destructive Windows development environment audit for NOVA AIoT.
.DESCRIPTION
    Checks OS, CPU, RAM, Disk, GPU/CUDA, and all project toolchains without modifying system state or PATH.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Continue"

Write-Host "=== NOVA AIoT — Environment Audit ===" -ForegroundColor Cyan

$os = Get-CimInstance Win32_OperatingSystem
$cpu = Get-CimInstance Win32_Processor | Select-Object -First 1
$gpus = Get-CimInstance Win32_VideoController
$disks = Get-CimInstance Win32_LogicalDisk -Filter "DriveType=3"

Write-Host "OS:   $($os.Caption) $($os.Version) ($($os.OSArchitecture))"
Write-Host "CPU:  $($cpu.Name) ($($cpu.NumberOfCores) cores / $($cpu.NumberOfLogicalProcessors) logical)"
Write-Host ("RAM:  {0:N2} GB total | {1:N2} GB free" -f ($os.TotalVisibleMemorySize/1MB), ($os.FreePhysicalMemory/1MB))
foreach ($d in $disks) {
    Write-Host ("Disk $($d.DeviceID) {0:N2} GB free / {1:N2} GB total" -f ($d.FreeSpace/1GB), ($d.Size/1GB))
}
foreach ($g in $gpus) {
    Write-Host "GPU:  $($g.Name) (Driver: $($g.DriverVersion))"
}

$nvidia = Get-Command nvidia-smi -ErrorAction SilentlyContinue
if ($nvidia) {
    Write-Host "CUDA: nvidia-smi found -> $(& nvidia-smi --query-gpu=name,driver_version --format=csv,noheader 2>$null)" -ForegroundColor Green
} else {
    Write-Host "CUDA: Not available (nvidia-smi missing — CPU-only profile required)" -ForegroundColor Yellow
}

Write-Host "`n=== Toolchain Detection ===" -ForegroundColor Cyan
$tools = @("git", "java", "mvn", "python", "py", "node", "npm", "npx", "docker", "wsl", "flutter", "dart", "adb", "cmake", "ninja", "blender", "idf.py", "esptool.py")
foreach ($t in $tools) {
    $cmd = Get-Command $t -ErrorAction SilentlyContinue
    if ($cmd) {
        Write-Host ("[INSTALLED] {0,-12} -> {1}" -f $t, $cmd.Source) -ForegroundColor Green
    } else {
        Write-Host ("[MISSING]   {0,-12}" -f $t) -ForegroundColor Yellow
    }
}

Write-Host "`n=== Environment Variables ===" -ForegroundColor Cyan
foreach ($v in @("JAVA_HOME", "ANDROID_HOME", "ANDROID_SDK_ROOT", "IDF_PATH", "FLUTTER_HOME")) {
    $val = [Environment]::GetEnvironmentVariable($v)
    if ($val) { Write-Host "$v = $val" } else { Write-Host "$v = <unset>" -ForegroundColor Yellow }
}

Write-Host "`n=== Docker Engine ===" -ForegroundColor Cyan
try {
    $composeVer = & docker compose version 2>&1
    Write-Host "Docker Compose: $composeVer"
    $null = & docker info 2>&1
    if ($LASTEXITCODE -eq 0) {
        Write-Host "Docker Daemon: RUNNING" -ForegroundColor Green
    } else {
        Write-Host "Docker Daemon: STOPPED or unreachable" -ForegroundColor Yellow
    }
} catch {
    Write-Host "Docker check failed: $_" -ForegroundColor Red
}

Write-Host "`n=== Serial COM Ports (USB) ===" -ForegroundColor Cyan
$ports = Get-CimInstance Win32_PnPEntity | Where-Object { $_.Name -match '\(COM\d+\)' -and $_.Name -notmatch 'Bluetooth' }
if ($ports) {
    foreach ($p in $ports) {
        Write-Host "COM Port: $($p.Name) | Manufacturer: $($p.Manufacturer)"
    }
} else {
    Write-Host "No non-Bluetooth USB COM ports detected." -ForegroundColor Yellow
}

exit 0
