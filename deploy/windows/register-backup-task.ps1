# deploy/windows/register-backup-task.ps1 (LE-03,角色 E)
# 注册每日备份计划任务(Windows 计划任务 schtasks,每日 02:00,NFR-R-05):
#   1. 交互输入数据库密码,写入受 ACL 保护的密码文件(仅 SYSTEM/Administrators 可读,不提交仓库);
#   2. schtasks 注册 SYSTEM 账户每日任务,调用 backup.ps1 完成备份+异地复制+30 天清理;
#   3. 注册后可手动触发验证: schtasks /Run /TN JwDailyBackup,查看 C:\jw\backup\logs\。
# 卸载: schtasks /Delete /TN JwDailyBackup /F
# 注意: 涉及路径约定部署在 C:\jw\backup(无空格),与部署说明第 3 节一致;含空格路径会破坏 schtasks /TR 参数,脚本直接拒绝。
param(
  [string]$TaskName = "JwDailyBackup",
  [string]$Time = "02:00",
  [string]$BackupScript = "C:\jw\backup\backup.ps1",
  [string]$BackupRoot = "C:\jw\backup",
  [string]$DbUser = "jw",             # 数据库账号,透传给 backup.ps1;SYSTEM 计划任务环境无 DB_USERNAME 环境变量,必须显式传入
  [Parameter(Mandatory = $true)]
  [string]$OffsiteRoot                # 异地目录(另一块盘/网络路径),NFR-R-05 必填
)
$ErrorActionPreference = "Stop"

# 0. 前置检查: schtasks /TR 参数不支持含空格路径,约定无空格部署目录
foreach ($p in @($BackupScript, $BackupRoot)) {
  if ($p -match "\s") { throw "路径含空格会破坏计划任务参数: $p ;请将脚本部署到无空格目录(如 C:\jw\backup)" }
}

# 1. 落位脚本与密码文件
New-Item -ItemType Directory -Force -Path $BackupRoot | Out-Null
$ScriptHere = Split-Path -Parent $PSCommandPath
Copy-Item (Join-Path $ScriptHere "backup.ps1") $BackupScript -Force

$PasswordFile = Join-Path $BackupRoot "db.password"
if (-not (Test-Path $PasswordFile)) {
  $sec = Read-Host "请输入数据库账号(jw)的密码" -AsSecureString
  $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
  try   { $plain = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
  if (-not $plain) { throw "密码为空,未注册任务" }
  Set-Content -Path $PasswordFile -Value $plain -NoNewline -Encoding ASCII
  # ACL 收紧: 禁继承,仅 SYSTEM 与 Administrators 可读
  icacls $PasswordFile /inheritance:r /grant "SYSTEM:R" /grant "Administrators:R" | Out-Null
  Write-Host "密码文件已写入: $PasswordFile (仅 SYSTEM/Administrators 可读)"
} else {
  Write-Host "密码文件已存在,沿用: $PasswordFile"
}

# 2. 注册计划任务(SYSTEM 账户,无交互依赖)
$tr = "powershell.exe -NoProfile -ExecutionPolicy Bypass -File $BackupScript -DbName jw_prod -DbUser $DbUser -BackupRoot $BackupRoot -OffsiteRoot $OffsiteRoot -PasswordFile $PasswordFile"
schtasks /Create /F /TN $TaskName /SC DAILY /ST $Time /RU SYSTEM /TR "$tr"
if ($LASTEXITCODE -ne 0) { throw "schtasks 注册失败,退出码 $LASTEXITCODE" }

# 3. 验证注册结果
schtasks /Query /TN $TaskName
Write-Host ""
Write-Host "每日备份任务已注册: $TaskName (每日 $Time,SYSTEM 账户)"
Write-Host "手动触发验证: schtasks /Run /TN $TaskName"
Write-Host "执行日志: $BackupRoot\logs\backup-YYYYMM.log"
