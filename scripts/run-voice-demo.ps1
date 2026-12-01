<#
.SYNOPSIS
    Runs Phase A/3.1 Push-to-Talk voice turn demo (WAV file, PC mic, or fixture) against Java (8080) & AI Engine (8000).
#>
[CmdletBinding()]
param(
    [string]$Utterance = "Bật đèn học giúp tôi",
    [string]$WavPath = "",
    [switch]$Mic,
    [switch]$Play,
    [string]$OutWav = "",
    [string]$ApiBase = "http://127.0.0.1:8080/api/v1"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$pyExe = Join-Path $root "apps\ai-engine\.venv\Scripts\python.exe"
$clientScript = Join-Path $root "tools\voice-demo\voice_client.py"
if (-not (Test-Path $pyExe)) {
    Write-Error "Missing $pyExe. Run scripts/ai-engine-setup.ps1 first."
    exit 1
}

$argsList = @($clientScript, "--api-base", $ApiBase, "--utterance-hint", $Utterance)
if ($WavPath) { $argsList += @("--wav", $WavPath) }
if ($Mic) { $argsList += "--mic" }
if ($Play) { $argsList += "--play" }
if ($OutWav) { $argsList += @("--out-wav", $OutWav) }

& $pyExe @argsList
exit $LASTEXITCODE
