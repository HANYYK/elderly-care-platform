# ============================================================================
#  Start-All.ps1 —— 安颐云「一键启动」本地开发环境（四个角色入口）
#
#  用法（推荐双击根目录 start-all.bat，也可直接命令行）：
#    powershell -NoProfile -ExecutionPolicy Bypass -File tools\dev\Start-All.ps1
#
#  可选参数：
#    -CheckOnly        只体检，不启动任何服务
#    -NoBrowser        启动完不开浏览器
#    -SkipDbCheck      跳过 MySQL 3306 检查
#    -Restart          先停掉本项目已启动的服务再重新拉起
#    -BackendTimeoutSec / -FrontendTimeoutSec   调整等待超时
# ============================================================================

[CmdletBinding()]
param(
    [switch]$CheckOnly,
    [switch]$NoBrowser,
    [switch]$SkipDbCheck,
    [switch]$Restart,
    [int]$BackendTimeoutSec  = 300,
    [int]$FrontendTimeoutSec = 120
)

. (Join-Path $PSScriptRoot 'DevCommon.ps1')

# ---------- 角色入口定义（四个） ----------
$rolePages = @(
    [pscustomobject]@{ No = 1; Role = '管理端 / 管理员';      Account = 'admin';                Url = 'http://127.0.0.1:5173/login' }
    [pscustomobject]@{ No = 2; Role = '管理端 / 社区调度员';  Account = 'staff01 / staff02';    Url = 'http://127.0.0.1:5173/login' }
    [pscustomobject]@{ No = 3; Role = '移动端 / 老人·家属';   Account = 'elder01 / family01';   Url = 'http://127.0.0.1:5174/login' }
    [pscustomobject]@{ No = 4; Role = '移动端 / 服务人员';    Account = 'worker01 / worker02';  Url = 'http://127.0.0.1:5174/login?redirect=/staff/tasks' }
)

function Show-Banner {
    Write-Host ''
    Write-Host '============================================================' -ForegroundColor DarkCyan
    Write-Host '   安颐云 · 本地开发环境一键启动' -ForegroundColor White
    Write-Host '   社区养老服务管理系统  (elderly-care-platform)' -ForegroundColor DarkGray
    Write-Host '============================================================' -ForegroundColor DarkCyan
    Write-Host ("   项目根目录: " + $script:Root) -ForegroundColor DarkGray
    if ($CheckOnly) { Write-Host '   模式: 仅体检，不启动服务' -ForegroundColor Yellow }
}

function Show-RoleTable {
    Write-Host ''
    Write-Host '  四个角色入口（统一密码: ' -NoNewline -ForegroundColor Gray
    Write-Host $script:DefaultPassword -NoNewline -ForegroundColor White
    Write-Host '）' -ForegroundColor Gray
    Write-Host '  ------------------------------------------------------------' -ForegroundColor DarkGray
    foreach ($p in $rolePages) {
        Write-Host ('   ' + $p.No + ') ' + $p.Role + '    账号: ' + $p.Account) -ForegroundColor White
        Write-Host ('      -> ' + $p.Url) -ForegroundColor Green
        if ($p.No -lt $rolePages.Count) { Write-Host '' }
    }
    Write-Host ''
    Write-Host '   *) 接口文档 (Knife4j)   -> http://127.0.0.1:8080/doc.html' -ForegroundColor DarkGray
    Write-Host '  ------------------------------------------------------------' -ForegroundColor DarkGray
}

# ============================ 开始 ============================
Show-Banner

# ---------- 前置校验 ----------
$missing = @()
if (-not (Test-Path -LiteralPath $script:BackendDir)) { $missing += "后端目录缺失: $script:BackendDir" }
if (-not (Test-Path -LiteralPath $script:AdminDir))   { $missing += "管理端目录缺失: $script:AdminDir" }
if (-not (Test-Path -LiteralPath $script:MobileDir))  { $missing += "移动端目录缺失: $script:MobileDir" }
if ($missing.Count -gt 0) {
    foreach ($m in $missing) { Write-Err2 $m }
    Write-Host ''
    Write-Error '项目目录结构不完整，脚本已中止。'
    exit 1
}

if (-not (Test-Path -LiteralPath $script:LogDir)) {
    New-Item -ItemType Directory -Path $script:LogDir -Force | Out-Null
}

$stamp    = Get-Date -Format 'yyyyMMdd-HHmmss'
$backendLogPath = $null  # 后端日志路径，供等待阶段盯失败关键字
$started  = @()          # 本次启动的服务
$external = @()          # 已在运行、本次复用的服务

# ---------- 可选的：先停后启 ----------
if ($Restart -and -not $CheckOnly) {
    Write-Step '先停掉本项目已启动的服务（-Restart）'
    $stopScript = Join-Path $PSScriptRoot 'Stop-All.ps1'
    if (Test-Path -LiteralPath $stopScript) {
        & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $stopScript | Out-Null
        Write-Ok '已清理'
    }
    Start-Sleep -Seconds 1
}

# ---------- [1/5] 数据库 ----------
Write-Step "[1/5] 数据库 MySQL (端口 $($script:SvcDb))"
$dbReady = $false
if ($SkipDbCheck) {
    Write-Warn2 '按参数要求跳过数据库检查'
    $dbReady = $true
} elseif (Test-PortOpen -Port $script:SvcDb) {
    Write-Ok ('3306 已在监听')
    $dbReady = $true
} else {
    $svc = Get-Service -ErrorAction SilentlyContinue | Where-Object { $_.Name -match '^mysql' } | Select-Object -First 1
    if ($CheckOnly) {
        Write-Warn2 '3306 未监听，MySQL 没在跑'
        if ($svc) { Write-Info ('[体检] 将尝试启动服务: ' + $svc.Name + '（如需管理员权限会失败）') }
        else      { Write-Info '[体检] 未找到名称以 MySQL 开头的 Windows 服务' }
    } else {
        Write-Warn2 '3306 未监听，尝试拉起本机 MySQL 服务...'
        if ($svc) {
            try {
                Start-Service -Name $svc.Name -ErrorAction Stop
                Write-Info ('已发送启动指令: ' + $svc.Name + '，等待就绪...')
                $w = Wait-PortOpen -Port $script:SvcDb -TimeoutSec 45 -Label 'DB'
                if ($w -ge 0) { Write-Ok ('MySQL 已就绪 (' + $w + 's)'); $dbReady = $true }
                else { Write-Err2 'MySQL 服务已发出启动指令，但 45 秒内端口仍未监听' }
            } catch {
                Write-Err2 ('启动 MySQL 服务失败: ' + $_.Exception.Message)
                Write-Info '常见原因：需要管理员权限，或服务名不叫 MySQL*'
            }
        } else {
            Write-Err2 '未找到名称以 MySQL 开头的 Windows 服务'
        }
    }

    if (-not $dbReady) {
        Write-Warn2 '数据库没起来，后端启动后会连不上库（日志里会是 Communications link failure）'
        if (-not $CheckOnly) {
            Write-Host ''
            Write-Host '   请手动启动 MySQL 后回车继续，或按 Ctrl+C 退出。' -ForegroundColor Yellow
            $null = Read-Host '   回车继续'
            $dbReady = Test-PortOpen -Port $script:SvcDb
            if ($dbReady) { Write-Ok '3306 现在通了' } else { Write-Warn2 '仍然不通，继续尝试启动后端（大概率失败）' }
        }
    }
}

# ---------- [2/5] 后端 ----------
Write-Step "[2/5] 后端服务 Spring Boot (端口 $($script:SvcBackend))"
if (Test-PortOpen -Port $script:SvcBackend) {
    Write-Ok '8080 已在监听，直接复用（不重复启动）'
    $external += [pscustomobject]@{ name = 'backend'; port = $script:SvcBackend }
} else {
    $javaHome = Resolve-JavaHome
    $mvn      = Resolve-MavenCmd
    if (-not $javaHome) { Write-Warn2 '未找到 JDK 17，请确认已安装并设置 JAVA_HOME' }
    else                { Write-Info ('JAVA_HOME = ' + $javaHome) }

    if (-not $mvn) {
        Write-Err2 '未找到 mvn 命令，无法启动后端（请确认 Maven 在 PATH 中）'
    } elseif ($CheckOnly) {
        Write-Info '[体检] 将执行: mvn -B spring-boot:run -Dspring-boot.run.profiles=dev  (工作目录: backend\elderly-care-server)'
    } else {
        if ($javaHome) { $env:JAVA_HOME = $javaHome }
        $logPath = Join-Path $script:LogDir ("backend-" + $stamp + ".log")
        $cmdLine = 'call "' + $mvn + '" -B spring-boot:run -Dspring-boot.run.profiles=dev'
        Write-Info ('命令: ' + $cmdLine)
        Write-Info ('日志: logs\dev\backend-' + $stamp + '.log')
        $proc = Start-Background -WorkDir $script:BackendDir -CommandLine $cmdLine -LogPath $logPath
        $backendLogPath = $logPath
        Write-Ok ('已启动 (PID ' + $proc.Id + ')')
        $started += [pscustomobject]@{ name = 'backend'; port = $script:SvcBackend; pid = $proc.Id; log = $logPath }
    }
}

# ---------- [3/5] 管理端 ----------
function Start-Frontend {
    param(
        [string]$Name,
        [string]$Dir,
        [int]$Port,
        [string]$LogName
    )
    if (Test-PortOpen -Port $Port) {
        Write-Ok ('' + $Port + ' 已在监听，直接复用')
        return [pscustomobject]@{ name = $Name; port = $Port; reused = $true }
    }
    if (-not (Test-Path -LiteralPath (Join-Path $Dir 'node_modules'))) {
        Write-Warn2 '未发现 node_modules，先执行 npm install（首次可能较久）'
        if ($CheckOnly) {
            Write-Info '[体检] 将执行: npm install  (' + $Dir + ')'
        } else {
            Push-Location $Dir
            try { & npm.cmd install --no-audit --no-fund } finally { Pop-Location }
            if ($LASTEXITCODE -ne 0) { Write-Err2 ('npm install 失败: ' + $Name); return $null }
            Write-Ok '依赖安装完成'
        }
    }
    if ($CheckOnly) {
        Write-Info ('[体检] 将执行: npm run dev  (工作目录: frontend\' + $Name + ', 端口 ' + $Port + ')')
        return [pscustomobject]@{ name = $Name; port = $Port; reused = $false }
    }
    $logPath = Join-Path $script:LogDir ($LogName + '-' + $stamp + '.log')
    $proc = Start-Background -WorkDir $Dir -CommandLine 'npm run dev' -LogPath $logPath
    Write-Ok ('已启动 (PID ' + $proc.Id + ')，日志: logs\dev\' + $LogName + '-' + $stamp + '.log')
    return [pscustomobject]@{ name = $Name; port = $Port; pid = $proc.Id; log = $logPath; reused = $false }
}

Write-Step "[3/5] 后台管理端 Vite (端口 $($script:SvcAdmin))"
$r = Start-Frontend -Name 'admin-web' -Dir $script:AdminDir -Port $script:SvcAdmin -LogName 'admin'
if ($r) {
    if ($r.reused) { $external += [pscustomobject]@{ name = 'admin-web'; port = $script:SvcAdmin } }
    elseif ($r.pid) { $started += $r }
}

# ---------- [4/5] 移动端 ----------
Write-Step "[4/5] 移动用户端 Vite (端口 $($script:SvcMobile))"
$r = Start-Frontend -Name 'mobile-web' -Dir $script:MobileDir -Port $script:SvcMobile -LogName 'mobile'
if ($r) {
    if ($r.reused) { $external += [pscustomobject]@{ name = 'mobile-web'; port = $script:SvcMobile } }
    elseif ($r.pid) { $started += $r }
}

# ---------- 保存 PID ----------
if (-not $CheckOnly -and $started.Count -gt 0) {
    $allServices = @()
    if (Test-Path -LiteralPath $script:PidFile) {
        $old = Read-ServicePids
        if ($old -and $old.services) {
            foreach ($s in $old.services) { if ($s.pid -and (Get-Process -Id $s.pid -ErrorAction SilentlyContinue)) { $allServices += $s } }
        }
    }
    foreach ($s in $started) { $allServices += $s }
    Save-ServicePids -Services $allServices
}

# ---------- [5/5] 等待就绪 ----------
Write-Step '[5/5] 等待服务就绪'
$hardFail = @()

if (Test-PortOpen -Port $script:SvcBackend) {
    Write-Ok ('8080 后端就绪')
} elseif ($CheckOnly) {
    Write-Info '[体检] 跳过等待'
} else {
    Write-Host '     8080 后端启动中（首次启动要等 Maven 编译，最长 ' -NoNewline -ForegroundColor Gray
    Write-Host $BackendTimeoutSec -NoNewline -ForegroundColor Gray
    Write-Host ' 秒）' -ForegroundColor Gray
    $sec = Wait-BackendReady -Port $script:SvcBackend -TimeoutSec $BackendTimeoutSec -LogPath $backendLogPath
    if ($sec -ge 0) {
        Write-Ok ('8080 就绪，耗时 ' + $sec + ' 秒')
    } elseif ($sec -eq -2) {
        Write-Err2 '后端启动失败（日志已出现错误）'
        Write-Info '最常见原因：MySQL 没启动 / 账号密码不对 / 数据库未初始化'
        Write-Info ('日志: ' + $backendLogPath)
        $hardFail += 'backend'
    } else {
        Write-Err2 ('8080 在 ' + $BackendTimeoutSec + ' 秒内未就绪')
        Write-Info ('日志: ' + $backendLogPath)
        $hardFail += 'backend'
    }
}

foreach ($item in @(@{ Port = $script:SvcAdmin; Name = '5173 管理端' }, @{ Port = $script:SvcMobile; Name = '5174 移动端' })) {
    if (Test-PortOpen -Port $item.Port) {
        Write-Ok ($item.Name + ' 就绪')
    } elseif ($CheckOnly) {
        Write-Info ('[体检] 跳过等待 ' + $item.Name)
    } else {
        Write-Host ('     ' + $item.Name + ' 启动中') -NoNewline -ForegroundColor Gray
        $sec = Wait-PortOpen -Port $item.Port -TimeoutSec $FrontendTimeoutSec -Label 'web'
        if ($sec -ge 0) {
            Write-Ok ($item.Name + ' 就绪，耗时 ' + $sec + ' 秒')
        } else {
            Write-Err2 ($item.Name + ' 未就绪（日志: logs\dev）')
            $hardFail += $item.Name
        }
    }
}

# ---------- 开浏览器 ----------
Show-RoleTable

if ($hardFail.Count -gt 0) {
    Write-Host ''
    Write-Warn2 ('以下服务未就绪，浏览器先不开: ' + ($hardFail -join ', '))
    Write-Info '排查完可用 -NoBrowser 参数重跑，或直接双击 stop-all.bat 清理后再试'
} elseif ($NoBrowser) {
    Write-Host ''
    Write-Info '已按 -NoBrowser 跳过打开浏览器'
} elseif ($CheckOnly) {
    Write-Host ''
    Write-Info '[体检] 跳过打开浏览器'
} else {
    Write-Host ''
    Write-Step '打开四个角色入口'
    foreach ($p in $rolePages) {
        try {
            Start-Process -FilePath $p.Url | Out-Null
            Write-Ok ($p.Role + '  ->  ' + $p.Url)
            Start-Sleep -Milliseconds 350
        } catch {
            Write-Warn2 ('打开失败: ' + $p.Url)
        }
    }
    try {
        Start-Process -FilePath 'http://127.0.0.1:8080/doc.html' | Out-Null
        Write-Ok ('接口文档  ->  http://127.0.0.1:8080/doc.html')
    } catch {
        Write-Warn2 '接口文档页面打开失败'
    }
}

# ---------- 收尾 ----------
Write-Host ''
Write-Host '============================================================' -ForegroundColor DarkCyan
if ($CheckOnly) {
    Write-Host '   体检完成。去掉 -CheckOnly 即可正式启动。' -ForegroundColor Yellow
} elseif ($hardFail.Count -gt 0) {
    Write-Host ('   部分启动失败: ' + ($hardFail -join ', ')) -ForegroundColor Red
} else {
    Write-Host '   全部就绪。关闭服务请双击 stop-all.bat' -ForegroundColor Green
}
if ($started.Count -gt 0) {
    Write-Host ('   本次启动记录已写入: logs\dev\pids.json') -ForegroundColor DarkGray
}
Write-Host '   日志目录: logs\dev\' -ForegroundColor DarkGray
Write-Host '============================================================' -ForegroundColor DarkCyan
Write-Host ''
