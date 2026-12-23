param(
  [string]$GatewayRoot = '',
  [string]$NapCatRoot = '',
  [string]$SnowLumaRoot = '',
  [string]$Node = 'node'
)
$ErrorActionPreference = 'Stop'
$entry = Join-Path $PSScriptRoot '..\src\index.js'
$requestedRoot = if ($GatewayRoot) { $GatewayRoot } elseif ($SnowLumaRoot) { $SnowLumaRoot } elseif ($NapCatRoot) { $NapCatRoot } else { '' }
if ($requestedRoot) { $env:ONEBOT_ROOT = $requestedRoot }
if (-not $env:ONEBOT_WS -and -not $env:NAPCAT_WS) {
  Write-Host '未指定 OneBot 环境变量；将由 Bridge 自动探测 NapCat / SnowLuma 配置。'
}
& $Node $entry
