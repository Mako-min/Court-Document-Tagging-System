param(
    [int]$Port = 18081,
    [int]$DatabasePort = 33681,
    [string]$DataRoot = "$env:LOCALAPPDATA\MingliCourt",
    [switch]$Verify,
    [switch]$Rebuild
)
$ErrorActionPreference = 'Stop'
trap {
    Write-Host ("启动失败：" + $_.Exception.Message) -ForegroundColor Red
    exit 1
}
$project = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $project 'backend\target\mingli-1.0.0.jar'

function Test-MingliJar {
    if (!(Test-Path -LiteralPath $jar -PathType Leaf)) { return $false }
    # Maven 打包中断时也可能留下同名的普通 JAR。
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    try {
        $zip = [IO.Compression.ZipFile]::OpenRead($jar)
        try {
            return $null -ne $zip.GetEntry('BOOT-INF/classes/court/Application.class') -and
                   $null -ne $zip.GetEntry('BOOT-INF/classes/static/index.html')
        } finally { $zip.Dispose() }
    } catch [IO.InvalidDataException] { return $false }
}

$build = $Rebuild -or !(Test-MingliJar)
if ($build) {
    if (!$Rebuild) {
        Write-Host '未找到可用的明理程序文件（包含网页和 Java 后端）。' -ForegroundColor Yellow
        Write-Host "需要的文件：$jar"
    }
    foreach ($file in 'backend\pom.xml','backend\src\main\java\court\Application.java','scripts\start.mjs','package-lock.json','src\main.js') {
        if (!(Test-Path -LiteralPath (Join-Path $project $file) -PathType Leaf)) {
            throw '这里没有完整源码，无法现场生成 JAR。请完整解压本机运行包，确认 backend\target\mingli-1.0.0.jar 与启动脚本一起保留。若压缩包中也缺少这个文件，请向项目组索取带 JAR 的运行包。'
        }
    }
    Write-Host '已找到项目源码，将自动构建。首次需要联网下载依赖，请保留此窗口。'
}

function Find-MingliJava {
    # 优先使用项目所需的 Java 21，跳过 JAVA_HOME 指向的旧版 Java。
    $candidates = @(
        $env:JAVA_HOME, "$env:ProgramFiles\Java\jdk-21*", "$env:ProgramFiles\Eclipse Adoptium\jdk-21*",
        "$env:USERPROFILE\.jdks\*", "$env:ProgramFiles\JetBrains\*\jbr",
        'D:\IntelliJ IDEA *\jbr', 'D:\PyCharm *\jbr'
    )
    foreach ($cmd in (Get-Command java.exe -All -ErrorAction SilentlyContinue)) {
        $candidates += Split-Path -Parent (Split-Path -Parent $cmd.Source)
    }
    $newer = $null
    foreach ($pattern in $candidates) {
        if (!$pattern) { continue }
        foreach ($dir in (Get-Item -Path $pattern -ErrorAction SilentlyContinue | Sort-Object Name -Descending)) {
            $root = $dir.FullName
            if (!(Test-Path -LiteralPath "$root\bin\java.exe")) { continue }
            if ($build -and !(Test-Path -LiteralPath "$root\bin\javac.exe")) { continue }
            $release = Get-Content -LiteralPath "$root\release" -Raw -ErrorAction SilentlyContinue
            if ($release -match '(?m)^JAVA_VERSION="(\d+)') {
                if ([int]$Matches[1] -eq 21) { return $root }
                if ([int]$Matches[1] -gt 21 -and !$newer) { $newer = $root }
            }
        }
    }
    if ($newer) { return $newer }
    if ($build) { throw '生成 JAR 需要 JDK 21（含 javac.exe）。请安装 JDK 21 并将 JAVA_HOME 指向它的安装目录，再双击启动。' }
    throw '运行 JAR 需要 Java 21。请安装 Java 21 并将 JAVA_HOME 指向它的安装目录，再双击启动。'
}

function Find-Program([string]$File, [string[]]$Patterns) {
    foreach ($pattern in $Patterns) {
        if (!$pattern) { continue }
        $item = Get-Item -Path $pattern -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1
        if ($item) { return $item.FullName }
    }
    $command = Get-Command $File -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    throw "未找到 $File。请安装 MySQL Server 8 并将 MYSQL_HOME 指向安装目录。只有 Workbench 无法启动数据库。"
}

# 变量只在启动器及子进程内生效，不影响其他项目。
$env:JAVA_HOME = Find-MingliJava
$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$mysql = Find-Program 'mysqld.exe' @("$env:MYSQL_HOME\bin\mysqld.exe","$env:ProgramFiles\MySQL\MySQL Server 8.*\bin\mysqld.exe")
$admin = Join-Path (Split-Path $mysql) 'mysqladmin.exe'
if (!(Test-Path -LiteralPath $admin)) { throw "缺少 $admin，请检查 MySQL Server 8 的安装目录。" }
$env:MYSQL_HOME = Split-Path -Parent (Split-Path -Parent $mysql)
$env:Path = "$env:JAVA_HOME\bin;$env:MYSQL_HOME\bin;$env:Path"
Write-Host "Java 目录：$env:JAVA_HOME"
Write-Host "MySQL 目录：$env:MYSQL_HOME"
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
    try {
        $listeners = @(Get-NetTCPConnection -State Listen -LocalPort $Number -ErrorAction SilentlyContinue)
    } catch {
        throw "Windows 无法检查本机端口 $Number。请在本机桌面双击启动完整系统.cmd。原错误：$($_.Exception.Message)"
    }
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
$jarPattern = '\s-jar\s+"?' + [regex]::Escape($jar) + '"?\s*$'
if ($build) {
    if ((Test-Path -LiteralPath $jar) -and (Get-MingliListener $Port $java $jarPattern)) {
        throw '请先在原启动窗口按回车停止系统，再重新构建。'
    }
    if (!(Get-Command node.exe -ErrorAction SilentlyContinue) -or !(Get-Command npm.cmd -ErrorAction SilentlyContinue)) {
        throw '构建网页需要 Node.js 和 npm。请安装 Node.js 24 后重新双击启动，或使用带 JAR 的运行包。'
    }
    if (!(Get-Command mvn.cmd -ErrorAction SilentlyContinue)) {
        throw '生成 JAR 需要 Maven。请安装 Maven 3.9 并将其 bin 目录加入 PATH，或使用带 JAR 的运行包。'
    }
    Push-Location -LiteralPath $project
    try {
        Write-Host '[1/2] 正在构建网页…'
        & node.exe scripts/start.mjs --build
        if ($LASTEXITCODE -ne 0) { throw '网页构建失败，请检查上方的 Node.js 或 npm 提示，再重新双击启动。' }
        Write-Host '[2/2] 正在用 Maven 打包网页和 Java 后端…'
        & mvn.cmd -B -ntp -U -s backend/settings.xml -f backend/pom.xml clean package
        if ($LASTEXITCODE -ne 0) {
            throw 'Maven 未能生成 mingli-1.0.0.jar。请查看上方第一条 ERROR。若提示 Unknown host 或 Could not transfer，请检查能否连接 repo.maven.apache.org，联网后重新双击启动。'
        }
        if (!(Test-MingliJar)) { throw "打包结果缺少网页或后端，请确认构建输出：$jar" }
        Write-Host "已生成 $jar" -ForegroundColor Green
    } finally { Pop-Location }
}
$server = Get-MingliListener $Port $java $jarPattern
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

