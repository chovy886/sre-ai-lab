# SRE AI Lab · Java 电商（商品模块首轮贯通）

任务：`AIOPS-SHOP-001`（Owner：Agent1）。本阶段在 `applications/shop/` 下交付可运行的 Java 电商最小闭环：运营后台登录并创建、上架商品规格，数据持久化到 MySQL，商城前台展示已上架商品。

## 本阶段范围

| 能力 | 说明 |
| --- | --- |
| 运营后台登录 | Spring Security 会话登录（HttpOnly Cookie + CSRF 双提交令牌）；管理员账号由环境变量注入内存，不落库、不进仓库 |
| 分类管理 | Flyway 初始数据包含 8 个生活品类：数码影音 / 家居生活 / 服饰配件 / 美妆个护 / 食品饮料 / 运动户外 / 母婴玩具 / 图书文创；运营可新增分类 |
| 商品与规格 | 新建、编辑商品与可选图片；多规格（规格名称、SKU 编码、价格、启用状态）；上架 / 下架 |
| 演示商城 | 27 个已上架演示商品、59 个启用规格、8 个品类；分类筛选、图文商品卡片、详情弹层与多规格价格；草稿和已停用规格不展示 |
| 持久化与迁移 | MySQL + Flyway（`V1` 建表、`V2` 初始分类、`V3` 增加商品图片并写入演示目录），应用重启后数据保留 |
| 可观测性基础 | Actuator `/actuator/health`、`/actuator/prometheus`；请求 ID（`X-Request-Id`）响应头与日志 MDC |

本阶段不包含：买家账号、购物车、订单、库存预留、支付、履约、售后、Redis、RabbitMQ、Kubernetes 清单。这些按[电商建设方案](../../docs/COMMERCE_PLAN.md)在后续阶段交付。

## 技术栈

- 后端：Java 21、Spring Boot 3.5.16、Spring Security、Spring Data JPA、Flyway、MySQL 8.x；测试使用 H2（MySQL 兼容模式）+ MockMvc。
- 前端：Vue 3.5、TypeScript 5.9、Vite 8；两个 HTML 入口共用 API 客户端与样式。
- 运行：Docker Compose（MySQL 8.4 + 后端 + Nginx 托管前端并反代 `/api`、`/actuator`）。

## 目录结构

```text
applications/shop/
├── compose.yaml            # mysql + backend + frontend 本机一键启动
├── .env.example            # 本机演示环境变量模板（复制为 .env 使用）
├── backend/                # Spring Boot 后端、Flyway 迁移、测试、Dockerfile
└── frontend/               # Vue 双入口、Nginx、Dockerfile、public/images/products 本地演示图片
```

## 快速开始（Docker Compose）

前置条件：已安装 Docker Engine / Docker Desktop（含 Compose v2）。

```powershell
cd applications/shop
Copy-Item .env.example .env
docker compose up -d --build
docker compose ps
```

启动后访问：

| 入口 | 地址 |
| --- | --- |
| 商城前台 | http://localhost:8088/ |
| 运营后台 | http://localhost:8088/admin.html |
| 后端健康检查 | http://localhost:8080/actuator/health |
| Prometheus 指标 | http://localhost:8080/actuator/prometheus |

管理员账号来自 `.env` 中的 `SHOP_ADMIN_USERNAME` / `SHOP_ADMIN_PASSWORD`（示例值 `admin` / `shop-admin-local-123` 仅用于本机演示，请按需修改；`.env` 已被 `.gitignore` 忽略）。

### 云服务器（单机）验收

在独立节点（如 S4）上同样使用 Compose。`compose.yaml` 已内置容器内存上限（mysql `768m`、backend `768m`、frontend `128m`）、容器日志轮转（单文件 10 MB × 3）与 MySQL 停止宽限期；所有宿主端口默认只绑定 `127.0.0.1`，可直接使用上面的本机快速开始流程。默认回环绑定适合配合 SSH 本地转发：

```powershell
ssh -N -L 18088:127.0.0.1:8088 <SSH_USER>@<SERVER_SSH_ADDRESS>
# 然后打开 http://127.0.0.1:18088/admin.html 与 http://127.0.0.1:18088/
```

如要在受控的临时验收中直接从浏览器访问 S4，可只发布前端入口：在服务器的 `.env` 设置 `SHOP_HTTP_BIND_ADDRESS=0.0.0.0`，在 S4 关联的云安全组添加入方向规则“协议 TCP、端口 8088、来源 `<访问者公网IP>/32`、允许”，再执行 `docker compose up -d --force-recreate --no-deps frontend`。然后访问 `http://<SERVER_PUBLIC_IP>:8088/admin.html` 与 `http://<SERVER_PUBLIC_IP>:8088/`。来源只放行实际访问者，不开放 MySQL `3306`、后端 `8080` 或开发端口 `5173`；若主机防火墙启用，也按同一来源限制。验收结束后删除安全组规则，把 `SHOP_HTTP_BIND_ADDRESS` 恢复为 `127.0.0.1` 并重建前端容器。该直连是明文 HTTP，仅用于合成数据与一次性口令的临时验收。

Dockerfile 构建默认使用国内源（Maven：`https://maven.aliyun.com/repository/public`，npm：`https://registry.npmmirror.com`），可用 `.env` 的 `SHOP_MAVEN_MIRROR_URL`、`SHOP_NPM_REGISTRY` 覆盖；Docker Hub 基础镜像拉取需在宿主机配置可用的镜像加速。S4 的完整操作、验收与回滚步骤见 [S4 验收交接](../../aiops/handoffs/2026-12-18-AIOPS-SHOP-002-s4-compose.md)。

### 集中验收步骤

1. 空库初始化：首次 `docker compose up` 会创建 MySQL 数据卷 `shop-mysql-data` 与数据库 `shop`；后端启动时 Flyway 自动执行 `V1`、`V2`、`V3`。`docker compose logs backend` 应出现 `Successfully applied 3 migrations`。商城初始应有 8 个品类、27 个已上架商品；每个商品至少有 2 个启用规格并带本地 WebP 图片。
2. 运营上架：打开运营后台登录 → 填写商品名称、商品标识（如 `aurora-x1`）、选择分类、填写一个规格（规格名称、SKU 编码、价格），可选填 `/images/` 站内图片路径或 HTTPS 图片地址 → 点击「创建商品」得到草稿 → 在右侧商品列表点击「上架」。
3. 商城展示：打开商城前台刷新，应看到原有演示目录和新建商品卡片；在「数码影音」中可查看「星云 Studio 头戴式降噪耳机」的图片、描述与 3 个规格价格。新建草稿与停用规格不应展示。
4. 重启持久化：执行 `docker compose restart backend`（或 `docker compose down` 后再 `docker compose up -d`，不要加 `-v`）→ 刷新商城，商品、规格与状态仍在。
5. 可选回归：在运营后台「编辑」商品停用全部规格并尝试保存，已上架商品会被拒绝（`PRODUCT_NOT_PUBLISHABLE`）；「下架」后商城不再展示。

> 重置本机数据：`docker compose down -v` 会删除 MySQL 数据卷，请确认后再执行。

### 常用运维命令

```powershell
docker compose logs -f backend      # 查看后端日志（含请求 ID、Flyway 迁移）
docker compose restart backend      # 仅重启后端
docker compose down                 # 停止并删除容器，保留数据卷
docker compose down -v              # 停止并删除容器与数据卷（清空数据）
```

## 本机开发（不容器化应用进程）

前置条件：JDK 21、Maven 3.9+、Node.js 22+、MySQL 8.x（可只用 Compose 启动 MySQL）。

```powershell
# 1. 仅启动 MySQL（使用 applications/shop/.env）
cd applications/shop
docker compose up -d mysql

# 2. 启动后端（另开终端）
cd backend
$env:SHOP_DB_URL = 'jdbc:mysql://127.0.0.1:3306/shop?useUnicode=true&characterEncoding=utf8&connectionTimeZone=UTC&allowPublicKeyRetrieval=true&useSSL=false'
$env:SHOP_DB_USERNAME = 'shop'
$env:SHOP_DB_PASSWORD = 'shop-local-dev-password'
$env:SHOP_ADMIN_USERNAME = 'admin'
$env:SHOP_ADMIN_PASSWORD = 'shop-admin-local-123'
mvn spring-boot:run

# 3. 启动前端开发服务器（再开一个终端）
cd frontend
npm install
npm run dev
```

开发地址：商城 http://localhost:5173/ ，运营后台 http://localhost:5173/admin.html 。Vite 已将 `/api`、`/actuator` 代理到 `http://localhost:8080`。

## 配置项

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SHOP_DB_URL` | `jdbc:mysql://localhost:3306/shop?...` | JDBC 连接串；Compose 内指向 `mysql:3306` |
| `SHOP_DB_USERNAME` | `shop` | 应用数据库账号 |
| `SHOP_DB_PASSWORD` | 无（必填） | 应用数据库密码 |
| `SHOP_ADMIN_USERNAME` | `admin` | 运营管理员用户名（启动时载入内存） |
| `SHOP_ADMIN_PASSWORD` | 无（必填） | 运营管理员密码，至少 8 个字符，否则启动失败 |
| `SHOP_COOKIE_SECURE` | `false` | 启用 HTTPS 后设为 `true`，会话 Cookie 仅经 HTTPS 发送 |
| `SERVER_PORT` | `8080` | 后端监听端口 |
| `SHOP_MAVEN_MIRROR_URL` | `https://maven.aliyun.com/repository/public` | 可选，Docker 构建后端时的 Maven 镜像 |
| `SHOP_NPM_REGISTRY` | `https://registry.npmmirror.com` | 可选，Docker 构建前端时的 npm 镜像 |
| `SHOP_HTTP_BIND_ADDRESS` | `127.0.0.1` | 可选，Compose 前端入口的宿主绑定地址；受控云验收时才临时设为 `0.0.0.0` |

Compose 额外使用 `SHOP_DB_NAME`、`SHOP_DB_ROOT_PASSWORD`、`SHOP_MYSQL_PORT`、`SHOP_BACKEND_PORT`、`SHOP_HTTP_PORT`、`SHOP_HTTP_BIND_ADDRESS` 控制数据库名与宿主端口映射；数据库与后端端口始终只绑定 `127.0.0.1`，前端默认也只绑定 `127.0.0.1`。

## API 摘要

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/store/categories` | 公开 | 商城分类 |
| GET | `/api/store/products?category={slug}` | 公开 | 已上架商品卡片（可按分类过滤） |
| GET | `/api/store/products/{slug}` | 公开 | 商品详情与启用规格 |
| GET | `/api/admin/auth/csrf` | 公开 | 初始化 `XSRF-TOKEN` Cookie |
| POST | `/api/admin/auth/login` | 公开 + CSRF | 登录并建立会话 |
| GET | `/api/admin/auth/me` | 管理员 | 当前会话 |
| POST | `/api/admin/auth/logout` | 公开 + CSRF | 退出并销毁会话 |
| GET / POST | `/api/admin/categories` | 管理员 | 分类列表 / 新增分类 |
| GET | `/api/admin/products`、`/api/admin/products/{id}` | 管理员 | 全部商品（含草稿）与明细 |
| POST / PUT | `/api/admin/products`、`/api/admin/products/{id}` | 管理员 | 新建 / 更新商品与完整规格集合 |
| POST | `/api/admin/products/{id}/publish`、`/unpublish` | 管理员 | 上架 / 下架 |

写请求（POST/PUT）需先调用 `/api/admin/auth/csrf` 获取 Cookie，并在请求头携带 `X-XSRF-TOKEN`（前端 `src/shared/api.ts` 已自动处理）。错误响应统一为：

```json
{ "error": { "code": "PRODUCT_NOT_PUBLISHABLE", "message": "上架前至少需要一个启用的规格", "fields": null }, "requestId": "…" }
```

## 测试与构建

```powershell
# 后端：6 个测试（4 个 MockMvc 集成流程 + 1 个文件库重启持久化 + 1 个演示目录）
cd backend
mvn test

# 前端：TypeScript 类型检查 + 生产构建（输出 dist/index.html 与 dist/admin.html）
cd frontend
npm run build
```

后端测试覆盖：

- 未登录访问管理接口返回 401；无 CSRF 的登录返回 403；错误密码返回 401；登录后 `/me` 可用。
- 创建商品为草稿、商城不可见；上架后商城列表/详情/分类过滤可见；重复上架幂等；下架后商城不可见、后台仍可管理。
- 重复商品标识、重复 SKU 编码、参数校验失败、分类不存在、规格不属于当前商品、删除接口不支持等错误处理。
- 全部规格停用时禁止上架；已上架商品更新后无启用规格会被拒绝并回滚；停用规格不出现在商城详情。
- 分类新增与重复校验、`X-Request-Id` 透传/校验与错误体请求 ID。
- `PersistenceRestartTest`：两次启动 Spring 应用连接同一文件数据库，第一次创建并上架的商品在第二次启动后仍可从商城读取。
- `SeedCatalogIntegrationTest`：V3 后商城有 8 个品类和 27 个已上架商品，全部包含图片、描述与至少 2 个启用规格；分类筛选、价格区间和单商品规格接口均可读取。

## 演示数据与图片

- `V3__enrich_demo_catalog.sql` 以固定商品标识和 SKU 编码写入 27 个虚构商品，覆盖数码、家居、服饰、美妆、食品、运动、玩具和图书；价格为人民币分。
- 旧 V2 数据卷升级时会保留已有商品并追加演示目录；全新数据库会直接执行 V1～V3。已通过 MySQL 8.0.28 的 V2→V3 升级和 H2 测试验证。
- 27 张商品图位于 `frontend/public/images/products/`，Vite 构建后位于 `/images/products/`，运行时不依赖外部图床。图片来源、Unsplash License 与“仅作展示、不代表品牌合作或背书”的说明见该目录的 [CREDITS.md](frontend/public/images/products/CREDITS.md)。
- 后台商品图片字段可选，支持站内 `/images/...` 路径或 HTTPS 地址；未配置图片的商品显示图形占位，不影响上架和规格功能。

## 安全说明

- `.env` 仅用于本机演示，不提交仓库；真实环境使用独立强密码并通过部署环境注入。
- 管理员密码只在启动时以 BCrypt 哈希保存在内存，不写入数据库或日志。
- 会话 Cookie `SHOP_SESSION` 默认 `HttpOnly`、`SameSite=Strict`；生产 HTTPS 场景将 `SHOP_COOKIE_SECURE=true`。
- 云端 `SHOP_HTTP_BIND_ADDRESS=0.0.0.0` 只用于短期受控验收：必须同时在云安全组按访问者公网 IP `/32` 放行 TCP `8088`，不得开放 `3306` 或 `8080`。公网明文 HTTP 不用于正式环境，验收后删除规则并恢复回环绑定。
- 当前未实现登录限流、多管理员、角色细分与操作审计，交易阶段前需按[建设方案](../../docs/COMMERCE_PLAN.md)补齐。
