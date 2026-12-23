param(
  [string]$NodePath = ''
)
$ErrorActionPreference = 'Stop'
$source = $PSScriptRoot
$desktop = [Environment]::GetFolderPath('Desktop')
$target = Join-Path $desktop '连小理日报'
$node = $NodePath
if (-not $node) {
  $candidates = @(
    $env:WORKBUDDY_NODE,
    (Join-Path $env:USERPROFILE '.workbuddy\binaries\node\versions\22.22.2\node.exe'),
    (Join-Path $env:ProgramFiles 'nodejs\node.exe'),
    (Join-Path $env:LOCALAPPDATA 'Programs\nodejs\node.exe')
  )
  foreach ($candidate in $candidates) {
    if ($candidate -and (Test-Path -LiteralPath $candidate)) { $node = $candidate; break }
  }
}
if (-not $node) {
  $command = Get-Command node.exe -ErrorAction SilentlyContinue
  if ($command) { $node = $command.Source }
}
if (-not $node -or -not (Test-Path -LiteralPath $node)) {
  throw '未找到 Node.js。请通过 -NodePath 指定 node.exe。'
}
New-Item -ItemType Directory -Force -Path (Join-Path $target 'app'),(Join-Path $target 'runtime') | Out-Null
Copy-Item -LiteralPath (Join-Path $source 'server.js') -Destination (Join-Path $target 'app\server.js') -Force
Copy-Item -LiteralPath (Join-Path $source 'lib') -Destination (Join-Path $target 'app') -Recurse -Force
Copy-Item -LiteralPath (Join-Path $source 'public') -Destination (Join-Path $target 'app') -Recurse -Force
Copy-Item -LiteralPath (Join-Path $source 'launcher.ps1') -Destination (Join-Path $target 'launcher.ps1') -Force
Copy-Item -LiteralPath (Join-Path $source '启动连小理日报.vbs') -Destination (Join-Path $target '启动连小理日报.vbs') -Force
Copy-Item -LiteralPath (Join-Path $source 'README.md') -Destination (Join-Path $target 'README.md') -Force
Copy-Item -LiteralPath (Join-Path $source 'VERSION.txt') -Destination (Join-Path $target 'VERSION.txt') -Force
Copy-Item -LiteralPath $node -Destination (Join-Path $target 'runtime\node.exe') -Force
$shortcutPath = Join-Path $desktop '连小理日报.lnk'
$shell = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut($shortcutPath)
$shortcut.TargetPath = Join-Path $env:WINDIR 'System32\wscript.exe'
$shortcut.Arguments = '"' + (Join-Path $target '启动连小理日报.vbs') + '"'
$shortcut.WorkingDirectory = $target
$shortcut.IconLocation = (Join-Path $env:WINDIR 'System32\shell32.dll') + ',13'
$shortcut.Description = '连小理日报 - 大连理工大学群消息智能整理'
$shortcut.Save()
Write-Output "Created $target"
Write-Output "Created $shortcutPath"
