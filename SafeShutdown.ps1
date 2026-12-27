# =====================================================
# Windows 11 智能安全关机工具
# Version: 3.0
#
# 策略：
# 1. 列出当前所有可见桌面程序
# 2. 确认后对需要保存的程序（FreeCAD / KiCad / Inkscape / Word / Excel）发送 Ctrl+S
# 3. 立即向系统注册关机倒计时（不依赖 server / 终端是否存活）
# 4. 调用系统 API（TerminateProcess）强制结束所有目标程序
#
# 一次确认即可完成全部流程，不再有第二次确认；
# 关机计时先于强制关闭注册，避免关闭托管 server 的终端进程导致流程中断。
#
# 远程模式（RELAY_REMOTE=1，由 WindowsBluetoothServer 启动）：
#   提示通过 stdout 的 ASK|kind|text 输出（多行用 \n 转义），答案从 stdin 读取一行。
# 本地模式：提示用 Read-Host 交互，可单独运行。
# =====================================================

$ErrorActionPreference = "Continue"

# ---------------- 远程确认 ----------------

if ($env:RELAY_REMOTE -eq "1") {
    try {
        [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
    }
    catch {
    }
}

function Read-RelayInput {
    param(
        [string]$Prompt,
        [ValidateSet("confirm", "enter")]
        [string]$Kind = "confirm"
    )

    if ($env:RELAY_REMOTE -eq "1") {
        # 协议是一行一条消息，换行转义成字面量 \n，由 App 还原
        $flat = ($Prompt -replace "`r?`n", '\n')

        try {
            [Console]::Out.WriteLine("ASK|$Kind|$flat")
            [Console]::Out.Flush()
        }
        catch {
        }

        $line = [Console]::In.ReadLine()

        if ($null -eq $line) {
            return ""
        }

        return $line.Trim()
    }

    return Read-Host $Prompt
}

# ---------------- 配置区域 ----------------

$SaveWaitSeconds = 5
$ShutdownDelay = 30

# 需要先发送 Ctrl+S 保存的软件进程名称
$ProtectedApps = @(
    "FreeCAD",
    "FreeCADLink",
    "kicad",
    "pcbnew",
    "eeschema",
    "Inkscape",
    "WINWORD",
    "EXCEL"
)

# 排除不应主动关闭的系统程序
$ExcludeApps = @(
    "explorer",
    "powershell",
    "pwsh",
    "WindowsTerminal",
    "conhost",
    "Taskmgr",
    "SearchHost",
    "StartMenuExperienceHost",
    "ShellExperienceHost",
    "TextInputHost",
    "SystemSettings"
)

# ---------------- 初始化 ----------------

Write-Host ""
Write-Host "====================================" -ForegroundColor Cyan
Write-Host "       Windows 智能安全关机 V3.0"
Write-Host "====================================" -ForegroundColor Cyan
Write-Host ""

# 使用 Windows Script Host 发送快捷键
$WshShell = New-Object -ComObject WScript.Shell

# ---------------- 获取桌面程序 ----------------

function Get-TargetProcesses {

    @(
        Get-Process -ErrorAction SilentlyContinue |
        Where-Object {
            $_.MainWindowHandle -ne 0 -and
            $_.ProcessName -notin $ExcludeApps -and
            $_.Id -ne $PID
        }
    )
}

$Processes = @(Get-TargetProcesses)

# ---------------- 显示程序清单并确认 ----------------

Write-Host "检测到以下程序：" -ForegroundColor Cyan

$programLines = @()

foreach ($p in $Processes) {

    $type = if ($p.ProcessName -in $ProtectedApps) {
        "[需保存]"
    } else {
        "[普通程序]"
    }

    $title = $p.MainWindowTitle
    if ([string]::IsNullOrWhiteSpace($title)) {
        $title = "(无标题)"
    }

    Write-Host "$type $($p.ProcessName) | PID=$($p.Id)"
    Write-Host "窗口：$title"

    $programLines += "$type $($p.ProcessName)  PID=$($p.Id)`n    窗口：$title"
}

if ($Processes.Count -eq 0) {
    $prompt = "没有发现桌面程序，确认开始关机流程？(Y/N)"
}
else {
    $prompt = "以下 $($Processes.Count) 个程序将被保存并强制关闭，随后关机。确认继续？(Y/N)`n`n" +
        ($programLines -join "`n")
}

$confirm = Read-RelayInput -Prompt $prompt -Kind "confirm"

if ($confirm -notmatch '^(Y|YES)$') {
    Write-Host "用户取消操作。" -ForegroundColor Yellow
    exit
}

# ---------------- 1. 需要保存的程序：发送 Ctrl+S ----------------

foreach ($p in $Processes) {

    if ($p.ProcessName -notin $ProtectedApps) {
        continue
    }

    $current = Get-Process -Id $p.Id -ErrorAction SilentlyContinue

    if (-not $current) {
        continue
    }

    Write-Host ""
    Write-Host "正在保存：$($p.ProcessName) (PID=$($p.Id))" -ForegroundColor Yellow

    try {
        if (-not $WshShell.AppActivate([int]$p.Id)) {
            Write-Host "无法激活窗口，跳过保存：$($p.ProcessName)" -ForegroundColor Red
            continue
        }

        Start-Sleep -Milliseconds 500

        $WshShell.SendKeys("^s")

        Start-Sleep -Seconds $SaveWaitSeconds

        Write-Host "已发送 Ctrl+S：$($p.ProcessName)" -ForegroundColor Green
    }
    catch {
        Write-Host "保存快捷键发送失败：$($p.ProcessName) - $_" -ForegroundColor Red
    }
}

# ---------------- 2. 注册系统关机倒计时（先于强制关闭） ----------------

Write-Host ""
Write-Host "正在注册关机倒计时..." -ForegroundColor Yellow

shutdown.exe /s /t $ShutdownDelay

Write-Host "系统将在 $ShutdownDelay 秒后关机（如需取消：shutdown.exe /a）" -ForegroundColor Green

# ---------------- 3. 强制关闭所有目标程序 ----------------

Write-Host ""
Write-Host "正在强制关闭程序..." -ForegroundColor Yellow

foreach ($p in $Processes) {

    $current = Get-Process -Id $p.Id -ErrorAction SilentlyContinue

    if (-not $current) {
        continue
    }

    try {
        # Stop-Process -Force 内部调用 Win32 TerminateProcess
        Stop-Process -Id $p.Id -Force -ErrorAction Stop
        Write-Host "已关闭：$($p.ProcessName) (PID=$($p.Id))" -ForegroundColor Green
    }
    catch {
        Write-Host "关闭失败：$($p.ProcessName) (PID=$($p.Id)) - $($_.Exception.Message)" -ForegroundColor Red
    }
}

Write-Host ""
Write-Host "全部处理完成。" -ForegroundColor Green
