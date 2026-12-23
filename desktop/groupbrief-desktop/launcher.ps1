$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$app = Join-Path $root 'app\server.js'
$node = Join-Path $root 'runtime\node.exe'
$url = 'http://127.0.0.1:8790/'
try {
  $state = Invoke-RestMethod -Uri 'http://127.0.0.1:8790/api/state' -TimeoutSec 2
  Start-Process $url
  exit 0
} catch { }
$settingsFile = Join-Path $env:LOCALAPPDATA 'GroupBriefDesktop\settings.json'
$napcatRoot = 'D:\NapCat.Shell'
if (Test-Path -LiteralPath $settingsFile) {
  try {
    $saved = Get-Content -Raw -LiteralPath $settingsFile | ConvertFrom-Json
    if ($saved.napcatRoot) { $napcatRoot = [string]$saved.napcatRoot }
  } catch { }
}
$env:NAPCAT_WS = 'ws://127.0.0.1:3001'
$env:PORT = '8790'
$env:HOST = '127.0.0.1'
$env:DATA_DIR = Join-Path $env:LOCALAPPDATA 'GroupBriefDesktop'
$configs = Get-ChildItem -LiteralPath (Join-Path $napcatRoot 'config') -Filter 'onebot11_*.json' -File -ErrorAction SilentlyContinue
foreach ($file in $configs) {
  try {
    $json = Get-Content -Raw -LiteralPath $file.FullName | ConvertFrom-Json
    $server = $json.network.websocketServers | Where-Object { $_.enable -eq $true } | Select-Object -First 1
    if ($server -and $server.token) { $env:NAPCAT_TOKEN = [string]$server.token; break }
  } catch { }
}
$logDir = Join-Path $env:LOCALAPPDATA 'GroupBriefDesktop\logs'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
Start-Process -FilePath $node -ArgumentList @($app) -WorkingDirectory (Join-Path $root 'app') -WindowStyle Hidden -RedirectStandardOutput (Join-Path $logDir 'desktop.out.log') -RedirectStandardError (Join-Path $logDir 'desktop.err.log') | Out-Null
for ($i = 0; $i -lt 30; $i++) {
  Start-Sleep -Milliseconds 500
  try { Invoke-RestMethod -Uri 'http://127.0.0.1:8790/api/state' -TimeoutSec 2 | Out-Null; Start-Process $url; exit 0 } catch { }
}
Start-Process $url
