#!/usr/bin/env bash
# =============================================================================
# 安颐云 · 数据库与上传目录备份脚本
# 用法：root 在服务器执行 ./backup-elderly-care.sh
# 依赖：age、mysqldump、gzip、tar、sha256sum、find；数据库连接参数复用后端 .env
# 产出：${BACKUP_ROOT}/db/*.sql.gz.age、${BACKUP_ROOT}/uploads/*.tar.gz.age、encrypted_*.sha256
# =============================================================================
set -Eeuo pipefail
umask 077

APP_DIR="${APP_DIR:-/opt/elderly-care}"
ENV_FILE="${ENV_FILE:-${APP_DIR}/backend/.env}"
BACKUP_ROOT="${BACKUP_ROOT:-${APP_DIR}/backups}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"

if [[ ! -f "${ENV_FILE}" ]]; then
    echo "[backup] 缺少环境变量文件：${ENV_FILE}" >&2
    exit 1
fi
if [[ ! "${RETENTION_DAYS}" =~ ^[0-9]+$ ]] || [[ "${RETENTION_DAYS}" -lt 1 ]]; then
    echo "[backup] RETENTION_DAYS 必须为正整数" >&2
    exit 1
fi

STAMP="$(date +%Y%m%d_%H%M%S)"
mkdir -p "${BACKUP_ROOT}/db" "${BACKUP_ROOT}/uploads"
chmod 700 "${BACKUP_ROOT}"

# shellcheck disable=SC1090
set -a
. "${ENV_FILE}"
set +a

UPLOAD_DIR="${UPLOAD_DIR:-${APP_UPLOAD_DIR:-${APP_DIR}/uploads}}"

: "${DB_HOST:?DB_HOST 未配置}"
: "${DB_USERNAME:?DB_USERNAME 未配置}"
: "${DB_PASSWORD:?DB_PASSWORD 未配置}"
: "${DB_NAME:?DB_NAME 未配置}"
DB_PORT="${DB_PORT:-3306}"

# The private identity belongs on the recovery host only.
: "${AGE_RECIPIENT:?请配置备份接收公钥}"
command -v age >/dev/null
[[ -d "$UPLOAD_DIR" ]] || { echo "缺少上传目录" >&2; exit 1; }
[[ "$DB_NAME" =~ ^[A-Za-z0-9_]+$ ]] || exit 1
DB_FILE="${BACKUP_ROOT}/db/${DB_NAME}_${STAMP}.sql.gz.age"
UPLOAD_FILE="${BACKUP_ROOT}/uploads/uploads_${STAMP}.tar.gz.age"
DB_PART="$(mktemp "${BACKUP_ROOT}/db/.partial.XXXXXX")"
FILE_PART="$(mktemp "${BACKUP_ROOT}/uploads/.partial.XXXXXX")"
trap 'rm -f -- "$DB_PART" "$FILE_PART"' EXIT
export MYSQL_PWD="${DB_PASSWORD}"
mysqldump \
    -h "${DB_HOST}" \
    -P "${DB_PORT}" \
    -u "${DB_USERNAME}" \
    --default-character-set=utf8mb4 \
    --single-transaction \
    --quick \
    --routines \
    --triggers \
    --no-tablespaces \
    --set-gtid-purged=OFF \
    "${DB_NAME}" | gzip -9 | age -r "$AGE_RECIPIENT" > "$DB_PART"
unset MYSQL_PWD
tar -C "$UPLOAD_DIR" -czf - . | age -r "$AGE_RECIPIENT" > "$FILE_PART"
[[ -s "$DB_PART" && -s "$FILE_PART" ]]
mv -- "$DB_PART" "$DB_FILE"
mv -- "$FILE_PART" "$UPLOAD_FILE"
(
  cd "$BACKUP_ROOT"
  manifest="encrypted_${STAMP}.sha256"
  sha256sum "db/$(basename "$DB_FILE")" "uploads/$(basename "$UPLOAD_FILE")" > "$manifest.tmp"
  sha256sum -c "$manifest.tmp"
  mv -- "$manifest.tmp" "$manifest"
  find db -type f -name '*.sql.gz.age' -mtime +"$RETENTION_DAYS" -delete
  find uploads -type f -name '*.tar.gz.age' -mtime +"$RETENTION_DAYS" -delete
  find . -maxdepth 1 -type f -name 'encrypted_*.sha256' -mtime +"$RETENTION_DAYS" -delete
)
echo "[backup] 已加密并验证 $STAMP"
