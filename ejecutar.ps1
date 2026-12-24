# Abre LibraShelf desde PowerShell: antes de arrancar sube a GitHub los cambios pendientes (una sola vez, sin tareas programadas).
# GitHub Actions publica entonces la nightly nueva y borra la anterior.
# Uso:  .\ejecutar.ps1            -> sube cambios y ejecuta
#       .\ejecutar.ps1 -NoPush    -> solo ejecuta
param([switch]$NoPush)
$Root   = $PSScriptRoot
$Gradle = "F:\gradle\gradle-8.14.3\bin\gradle.bat"
Set-Location $Root

if (-not $NoPush) {
    Write-Host "Subiendo cambios a GitHub..." -ForegroundColor Cyan
    & (Join-Path $Root "autopush.ps1")
    $last = Get-Content (Join-Path $Root ".nightly\autopush.log") -Tail 1 -ErrorAction SilentlyContinue
    if ($last) { Write-Host $last -ForegroundColor DarkGray }
}

& $Gradle run
