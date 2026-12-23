param(
  [string]$McpConfig = '',
  [string]$NodePath = '',
  [string]$BridgeUrl = 'http://127.0.0.1:8787'
)
$ErrorActionPreference = 'Stop'
if (-not $McpConfig) { $McpConfig = Join-Path $env:USERPROFILE '.learnbuddy\.mcp.json' }
if (-not $NodePath) { $NodePath = Join-Path $env:USERPROFILE '.workbuddy\binaries\node\versions\22.22.2\node.exe' }
$bridgeConfigPath = Join-Path $env:LOCALAPPDATA 'GroupBriefBridge\bridge-config.json'
if (-not (Test-Path -LiteralPath $bridgeConfigPath)) { throw "Bridge config not found: $bridgeConfigPath" }
$bridgeConfig = Get-Content -Raw -LiteralPath $bridgeConfigPath | ConvertFrom-Json
if (-not $bridgeConfig.bridgeToken) { throw 'Bridge token is missing' }
$configDir = Split-Path -Parent $McpConfig
New-Item -ItemType Directory -Force -Path $configDir | Out-Null
if (Test-Path -LiteralPath $McpConfig) {
  $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
  Copy-Item -LiteralPath $McpConfig -Destination "$McpConfig.$stamp.bak"
  $config = Get-Content -Raw -LiteralPath $McpConfig | ConvertFrom-Json
} else {
  $config = [pscustomobject]@{ mcpServers = [pscustomobject]@{} }
}
if (-not $config.mcpServers) { $config | Add-Member -NotePropertyName mcpServers -NotePropertyValue ([pscustomobject]@{}) -Force }
$serverPath = Join-Path $PSScriptRoot 'server.js'
$entry = [pscustomobject]@{
  command = $NodePath
  args = @($serverPath)
  env = [pscustomobject]@{
    BRIDGE_URL = $BridgeUrl
    BRIDGE_TOKEN = [string]$bridgeConfig.bridgeToken
  }
  description = 'GroupBrief QQ/NapCat 群消息与总结'
}
$config.mcpServers | Add-Member -NotePropertyName 'groupbrief-workbuddy' -NotePropertyValue $entry -Force
[IO.File]::WriteAllText($McpConfig, ($config | ConvertTo-Json -Depth 20), [Text.UTF8Encoding]::new($false))
Write-Output "Registered groupbrief-workbuddy in $McpConfig"
Write-Output 'Open WorkBuddy connector settings and trust the groupbrief-workbuddy server if prompted.'
