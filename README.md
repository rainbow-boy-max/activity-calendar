# 活动日历 · 全栈活动报名与运营管理平台

> 一个面向社群、机构与主办方的一体化活动发布、在线报名、资料分发、凭证收集审核与运营管理平台。
> C 端移动优先（Vue 3），B 端管理后台功能完整，后端基于 Spring Boot 3 + PostgreSQL，全面采用国密 SM2/SM4 字段级加密与防篡改审计设计。

<p align="center"><b>作者：<a href="https://github.com/rainbow-boy-max">rainbow-boy-max</a></b> · 源码公开 · 商用与再分发需获得授权（详见 <a href="./LICENSE">LICENSE</a>）</p>

---

## 目录

- [功能特性](#功能特性)
- [技术栈与架构](#技术栈与架构)
- [安全与隐私设计](#安全与隐私设计)
- [快速开始（Docker 一键部署）](#快速开始docker-一键部署)
- [首次创建管理员](#首次创建管理员)
- [环境变量说明](#环境变量说明)
- [本地开发与前端构建](#本地开发与前端构建)
- [目录结构](#目录结构)
- [开源许可与商业授权](#开源许可与商业授权)

---

## 功能特性

### 用户端（web-c，移动优先）

- **活动广场**：活动卡片流、多级活动分类筛选（最多三级）、关键词与状态筛选、实时倒计时（报名未开始 / 报名中-距报名截止 / 报名已截止待开始 / 活动进行中 / 场间休息 / 已结束）、实时名额进度条。
- **活动详情与报名**：
  - 报名与账号绑定：先登录/注册后报名，报名记录自动归属账号；「我的报名」可随时查看、修改、取消。
  - 表单字段动态渲染：文本、多行文本、数字、单选、多选、下拉、日期、时间、手机号、身份证、图片/视频/附件上传。
  - 手机号自动预填：读取账号绑定手机号默认填入，可修改；邮箱注册账号留空手填。
  - 报名协议强制阅读：每次报名都必须弹出《报名注意事项》阅读到底并确认，不能跳过。
  - 站点专属活动：按账号绑定的外部站点自动匹配准入资格。
  - 名额实时扣减（事务行锁，防超卖），支持同一账号参与次数限制（按用户唯一 ID 统计，支持累计或每期）。
- **多文件媒体上传**：图片/视频/附件支持多选上传、逐个预览与移除；单字段可限制最多/最少数量、允许的文件后缀白名单（多选）、单个文件大小上限（1–20MB），前后端双重校验。
- **周期活动**：单场持续时长 D + 场间休息时长 R 的周期模型，自动计算整场区间内最多可完整进行 N 期，支持「全周期统一报名」或「每期独立截止（开场前自动截止，可报下一期）」，场间休息自动展示「距下期开始」。
- **专属资料**：报名成功后自动解锁活动绑定的报名专属富文文档（每活动最多 5 篇），无需取回码。
- **活动凭证**：报名成功（或审核通过）后按配置的时间窗口提交凭证（文字/图片/视频/附件），支持材料多文件上传、重新提交与审核状态查看。
- **个人中心**：账号信息、站点绑定、修改登录密码（实时强度条 + 确认新密码）、我的报名、分享海报。
- **分享海报**：一键生成 1080×1620 手机海报（头图、标题、摘要、报名/活动时间、活动直达二维码、品牌落款），支持保存图片、系统分享与复制链接；二维码链接直达活动详情深链（`#activity=活动编码`）。
- **协议与政策**：登录/注册强制勾选《用户服务协议》《隐私政策》，首次阅读后按协议版本记忆（协议更新后需重新阅读）；均支持点开全文弹窗阅读到底确认。

### 管理后台（web-admin）

- **工作台概览**：KPI 卡片、近 14 天报名趋势柱状图、活动状态与类型分布、即将完结提醒。
- **活动管理**：
  - 按优先级 6 分组：即将完结（<7 天，越近越前）/ 正在进行的 / 还未开始的 / 已完成的 / 已下架 / 草稿箱；支持分类胶囊、状态筛选、搜索。
  - 报名与活动时间分离：报名开始/截止、活动开始/结束独立配置，支持活动进行中继续报名（报名开始 ≤ 报名截止 ≤ 活动结束）；所有时间精确到秒。
  - 活动状态与倒计时统一推导：报名未开始 / 报名中 / 报名已截止待开始 / 进行中 / 场间休息 / 已结束。
  - 周期活动参数化：单场持续 D + 场间休息 R，实时测算最多完整周期数与各期起止预览。
  - 凭证规则：提交时间窗口（报名后至活动结束 / 仅正式活动时间内）+ 须报名审核通过后才可提交。
  - 封面头图、富文本详情、报名表单绑定、专属文档绑定（最多 5 篇）、站点范围（公开/站点专属）。
  - 软删除保护：进行中的已发布活动需先下架才能删除，删除后清理关联绑定并保留审计记录。
- **报名管理**：卡片式列表（手机友好）、状态胶囊（全部/待审核/已通过/已驳回/已取消）、按活动筛选、通过/驳回审核、查看明文需二次验证登录口令并写审计日志。
- **表单库管理（可视化表单设计器）**：
  - 拖拽式字段组件库：单行/多行文本、数字、单选、下拉、日期、时间、姓名/手机号/身份证（敏感级）、图片材料、视频材料、附件材料。
  - 报名表单与凭证表单统一共享，一个表单可绑定多个活动，一处修改全局同步。
  - 媒体字段可配置：**最多上传数量（1–9）、最少上传数量（0–9）、单文件大小上限（MB，1–20）、允许的文件后缀多选器**（按类型给出常用后缀 + 自定义后缀）。
- **专属文档库**：富文本文档管理（支持粘贴/上传图片）、文档三级分类、按活动绑定（单活动上限 5 篇）、可绑定活动批量设置。
- **活动凭证审核**：按状态/活动筛选、多文件凭证逐条查看、通过/驳回并填写驳回原因。
- **活动分类 / 文档分类管理**：弹窗式三级分类树维护（新增一级、加子类、改名、升为一级、删除）。
- **用户与站点**：C 端注册用户列表（掩码）、启用/停用、外部站点管理（绑定指引、启用/停用、已绑定人数）、用户注册附加字段可视化配置。
- **协议政策管理**：在线编辑《用户服务协议》《隐私政策》《报名注意事项》标题与富文本正文，保存即版本号 +1 并写审计，C 端实时生效且按版本要求重新阅读。
- **消息与验证**：SMTP 邮件、阿里云短信通道配置、测试发送、模拟发送模式（mockCode 便于联调）、验证码开关、6 套预置消息模板（注册/登录/找回密码 × 邮件/短信）。
- **登录态设置**：C 端与管理端登录有效期独立配置（默认 24 小时 / 6 小时），支持登录态持久化与令牌吊销/版本控制。
- **导出与审批**：脱敏导出直接下载；明文导出走双人复核审批流程。
- **存储与 OSS**：本地存储或 S3 兼容对象存储（MinIO/OSS）配置与测试上传。
- **安全审计日志**：基于防篡改审计表（仅追加、哈希链）的业务操作、审核、配置、登录安全记录查询，支持关键词搜索；另有独立审计角色查看全量安全审计。
- **超级管理员角色**：`SUPER_ADMIN` 覆盖全部后台常规业务与审核权限（仍受等保三权分立禁止项约束：不可物理删除用户、不可删除审计、明文导出必须双人复核等）。

---

## 技术栈与架构

| 层次 | 技术 |
|---|---|
| 后端 | Java 17 · Spring Boot 3.3 · Spring JDBC · Flyway · HikariCP |
| 数据库 | PostgreSQL 16（主存储、审计、令牌版本与吊销、媒体索引） |
| 前后端加密 | 国密 SM2（前端 sm-crypto，报名敏感字段加密传输）· SM4 字段级加密存储 · Argon2id 口令哈希 · TOTP 双因子 · JWT（HS256） |
| 前端（C 端/后台） | Vue 3（runtime-only，全部 `h()` 渲染函数，兼容严格 CSP）· esbuild 打包（内容哈希产物）· DOMPurify · qrcode-generator（海报二维码，MIT） |
| 网关 | Nginx（严格 CSP、安全响应头、SPA fallback、API 反向代理） |
| 部署 | Docker / Docker Compose（多阶段构建，一条命令从源码起全栈） |

**模块划分（backend）**

```
ac-common   通用响应/错误码/脱敏器    ac-crypto   国密 SM2/SM4/Argon2id/KEK
ac-audit    防篡改审计哈希链           ac-security 认证鉴权/权限矩阵/JWT/访问策略
ac-storage  OSS 适配                  ac-form     动态表单 Schema 校验
ac-domain   领域模型/活动周期/答案校验   ac-admin-api  后台 API（8080，含 Flyway 迁移）
ac-client-api C 端 API（8081）
```

---

## 安全与隐私设计

- **敏感字段加密**：报名表单中的手机号/姓名/身份证等敏感字段在浏览器端用 SM2 公钥加密传输；服务端用 SM4-GCM 字段级加密落库并维护盲索引用于精确检索；后台列表默认掩码，查看明文需验证当前登录口令并填写用途，全程写入防篡改审计日志。
- **口令安全**：Argon2id 哈希（不存明文）；注册/改密强制密码强度（≥8 位，大写/小写/数字/特殊符号至少 3 类）；登录失败锁定。
- **双因子**：后台管理员登录支持 TOTP 双因子；初始管理员通过一次性 bootstrap 创建并绑定 TOTP。
- **严格 CSP**：`default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: https:` 等安全响应头由 Nginx 统一注入；前端不使用 eval/内联脚本。
- **权限隔离**：三权分立权限矩阵（`SYS_ADMIN / SEC_ADMIN / AUD_ADMIN / ACT_EDITOR / REG_REVIEWER / DATA_ANALYST / SUPER_ADMIN`），默认拒绝；后台写操作要求自定义请求头 `X-AC-Admin` 与 Origin 校验；管理端与 C 端令牌受众隔离。
- **登录态持久化**：令牌版本与吊销记录写数据库，服务重启不失效；支持自定义登录有效期。
- **审计防篡改**：审计表仅追加 + 行级哈希链，数据库层触发器保护，记录操作人、角色、动作、对象、结果与 IP。
- **富文本安全**：前端 DOMPurify + 后端 jsoup 白名单清洗双重防护。

---

## 快速开始（Docker 一键部署）

> 需要：Docker 20.10+、Docker Compose v2、可用内存 ≥ 2GB。首次构建会拉取 Maven/Node/Postgres/Nginx 基础镜像，请确保能访问 Docker 镜像源（可按需给 Docker 配置镜像加速）。

```bash
# 1. 获取源码
git clone https://github.com/rainbow-boy-max/activity-calendar.git
cd activity-calendar

# 2. 生成环境变量（必填密钥请替换为随机值）
cp .env.example .env
#   openssl rand -base64 32   -> 填入 AC_KEK_B64
#   openssl rand -base64 48   -> 填入 AC_JWT_SECRET
# 同时修改 DB_PASS 为强口令；如通过域名访问，将 AC_ALLOWED_ORIGIN 改为你的站点地址
vi .env

# 3. 构建并启动全部容器（数据库迁移由 ac-admin-api 启动时自动执行）
docker compose up -d --build

# 4. 等待服务就绪（后端冷启动约 30–90 秒）
docker compose ps
curl -fsS http://localhost:8080/api/c/policies > /dev/null && echo "C端 API 就绪"
```

启动完成后：

- **C 端用户页面**：`http://localhost:8080/`
- **管理后台**：`http://localhost:8080/admin/`

> 部署细节、升级流程、数据卷备份与排障见 [DEPLOY.md](./DEPLOY.md)。

---

## 首次创建管理员

系统不预置任何默认账号（以免弱口令风险）。数据库迁移完成后，在首次使用前调用一次 **bootstrap** 接口创建初始超级管理员（仅当系统无任何启用管理员时可调用一次）：

```bash
curl -sS -X POST http://localhost:8080/api/b/auth/bootstrap \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"请替换为你的强口令#2026"}'
```

返回值中的 `totpSecretOnce` 为 TOTP 双因子密钥（Base32），请立即添加到 Google Authenticator / Microsoft Authenticator 等验证器，然后访问 `/admin/` 使用「用户名 + 口令 + 6 位动态码」登录后台。

> 说明：数据库脚本 `V14__super_admin_role.sql` 会给用户名 `admin` 的账号授予 `SUPER_ADMIN` 角色以拥有全部业务与审核权限。如果你创建管理员时用了其他用户名，可在库里补一条授权：
> `INSERT INTO sys_user_role(user_id, role_id) SELECT u.id, r.id FROM sys_user u JOIN sys_role r ON r.code='SUPER_ADMIN' WHERE u.username='你的用户名' ON CONFLICT DO NOTHING;`

---

## 环境变量说明

| 变量 | 必填 | 说明 |
|---|---|---|
| `DB_NAME` | 否 | PostgreSQL 数据库名，默认 `acdb` |
| `DB_USER` | 否 | 数据库用户，默认 `ac` |
| `DB_PASS` | **是** | 数据库密码（请用强口令） |
| `AC_KEK_B64` | **是** | 字段级加密主密钥：32 字节随机数的 Base64（`openssl rand -base64 32`）。**上线后不可更改**（改了旧数据无法解密） |
| `AC_JWT_SECRET` | **是** | JWT 签名密钥：≥32 字节随机数的 Base64（`openssl rand -base64 48`） |
| `AC_ALLOWED_ORIGIN` | 否 | 允许的后台写操作 Origin（如 `https://activity.example.com`），本地默认 `http://localhost:8080` |
| `WEB_PORT` | 否 | 宿主机映射端口，默认 `8080` |

其他运行期配置（SMTP 邮箱、阿里云短信、OSS 对象存储、登录态时长、协议政策、消息模板等）均在管理后台对应菜单中配置并加密存储，无需改代码。

---

## 本地开发与前端构建

**后端（需要 JDK 17 + Maven 3.9）**

```bash
cd backend
mvn clean package            # 编译并运行单元测试（含权限矩阵、脱敏、周期模型等）
# 启动（需 PostgreSQL；可用 docker compose up -d postgres 先起库）
java -jar ac-admin-api/target/ac-admin-api.jar
java -jar ac-client-api/target/ac-client-api.jar
```

**前端（需要 Node 20+）**

```bash
cd web-c     && npm ci && npm run build   # 产物在 web-c/dist（app.<hash>.js / style.<hash>.css）
cd web-admin && npm ci && npm run build   # 产物在 web-admin/dist
```

> 前端均为 Vue 3 runtime-only + `h()` 渲染函数 + esbuild 打包为内容哈希文件，不使用模板编译字符串，兼容严格 CSP。构建产物可直接由 Nginx 托管（部署镜像会自动完成）。

---

## 目录结构

```
activity-calendar/
├── backend/                  # Spring Boot 多模块后端（9 模块）
│   ├── ac-common/  ac-crypto/  ac-audit/  ac-storage/  ac-security/
│   ├── ac-form/    ac-domain/  ac-admin-api/  ac-client-api/
│   └── pom.xml
├── web-c/                    # C 端用户前端（Vue 3 + esbuild；poster.js 分享海报，qrcode.js 二维码）
├── web-admin/                # 管理后台前端（Vue 3 + esbuild；含可视化表单设计器）
├── deploy/
│   ├── Dockerfile.admin      # 后台 API 多阶段构建
│   ├── Dockerfile.client     # C端 API 多阶段构建
│   ├── Dockerfile.web        # 前端 + Nginx 多阶段构建
│   └── nginx/                # Nginx 配置与安全响应头（CSP 等）
├── docker-compose.yml        # 全栈一键编排（postgres + admin-api + client-api + web）
├── .env.example              # 环境变量模板
├── DEPLOY.md                 # Docker 部署与运维手册
├── LICENSE                   # 源码公开许可（商用/再分发需授权）
└── README.md
```

---

## 开源许可与商业授权

本项目采用 **源码公开 + 商用/再分发需授权** 的许可协议（详见 [LICENSE](./LICENSE)）：

- **免费允许**：学习、研究、个人非商业使用、非商业内部评估与修改（须保留本协议与版权声明）。
- **须获书面许可**：任何**商业使用**、对外**分发/再发布/转售**，以及将本项目或其衍生作品作为商业产品或托管服务对外提供。
- **联系方式**：通过 GitHub [@rainbow-boy-max](https://github.com/rainbow-boy-max) 联系获取授权。

第三方组件遵循各自原有开源协议（Spring Boot、Vue、esbuild、qrcode-generator 等；其中 `web-c/src/qrcode.js` 为 Kazuhiko Arase 的 MIT 许可实现，保留原始版权声明）。

---

**作者**：rainbow-boy-max · **项目**：活动日历（Activity Calendar） · 源码公开，商用与分发需获授权
