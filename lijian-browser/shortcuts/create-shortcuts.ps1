param(
  [string]$ConfigPath,
  [string]$ExecutablePath,
  [string]$OutputDir
)

$ErrorActionPreference = 'Stop'
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$appDir = $scriptDir
if (-not (Test-Path -LiteralPath (Join-Path $appDir 'config.json') -PathType Leaf)) {
  $appDir = Split-Path -Parent $scriptDir
}

function Resolve-FullPath {
  param([string]$Path, [string]$BasePath)
  if ([IO.Path]::IsPathRooted($Path)) {
    return [IO.Path]::GetFullPath($Path)
  }
  return [IO.Path]::GetFullPath((Join-Path $BasePath $Path))
}

function Get-SafeFileName {
  param([string]$Name)
  $safeName = $Name.Trim()
  foreach ($character in [IO.Path]::GetInvalidFileNameChars()) {
    $safeName = $safeName.Replace($character, '_')
  }
  $safeName = $safeName.TrimEnd([char[]]@('.', ' '))
  if ([string]::IsNullOrEmpty($safeName)) {
    throw '快捷方式名称不能为空。'
  }
  $stem = [IO.Path]::GetFileNameWithoutExtension($safeName)
  $reserved = @('CON', 'PRN', 'AUX', 'NUL', 'COM1', 'COM2', 'COM3', 'COM4', 'COM5', 'COM6', 'COM7', 'COM8', 'COM9', 'LPT1', 'LPT2', 'LPT3', 'LPT4', 'LPT5', 'LPT6', 'LPT7', 'LPT8', 'LPT9')
  if ($reserved -contains $stem.ToUpperInvariant()) {
    $safeName = '_' + $safeName
  }
  return $safeName
}

function Get-ProfileId {
  param([string]$Name, [string]$Url)
  $sha256 = New-Object System.Security.Cryptography.SHA256CryptoServiceProvider
  try {
    $seed = $Name + "`n" + $Url
    $hash = $sha256.ComputeHash([Text.Encoding]::UTF8.GetBytes($seed))
    $hex = [BitConverter]::ToString($hash, 0, 8)
    return 'lijian-' + $hex.Replace('-', '').ToLowerInvariant()
  } finally {
    $sha256.Dispose()
  }
}

function Test-IcoFile {
  param([string]$Path)
  $bytes = [IO.File]::ReadAllBytes($Path)
  if ($bytes.Length -lt 6 -or $bytes[0] -ne 0 -or $bytes[1] -ne 0 -or $bytes[2] -ne 1 -or $bytes[3] -ne 0) {
    throw "图标不是有效的 ICO 文件：$Path"
  }
}

function Resolve-Icon {
  param([string]$Icon, [string]$Name, [string]$BasePath, [string]$DefaultIcon, [string]$IconCacheDir)
  if ([string]::IsNullOrWhiteSpace($Icon)) {
    return $DefaultIcon
  }

  if ($Icon -match '^https?://') {
    $uri = New-Object Uri($Icon)
    if ($uri.AbsolutePath -notmatch '\.ico$') {
      throw "快捷方式 [$Name] 的远程图标必须是 ICO URL。"
    }
    $cacheDir = $IconCacheDir
    New-Item -ItemType Directory -Path $cacheDir -Force | Out-Null
    $iconPath = Join-Path $cacheDir ((Get-SafeFileName $Name) + '.ico')
    $client = New-Object System.Net.WebClient
    try {
      $client.DownloadFile($uri.AbsoluteUri, $iconPath)
    } finally {
      $client.Dispose()
    }
    Test-IcoFile $iconPath
    return $iconPath
  }

  $iconPath = Resolve-FullPath $Icon $BasePath
  if (-not (Test-Path -LiteralPath $iconPath -PathType Leaf)) {
    throw "快捷方式 [$Name] 的图标文件不存在：$iconPath"
  }
  $extension = [IO.Path]::GetExtension($iconPath).ToLowerInvariant()
  if ($extension -ne '.ico' -and $extension -ne '.exe' -and $extension -ne '.dll') {
    throw "快捷方式 [$Name] 的本地图标必须是 ICO、EXE 或 DLL 文件。"
  }
  if ($extension -eq '.ico') {
    Test-IcoFile $iconPath
  }
  return $iconPath
}

if ([string]::IsNullOrWhiteSpace($ConfigPath)) {
  $ConfigPath = Join-Path $appDir 'config.json'
} else {
  $ConfigPath = Resolve-FullPath $ConfigPath $scriptDir
}
$configDir = Split-Path -Parent $ConfigPath

if ([string]::IsNullOrWhiteSpace($ExecutablePath)) {
  $ExecutablePath = Join-Path $appDir 'lijian-browser.exe'
} else {
  $ExecutablePath = Resolve-FullPath $ExecutablePath $scriptDir
}

if (-not (Test-Path -LiteralPath $ExecutablePath -PathType Leaf)) {
  throw "免安装程序不存在：$ExecutablePath"
}

if ([string]::IsNullOrWhiteSpace($OutputDir)) {
  $OutputDir = $scriptDir
  $nestedOutputDir = Join-Path $scriptDir 'shortcuts'
  if (Test-Path -LiteralPath $nestedOutputDir -PathType Container) {
    $OutputDir = $nestedOutputDir
  }
} else {
  $OutputDir = Resolve-FullPath $OutputDir $scriptDir
}
New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null

Add-Type -AssemblyName System.Web.Extensions
$serializer = New-Object System.Web.Script.Serialization.JavaScriptSerializer
$config = $serializer.DeserializeObject([IO.File]::ReadAllText($ConfigPath))
if ($config -isnot [System.Collections.IDictionary]) {
  throw 'config.json 顶层必须是对象。'
}

$shortcuts = $config['shortcuts']
if ($null -eq $shortcuts -or -not ($shortcuts -is [array]) -or $shortcuts.Count -eq 0) {
  throw 'config.json 中的 shortcuts 必须是非空数组。'
}

$shell = New-Object -ComObject WScript.Shell
$usedNames = @{}
foreach ($item in $shortcuts) {
  if ($item -isnot [System.Collections.IDictionary]) {
    throw 'shortcuts 中的每一项必须是对象。'
  }

  $name = [string]$item['name']
  $url = [string]$item['url']
  $icon = [string]$item['icon']
  if ([string]::IsNullOrWhiteSpace($name) -or [string]::IsNullOrWhiteSpace($url)) {
    throw '每个快捷方式必须配置 name 和 url。'
  }

  $uri = New-Object Uri($url)
  if (-not $uri.IsAbsoluteUri -or @('http', 'https') -notcontains $uri.Scheme) {
    throw "快捷方式 [$name] 的 URL 必须是 http 或 https 地址。"
  }

  $fileName = Get-SafeFileName $name
  if (-not $fileName.EndsWith('.lnk')) {
    $fileName += '.lnk'
  }
  $key = $fileName.ToUpperInvariant()
  if ($usedNames.ContainsKey($key)) {
    throw "快捷方式名称重复：$name"
  }
  $usedNames[$key] = $true

  $iconPath = Resolve-Icon $icon $name $configDir $ExecutablePath (Join-Path $OutputDir 'shortcut-icons')
  $profileId = Get-ProfileId $name $uri.AbsoluteUri
  $shortcutPath = Join-Path $OutputDir $fileName
  $shortcut = $shell.CreateShortcut($shortcutPath)
  $shortcut.TargetPath = $ExecutablePath
  $shortcut.Arguments = '--profile-id="' + $profileId + '" --url="' + $uri.AbsoluteUri + '" --icon="' + $iconPath + '"'
  $shortcut.WorkingDirectory = Split-Path -Parent $ExecutablePath
  $shortcut.IconLocation = $iconPath
  $shortcut.Description = $name
  $shortcut.WindowStyle = 1
  $shortcut.Save()
  Write-Host "已生成：$shortcutPath"
}
