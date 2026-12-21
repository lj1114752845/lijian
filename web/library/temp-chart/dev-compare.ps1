# 同时启动：CE 体温单探针 + 新体温单 demo，便于对照。
# 用法（在 temp-chart 目录）：
#   pwsh ./dev-compare.ps1
#   或：pnpm run dev:compare
#
# 端口：
#   新体温单  http://localhost:5188
#   CE 探针    http://localhost:5199
# Ctrl+C 结束两个进程。

$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$repo = Split-Path $here -Parent
$ceDir = Join-Path $repo 'ce-temp-chart-probe'
$ourDir = $here

if (-not (Test-Path (Join-Path $ceDir 'package.json'))) {
  Write-Error "找不到 CE 探针目录：$ceDir"
}
if (-not (Test-Path (Join-Path $ourDir 'package.json'))) {
  Write-Error "找不到新体温单目录：$ourDir"
}

function Ensure-Deps([string]$dir, [string]$manager) {
  $nm = Join-Path $dir 'node_modules'
  if (Test-Path $nm) { return }
  Write-Host "[install] $dir ($manager)" -ForegroundColor Cyan
  Push-Location $dir
  try {
    if ($manager -eq 'pnpm') {
      if (-not (Get-Command pnpm -ErrorAction SilentlyContinue)) {
        Write-Error '需要 pnpm：npm i -g pnpm'
      }
      pnpm install
    } else {
      npm install --registry https://registry.npmjs.org
    }
    if ($LASTEXITCODE -ne 0) { Write-Error "依赖安装失败：$dir" }
  } finally {
    Pop-Location
  }
}

Ensure-Deps $ceDir 'npm'
Ensure-Deps $ourDir 'pnpm'

Write-Host ''
Write-Host '启动对照环境…' -ForegroundColor Green
Write-Host '  新体温单  http://localhost:5188'
Write-Host '  CE 探针    http://localhost:5199'
Write-Host '  Ctrl+C 停止两者'
Write-Host ''

$procs = @()
try {
  $procs += Start-Process -FilePath 'npm' -ArgumentList @('run', 'dev') `
    -WorkingDirectory $ceDir -PassThru -NoNewWindow
  $procs += Start-Process -FilePath 'pnpm' -ArgumentList @('dev') `
    -WorkingDirectory $ourDir -PassThru -NoNewWindow

  Start-Sleep -Seconds 2
  Start-Process 'http://localhost:5188'
  Start-Process 'http://localhost:5199'

  # 任一退出则结束；Ctrl+C 也会进 finally
  while ($true) {
    foreach ($p in $procs) {
      if ($p.HasExited) {
        Write-Host "进程已退出 (PID $($p.Id), code $($p.ExitCode))，收尾…" -ForegroundColor Yellow
        return
      }
    }
    Start-Sleep -Seconds 1
  }
} finally {
  foreach ($p in $procs) {
    if ($p -and -not $p.HasExited) {
      Write-Host "停止 PID $($p.Id)…" -ForegroundColor DarkGray
      Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
      # 尽量清掉子进程（vite）
      Get-CimInstance Win32_Process -Filter "ParentProcessId=$($p.Id)" -ErrorAction SilentlyContinue |
        ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    }
  }
}
