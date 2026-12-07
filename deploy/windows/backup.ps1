# deploy/windows/backup.ps1 (LE-03,角色 E)
# 每日数据库备份脚本(依据分工 E 6.6(5) 与 NFR-R-05):
#   mysqldump 逻辑备份(InnoDB 一致性快照) -> 压缩 -> 异地复制 -> 按 RetainDays 清理(默认 30 天)。
# 由 register-backup-task.ps1 注册为每日计划任务,也可手动执行:
#   powershell -NoProfile -ExecutionPolicy Bypass -File backup.ps1 -DbName jw_prod `
#     -BackupRoot C:\jw\backup -OffsiteRoot \\nas\jw-backup -PasswordFile C:\jw\backup\db.password
# 密码来源(按优先级): -PasswordFile 文件 > 环境变量 DB_PASSWORD;不落盘、不进命令行(经 MYSQL_PWD 注入)。
# 退出码: 0 成功;1 备份/复制/清理失败;2 配置错误(找不到 mysqldump 或密码)。
param(
  [string]$DbName = "jw_prod",
  [string]$DbUser = "",
  [string]$BackupRoot = "C:\jw\backup",
  [Parameter(Mandatory = $true)]
  [string]$OffsiteRoot,               # 异地目录(另一块盘/网络路径,如 \\nas\jw-backup),NFR-R-05 必填
  [int]$RetainDays = 30,
  [string]$MysqlBin = "",             # mysqldump 所在目录;缺省从 PATH 查找
  [string]$PasswordFile = ""          # 明文密码文件,ACL 须仅 SYSTEM/Administrators 可读
)
$ErrorActionPreference = "Stop"

$Stamp = Get-Date -Format "yyyyMMdd"
$LogDir = Join-Path $BackupRoot "logs"
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
$LogFile = Join-Path $LogDir ("backup-{0}.log" -f (Get-Date -Format "yyyyMM"))

function Write-Log([string]$Level, [string]$Msg) {
  $line = "{0} [{1}] {2}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $Level, $Msg
  Write-Host $line
  Add-Content -Path $LogFile -Value $line
}

function Fail([int]$Code, [string]$Msg) {
  Write-Log "ERROR" $Msg
  exit $Code
}

# 1. 定位 mysqldump
$DumpExe = $null
if ($MysqlBin) {
  $p = Join-Path $MysqlBin "mysqldump.exe"
  if (Test-Path $p) { $DumpExe = $p }
} else {
  $cmd = Get-Command mysqldump -ErrorAction SilentlyContinue
  if ($cmd) { $DumpExe = $cmd.Source }
}
if (-not $DumpExe) { Fail 2 "未找到 mysqldump,请通过 -MysqlBin 指定或将其加入 PATH" }

# 2. 解析账号与密码(不进命令行参数,经 MYSQL_PWD 环境变量注入)
if (-not $DbUser) { $DbUser = $env:DB_USERNAME }
if (-not $DbUser) { Fail 2 "未指定数据库账号: 传 -DbUser 或设置环境变量 DB_USERNAME" }
$DbPassword = $null
if ($PasswordFile) {
  if (-not (Test-Path $PasswordFile)) { Fail 2 "密码文件不存在: $PasswordFile" }
  $DbPassword = (Get-Content $PasswordFile -Raw).Trim()
} elseif ($env:DB_PASSWORD) {
  $DbPassword = $env:DB_PASSWORD
}
if (-not $DbPassword) { Fail 2 "未提供密码: 传 -PasswordFile 或设置环境变量 DB_PASSWORD" }
$env:MYSQL_PWD = $DbPassword

Write-Log "INFO" ("备份开始: 库={0} 本地={1} 异地={2} 保留={3}天" -f $DbName, $BackupRoot, $OffsiteRoot, $RetainDays)
$Sw = [System.Diagnostics.Stopwatch]::StartNew()

# 3. mysqldump 导出(--single-transaction 保证 InnoDB 一致性,不锁业务表)
New-Item -ItemType Directory -Force -Path $BackupRoot | Out-Null
$SqlFile = Join-Path $BackupRoot ("{0}-{1}.sql" -f $DbName, $Stamp)
& $DumpExe --user=$DbUser --single-transaction --routines --triggers --events --no-tablespaces `
  --set-gtid-purged=OFF --default-character-set=utf8mb4 --result-file="$SqlFile" $DbName
if ($LASTEXITCODE -ne 0) { Fail 1 "mysqldump 退出码 $LASTEXITCODE" }
if (-not (Test-Path $SqlFile) -or (Get-Item $SqlFile).Length -eq 0) { Fail 1 "导出文件为空: $SqlFile" }
# 完整性校验: mysqldump 正常结束必写 "-- Dump completed on ..."
$tail = @(Get-Content $SqlFile -Tail 3) -join "`n"
if ($tail -notmatch "Dump completed") { Fail 1 "导出文件缺 Dump completed 结尾,疑似中断: $SqlFile" }
$SqlMB = [math]::Round((Get-Item $SqlFile).Length / 1MB, 2)

# 4. 压缩(同日重跑覆盖,幂等)
$ZipFile = Join-Path $BackupRoot ("{0}-{1}.zip" -f $DbName, $Stamp)
Compress-Archive -Path $SqlFile -DestinationPath $ZipFile -Force
Remove-Item $SqlFile -Force
$ZipMB = [math]::Round((Get-Item $ZipFile).Length / 1MB, 2)
Write-Log "INFO" ("导出+压缩完成: {0} (原始 {1}MB -> 压缩 {2}MB)" -f (Split-Path $ZipFile -Leaf), $SqlMB, $ZipMB)

# 5. 异地存放(NFR-R-05)
try {
  New-Item -ItemType Directory -Force -Path $OffsiteRoot | Out-Null
  Copy-Item $ZipFile $OffsiteRoot -Force
  Write-Log "INFO" ("异地复制完成: {0}" -f (Join-Path $OffsiteRoot (Split-Path $ZipFile -Leaf)))
} catch {
  Fail 1 ("异地复制失败: {0}" -f $_.Exception.Message)
}

# 6. 按保留天数清理本地与异地过期备份
$Cutoff = (Get-Date).AddDays(-$RetainDays)
$Expired = @(Get-ChildItem $BackupRoot -Filter "$DbName-*.zip" -File | Where-Object { $_.LastWriteTime -lt $Cutoff })
$Expired += @(Get-ChildItem $OffsiteRoot -Filter "$DbName-*.zip" -File -ErrorAction SilentlyContinue | Where-Object { $_.LastWriteTime -lt $Cutoff })
foreach ($f in $Expired) {
  Remove-Item $f.FullName -Force
  Write-Log "INFO" ("清理过期备份: {0}" -f $f.FullName)
}
if (-not $Expired) { Write-Log "INFO" "无过期备份需清理" }

$Sw.Stop()
Write-Log "INFO" ("备份成功,耗时 {0:N1}s" -f $Sw.Elapsed.TotalSeconds)
exit 0
