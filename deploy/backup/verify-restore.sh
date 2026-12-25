#!/usr/bin/env bash
# Run on the isolated recovery host. No MySQL connection to the serving instance.
set -Eeuo pipefail
umask 077
: "${AGE_IDENTITY:?缺少恢复私钥路径}"
: "${BACKUP_ROOT:?缺少备份目录}"
: "${DB_NAME:?缺少数据库名称}"
stamp="${1:?请指定时间戳}"
[[ "$stamp" =~ ^[0-9]{8}_[0-9]{6}$ && "$DB_NAME" =~ ^[a-zA-Z0-9_]+$ ]]
cd "$BACKUP_ROOT"
sha256sum -c "encrypted_${stamp}.sha256"
container="yilin-restore-${stamp}-$$"
docker run --rm -d --name "$container" --network none -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -e MYSQL_DATABASE=restore_test mysql:8.0 >/dev/null
trap 'docker stop "$container" >/dev/null' EXIT
for i in {1..90}; do
  docker exec "$container" mysqladmin -h127.0.0.1 ping --silent >/dev/null 2>&1 && break
  sleep 1
done
age -d -i "$AGE_IDENTITY" "db/${DB_NAME}_${stamp}.sql.gz.age" | gzip -dc | docker exec -i "$container" mysql restore_test
age -d -i "$AGE_IDENTITY" "uploads/uploads_${stamp}.tar.gz.age" | tar -tzf - | wc -l
docker exec "$container" mysql restore_test -e 'SELECT COUNT(*) AS orders_restored FROM service_order; SELECT COUNT(*) AS elders_restored FROM elder_profile; SELECT COUNT(*) AS files_registered FROM sys_file_upload;'
