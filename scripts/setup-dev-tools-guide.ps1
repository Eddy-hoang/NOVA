<#
.SYNOPSIS
    Read-only instructional helper listing verified setup commands for missing tools.
.DESCRIPTION
    Does NOT install software or modify system PATH. Prints reviewed commands for the user to run.
#>
Write-Host @"
=== NOVA AIoT — Recommended Manual Tool Setup (Windows) ===

1. Eclipse Temurin JDK 21 LTS (Required for Phase 2 Java Backend):
   winget install EclipseAdoptium.Temurin.21.JDK
   (Restart terminal and verify: java -version)

2. Python 3.12 (Recommended baseline for Phase 3 AI Engine alongside host 3.13):
   winget install Python.Python.3.12
   (Verify with: py -0p)

3. ESP-IDF v5.x (Required for Phase 1/4 Hardware Tests & Firmware):
   Download official Espressif ESP-IDF Windows Installer v5.3.x / v5.4.x from:
   https://dl.espressif.com/dl/esp-idf/

4. Docker Desktop:
   Start Docker Desktop manually before running:
   docker compose --env-file .env -f infrastructure/docker-compose.yml up -d

5. Flutter SDK (Required for Phase 6 Mobile App):
   Follow https://docs.flutter.dev/get-started/install/windows
"@
