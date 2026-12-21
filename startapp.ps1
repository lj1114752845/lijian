# Start nursing-server (:8080), neusoft_mock (:8081),
# web/nursing (:5173), web/nur_dash (:5174), web/nurqctl (:5175), web/nursys-plat (:5176).
# From repo root:
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\startapp.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path

function Test-Jdk25Plus([string]$jdkHome) {
	$java = Join-Path $jdkHome "bin\java.exe"
	if (-not (Test-Path -LiteralPath $java)) { return $false }
	# java -version writes to stderr; ErrorAction Stop would treat that as a failure.
	$psi = New-Object System.Diagnostics.ProcessStartInfo
	$psi.FileName = $java
	$psi.Arguments = "-version"
	$psi.RedirectStandardError = $true
	$psi.RedirectStandardOutput = $true
	$psi.UseShellExecute = $false
	$psi.CreateNoWindow = $true
	$proc = [System.Diagnostics.Process]::Start($psi)
	$ver = $proc.StandardError.ReadToEnd() + $proc.StandardOutput.ReadToEnd()
	$proc.WaitForExit()
	if ($ver -notmatch 'version "(\d+)') { return $false }
	return [int]$Matches[1] -ge 25
}

function Find-Jdk25Plus {
	if ($env:JAVA_HOME -and (Test-Jdk25Plus $env:JAVA_HOME)) {
		return $env:JAVA_HOME
	}
	$roots = @("C:\Program Files\Java", "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Microsoft", "$env:USERPROFILE\.jdks")
	foreach ($dir in $roots) {
		if (-not (Test-Path -LiteralPath $dir)) { continue }
		foreach ($child in (Get-ChildItem -LiteralPath $dir -Directory -ErrorAction SilentlyContinue)) {
			if (Test-Jdk25Plus $child.FullName) { return $child.FullName }
		}
	}
	throw "JDK 25+ not found. Set JAVA_HOME to a JDK 25 or newer and run this script again."
}

function Get-LanIPv4 {
	$skip = 'Loopback|Virtual|VMware|Hyper-V|vEthernet|WSL|Bluetooth|Teredo|isatap'
	$adapters = @(Get-NetAdapter -ErrorAction SilentlyContinue |
		Where-Object { $_.Status -eq 'Up' -and $_.InterfaceDescription -notmatch $skip -and $_.Name -notmatch $skip } |
		Sort-Object InterfaceMetric)
	foreach ($adapter in $adapters) {
		$addr = Get-NetIPAddress -InterfaceIndex $adapter.ifIndex -AddressFamily IPv4 -ErrorAction SilentlyContinue |
			Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' } |
			Select-Object -First 1
		if ($addr) { return $addr.IPAddress }
	}
	throw "No LAN IPv4 found. Connect to the network and run this script again."
}

$lanIp = Get-LanIPv4

$jdk = Find-Jdk25Plus
$serverDir = Join-Path $root "server\nursing-server"
$mockDir = Join-Path $root "server\neusoft_mock"
$webDir = Join-Path $root "web\nursing"
$dashDir = Join-Path $root "web\nur_dash"
$qcDir = Join-Path $root "web\nurqctl"
$platDir = Join-Path $root "web\nursys-plat"
if (-not (Test-Path -LiteralPath (Join-Path $serverDir "gradlew.bat"))) {
	throw "Missing server\nursing-server\gradlew.bat"
}
if (-not (Test-Path -LiteralPath (Join-Path $mockDir "gradlew.bat"))) {
	throw "Missing server\neusoft_mock\gradlew.bat"
}
if (-not (Test-Path -LiteralPath (Join-Path $webDir "package.json"))) {
	throw "Missing web\nursing\package.json"
}
if (-not (Test-Path -LiteralPath (Join-Path $dashDir "package.json"))) {
	throw "Missing web\nur_dash\package.json"
}
if (-not (Test-Path -LiteralPath (Join-Path $qcDir "package.json"))) {
	throw "Missing web\nurqctl\package.json"
}
if (-not (Test-Path -LiteralPath (Join-Path $platDir "package.json"))) {
	throw "Missing web\nursys-plat\package.json"
}

$pm = if (Get-Command pnpm -ErrorAction SilentlyContinue) { "pnpm" } elseif (Get-Command npm -ErrorAction SilentlyContinue) { "npm" } else {
	throw "pnpm or npm not found."
}

$serverCmd = @"
`$host.UI.RawUI.WindowTitle = 'nursing-server :8080'
`$env:JAVA_HOME = '$jdk'
`$env:Path = `$env:JAVA_HOME + '\bin;' + `$env:Path
Set-Location -LiteralPath '$serverDir'
Write-Host 'JAVA_HOME=' `$env:JAVA_HOME
Write-Host 'Ready when the log says: Started NursingApplicationKt'
# plain: rich console stays at ~92% forever because bootRun never exits
.\gradlew.bat bootRun --console=plain
"@

$mockCmd = @"
`$host.UI.RawUI.WindowTitle = 'neusoft-mock :8081'
`$env:JAVA_HOME = '$jdk'
`$env:Path = `$env:JAVA_HOME + '\bin;' + `$env:Path
Set-Location -LiteralPath '$mockDir'
Write-Host 'JAVA_HOME=' `$env:JAVA_HOME
Write-Host 'Ready when the log says: Started NeusoftMockApplication'
Write-Host 'Console: http://127.0.0.1:8081/'
.\gradlew.bat bootRun --console=plain
"@

$webCmd = @"
`$host.UI.RawUI.WindowTitle = 'nursing-web :5173'
Set-Location -LiteralPath '$webDir'
if (-not (Test-Path -LiteralPath 'node_modules')) {
  Write-Host 'node_modules missing, running $pm install'
  $pm install
}
$pm run dev
"@

$dashCmd = @"
`$host.UI.RawUI.WindowTitle = 'nur-dash :5174'
Set-Location -LiteralPath '$dashDir'
if (-not (Test-Path -LiteralPath 'node_modules')) {
  Write-Host 'node_modules missing, running $pm install'
  $pm install
}
$pm run dev
"@

$qcCmd = @"
`$host.UI.RawUI.WindowTitle = 'nurqctl :5175'
Set-Location -LiteralPath '$qcDir'
if (-not (Test-Path -LiteralPath 'node_modules')) {
  Write-Host 'node_modules missing, running $pm install'
  $pm install
}
$pm run dev
"@

$platCmd = @"
`$host.UI.RawUI.WindowTitle = 'nursys-plat :5176'
Set-Location -LiteralPath '$platDir'
if (-not (Test-Path -LiteralPath 'node_modules')) {
  Write-Host 'node_modules missing, running $pm install'
  $pm install
}
$pm run dev
"@

Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $serverCmd) | Out-Null
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $mockCmd) | Out-Null
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $webCmd) | Out-Null
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $dashCmd) | Out-Null
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $qcCmd) | Out-Null
Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $platCmd) | Out-Null

Write-Host "Started 6 windows (LAN $lanIp):"
Write-Host "  nursing-server  http://${lanIp}:8080"
Write-Host "  neusoft-mock    http://${lanIp}:8081"
Write-Host "  nursing-web     http://${lanIp}:5173"
Write-Host "  nur-dash        http://${lanIp}:5174"
Write-Host "  nurqctl (QC)    http://${lanIp}:5175"
Write-Host "  nursys-plat     http://${lanIp}:5176"
Write-Host "Close a window to stop that process."
