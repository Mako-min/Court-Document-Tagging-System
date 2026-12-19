param(
    [int]$Port = 18081,
    [int]$DatabasePort = 33681,
    [string]$DataRoot = "$env:LOCALAPPDATA\MingliCourt",
    [switch]$Verify
)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $project 'backend\target\mingli-1.0.0.jar'
if (!(Test-Path -LiteralPath $jar)) { throw '缺少完整程序包。请使用本机运行包，或按 README 构建前端和后端。' }

function Find-Program([string]$File, [string[]]$Patterns) {
    foreach ($pattern in $Patterns) {
        if (!$pattern) { continue }
        $item = Get-Item -Path $pattern -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
        if ($item) { return $item.FullName }
    }
    $command = Get-Command $File -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    throw "无法找到 $File，请按 README 安装 Java 21 和 MySQL 8。"
}

$java = Find-Program 'java.exe' @("$env:JAVA_HOME\bin\java.exe","$env:ProgramFiles\Java\jdk-21*\bin\java.exe","$env:ProgramFiles\Eclipse Adoptium\jdk-21*\bin\java.exe",'D:\PyCharm *\jbr\bin\java.exe')
$mysql = Find-Program 'mysqld.exe' @("$env:MYSQL_HOME\bin\mysqld.exe","$env:ProgramFiles\MySQL\MySQL Server 8.*\bin\mysqld.exe")
$admin = Join-Path (Split-Path $mysql) 'mysqladmin.exe'
$DataRoot = [IO.Path]::GetFullPath($DataRoot)
$db = Join-Path $DataRoot 'mysql'
$secretFile = Join-Path $DataRoot 'database.credential'
$initFile = Join-Path $DataRoot 'first-run.sql'
$uri = "http://127.0.0.1:$Port"
$env:DB_HOST = '127.0.0.1'
$env:DB_PORT = "$DatabasePort"
$env:DB_USER = 'court'
$env:DB_NAME = 'court_tagging'
$env:SERVER_ADDRESS = '127.0.0.1'
$env:SERVER_PORT = "$Port"
$env:APP_FILES = Join-Path $DataRoot 'files'
$env:SERVER_FORWARD_HEADERS_STRATEGY = 'none'
# 关闭控制台后，子进程可能仍在运行。只接管本项目的应用和指定数据目录的数据库。
function Get-MingliListener([int]$Number, [string]$Executable, [string]$ArgumentPattern) {
    $listeners = @(Get-NetTCPConnection -State Listen -LocalPort $Number -ErrorAction SilentlyContinue)
    if (!$listeners.Count) { return }
    if ($listeners.Count -eq 1 -and $listeners[0].LocalAddress -eq '127.0.0.1') {
        $ownerId = $listeners[0].OwningProcess
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$ownerId"
        if ($owner.ExecutablePath -eq $Executable -and $owner.CommandLine -match $ArgumentPattern) {
            return Get-Process -Id $ownerId
        }
    }
    throw "端口 $Number 已被其他程序占用，无法确认属于本项目。未连接或停止该程序。"
}
if ($Port -eq $DatabasePort) { throw '应用和数据库端口必须不同。' }
$server = Get-MingliListener $Port $java ('\s-jar\s+"?' + [regex]::Escape($jar) + '"?\s*$')
$database = Get-MingliListener $DatabasePort $mysql ('\s--datadir="?' + [regex]::Escape($db) + '"?(?:\s|$)')
$reuseServer = $null -ne $server
$reuseDatabase = $null -ne $database
if ($reuseServer -and !$reuseDatabase) {
    throw '应用仍在运行，但未找到配套的数据库。请检查数据库端口和数据目录，避免启动多个实例。'
}
if ($reuseDatabase -and !(Test-Path -LiteralPath $secretFile)) {
    throw '数据库正在运行，但找不到对应的本机凭据。已保留原进程。'
}
New-Item -ItemType Directory -Path $DataRoot -Force | Out-Null
if (!(Test-Path -LiteralPath $secretFile)) {
    if (Test-Path -LiteralPath $db) { throw '找不到此数据目录的凭据，已停止。请从备份恢复。' }
    $secret = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    ConvertTo-SecureString $secret -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $secretFile
}
$protected = Get-Content -LiteralPath $secretFile | ConvertTo-SecureString
$secret = [Net.NetworkCredential]::new('', $protected).Password
$rootPassword = $secret.Substring(0,32)
$env:DB_PASSWORD = $secret.Substring(32,32)
$env:SEED_PASSWORD = 'Ml-' + $secret.Substring(64,14)
if (!(Test-Path -LiteralPath $db)) {
    Write-Host '正在初始化独立 MySQL 数据目录，首次启动需要一些时间…'
    & $mysql --no-defaults --initialize-insecure "--datadir=$db" --console
    if ($LASTEXITCODE -ne 0) { throw '独立数据库初始化失败，请查看上方日志。' }
    @"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootPassword';
CREATE DATABASE court_tagging CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER 'court'@'localhost' IDENTIFIED BY '$env:DB_PASSWORD';
GRANT ALL ON court_tagging.* TO 'court'@'localhost';
"@ | Set-Content -LiteralPath $initFile -Encoding ASCII
}
$arguments = @('--no-defaults', ('--datadir="' + $db + '"'), '--bind-address=127.0.0.1', "--port=$DatabasePort", '--mysqlx=OFF', '--console')
if (Test-Path -LiteralPath $initFile) { $arguments += ('--init-file="' + $initFile + '"') }
$stopRequested = $false
try {
    if (!$reuseDatabase) {
        $database = Start-Process -FilePath $mysql -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardError (Join-Path $DataRoot 'mysql.log')
    }
    $env:MYSQL_PWD = $rootPassword
    $options = @('--no-defaults', '--host=127.0.0.1', "--port=$DatabasePort", '--user=root', '--connect-timeout=2')
    $ready = $false
    for ($i=0; $i -lt 60; $i++) {
        Start-Sleep -Seconds 1
        if ($database.HasExited) { break }
        & $admin @options status *> $null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    }
    if (!$ready) { throw "数据库启动失败，请查看 $DataRoot\mysql.log" }
    if (Test-Path -LiteralPath $initFile) { Remove-Item -LiteralPath $initFile }
    $env:MYSQL_PWD = $null
    if (!$reuseServer) {
        $server = Start-Process -FilePath $java -ArgumentList @('-jar',('"' + $jar + '"')) -WorkingDirectory $DataRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $DataRoot 'api.log') -RedirectStandardError (Join-Path $DataRoot 'error.log')
    }
    $ready = $false
    for ($i=0; $i -lt 90; $i++) {
        Start-Sleep -Seconds 1
        if ($server.HasExited) { break }
        try {
            if ((Invoke-RestMethod "$uri/api/health" -TimeoutSec 3).ready) { $ready = $true; break }
        } catch { continue }
    }
    if (!$ready) { throw "应用启动失败，请查看 $DataRoot\api.log 和 error.log" }
    if ($Verify) {
        $login = @{username='A';password=$env:SEED_PASSWORD} | ConvertTo-Json
        $me = Invoke-RestMethod "$uri/api/auth/login" -Method Post -ContentType 'application/json' -Headers @{'X-Mingli'='1'} -Body $login
        if ($me.id -ne 'A' -or !(Invoke-WebRequest $uri -UseBasicParsing).Content.Contains('id="app"')) { throw '登录或页面检查失败' }
        Write-Host '本机启动、页面和登录检查通过。'
    } else {
        if ($reuseServer) {
            Write-Host "明理已在运行，已重新连接  $uri" -ForegroundColor Green
        } else {
            Write-Host "明理已启动  $uri" -ForegroundColor Green
        }
        Write-Host "演示账号 ADMIN、A、B、C、E、T、S 的初始密码为 $env:SEED_PASSWORD"
        Write-Host "数据目录 $DataRoot"
        Start-Process $uri
        Read-Host '使用期间保留此窗口。结束时按回车停止应用与独立数据库' | Out-Null
        $stopRequested = $true
    }
} finally {
    if ((!$reuseServer -or $stopRequested) -and $server -and !$server.HasExited) { Stop-Process -Id $server.Id; $server.WaitForExit(10000) | Out-Null }
    if ((!$reuseDatabase -or $stopRequested) -and $database -and !$database.HasExited) {
        $env:MYSQL_PWD = $rootPassword
        & $admin @options shutdown
        $database.WaitForExit(15000) | Out-Null
    }
    $env:MYSQL_PWD = $null
}

