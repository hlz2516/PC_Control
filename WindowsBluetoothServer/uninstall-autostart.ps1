<#
    删除由 install-autostart.ps1 创建的「Relay Bluetooth Server」计划任务。

    用法（需要管理员权限）：
        powershell -ExecutionPolicy Bypass -File .\uninstall-autostart.ps1
#>

$ErrorActionPreference = 'Stop'

$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$currentPrincipal = New-Object Security.Principal.WindowsPrincipal($identity)

if (-not $currentPrincipal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host '请以管理员身份运行：右键脚本 > 使用 PowerShell 运行，或先打开管理员终端。' -ForegroundColor Yellow
    exit 1
}

$taskName = 'Relay Bluetooth Server'

$task = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue

if ($null -eq $task) {
    Write-Host "计划任务不存在：$taskName" -ForegroundColor Yellow
    exit 0
}

Unregister-ScheduledTask -TaskName $taskName -Confirm:$false

Write-Host "已删除计划任务：$taskName" -ForegroundColor Green
Write-Host '已用 Stop-Process 结束的话不影响，下次登录不会再自动启动。'
