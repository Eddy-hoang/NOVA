# Select the same JDK for Maven and readiness checks.
$jdkCandidates = @(
    $env:JAVA_HOME,
    $(if (Get-Command javac -ErrorAction SilentlyContinue) {
        Split-Path -Parent (Split-Path -Parent (Get-Command javac).Source)
    }),
    'C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.3.1.1\jbr'
)
foreach ($jdk in $jdkCandidates) {
    if (-not $jdk) { continue }
    $compiler = Join-Path $jdk 'bin\javac.exe'
    $runtime = Join-Path $jdk 'bin\java.exe'
    if ((Test-Path $compiler) -and (Test-Path $runtime)) {
        $version = & $compiler -version 2>&1
        if ($LASTEXITCODE -eq 0 -and "$version" -match '^javac 21(?:\.|\s|$)') {
            $env:JAVA_HOME = $jdk
            $env:PATH = "$(Join-Path $jdk 'bin');$env:PATH"
            Write-Host "Using JDK 21: $jdk" -ForegroundColor Cyan
            return
        }
    }
}
throw 'JDK 21 with javac was not found. Configure JAVA_HOME with a JDK 21 installation.'
