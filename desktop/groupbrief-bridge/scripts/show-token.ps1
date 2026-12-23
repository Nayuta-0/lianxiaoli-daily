$configPath = Join-Path $env:LOCALAPPDATA 'GroupBriefBridge\bridge-config.json'
if (-not (Test-Path -LiteralPath $configPath)) { throw "Bridge config not found: $configPath" }
$config = Get-Content -Raw -LiteralPath $configPath | ConvertFrom-Json
if (-not $config.bridgeToken) { throw 'Bridge token is missing' }
Write-Output $config.bridgeToken
