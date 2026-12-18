#!/usr/bin/env bash
# =============================================================================
# 颐邻云 · 数据库与上传目录备份脚本
# 用法：root 在服务器执行 ./backup-elderly-care.sh
# 依赖：mysqldump、gzip、tar、sha256sum、find；数据库连接参数复用后端 .env
# 产出：${BACKUP_ROOT}/db/*.sql.gz、${BACKUP_ROOT}/uploads/*.tar.gz、checksums_*.sha256
# =============================================================================
set -Eeuo pipefail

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

DB_FILE="${BACKUP_ROOT}/db/${DB_NAME}_${STAMP}.sql.gz"
UPLOAD_FILE="${BACKUP_ROOT}/uploads/uploads_${STAMP}.tar.gz"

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
    "${DB_NAME}" | gzip -9 > "${DB_FILE}"
unset MYSQL_PWD

if [[ -d "${UPLOAD_DIR}" ]]; then
    tar -C "$(dirname "${UPLOAD_DIR}")" -czf "${UPLOAD_FILE}" "$(basename "${UPLOAD_DIR}")"
else
    echo "[backup] 上传目录不存在，跳过：${UPLOAD_DIR}" >&2
fi

(
    cd "${BACKUP_ROOT}"
    sha256sum "db/$(basename "${DB_FILE}")" > "checksums_${STAMP}.sha256"
    if [[ -f "${UPLOAD_FILE}" ]]; then
        sha256sum "uploads/$(basename "${UPLOAD_FILE}")" >> "checksums_${STAMP}.sha256"
    fi
)

# 清理超过保留期的备份（默认 14 天）
find "${BACKUP_ROOT}/db" -type f -name '*.sql.gz' -mtime +"${RETENTION_DAYS}" -delete
find "${BACKUP_ROOT}/uploads" -type f -name '*.tar.gz' -mtime +"${RETENTION_DAYS}" -delete
find "${BACKUP_ROOT}" -maxdepth 1 -type f -name 'checksums_*.sha256' -mtime +"${RETENTION_DAYS}" -delete

echo "[backup] 完成：$(basename "${DB_FILE}") ($(du -h "${DB_FILE}" | cut -f1))"
if [[ -f "${UPLOAD_FILE}" ]]; then
    echo "[backup] 完成：$(basename "${UPLOAD_FILE}") ($(du -h "${UPLOAD_FILE}" | cut -f1))"
fi
