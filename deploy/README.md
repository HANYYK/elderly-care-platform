# 颐邻云 · 部署与运维说明

> 本目录用于沉淀生产环境实际使用的配置与运维脚本。**任何真实密码、JWT 密钥、证书私钥都不得提交到仓库**。

## 1. 目录说明

| 路径 | 说明 |
| --- | --- |
| `nginx/elderly-care.prod.conf` | 线上 `/etc/nginx/sites-available/elderly-care.conf` 的脱敏快照（含 Certbot 生成的 HTTPS 配置） |
| `nginx/elderly-care.conf` | 早期仅 HTTP 的初始参考配置（保留作对照） |
| `systemd/elderly-care.service` | 线上 `/etc/systemd/system/elderly-care.service` 快照 |
| `backend.env.example` | 后端生产环境变量模板（真实 `.env` 位于 `/opt/elderly-care/backend/.env`，权限 600） |
| `backup/backup-elderly-care.sh` | MySQL + uploads 备份脚本（默认保留 14 天） |
| `portal/index.html` | 统一登录门户静态页 |

## 2. 线上部署结构（截至 2026-12-17）

- 域名：`truse.cn`（统一门户）以及角色子域 `admin.truse.cn`、`staff.truse.cn`、`elder.truse.cn`、`family.truse.cn`、`worker.truse.cn`。
- Nginx：`/etc/nginx/sites-available/elderly-care.conf`（软链至 `sites-enabled`），HTTPS 由 Certbot 签发并自动续期；静态目录 `/opt/elderly-care/web/{admin,mobile,index.html}`。
- 后端：`/opt/elderly-care/backend/elderly-care-server.jar`，由 `elderly-care.service` 以 `-Xms192m -Xmx384m` 托管运行，仅监听 `127.0.0.1:8080`。
- 数据库：本机 MySQL 8，仅监听 `127.0.0.1:3306`；库名 `elderly_care_db`。
- 上传目录：`/opt/elderly-care/uploads`。
- 运行日志：`/opt/elderly-care/logs/backend.log`。
- 健康检查：`curl -s http://127.0.0.1:8080/api/v1/health`（经 Nginx 为 `/api/v1/health`）。

## 3. 部署 / 更新步骤

1. 构建后端：`cd backend/elderly-care-server && mvn clean package -DskipTests`，产物 `target/elderly-care-server-0.1.0-SNAPSHOT.jar`。
2. 构建前端：分别执行 `npm ci && npm run build`（`frontend/admin-web`、`frontend/mobile-web`）。
3. 上传产物到服务器对应目录（建议先备份旧 jar 与旧静态目录，再原子替换）。
4. 若涉及数据库变更：按 `database/migration/README.md` 顺序执行未应用的迁移脚本；新库直接导入 `database/schema.sql` 与 `database/init-data.sql`。
5. 重启后端：`systemctl restart elderly-care.service && systemctl status elderly-care.service --no-pager`。
6. 校验：`curl -fsS http://127.0.0.1:8080/api/v1/health`、`nginx -t && systemctl reload nginx`。

> 首次安装 /etc/nginx 与 systemd unit 时，分别复制 `nginx/elderly-care.prod.conf`、`systemd/elderly-care.service` 到目标路径，并按实际域名与证书路径检查；证书续期由 Certbot 管理。

## 4. 备份与恢复

### 安装定时备份（服务器 root 执行一次）

```bash
install -m 700 /opt/elderly-care/scripts/backup-elderly-care.sh /usr/local/sbin/elderly-care-backup
cat >/etc/cron.d/elderly-care-backup <<'EOF'
30 3 * * * root /usr/local/sbin/elderly-care-backup >> /var/log/elderly-care-backup.log 2>&1
EOF
chmod 644 /etc/cron.d/elderly-care-backup
/usr/local/sbin/elderly-care-backup
```

- 备份落盘位置：`/opt/elderly-care/backups/db/*.sql.gz`、`/opt/elderly-care/backups/uploads/*.tar.gz`，附 `checksums_*.sha256`，默认保留 14 天。
- 建议将 `/opt/elderly-care/backups` 定期同步到阿里云 OSS / 另一台机器，避免单机磁盘故障导致备份与数据一起丢失。

### 恢复数据库

```bash
gunzip -c /opt/elderly-care/backups/db/elderly_care_db_YYYYMMDD_HHMMSS.sql.gz | mysql -uroot elderly_care_db
```

### 恢复上传目录

```bash
tar -C /opt/elderly-care -xzf /opt/elderly-care/backups/uploads/uploads_YYYYMMDD_HHMMSS.tar.gz
```

## 5. 已知待办（运维侧）

- [ ] 将生产 `.env` 纳入密钥管理，不落仓库；定期轮换数据库密码与 `JWT_SECRET`。
- [ ] 公网部署前修改/禁用内置演示账号默认口令（`Yilin@2026`）。
- [ ] SSH 仅保留密钥登录，关闭密码登录；启用 ufw 与 fail2ban。
- [ ] 备份异地同步与周期性恢复演练。
- [ ] Docker / Compose 编排与 CI/CD 流水线仍为待实现项。
