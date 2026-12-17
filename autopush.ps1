# Sube automáticamente a GitHub los cambios del proyecto (la tarea programada lo ejecuta cada 15 minutos).
# GitHub Actions hace el resto: espera 1 hora sin cambios, construye el instalador y publica la versión.
$Root = "F:\LibraShelfCompose"
$Repo = "https://github.com/mdipazzz/LibraShelf.git"

$ErrorActionPreference = "Continue"
$dir = Join-Path $Root ".nightly"
New-Item -ItemType Directory -Force -Path $dir | Out-Null
$log = Join-Path $dir "autopush.log"
function Log($m) { Add-Content -Path $log -Value ("{0:yyyy-MM-dd HH:mm:ss}  {1}" -f (Get-Date), $m) }

Set-Location $Root
if (-not (Test-Path (Join-Path $Root ".git"))) {
    git init -b main 2>&1 | Add-Content $log
    git remote add origin $Repo 2>&1 | Add-Content $log
}
# Si el remoto apunta a otra dirección (p. ej. el nombre de usuario antiguo), se corrige.
git remote set-url origin $Repo 2>&1 | Add-Content $log
# Identidad fija SOLO de este proyecto: así nunca se usa el nombre/correo real que tengas en la configuración global de git.
git config user.name "mdipazzz" | Out-Null
git config user.email "mdipazzz@users.noreply.github.com" | Out-Null

git add -A 2>&1 | Add-Content $log
git diff --cached --quiet
if ($LASTEXITCODE -eq 0) { exit 0 }   # nada nuevo

$files = (git diff --cached --name-only | Select-Object -First 8) -join ", "
git commit -m ("Cambios automáticos " + (Get-Date -Format "yyyy-MM-dd HH:mm") + ": " + $files) 2>&1 | Add-Content $log
git push -u origin main 2>&1 | Add-Content $log
if ($LASTEXITCODE -eq 0) { Log "Subido: $files" } else { Log "ERROR al subir (¿iniciaste sesión de GitHub? ejecuta este script una vez a mano)." }
