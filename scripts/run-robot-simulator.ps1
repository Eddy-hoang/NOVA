<#
.SYNOPSIS
    Runs NOVA Robot Simulator via project-local tools/.venv-sim.
#>
[CmdletBinding()]
param(
    [switch]$OfflineDemo,
    [switch]$Interactive,
    [switch]$Deterministic,
    [string]$PairingCode = "",
    [string]$ApiUrl = "http://localhost:8080/api/v1",
    [string]$WsUrl = "ws://localhost:8080/ws/robot"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$py = Join-Path $root "tools\.venv-sim\Scripts\python.exe"
$simDir = Join-Path $root "tools\robot-simulator"

if (-not (Test-Path $py)) {
    Write-Error "Missing $py"
    exit 1
}

$argsList = @("-m", "robot_sim", "--api-url", $ApiUrl, "--ws-url", $WsUrl)
if ($OfflineDemo) { $argsList += "--offline-demo" }
elseif ($Interactive) { $argsList += "--interactive" }
elseif ($Deterministic) { $argsList += "--deterministic" }
if ($PairingCode) { $argsList += @("--pairing-code", $PairingCode) }

Push-Location $simDir
try {
    & $py @argsList
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
