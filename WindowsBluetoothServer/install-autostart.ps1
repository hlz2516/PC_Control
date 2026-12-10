<#
    把 WindowsBluetoothServer 注册为「当前用户登录时自动启动」的计划任务。

    为什么不用真正的 Windows 服务：
    服务运行在 Session 0（非交互会话），GetForegroundWindow() 拿不到用户桌面的窗口，
    SendInput 发出的按键也进不了用户会话，方向键 / 空格 / 音量键会全部失效。
    计划任务以当前用户身份运行在交互会话里，键盘模拟才能正常工作。

    用法（需要管理员权限）：
        powershell -ExecutionPolicy Bypass -File .\install-autostart.ps1
#>

$ErrorActionPreference = 'Stop'

$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$currentPrincipal = New-Object Security.Principal.WindowsPrincipal($identity)

if (-not $currentPrincipal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host '请以管理员身份运行：右键脚本 > 使用 PowerShell 运行，或先打开管理员终端。' -ForegroundColor Yellow
    exit 1
}

$taskName = 'Relay Bluetooth Server'
$exe = Join-Path $PSScriptRoot 'bin\Release\net10.0-windows\WindowsBluetoothServer.exe'
$workDir = Split-Path $exe

if (-not (Test-Path -LiteralPath $exe)) {
    Write-Host "找不到可执行文件：$exe" -ForegroundColor Yellow
    Write-Host '请先在本目录执行：dotnet build -c Release'
    exit 1
}

$action = New-ScheduledTaskAction -Execute $exe -WorkingDirectory $workDir
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $identity.Name
$runAs = New-ScheduledTaskPrincipal -UserId $identity.Name -LogonType Interactive -RunLevel Highest
$settings = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -StartWhenAvailable `
    -MultipleInstances IgnoreNew `
    -ExecutionTimeLimit ([TimeSpan]::Zero)

Register-ScheduledTask `
    -TaskName $taskName `
    -Action $action `
    -Trigger $trigger `
    -Principal $runAs `
    -Settings $settings `
    -Force | Out-Null

Write-Host ''
Write-Host "已创建计划任务：$taskName" -ForegroundColor Green
Write-Host "  程序路径：$exe"
Write-Host "  触发器：$($identity.Name) 登录时"
Write-Host '  运行级别：最高权限（向管理员窗口发键时不会被 UIPI 拦截）'
Write-Host ''
Write-Host "立即启动一次： schtasks /run /tn `"$taskName`""
Write-Host "查看运行状态： schtasks /query /tn `"$taskName`" /v /fo list"
Write-Host "日志文件：     $workDir\logs\server.log"
Write-Host '取消自启：     .\uninstall-autostart.ps1'
