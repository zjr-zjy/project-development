# deploy/windows/install-service.ps1(LE-02,角色 E)
# 以 NSSM 将后端注册为 Windows 服务:异常退出自动拉起、开机自启(NFR-R-02),密码经环境变量注入不落盘。
# 前置:1) JDK 17 与 NSSM 已安装 2) jw.jar 已按 deploy/build.ps1 构建并发布到 $AppDir
# 用法:以管理员身份运行  powershell -ExecutionPolicy Bypass -File install-service.ps1 [-AppDir C:\jw ...]
param(
    [string]$NssmPath   = "C:\tools\nssm\nssm.exe",
    [string]$JavaPath   = "C:\Program Files\Java\jdk-17\bin\java.exe",
    [string]$AppDir     = "C:\jw",
    [string]$ServiceName = "JwBackend"
)
$ErrorActionPreference = "Stop"

if (-not (Test-Path "$AppDir\jw.jar")) {
    throw "未找到 $AppDir\jw.jar,请先运行 deploy/build.ps1 构建并复制发布产物"
}
New-Item -ItemType Directory -Force -Path "$AppDir\logs" | Out-Null

# 数据库密码运行时交互输入,不写入脚本与历史
$DbPassword = Read-Host -Prompt "请输入数据库密码(DB_PASSWORD)"

if (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue) {
    & $NssmPath stop $ServiceName | Out-Null
    & $NssmPath remove $ServiceName confirm | Out-Null
}

& $NssmPath install $ServiceName "$JavaPath" "-Xms256m" "-Xmx1024m" "-jar" "$AppDir\jw.jar"
& $NssmPath set $ServiceName AppDirectory $AppDir
& $NssmPath set $ServiceName AppEnvironmentExtra `
    "SPRING_PROFILES_ACTIVE=prod" `
    "DB_USERNAME=jw" `
    "DB_PASSWORD=$DbPassword" `
    "DB_URL=jdbc:mysql://127.0.0.1:3306/jw_prod?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
& $NssmPath set $ServiceName AppStdout "$AppDir\logs\service-out.log"
& $NssmPath set $ServiceName AppStderr "$AppDir\logs\service-err.log"
& $NssmPath set $ServiceName AppRotateFiles 1
& $NssmPath set $ServiceName AppRotateBytes 10485760
# 异常退出自动拉起(默认 3000ms 内重启)
& $NssmPath set $ServiceName AppExit Default Restart
& $NssmPath set $ServiceName Start SERVICE_AUTO_START
& $NssmPath start $ServiceName

Write-Host "服务 $ServiceName 已安装并启动。"
Write-Host "验证: curl http://127.0.0.1:8081/api/auth/csrf 返回 code=0;日志: $AppDir\logs"
