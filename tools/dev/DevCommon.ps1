# ============================================================================
#  DevCommon.ps1 —— 颐邻云本地开发环境公共函数库
#  被 Start-All.ps1 / Stop-All.ps1 dot-source，不要单独双击运行
# ============================================================================

$ErrorActionPreference = 'Stop'

# ---------- 路径与服务端口配置 ----------
$script:Root       = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..\..')).Path
$script:BackendDir = Join-Path $script:Root 'backend\elderly-care-server'
$script:AdminDir   = Join-Path $script:Root 'frontend\admin-web'
$script:MobileDir  = Join-Path $script:Root 'frontend\mobile-web'
$script:LogDir     = Join-Path $script:Root 'logs\dev'
$script:PidFile    = Join-Path $script:LogDir 'pids.json'

$script:SvcDb      = 3306   # MySQL
$script:SvcBackend = 8080   # Spring Boot + Knife4j
$script:SvcAdmin   = 5173   # 管理端 Vite
$script:SvcMobile  = 5174   # 移动端 Vite

$script:DefaultPassword = 'Yilin@2026'

# ---------- 输出样式 ----------
function Write-Step  { param([string]$Text) Write-Host ("`n[>>] " + $Text) -ForegroundColor Cyan }
function Write-Ok    { param([string]$Text) Write-Host "     [ OK ] $Text" -ForegroundColor Green }
function Write-Warn2 { param([string]$Text) Write-Host "     [WARN] $Text" -ForegroundColor Yellow }
function Write-Err2  { param([string]$Text) Write-Host "     [FAIL] $Text" -ForegroundColor Red }
function Write-Info  { param([string]$Text) Write-Host "     $Text" -ForegroundColor Gray }

# ---------- 端口探测（TCP 直连，比 Test-NetConnection 快得多） ----------
function Test-PortOpen {
    param([int]$Port, [int]$TimeoutMs = 600)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $iar.AsyncWaitHandle.WaitOne($TimeoutMs)) { return $false }
        $client.EndConnect($iar)
        return $true
    } catch {
        return $false
    } finally {
        try { $client.Close() } catch { }
    }
}

# ---------- 等待端口就绪（带进度点） ----------
function Wait-PortOpen {
    param([int]$Port, [int]$TimeoutSec, [string]$Label = '')
    $sw   = [System.Diagnostics.Stopwatch]::StartNew()
    $dots = 0
    while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
        if (Test-PortOpen -Port $Port) {
            if ($dots -gt 0) { Write-Host '' }
            return [int]$sw.Elapsed.TotalSeconds
        }
        if ($sw.Elapsed.TotalSeconds -ge ($dots * 5)) {
            Write-Host -NoNewline '.'
            $dots++
        }
        Start-Sleep -Milliseconds 700
    }
    if ($dots -gt 0) { Write-Host '' }
    return -1
}

# ---------- 后台启动一个命令（隐藏窗口 + 日志重定向） ----------
function Start-Background {
    param(
        [string]$WorkDir,
        [string]$CommandLine,
        [string]$LogPath
    )
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName               = $env:ComSpec
    $psi.Arguments              = '/c ' + $CommandLine + ' > "' + $LogPath + '" 2>&1'
    $psi.WorkingDirectory       = $WorkDir
    $psi.UseShellExecute        = $false      # 必须为 false，否则 EnvironmentVariables 不可用
    $psi.CreateNoWindow         = $true       # 不弹黑窗
    $psi.EnvironmentVariables['npm_config_update_notifier'] = 'false'
    $psi.EnvironmentVariables['NO_COLOR']                   = '1'   # 避免 ANSI 颜色码污染日志
    return [System.Diagnostics.Process]::Start($psi)
}

# ---------- 等待后端就绪（同时盯日志里的失败关键字，避免白等超时） ----------
# 返回 >=0 : 就绪耗时（秒）
# 返回 -1 : 超时仍未就绪
# 返回 -2 : 日志已显示启动失败
function Wait-BackendReady {
    param(
        [int]$Port,
        [int]$TimeoutSec,
        [string]$LogPath
    )
    $sw   = [System.Diagnostics.Stopwatch]::StartNew()
    $dots = 0
    $failPattern = 'APPLICATION FAILED TO START|BUILD FAILURE|Communications link failure|Access denied for user|Unknown database'

    while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
        if (Test-PortOpen -Port $Port) {
            if ($dots -gt 0) { Write-Host '' }
            return [int]$sw.Elapsed.TotalSeconds
        }

        if ($LogPath -and (Test-Path -LiteralPath $LogPath)) {
            $tail = Get-Content -LiteralPath $LogPath -Tail 40 -ErrorAction SilentlyContinue
            if ($tail -and ($tail -join "`n") -match $failPattern) {
                if ($dots -gt 0) { Write-Host '' }
                return -2
            }
        }

        if ($sw.Elapsed.TotalSeconds -ge ($dots * 5)) {
            Write-Host -NoNewline '.'
            $dots++
        }
        Start-Sleep -Milliseconds 900
    }
    if ($dots -gt 0) { Write-Host '' }
    return -1
}

# ---------- 由端口反查监听进程 PID ----------
function Get-ListeningPid {
    param([int]$Port)
    $lines = & netstat.exe -ano 2>$null
    foreach ($line in $lines) {
        if ($line -notmatch 'LISTENING') { continue }
        if ($line -notmatch ":$Port\s") { continue }
        $parts = ($line -replace '\s+', ' ').Trim().Split(' ')
        $last  = $parts[$parts.Length - 1]
        $n = 0
        if ([int]::TryParse($last, [ref]$n)) { return $n }
    }
    return $null
}

# ---------- PID 记录文件读写 ----------
function Save-ServicePids {
    param([object[]]$Services)
    $payload = [pscustomobject]@{
        startedAt = (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
        root      = $script:Root
        services  = $Services
    }
    $payload | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $script:PidFile -Encoding UTF8
}

function Read-ServicePids {
    if (-not (Test-Path -LiteralPath $script:PidFile)) { return $null }
    try {
        return (Get-Content -LiteralPath $script:PidFile -Raw -Encoding UTF8 | ConvertFrom-Json)
    } catch {
        return $null
    }
}

# ---------- 定位 java / maven ----------
function Resolve-JavaHome {
    if ($env:JAVA_HOME) {
        if (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe')) { return $env:JAVA_HOME }
    }
    $javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCmd) {
        # <JAVA_HOME>\bin\java.exe -> 上两级
        $binDir      = Split-Path -Parent $javaCmd.Source
        $javaHomeDir = Split-Path -Parent $binDir
        if (Test-Path -LiteralPath (Join-Path $javaHomeDir 'bin\java.exe')) { return $javaHomeDir }
    }
    foreach ($base in @('C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Java', 'D:\dev-tools')) {
        if (-not (Test-Path -LiteralPath $base)) { continue }
        $found = Get-ChildItem -LiteralPath $base -Directory -ErrorAction SilentlyContinue |
                 Where-Object { $_.Name -match 'jdk' } | Select-Object -First 1
        if ($found -and (Test-Path -LiteralPath (Join-Path $found.FullName 'bin\java.exe'))) {
            return $found.FullName
        }
    }
    return $null
}

function Resolve-MavenCmd {
    $c = Get-Command mvn.cmd -ErrorAction SilentlyContinue
    if (-not $c) { $c = Get-Command mvn -ErrorAction SilentlyContinue }
    if ($c) { return $c.Source }
    foreach ($key in @('MAVEN_HOME', 'M2_HOME')) {
        $v = [Environment]::GetEnvironmentVariable($key)
        if ($v) {
            $p = Join-Path $v 'bin\mvn.cmd'
            if (Test-Path -LiteralPath $p) { return $p }
        }
    }
    return $null
}
