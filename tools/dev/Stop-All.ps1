# ============================================================================
#  Stop-All.ps1 —— 停止本项目（安颐云）启动的本地开发服务
#  只处理 8080 / 5173 / 5174，绝不动 MySQL(3306) 与其他进程
#
#  用法（推荐双击根目录 stop-all.bat）：
#    powershell -NoProfile -ExecutionPolicy Bypass -File tools\dev\Stop-All.ps1
# ============================================================================

[CmdletBinding()]
param()

. (Join-Path $PSScriptRoot 'DevCommon.ps1')

Write-Host ''
Write-Host '============================================================' -ForegroundColor DarkCyan
Write-Host '   安颐云 · 停止本地开发服务' -ForegroundColor White
Write-Host '============================================================' -ForegroundColor DarkCyan

$targets = @()

# ---------- 1. 优先按记录文件清理 ----------
$data = Read-ServicePids
if ($data -and $data.services) {
    Write-Step '读取启动记录 (logs\dev\pids.json)'
    foreach ($s in $data.services) {
        $probe = Get-Process -Id $s.pid -ErrorAction SilentlyContinue
        if ($probe) {
            $targets += [pscustomobject]@{ name = $s.name; port = $s.port; pid = $s.pid }
            Write-Info ('待停止: ' + $s.name + '  PID ' + $s.pid)
        } else {
            Write-Info ('已不存在: ' + $s.name + '  PID ' + $s.pid)
        }
    }
} else {
    Write-Step '没有找到启动记录，按端口兜底扫描'
}

# ---------- 2. 端口兜底扫描 ----------
foreach ($item in @(
    @{ Port = $script:SvcBackend; Name = 'backend' },
    @{ Port = $script:SvcAdmin;   Name = 'admin-web' },
    @{ Port = $script:SvcMobile;  Name = 'mobile-web' }
)) {
    if (-not (Test-PortOpen -Port $item.Port)) { continue }
    $pidOnPort = Get-ListeningPid -Port $item.Port
    if (-not $pidOnPort) { continue }
    $exists = $false
    foreach ($t in $targets) { if ($t.pid -eq $pidOnPort) { $exists = $true } }
    if (-not $exists) {
        $targets += [pscustomobject]@{ name = $item.Name; port = $item.Port; pid = $pidOnPort }
    }
}

if ($targets.Count -eq 0) {
    Write-Host ''
    Write-Host '   没有发现本项目在跑的服务，干净得很。' -ForegroundColor Green
    if (Test-Path -LiteralPath $script:PidFile) { Remove-Item -LiteralPath $script:PidFile -Force -ErrorAction SilentlyContinue }
    Write-Host ''
    exit 0
}

# ---------- 3. 逐个停止（先温和，再强杀） ----------
Write-Step '停止服务'
foreach ($t in $targets) {
    $label = $t.name + ' (端口 ' + $t.port + ', PID ' + $t.pid + ')'
    $killed = $false

    try {
        & taskkill.exe /PID $t.pid /T 2>$null | Out-Null
        Start-Sleep -Milliseconds 1200
    } catch { }

    if (-not (Get-Process -Id $t.pid -ErrorAction SilentlyContinue)) {
        Write-Ok ($label + ' 已停止')
        $killed = $true
    } else {
        try {
            & taskkill.exe /PID $t.pid /T /F 2>$null | Out-Null
            Start-Sleep -Milliseconds 800
            if (-not (Get-Process -Id $t.pid -ErrorAction SilentlyContinue)) {
                Write-Ok ($label + ' 已强制停止')
                $killed = $true
            }
        } catch { }
        if (-not $killed) { Write-Err2 ($label + ' 停止失败，请用任务管理器手动结束') }
    }
}

# ---------- 4. 复查端口 ----------
Start-Sleep -Milliseconds 500
$left = @()
foreach ($item in @($script:SvcBackend, $script:SvcAdmin, $script:SvcMobile)) {
    if (Test-PortOpen -Port $item) { $left += $item }
}

Write-Host ''
if ($left.Count -eq 0) {
    Write-Host '   8080 / 5173 / 5174 均已释放。' -ForegroundColor Green
} else {
    Write-Host ('   以下端口仍在监听: ' + ($left -join ', ')) -ForegroundColor Yellow
    Write-Host '   可能需要稍等几秒，或在任务管理器中检查。' -ForegroundColor Gray
}

if (Test-Path -LiteralPath $script:PidFile) {
    Remove-Item -LiteralPath $script:PidFile -Force -ErrorAction SilentlyContinue
    Write-Info '已清理启动记录 pids.json'
}

Write-Host ''
Write-Host '   注意：MySQL (3306) 不会被本脚本停止。' -ForegroundColor DarkGray
Write-Host ''
