# SRE AI Lab · Java 电商（商品、交易与售后）

任务：`AIOPS-SHOP-001`、`AIOPS-SHOP-003`～`006`（Owner：Agent1）。项目保留商品目录与运营后台，已具备买家账号、地址、购物车、SKU 库存、订单、库存预留、模拟支付、取消与超时补偿、整单发货收货、全额退款退货、运营审计和应用观测，数据持久化到 MySQL。

## 本阶段范围

| 能力 | 说明 |
| --- | --- |
| 运营后台登录 | Spring Security 会话登录（HttpOnly Cookie + CSRF 双提交令牌）；管理员账号由环境变量注入内存，不落库、不进仓库 |
| 分类管理 | Flyway 初始数据包含 8 个生活品类：数码影音 / 家居生活 / 服饰配件 / 美妆个护 / 食品饮料 / 运动户外 / 母婴玩具 / 图书文创；运营可新增分类 |
| 商品与规格 | 新建、编辑商品与可选图片；多规格（规格名称、SKU 编码、价格、启用状态）；上架 / 下架 |
| 演示商城 | 27 个已上架演示商品、59 个启用规格、8 个品类；分类筛选、图文商品卡片、详情弹层与多规格价格；草稿和已停用规格不展示 |
| 买家身份 | 数据库账号注册、BCrypt 密码哈希、登录、退出与 `me`；ADMIN 与 CUSTOMER 使用独立认证入口和身份域，再次登录会明确替换会话身份 |
| 地址与购物车 | 买家维护自己的地址（乐观版本控制、最多 20 条）；同一买家同一 SKU 只保留一行购物车，数量 1～99；其他买家的资源返回 404 |
| 库存与历史 | 每个 SKU 一条库存记录，初始为零；运营按非零增量调整并保存唯一请求号流水；移除规格改为停用并保留原 ID，商城隐藏但历史购物车仍可读取且标记不可购买 |
| 结算与订单 | 结算预览由服务端重算价格、库存和地址快照并返回报价指纹；下单确认总额与指纹，任一 SKU 不可售或库存不足时整单回滚；订单保留商品、价格、规格、图片与地址快照 |
| 库存预留与模拟支付 | 创建订单原子预占库存并清理本次购买的购物车数量；模拟支付失败保留预留，成功时消耗预留；买家取消与 30 分钟超时补偿只释放一次；重复支付/取消不重复改变库存 |
| 履约与收货 | 运营对已支付且无处理中退款的订单整单发货并保存物流快照；买家确认收货后订单由 `SHIPPED` 变 `COMPLETED`；一单一物流，重复发货或确认收货不重复改状态 |
| 全额退款与退货 | 买家可对已支付、已发货或已完成订单申请整单全额退款；未发货订单审核通过即模拟退款并回补库存；已发货/已完成订单审核通过进入待退货，买家提交退货物流、运营确认入库后才回补库存并完成退款；申请被驳回可由买家补充原因沿同一申请重提 |
| 运营审计 | 下单、支付成功/失败、取消、超时关闭、库存调整、发货、确认收货、退款申请/审核/驳回/退货物流/入库/完成均写入脱敏审计事件；运营可按动作、对象类型与对象 ID 分页筛选 |
| 幂等与并发 | 下单和支付要求 `Idempotency-Key`，同键同内容返回原结果，同键改内容返回 409；买家行锁串行化同一买家交易，SKU、预留和库存按固定顺序加锁；最后一件由数据库锁保证只有一个买家成功 |
| 持久化与迁移 | MySQL + Flyway（`V1` 建表、`V2` 初始分类、`V3` 演示目录与图片、`V4` 买家/地址/购物车/库存、`V5` 订单/订单项/预留/支付/幂等、`V6` 发货/退款/审计），应用重启后数据保留 |
| 应用观测 | 管理端口 `9091` 与业务端口隔离；`/actuator/health`、`/actuator/prometheus`；业务 HTTP SLO 直方图、结构化 ECS JSON 访问日志、请求 ID、业务 Counter/Gauge 和快照新鲜度；Nginx 对 `/actuator` 返回 404 |

当前不包含：真实支付渠道、拆单与部分退款、Redis、RabbitMQ、Kubernetes 清单。这些按[交易架构](../../docs/COMMERCE_ARCHITECTURE.md)在后续阶段交付；物流、支付与退款均为演示/模拟实现。

## 技术栈

- 后端：Java 21、Spring Boot 3.5.16、Spring Security、Spring Data JPA、Flyway、MySQL 8.x；测试使用 H2（MySQL 兼容模式）+ MockMvc。
- 前端：Vue 3.5、TypeScript 5.9、Vite 8；两个 HTML 入口共用 API 客户端与样式。
- 运行：Docker Compose（MySQL 8.4 + 后端 + Nginx 托管前端并只反代 `/api`，拒绝 `/actuator`）。

## 目录结构

```text
applications/shop/
├── compose.yaml            # mysql + backend + frontend 本机一键启动
├── .env.example            # 本机演示环境变量模板（复制为 .env 使用）
├── backend/                # Spring Boot 后端、Flyway 迁移、测试、Dockerfile
├── frontend/               # Vue 双入口、Nginx、Dockerfile、public/images/products 本地演示图片
└── loadtest/               # k6 浏览/购买模拟流量与运行说明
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
| 后端管理健康检查（仅宿主回环） | http://127.0.0.1:9091/actuator/health |
| Prometheus 指标（仅宿主回环） | http://127.0.0.1:9091/actuator/prometheus |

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

1. 空库初始化：首次 `docker compose up` 会创建 MySQL 数据卷 `shop-mysql-data` 与数据库 `shop`；后端启动时 Flyway 自动执行 `V1`～`V6`。`docker compose logs backend` 应出现 `Successfully applied 6 migrations`。商城初始有 8 个品类、27 个已上架商品、59 个 SKU；数据库同时生成 59 条可用和预留均为零的库存记录。旧 V5 数据卷启动时只增量执行 V6，并保留商品、买家、地址、购物车、库存与历史订单。
2. 运营补货与上架：打开运营后台登录，在「库存调整」为「星云 Studio 头戴式降噪耳机」的任一规格输入请求号、增量 `10` 和原因并提交；再次以同一请求号、增量、原因重试应返回原结果且不重复增加。仍可创建商品并上架，移除已有规格后它以停用状态保留在原 ID。
3. 买家隔离：在商城注册买家 A 和买家 B；买家 A 保存地址并把已补货规格加入购物车，退出后登录买家 B，不应看到 A 的地址或购物车。直接使用 A 的地址 ID 访问 B 的资源应返回 404。
4. 商城展示：匿名可浏览商品；登录买家可在详情看到 SKU 当前库存并加入购物车，在地址/购物车弹层修改或删除自己的数据。购物车在规格停用、商品下架或库存不足时保留历史行并给出不可购买提示。
5. 重启持久化：执行 `docker compose restart backend`（或 `docker compose down` 后再执行 `docker compose up -d`，不要加 `-v`）→ 重新登录后地址、购物车数量与库存仍在，同请求号重放仍不重复入账。
6. 可选回归：管理员与买家可使用相同用户名，但必须从各自入口认证；买家调用 `/api/admin/**` 返回 403，管理员调用 `/api/customer/**` 也返回 403。已上架商品不能保存为启用规格为零。
7. 交易闭环：补货后以两个买家分别把最后一个可用单位加入购物车并同时结算，只应有一个订单成功，另一个返回库存不足且不留下订单或预占。成功买家在「我的订单」依次模拟支付失败和成功：失败后仍为待支付且预留不变，成功后预留归零。另建一笔待支付订单并取消两次，库存只恢复一次。可用两个 SKU 下单后修改其中一个价格，再以旧报价指纹提交，应返回 `PRICE_CHANGED` 且库存不变。
8. 履约、退款与审计：运营在后台「订单与售后」对已支付订单填写物流公司、单号和备注后发货，买家在「我的订单」确认收货；随后买家申请全额退款，运营审核通过并等待退货，买家填写退货物流，运营“确认退货入库并退款”。完成后订单为 `REFUNDED`、退款为 `SUCCEEDED`、库存只回补一次；重复点击入库或用同一幂等键重放不应再次增加库存。另建一笔已支付未发货订单，申请退款后运营可驳回，买家补充原因后可重新提交，审核通过即直接退款并回补库存。后台「运营审计」可按动作筛选并看到上述动作记录。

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

开发地址：商城 http://localhost:5173/ ，运营后台 http://localhost:5173/admin.html 。Vite 将 `/api` 代理到业务端口 `http://localhost:8080`，将 `/actuator` 代理到管理端口 `http://localhost:9091`。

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
| `SHOP_MANAGEMENT_PORT` | `9091` | 后端 Actuator 管理端口，业务端口不提供 Actuator 端点 |
| `SHOP_MANAGEMENT_HOST_PORT` | `9091` | Compose 将管理端口绑定到宿主的端口，宿主侧固定只绑定 `127.0.0.1` |
| `SHOP_MAVEN_MIRROR_URL` | `https://maven.aliyun.com/repository/public` | 可选，Docker 构建后端时的 Maven 镜像 |
| `SHOP_NPM_REGISTRY` | `https://registry.npmmirror.com` | 可选，Docker 构建前端时的 npm 镜像 |
| `SHOP_HTTP_BIND_ADDRESS` | `127.0.0.1` | 可选，Compose 前端入口的宿主绑定地址；受控云验收时才临时设为 `0.0.0.0` |

Compose 额外使用 `SHOP_DB_NAME`、`SHOP_DB_ROOT_PASSWORD`、`SHOP_MYSQL_PORT`、`SHOP_BACKEND_PORT`、`SHOP_MANAGEMENT_HOST_PORT`、`SHOP_HTTP_PORT`、`SHOP_HTTP_BIND_ADDRESS` 控制数据库名与宿主端口映射；数据库、后端业务端口和管理端口始终只绑定 `127.0.0.1`，前端默认也只绑定 `127.0.0.1`。

## 应用观测与模拟流量

管理端口在容器内为 `9091`，暴露 `health`、`info`、`prometheus`；Compose 只映射到宿主机回环。业务 Nginx 对 `/actuator` 及其子路径返回 404，因此受控开放前端 `8088` 不会顺带公开管理端点。正式 Kubernetes 部署由 `AIOPS-SHOP-007` 创建仅集群内可达的管理 Service，Prometheus 抓取 `backend.shop.svc.cluster.local:9091/actuator/prometheus`。

验证本机 Compose：

```bash
curl -fsS http://127.0.0.1:9091/actuator/prometheus | grep -E 'shop_|http_server_requests_seconds_bucket|hikaricp_connections|jvm_memory'
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8088/actuator/prometheus
# 预期：8088 返回 404；9091 返回指标文本
```

业务 HTTP 指标名为 `http_server_requests_seconds_*`，初始 SLO bucket 为 `0.05/0.1/0.25/0.5/1/2/5` 秒；`uri` 使用路由模板并排除 `/actuator`。业务指标沿用交易阶段已验证的名称：`shop_order_creations_total`、`shop_order_rejected_total`、`shop_payment_attempts_total`、`shop_order_cancelled_total`、`shop_inventory_reservations_total`、`shop_orders_current`、`shop_inventory_reserved_units`、`shop_refund_completed_total`，并新增 `shop_business_snapshot_last_success_timestamp_seconds`。快照聚合失败时保留上次成功时间和旧 Gauge。

日志为 ECS JSON。每次 `/api/` 请求输出一条 `com.sreai.shop.access` 日志，包含 `requestId`、`httpMethod`、路由模板 `route`、`httpStatus`、`durationMs` 和错误时的 `errorCode`；不读取或复制请求体、查询串、Cookie、Authorization 或任意响应正文。响应仍返回 `X-Request-Id`。

流量脚本与参数见 [loadtest/README.md](loadtest/README.md)。默认只从本机或 S4 回环入口人工启动，10 分钟到期退出；不要为了流量实验开放管理端口或数据库端口。

`AIOPS-SHOP-006` 的集群接线候选位于 [aiops/manifests/shop](../../aiops/manifests/shop/)：

- `prometheus-shop-scrape.yaml`：`shop-backend` 管理端口抓取片段；
- `grafana-shop-dashboards.patch.yaml`：业务概览、HTTP/JVM/连接池、MySQL 与容器关联三页，合并进现有 `grafana-dashboard-hosts`；
- `prometheus-shop-alerts.yaml`：采集、探测、5xx、P95、Hikari pending 与快照过期规则。

这些文件是 `AIOPS-SHOP-007` 的部署输入，当前没有直接修改集群。

2026-12-22 另用临时 H2 后端与 k6 `v2.4.0` 做了短时冒烟：浏览模式 4 秒 1 请求/秒、失败率 0；购买模式 7 秒目标 5 请求/秒，完成 4 笔合成买家购买、36 个 HTTP 请求、失败率 0，专用测试 SKU 库存 `100 → 96`，管理端口显示 `shop_order_creations_total{traffic_source="simulator"} 4` 与 `shop_payment_attempts_total{result="success"} 4`。k6 v2.4.0 在带 `retries` 的 GET 上不返回可读的 `response.cookies`，脚本仅对读取 CSRF 的请求禁用自动重试并改从 VU Cookie Jar 取值；普通浏览 GET 仍保留有限重试。上述为短时冒烟，不等同于 10 分钟基线或 S2 集群面板验收。

`simulation_flow_failed`（k6 脚本自定义流程失败率）和 `http_req_failed`（k6 内置请求失败率）都只在压测客户端计算并用于阈值停止，不是 Java 后端 Counter/Gauge，因此不会出现在 `/actuator/prometheus`。后端指标仍是 `http_server_requests_seconds_*`、`shop_*`、JVM 和 Hikari 指标。

## API 摘要

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/store/categories` | 公开 | 商城分类 |
| GET | `/api/store/products?category={slug}` | 公开 | 已上架商品卡片（可按分类过滤） |
| GET | `/api/store/products/{slug}` | 公开 | 商品详情、启用规格与各 SKU 当前可用库存 |
| GET | `/api/admin/auth/csrf` | 公开 | 初始化 `XSRF-TOKEN` Cookie |
| POST | `/api/admin/auth/login` | 公开 + CSRF | 登录并建立会话 |
| GET | `/api/admin/auth/me` | 管理员 | 当前会话 |
| POST | `/api/admin/auth/logout` | 公开 + CSRF | 退出并销毁会话 |
| GET / POST | `/api/customer/auth/csrf`、`register`、`login`、`logout` | 公开 + CSRF | 初始化 CSRF、注册、登录或退出买家身份域 |
| GET | `/api/customer/auth/me` | 买家 | 当前买家身份；区别于 ADMIN 域 |
| GET / POST | `/api/admin/categories` | 管理员 | 分类列表 / 新增分类 |
| GET | `/api/admin/products`、`/api/admin/products/{id}` | 管理员 | 全部商品（含草稿）与明细 |
| POST / PUT | `/api/admin/products`、`/api/admin/products/{id}` | 管理员 | 新建 / 更新商品与完整规格集合 |
| POST | `/api/admin/products/{id}/publish`、`/unpublish` | 管理员 | 上架 / 下架 |
| GET | `/api/admin/inventory` | 管理员 | 全部 SKU 的启用、上架、可用与预留状态 |
| POST | `/api/admin/inventory/{skuId}/adjustments` | 管理员 + CSRF | 按 `requestNo`、`quantityDelta`、`reason` 调整库存；同号同内容幂等，同号改内容返回 409 |
| GET / POST / PUT / DELETE | `/api/customer/addresses`、`/{id}` | 买家 | 仅管理自己的收货地址；更新必须携带当前 `version` |
| GET / POST | `/api/customer/cart`、`/cart/items` | 买家 | 读取购物车 / 加入 SKU，重复加入同一 SKU 累加数量 |
| PUT / DELETE | `/api/customer/cart/items/{skuId}` | 买家 | 修改数量 / 移除自己的购物车行 |
| POST | `/api/customer/checkout/preview` | 买家 + CSRF | 按地址与 SKU/数量返回服务端价格、库存、总额和报价指纹 |
| POST | `/api/customer/orders` | 买家 + CSRF | Header `Idempotency-Key`；确认总额与指纹后原子创建订单并预占库存 |
| GET | `/api/customer/orders`、`/api/customer/orders/{id}` | 买家 | 分页查看本人订单与详情；跨买家返回 404 |
| POST | `/api/customer/orders/{id}/cancel` | 买家 + CSRF | 取消待支付订单并释放预留；重复取消返回原结果 |
| POST | `/api/customer/orders/{id}/payments` | 买家 + CSRF | Header `Idempotency-Key`；`outcome=SUCCESS/FAILED` 模拟支付 |
| POST | `/api/customer/orders/{id}/confirm-receipt` | 买家 + CSRF | Header `Idempotency-Key`；确认收货，`SHIPPED → COMPLETED`，仅本人订单 |
| POST | `/api/customer/orders/{id}/refunds` | 买家 + CSRF | Header `Idempotency-Key`；申请整单全额退款；被驳回后携带新原因重新提交继续沿用同一申请 |
| POST | `/api/customer/refunds/{id}/return` | 买家 + CSRF | Header `Idempotency-Key`；待退货状态下提交退货物流，仅本人退款申请 |
| GET | `/api/admin/orders`、`/api/admin/orders/{id}` | 管理员 | 查看全部订单与快照（响应含 `shipment` 与 `refund` 售后快照） |
| POST | `/api/admin/orders/{id}/ship` | 管理员 + CSRF | Header `Idempotency-Key`；对已支付且无处理中退款的订单整单发货，一单一物流 |
| GET | `/api/admin/refunds` | 管理员 | 分页查看退款申请（`page`、`size`） |
| POST | `/api/admin/refunds/{id}/approve` | 管理员 + CSRF | Header `Idempotency-Key`；审核通过：未发货立即模拟退款并回补库存；已发货/已完成进入 `WAITING_RETURN` |
| POST | `/api/admin/refunds/{id}/reject` | 管理员 + CSRF | Header `Idempotency-Key`；仅 `REQUESTED` 可驳回，已通过待退货的申请不能驳回 |
| POST | `/api/admin/refunds/{id}/receive-return` | 管理员 + CSRF | Header `Idempotency-Key`；买家已提交退货物流后确认入库，模拟退款并回补库存，重复确认不重复回补 |
| GET | `/api/admin/audit-events` | 管理员 | 分页查询审计事件，可按 `action`、`targetType`、`targetId` 过滤 |

买家通过 `/api/customer/auth/csrf`、`register`、`login`、`logout`、`me` 使用独立的 `CUSTOMER` 身份域；管理员继续使用 `/api/admin/auth/*` 的 `ADMIN` 身份域。写请求（POST/PUT/DELETE）需取得 `XSRF-TOKEN` Cookie，并在请求头携带 `X-XSRF-TOKEN`（前端 `src/shared/api.ts` 已自动处理）。错误响应统一为：

```json
{ "error": { "code": "PRODUCT_NOT_PUBLISHABLE", "message": "上架前至少需要一个启用的规格", "fields": null }, "requestId": "…" }
```

## 测试与构建

```powershell
# 后端：18 个测试（4 个原有商品流程 + 3 个交易基础 + 4 个订单交易 + 3 个履约退款审计 + 1 个文件库重启持久化 + 1 个演示目录 + 1 个访问日志 + 1 个管理端口与指标）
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
- 买家 A/B 注册登录、地址 CRUD 与版本冲突、跨买家 404；购物车累加、更新、删除和跨买家隔离；管理员/买家同名按入口认证，显式切换角色且跨角色返回 403。
- 库存增减、重复请求号幂等、同号改内容冲突、库存不足拒绝；规格从编辑请求移除后保留原 ID/编码并停用，商城隐藏而历史购物车仍保留。
- `PersistenceRestartTest`：两次启动 Spring 应用连接同一文件数据库，第一次创建并上架的商品、库存 7、买家 BCrypt 账号、地址和数量 2 的购物车在第二次启动后全部可读取。
- `SeedCatalogIntegrationTest`：V3 后商城有 8 个品类和 27 个已上架商品，全部包含图片、描述与至少 2 个启用规格；分类筛选、价格区间和单商品规格接口均可读取。
- `OrderFlowIntegrationTest`：服务端重算报价与字段快照；下单和支付幂等重放/同键改参冲突；跨买家订单与支付 404；支付失败保留预留、成功消耗预留；买家取消重复执行只释放一次；最后一件并发仅一人成功；多 SKU 任一缺货整单回滚；价格变化拒绝旧指纹；过期补偿幂等；支付与取消竞争只有一个终态；购物车只清理本次购买数量；HTTP/CSRF 与管理员只读接口；业务 Counter/Gauge。创建订单时，报价阶段即按 SKU 顺序悲观锁定库存，避免先读快照、后锁行造成过期版本比较。
- `FulfillmentRefundIntegrationTest`：已支付订单整单发货、确认收货、已完成订单退货退款全链路；重复发货/收货/审核/退货物流/入库不重复变更库存与支付记录；未发货退款审核通过直接退款并回补库存；驳回后补充原因沿用同一申请重提；处理中退款阻止发货与收货；跨买家确认收货、退款与退货为 404；待退货状态不能驳回；HTTP 层校验买家调用运营售后接口 403、运营接口仅 ADMIN、缺少 `Idempotency-Key` 返回 400、越权订单返回 404、审计事件按动作/对象过滤；`shop.refund.completed{stage}` 指标与 `REFUND_RESTOCK` 唯一流水。
- `AccessLogIntegrationTest`：实际过滤器写入 MDC 的请求 ID、方法、路由模板、状态、耗时与错误码正确；查询串、Authorization 与 Cookie 值不会进入访问日志。
- `ObservabilityEndpointIntegrationTest`：真实随机业务端口与管理端口同时启动；业务端口请求 `/actuator/prometheus` 为 404，管理端口抓取为 200；输出含 `0.05/0.1` SLO bucket、`/api/store/categories` 路由和快照新鲜度 Gauge，管理探针不进入业务 HTTP 指标。

### 离线镜像交付脚本

`AIOPS-SHOP-007-I` 的 S4 构建/导出、S2 校验/导入脚本和模拟运行时回归位于 [scripts/](scripts/)。脚本只处理前后端镜像归档与发布清单，不读取 `.env`、不搬运数据库或卷、不调用 Compose、不清理旧镜像、不修改集群。用法、清单字段、失败边界和现场回传项见 [scripts/README.md](scripts/README.md)。

本轮 2026-12-22 本机实际结果：Maven `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0`；前端生产构建沿用上一轮通过结果，本轮未改前端源码。本机没有 Docker 与 k6，因此未实际运行 10 分钟脚本，也未导入 Grafana 或修改集群 Prometheus/Alertmanager；由 `AIOPS-SHOP-007` 在 S2 接线后集中验收。

### 真实 MySQL 8.0.28 验收

- 旧 V3 库升级：迁移前为 28 个商品、60 个 SKU、27 张商品图；Flyway 应用 V4 后旧商品与 SKU 的计数、最小/最大 ID、ID 合计及内容 MD5 前后完全一致，图片仍为 27；`inventory_stock` 生成 60 行且可用/预留合计均为 0；SKU→商品外键删除规则由 CASCADE 改为 RESTRICT。
- 空库初始化：全新 `shop_v4_empty_20261221` 应用 V1～V4 后为 8 分类、27 商品（27 张图）、59 SKU、59 条零库存记录，商城 API 返回 27 件商品。
- API 与重启：真实注册两个买家，买家甲创建地址，买家乙访问该地址返回 404；管理员调整 SKU 库存 `0 → 12`，同请求号重放仍为 `0 → 12`；买家甲加入数量 2，商城详情显示可用库存 12。停止并重新启动后端后重新登录，地址、数量 2 的购物车、库存 12 与同请求号幂等结果均保留。
- 本机真实版本为 MySQL `8.0.28`；Compose 的 MySQL `8.4`、S4 浏览器交互和真实浏览器视觉走查尚未在本轮执行，需在 S4 集中验收记录。
- V4→V5 原地升级：旧 `shop` 库升级前为 V4、28 商品、60 SKU、2 买家、1 地址、1 购物车行及库存可用合计 12；执行 V5 后以上存量均保留，新增订单相关表并通过 Hibernate schema 校验。真实 HTTP 注册新买家后完成地址、购物车、报价、幂等下单、模拟失败和模拟成功支付；最终为 1 笔 `PAID` 订单、1 条 `CONSUMED` 预留，SKU 2 库存由 `12/0` 变为 `10/0`，保留 `-2/+2` 预占与 `0/-2` 消费流水，运营只读接口可见订单。后端重启后该订单、订单项、支付结果与库存仍可读取。
- 最后一件并发：MySQL 8.0.28 上两个独立买家同时提交同一 SKU 数量 1；结果恰为一个 `201` 订单和一个 `409 STOCK_INSUFFICIENT`，竞争后仅有该订单及 1 条 `RESERVED` 预留，库存为可用 0、预留 1；取消后库存恢复为可用 1、预留 0，预留变为 `RELEASED`，流水只有一次 `ORDER_RESERVED -1/+1` 和一次 `ORDER_RELEASED +1/-1`。首次实测曾暴露“普通读取后再悲观锁定”在 MySQL `REPEATABLE READ` 下返回 500；创建报价改为从首次读取起锁库存后复测通过。
- 支付与取消竞争：MySQL 8.0.28 上同一买家通过两个独立会话并发支付成功与取消，取消先取得终态时为 `200 CANCELLED`，支付返回 `409 ORDER_NOT_PAYABLE`；库存保持可用 1、预留 0，只产生一次释放，未出现回补与消费同时成功。
- Prometheus 实际抓取可见 `shop_order_creations_total`、`shop_order_rejected_total`、`shop_payment_attempts_total`、`shop_order_cancelled_total`、`shop_inventory_reservations_total`、`shop_orders_current` 与 `shop_inventory_reserved_units`。当前 Prometheus client 保留 `_created` 时间戳后缀，原架构中的 `shop_order_created_total` 会冲突，故采用等价可导出名 `shop_order_creations_total`，决定见[架构决定](../../aiops/DECISIONS.md)。
- V5→V6 原地升级与售后闭环：旧 `shop` 库升级前为 V5、28 商品、60 SKU、1 订单、60 条库存；新后端启动后 Flyway 应用 V6 并新增 `shipment`、`refund_request`、`audit_event` 三表，Hibernate `validate` 通过且存量数据不变。真实 HTTP 完成新买家注册、地址、对已上架 SKU 2 报价、幂等下单、模拟支付成功、运营发货、买家确认收货、申请退货退款、运营审核、买家提交退货物流、运营确认入库；订单状态依次为 `PAID → SHIPPED → COMPLETED → REFUNDED`，退款 `REQUESTED → WAITING_RETURN → SUCCEEDED`，SKU 2 库存由 `10/0` 扣减到 `9/0` 后回补为 `10/0`，`REFUND_RESTOCK` 流水仅 1 条，支付尝试仅 1 条 `SUCCESS`，审计记录 9 条动作。相同幂等键重放入库退款仍为 `SUCCEEDED` 且库存不变；`shop_refund_completed_total{stage="returned"}=1`。后端重启后 Flyway 显示 schema 已是最新、无迁移，退款记录仍为 `SUCCEEDED`、审计 9 条、`shop_orders_current{status="refunded"}=1`。
- 真实 MySQL 上尚未覆盖的项：Compose 的 MySQL `8.4`、S4 拉取发包与真实浏览器交互验收仍需用户在 S4 执行。

## 演示数据与图片

- `V3__enrich_demo_catalog.sql` 以固定商品标识和 SKU 编码写入 27 个虚构商品，覆盖数码、家居、服饰、美妆、食品、运动、玩具和图书；价格为人民币分。
- 旧 V2 数据卷升级时会保留已有商品并追加演示目录；旧 V3 数据卷升级 V4 时保留商品、SKU 与图片并追加买家/交易基础表。已通过 MySQL 8.0.28 的 V2→V3、V3→V4 升级及 H2 空库 V1～V4 测试。
- 27 张商品图位于 `frontend/public/images/products/`，Vite 构建后位于 `/images/products/`，运行时不依赖外部图床。图片来源、Unsplash License 与“仅作展示、不代表品牌合作或背书”的说明见该目录的 [CREDITS.md](frontend/public/images/products/CREDITS.md)。
- 后台商品图片字段可选，支持站内 `/images/...` 路径或 HTTPS 地址；未配置图片的商品显示图形占位，不影响上架和规格功能。

## 安全说明

- `.env` 仅用于本机演示，不提交仓库；真实环境使用独立强密码并通过部署环境注入。
- 管理员密码只在启动时以 BCrypt 哈希保存在内存，不写入数据库或日志。
- 会话 Cookie `SHOP_SESSION` 默认 `HttpOnly`、`SameSite=Strict`；生产 HTTPS 场景将 `SHOP_COOKIE_SECURE=true`。
- 云端 `SHOP_HTTP_BIND_ADDRESS=0.0.0.0` 只用于短期受控验收：必须同时在云安全组按访问者公网 IP `/32` 放行 TCP `8088`，不得开放 `3306` 或 `8080`。公网明文 HTTP 不用于正式环境，验收后删除规则并恢复回环绑定。
- 模拟支付只接受明确的 `SUCCESS/FAILED` 结果，不连接真实渠道、不保存卡号或支付凭证；订单金额以人民币分保存。物流、退款与入库均为演示规则；当前仍未实现登录限流、多管理员、拆单与部分退款，后续任务按[交易架构](../../docs/COMMERCE_ARCHITECTURE.md)补齐。
