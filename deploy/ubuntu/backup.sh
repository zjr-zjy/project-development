# deploy/ubuntu/backup.sh — LE-03(角色 E) 每日数据库备份脚本
# 依据分工 E 6.6(5) 与 NFR-R-05:每日自动备份、保留 30 天、异地存放。
# mysqldump 逻辑备份(InnoDB 一致性快照) -> gzip 压缩 -> 异地复制 -> 按 RETAIN_DAYS 清理。
# 密码复用 LE-02 约定的 /opt/jw/jw.env(chmod 600,不提交明文),经 MYSQL_PWD 注入不进命令行。
# 注册每日任务(见 docs/备份与恢复方案.md 第 5 节):
#   echo '0 2 * * * root /opt/jw/backup/backup.sh >> /var/log/jw-backup.log 2>&1' > /etc/cron.d/jw-backup
# 手动触发: sudo /opt/jw/backup/backup.sh
set -euo pipefail

DB_NAME="${DB_NAME:-jw_prod}"
ENV_FILE="${ENV_FILE:-/opt/jw/jw.env}"          # 提供 DB_USERNAME / DB_PASSWORD
BACKUP_ROOT="${BACKUP_ROOT:-/var/backups/jw}"   # 本地备份目录
OFFSITE_ROOT="${OFFSITE_ROOT:?必须配置异地目录(另一块盘/网络挂载),NFR-R-05}"  # 如 /mnt/nas/jw-backup
RETAIN_DAYS="${RETAIN_DAYS:-30}"
STAMP="$(date +%Y%m%d)"

# shellcheck source=/dev/null
source "$ENV_FILE"
if [ -z "${DB_USERNAME:-}" ] || [ -z "${DB_PASSWORD:-}" ]; then
  echo "$(date '+%F %T') [ERROR] jw.env 缺少 DB_USERNAME/DB_PASSWORD" >&2
  exit 2
fi

log() { echo "$(date '+%F %T') [$1] $2"; }
mkdir -p "$BACKUP_ROOT" "$OFFSITE_ROOT"

# 1. 导出(--single-transaction 保证 InnoDB 一致性,不锁业务表)
SQL="$BACKUP_ROOT/${DB_NAME}-${STAMP}.sql"
log INFO "备份开始: 库=$DB_NAME 本地=$BACKUP_ROOT 异地=$OFFSITE_ROOT 保留=$RETAIN_DAYS 天"
mysqldump --user="$DB_USERNAME" --single-transaction --routines --triggers --events --no-tablespaces \
  --set-gtid-purged=OFF --default-character-set=utf8mb4 "$DB_NAME" > "$SQL"

# 2. 完整性校验 + 压缩(同日重跑覆盖,幂等)
if ! grep -q "Dump completed" "$SQL"; then
  log ERROR "导出文件缺 Dump completed 结尾,疑似中断: $SQL"
  exit 1
fi
gzip -f "$SQL"                                   # 产物: $SQL.gz
log INFO "导出+压缩完成: $(basename "$SQL").gz ($(du -h "$SQL.gz" | cut -f1))"

# 3. 异地存放(NFR-R-05)
cp -f "$SQL.gz" "$OFFSITE_ROOT/"
log INFO "异地复制完成: $OFFSITE_ROOT/$(basename "$SQL.gz")"

# 4. 按保留天数清理本地与异地过期备份
EXPIRED=$(find "$BACKUP_ROOT" "$OFFSITE_ROOT" -name "${DB_NAME}-*.sql.gz" -mtime "+$RETAIN_DAYS" 2>/dev/null || true)
if [ -n "$EXPIRED" ]; then
  echo "$EXPIRED" | xargs rm -f --
  log INFO "清理过期备份: $(echo "$EXPIRED" | wc -l) 个文件"
else
  log INFO "无过期备份需清理"
fi

log INFO "备份成功"
