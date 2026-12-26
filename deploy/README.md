# 安颐云 · 部署与运维说明

> **升级必读** 当前数据库版本为 V18。新库先运行 schema.sql、init-data.sql，再依次运行 database/migration 下 V10 至 V18。旧库先备份，按实际版本仅执行尚未应用的脚本，每个脚本执行一次。脚本使用 elderly_care_db，执行前确认实例和库名。不要在有业务数据的库重跑初始化脚本。下文旧版初始化和 V9 基线说明仅供参考。



> 本目录用于沉淀生产环境实际使用的配置与运维脚本。**任何真实密码、JWT 密钥、证书私钥都不得提交到仓库**。

## 1. 目录说明

| 路径 | 说明 |
| --- | --- |
| `nginx/elderly-care.prod.conf` | 线上 `/etc/nginx/sites-available/elderly-care.conf` 的脱敏快照（含 Certbot 生成的 HTTPS 配置） |
| `nginx/elderly-care.conf` | 早期仅 HTTP 的初始参考配置（保留作对照） |
| `systemd/elderly-care.service` | 线上 `/etc/systemd/system/elderly-care.service` 快照 |
| `backend.env.example` | 后端生产环境变量模板（真实 `.env` 位于 `/opt/elderly-care/backend/.env`，权限 600） |
| `backup/backup-elderly-care.sh` | MySQL + uploads 备份脚本（默认保留 14 天） |
| `portal/index.html` | 身份选择页，点击后前往对应子域名登录 |

## 2. 线上部署结构（截至 2026-12-17）

- 域名：`truse.cn`（统一门户）以及角色子域 `admin.truse.cn`、`staff.truse.cn`、`elder.truse.cn`、`family.truse.cn`、`worker.truse.cn`。
- Nginx：`/etc/nginx/sites-available/elderly-care.conf`（软链至 `sites-enabled`），HTTPS 由 Certbot 签发并自动续期；静态目录 `/opt/elderly-care/web/{admin,mobile,index.html}`。
- 后端：`/opt/elderly-care/backend/elderly-care-server.jar`，由 `elderly-care.service` 以 `-Xms192m -Xmx384m` 托管运行，仅监听 `127.0.0.1:8080`。
- 数据库：本机 MySQL 8，仅监听 `127.0.0.1:3306`；库名 `elderly_care_db`。
- 上传目录：`/opt/elderly-care/uploads`。
- 运行日志：`/opt/elderly-care/logs/backend.log`。
- 健康检查：`curl -s http://127.0.0.1:8080/api/v1/health`（经 Nginx 为 `/api/v1/health`）。

## 3. 部署 / 更新步骤

仅更新身份选择页时，备份服务器上的 `/opt/elderly-care/web/index.html`，再用 `deploy/portal/index.html` 替换即可，无需构建前端或重启后端。

1. 构建后端：`cd backend/elderly-care-server && mvn clean package -DskipTests`，产物 `target/elderly-care-server-0.1.0-SNAPSHOT.jar`。
2. 构建前端：分别执行 `npm ci && npm run build`（`frontend/admin-web`、`frontend/mobile-web`）。
3. 上传产物到服务器对应目录（建议先备份旧 jar 与旧静态目录，再原子替换）。
4. 若涉及数据库变更：按 `database/migration/README.md` 顺序执行未应用的迁移脚本；新库直接导入 `database/schema.sql` 与 `database/init-data.sql`。
5. 重启后端：`systemctl restart elderly-care.service && systemctl status elderly-care.service --no-pager`。
6. 校验：`curl -fsS http://127.0.0.1:8080/api/v1/health`、`nginx -t && systemctl reload nginx`。

> 首次安装 /etc/nginx 与 systemd unit 时，分别复制 `nginx/elderly-care.prod.conf`、`systemd/elderly-care.service` 到目标路径，并按实际域名与证书路径检查；证书续期由 Certbot 管理。

## 4. 备份与恢复

### 新版加密备份

先安装 age，在恢复机运行 `age-keygen -o recovery.key`，妥善保管私钥，仅将公钥以 `AGE_RECIPIENT=age1...` 加入服务端 .env。新备份为 .sql.gz.age 和 .tar.gz.age，校验文件为 encrypted_时间戳.sha256。密钥缺失时任务失败，不回退明文。恢复演练在装有 Docker 与 age 的隔离机器设置 BACKUP_ROOT、DB_NAME、AGE_IDENTITY 后运行 `bash deploy/backup/verify-restore.sh 20261222_030000`。脚本在临时容器内恢复数据库、统计行数并检查图片归档可读取性。

### 安装定时备份（服务器 root 执行一次）

```bash
install -m 700 /opt/elderly-care/scripts/backup-elderly-care.sh /usr/local/sbin/elderly-care-backup
cat >/etc/cron.d/elderly-care-backup <<'EOF'
0 3 * * * root /usr/local/sbin/elderly-care-backup >> /var/log/elderly-care-backup.log 2>&1
EOF
chmod 644 /etc/cron.d/elderly-care-backup
/usr/local/sbin/elderly-care-backup
```

### 旧版未加密归档兼容说明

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

## 5. 多账号联调与答辩演示入口

同机多窗口联调或答辩演示时，可通过独立子域名隔离浏览器本地会话（避免不同角色覆盖同一 `localStorage` 登录态），均走标准 80/443 端口：

| 入口子域名 | 适用角色 | 示例演示账号 |
| --- | --- | --- |
| `admin.truse.cn` | 区域管理员（PC 管理端） | `admin` |
| `staff.truse.cn` | 社区调度员（PC 管理端） | `staff01` |
| `elder.truse.cn` | 老年用户（移动端大字版） | `elder01` |
| `family.truse.cn` | 家属用户（移动端标准版） | `family01` |
| `worker.truse.cn` | 上门服务人员（移动端） | `worker01` |

## 6. 已知待办（运维侧）

- [ ] 将生产 `.env` 纳入密钥管理，不落仓库；定期轮换数据库密码与 `JWT_SECRET`。
- [ ] 公网部署前修改/禁用内置演示账号默认口令（`Yilin@2026`）。
- [ ] SSH 仅保留密钥登录，关闭密码登录；启用 ufw 与 fail2ban。
- [ ] 备份异地同步与周期性恢复演练。
- [ ] Docker / Compose 编排与 CI/CD 流水线仍为待实现项。
