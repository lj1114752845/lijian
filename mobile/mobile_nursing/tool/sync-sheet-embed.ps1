# Rebuild mobile-embed and copy into the mobile app assets.
# From repo root:
#   pwsh -NoProfile -File .\mobile\mobile_nursing\tool\sync-sheet-embed.ps1
$ErrorActionPreference = "Stop"
$app = Split-Path -Parent $PSScriptRoot
$mobileRoot = Split-Path -Parent $app
$root = Split-Path -Parent $mobileRoot
$sheet = Join-Path $root "web\library\sheet"
$dist = Join-Path $sheet "mobile-embed\dist"
$dest = Join-Path $app "assets\sheet_embed"

Push-Location $sheet
try {
	pnpm --filter @sheet/core build
	if ($LASTEXITCODE -ne 0) { throw "core build failed" }
	pnpm --filter @sheet/mobile-embed build
	if ($LASTEXITCODE -ne 0) { throw "mobile-embed build failed" }
} finally {
	Pop-Location
}

if (-not (Test-Path -LiteralPath $dist)) { throw "dist missing: $dist" }
if (Test-Path -LiteralPath $dest) { Remove-Item -LiteralPath $dest -Recurse -Force }
New-Item -ItemType Directory -Path (Join-Path $dest "assets") -Force | Out-Null
Copy-Item -LiteralPath (Join-Path $dist "index.html") -Destination $dest
if (Test-Path -LiteralPath (Join-Path $dist "favicon.svg")) {
	Copy-Item -LiteralPath (Join-Path $dist "favicon.svg") -Destination $dest
}
Copy-Item -Path (Join-Path $dist "assets\*") -Destination (Join-Path $dest "assets")
Write-Host "Copied mobile-embed into mobile\mobile_nursing\assets\sheet_embed"
