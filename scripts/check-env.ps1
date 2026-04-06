$ErrorActionPreference = "Continue"

Write-Host "=== ZombieRush Environment Check ==="
Write-Host "JAVA_HOME: $env:JAVA_HOME"
Write-Host ""

Write-Host "java -version"
try {
    & java -version
} catch {
    Write-Host "java not found in PATH"
}

Write-Host ""
Write-Host "javac -version"
try {
    & javac -version
} catch {
    Write-Host "javac not found in PATH"
}

Write-Host ""
Write-Host "mvn -version"
try {
    & mvn -version
} catch {
    Write-Host "mvn not found in PATH"
}
