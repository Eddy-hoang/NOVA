<#
.SYNOPSIS
    Runs NOVA MQTT <-> ESP32-WROOM-32 HTTP Bridge (Lamp GPIO27 & Fan GPIO26).
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$EspIp
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$py = Join-Path $root "tools\.venv-sim\Scripts\python.exe"
$bridge = Join-Path $PSScriptRoot "esp_http_bridge.py"

if (-not (Test-Path $py)) {
    Write-Error "Missing $py"
    exit 1
}

& $py $bridge --esp-ip $EspIp
exit $LASTEXITCODE
