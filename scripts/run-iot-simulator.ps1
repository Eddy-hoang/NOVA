<#
.SYNOPSIS
    Runs NOVA IoT Simulator via project-local tools/.venv-sim.
#>
[CmdletBinding()]
param(
    [switch]$OfflineDemo,
    [ValidateSet("LIGHT", "TEMPERATURE_SENSOR", "HUMIDITY_SENSOR")]
    [string]$Kind = "LIGHT",
    [string]$BrokerHost = "localhost",
    [int]$BrokerPort = 1883,
    [string]$TenantId = "44444444-4444-4444-8444-444444444444",
    [string]$DeviceId = "22222222-2222-4222-8222-222222222222",
    [string]$Username = "22222222-2222-4222-8222-222222222222",
    [string]$Password = "",
    [switch]$DropAck
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$py = Join-Path $root "tools\.venv-sim\Scripts\python.exe"
$simDir = Join-Path $root "tools\iot-simulator"

if (-not (Test-Path $py)) {
    Write-Error "Missing $py"
    exit 1
}

$argsList = @(
    "-m", "iot_sim",
    "--kind", $Kind,
    "--broker-host", $BrokerHost,
    "--broker-port", "$BrokerPort",
    "--tenant-id", $TenantId,
    "--device-id", $DeviceId
)
if ($Username) { $argsList += @("--username", $Username) }
if ($Password) { $argsList += @("--password", $Password) }
if ($OfflineDemo) { $argsList += "--offline-demo" }
if ($DropAck) { $argsList += "--drop-ack" }

Push-Location $simDir
try {
    & $py @argsList
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
