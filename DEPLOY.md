# 部署手册（Docker 快速部署 / 运维 / 升级）

本手册说明如何从源码一条命令启动整套「活动日历」系统，以及常见运维与排障方式。

---

## 1. 架构与容器

`docker compose up -d --build` 会构建并启动 4 个核心容器：

| 服务 | 说明 | 端口（容器内） |
|---|---|---|
| `postgres` | PostgreSQL 16，存储业务数据、审计日志、令牌版本、媒体索引等 | 5432（仅内网） |
| `ac-admin-api` | Spring Boot 管理后台 API（**唯一执行 Flyway 数据库迁移的服务**） | 8080（仅内网） |
| `ac-client-api` | Spring Boot C 端用户 API | 8081（仅内网） |
| `web` | Nginx：托管 C 端（`/`）与管理后台（`/admin/`），并反向代理 `/api/c/`、`/api/b/` 到后端 | 8080（映射到宿主 `WEB_PORT`，默认 8080） |

数据卷：`ac-pg`（数据库）、`ac-media-files`（本地媒体文件，未启用外部 OSS 时）。

---

## 2. 前置准备

- 一台安装 Docker 20.10+ 与 Docker Compose v2 的 Linux / NAS / 云主机（建议 ≥ 2 核 4GB 内存）。
- 若服务器无法直连 Docker Hub，可先配置 Docker 镜像加速（或把三个 `deploy/Dockerfile.*` 的 `FROM` 镜像地址替换为可用的镜像源前缀）。
- 对外开放访问：只需映射 `WEB_PORT`（默认 8080），生产建议前置 HTTPS 反向代理或隧道。

---

## 3. 一键部署步骤

```bash
# 1) 获取源码
git clone https://github.com/rainbow-boy-max/activity-calendar.git
cd activity-calendar

# 2) 配置环境变量
cp .env.example .env
#   - DB_PASS：数据库强口令
#   - AC_KEK_B64：openssl rand -base64 32   （字段加密主密钥，上线后不可更改！）
#   - AC_JWT_SECRET：openssl rand -base64 48（JWT 签名密钥）
#   - AC_ALLOWED_ORIGIN：后台访问地址（浏览器地址栏的 origin，如 http://localhost:8080 或 https://activity.example.com）
vi .env

# 3) 构建并启动（首次构建需拉取 Maven/Node/Postgres/Nginx 镜像，耗时数分钟）
docker compose up -d --build

# 4) 等待后端就绪：ac-admin-api 健康后，ac-client-api 才会启动（compose depends_on healthcheck）
docker compose ps
docker compose logs -f ac-admin-api | tail -50     # 看到 Started AdminApiApplication 即成功
```

启动后：
- C 端页面：`http://<服务器地址>:8080/`
- 管理后台：`http://<服务器地址>:8080/admin/`

> 首次启动时 `ac-admin-api` 会自动执行 Flyway 数据库迁移（V1 → V15），无需手工建表。

---

## 4. 首次创建管理员账号

系统不预置默认账号。用 curl 调用一次 bootstrap（仅当系统没有启用管理员时可成功）：

```bash
curl -sS -X POST http://localhost:8080/api/b/auth/bootstrap \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"请替换为你的强口令#2026"}'
```

- 返回的 `totpSecretOnce` 是 TOTP 双因子密钥（Base32），请立即绑定到验证器 App（Google Authenticator / Microsoft Authenticator / 1Password 等）。
- 登录 `/admin/`：用户名 + 口令 + 验证器 6 位动态码。
- 迁移脚本 `V14` 会为用户名 `admin` 的账号授予 `SUPER_ADMIN` 角色；若用了其他用户名，可补授权：
  ```sql
  INSERT INTO sys_user_role(user_id, role_id)
  SELECT u.id, r.id FROM sys_user u JOIN sys_role r ON r.code='SUPER_ADMIN'
  WHERE u.username='你的用户名' ON CONFLICT DO NOTHING;
  ```

---

## 5. 上线后的常用配置（都在管理后台完成，无需改代码）

| 菜单 | 用途 |
|---|---|
| 登录态设置 | 调整 C 端/管理端登录有效期（默认 24h / 6h） |
| 消息与验证 | 配置 SMTP 发件邮箱、阿里云短信（AccessKey 加密存储）、模拟发送模式、各场景验证码开关、消息模板 |
| 存储与 OSS | 本地存储 或 S3 兼容对象存储（MinIO/阿里云 OSS 等）配置与连通性测试 |
| 协议政策管理 | 编辑《用户服务协议》《隐私政策》《报名注意事项》富文本正文与标题（保存即升版本，C 端立即生效并重新要求阅读） |
| 站点管理 | 维护外部站点（用于站点专属活动的准入绑定） |
| 活动管理 / 表单库 / 凭证 / 文档库 | 日常运营内容维护 |

> **域名与 HTTPS**：`deploy/nginx/ac.conf` 默认监听 8080 且 `server_name _`。生产环境建议在 `web` 容器前再挂一层 HTTPS 反向代理（Nginx/Caddy/云负载均衡或 Cloudflare Tunnel 等），并把 `.env` 中 `AC_ALLOWED_ORIGIN` 设置为浏览器实际访问的 origin（例如 `https://activity.example.com`）。

---

## 6. 日常运维命令

```bash
# 查看状态
docker compose ps
docker compose logs -f --tail=100 ac-admin-api

# 仅重启某个服务
docker compose restart ac-client-api

# 停止（保留数据卷）
docker compose down

# 停止并删除数据卷（清空所有数据，谨慎！）
docker compose down -v

# 数据卷备份（示例，数据卷名带 compose project 前缀）
docker run --rm -v activity-calendar_ac-pg:/pg -v $(pwd):/backup alpine \
  tar czf /backup/ac-pg-$(date +%F).tgz -C /pg .
docker run --rm -v activity-calendar_ac-media-files:/media -v $(pwd):/backup alpine \
  tar czf /backup/ac-media-$(date +%F).tgz -C /media .
```

---

## 7. 升级流程（仅更新代码）

```bash
git pull
# 后端有数据库结构变更时：先只重建并等待 admin-api 完成 Flyway 迁移（迁移由它执行）
docker compose up -d --build ac-admin-api
docker compose ps      # 等 ac-admin-api 变为 healthy
docker compose up -d --build ac-client-api web
```

> 因为 `ac-client-api` 自身不跑 Flyway，升级时建议遵循「先 ac-admin-api 等健康，再更新 ac-client-api/web」的顺序，避免新代码先于数据库迁移运行。

---

## 8. 常见问题排查

| 现象 | 排查与处理 |
|---|---|
| 首次启动后访问 502 / nginx 报上游不可用 | 后端冷启动需要 30–90 秒；`docker compose logs ac-admin-api` 确认出现 `Started AdminApiApplication`，并等待健康检查通过 |
| 页面能打开但接口 502 | 检查 `ac-client-api` 是否已启动；确认 `ac-admin-api` 已 healthy（client 依赖它） |
| 后台登录成功但操作提示 403 | 确认 `.env` 的 `AC_ALLOWED_ORIGIN` 与浏览器地址栏 origin 完全一致（协议+域名+端口） |
| 报表/页面文案是旧版本 | 前端为内容哈希资源，`index.html` 不缓存；如经 CDN/反代，请刷新缓存或强制刷新浏览器 |
| 修改 `AC_KEK_B64` 后旧数据报解密失败 | 主密钥用于字段级加密，**上线后不可更换**；如需轮换请先做数据迁移 |
| 上传文件超过限制 | 默认单文件 ≤ 20MB（Nginx `client_max_body_size 25m` 与 Spring multipart 限制）；字段级上限在表单设计器中配置（1–20MB） |
| 想换数据库密码 | 修改 `.env` 的 `DB_PASS` 后重启 postgres 与两个后端（首次初始化后需同步修改数据库内口令） |

---

## 9. 可选：对象存储 / MinIO

- 默认媒体文件落本地卷 `ac-media-files`，通过 `/api/c/media/item/{id}` 提供访问。
- 需要云存储时：在后台「存储与 OSS」填写 S3 兼容配置（Endpoint / Bucket / AccessKey / SecretKey / 公有访问前缀）并保存，系统会加密保存密钥并可用于媒体上传。

---

## 10. 安全提醒

- 不要把 `.env`、数据库备份、对象存储密钥提交到 Git 仓库。
- 生产请启用 HTTPS 并限制管理后台 `/admin/` 的来源访问。
- 定期备份 `ac-pg` 数据卷与 `ac-media-files` 媒体卷；审计日志表为仅追加设计，请保留至少 180 天。
