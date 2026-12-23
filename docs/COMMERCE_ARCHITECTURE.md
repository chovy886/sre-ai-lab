# Java 电商交易与可观测性架构

任务 `AIOPS-SHOP-ARCH-001`，Owner Agent3，状态 `REVIEW`。依据用户指定的 Java 完整电商方向设计，供 Agent1 按阶段实现。现有商品代码和 S4 验收记录为起点。本文中的数据表、API、指标及 Kubernetes 布局均为开发契约或部署设计，运行结果由后续任务记录。

## 1. 业务范围与默认取舍

首版采用单商户 B2C、人民币分单位金额、单仓库存、整单支付、整单发货、整单退款。买家可以注册登录、维护地址、选规格、加入购物车、确认价格、提交订单、模拟支付、查看物流、确认收货和申请退款。运营可以维护商品、调整库存、处理发货与退款、查询审计记录。支付和物流通过本地模拟适配器提供结果，保留未来替换接口。

默认订单有效期 30 分钟，可配置。库存初始为零，运营补货后可售。演示数据使用显式演示 profile 初始化库存和买家，密码从环境注入。促销、多商户、多仓、拆单、部分退款、真实第三方支付作为后续扩展需求。

这些范围由架构设计选定，用户可在开发前调整。完整交付以买家和运营通过浏览器完成同一笔交易，并通过边界用例为依据。

## 2. 应用与模块边界

沿用 Java 21、当前 Spring Boot、Spring Data JPA、Flyway、Vue 3、TypeScript 和 Maven。后端一个进程、一个 MySQL 数据库，各业务模块通过应用服务协作，模块内部管理自己的实体和 Repository。跨模块写操作由订单应用服务组织同一数据库事务。

```mermaid
flowchart LR
    Buyer[商城 Vue] --> Nginx[业务入口 Nginx]
    Admin[运营 Vue] --> Nginx
    Nginx --> App[Spring Boot 模块化单体]
    App --> DB[(MySQL)]
    App -. 商品缓存后续 .-> Redis[(Redis)]
    App -. Outbox 发布后续 .-> MQ[RabbitMQ]
    Prom[Prometheus S3] -->|内网管理端口| App
    Prom --> Exporter[MySQL Exporter]
    Exporter --> DB
    Grafana[Grafana] --> Prom
```

| 包或模块 | 负责的内容 | 主要约束 |
| --- | --- | --- |
| `auth`、`customer` | 买家身份、会话、地址 | ADMIN 与 CUSTOMER 分域认证，资源查询带买家 ID |
| `catalog` | 分类、商品、规格和售价 | 保留既有路由，增加有界分页和稳定排序 |
| `cart` | 每个买家的 SKU 与数量 | 同一买家同一 SKU 一行，价格在结算时重算 |
| `inventory` | 库存、预留、库存流水 | 所有数量非负，变更保留原因与操作引用 |
| `order` | 确认报价、下单、取消、到期关闭 | 商品和地址快照，服务端计算金额 |
| `payment` | 模拟支付尝试、成功记录、退款 | 支付结果与订单状态在同一事务变更 |
| `fulfillment` | 发货、模拟物流、收货、退货确认 | 整单处理，明确可操作状态 |
| `audit`、`observability` | 审计、指标、请求日志 | 审计随事务持久化，指标使用有限标签 |

依赖方向为 Controller → 应用服务 → 领域规则与 Repository。沿用现有代码组织方式，新增必要服务和 DTO。前端保留商城与运营两个入口，增加个人中心、地址、购物车、结算、订单详情，以及库存、订单、退款管理页。

## 3. 数据模型与升级兼容

所有业务时间使用 UTC。金额用 BIGINT 分和固定币种 CNY，数量设置正整数与业务上限，计算检查溢出。外键、唯一约束和事务共同维护一致性。列表默认每页 20，最大 100，订单按创建时间和 ID 排序。

| 表 | 关键字段或约束 |
| --- | --- |
| `customer_account` | ID、规范化且唯一的登录名、密码哈希、状态、时间 |
| `customer_address` | customer_id、收件人、联系方式、地区和地址、版本 |
| `cart_item` | UNIQUE(customer_id, sku_id)、数量、更新时间 |
| `inventory_stock` | sku_id 主键、available、reserved、版本，CHECK 数量非负 |
| `inventory_reservation` | order_id、sku_id、quantity、状态，UNIQUE(order_id, sku_id) |
| `inventory_movement` | SKU、数量变化、类型、业务引用、操作人，唯一操作引用避免重复入账 |
| `shop_order` | 唯一订单号、customer_id、状态、总金额、币种、地址快照、expires_at、版本、时间 |
| `order_item` | order_id、sku_id、商品名/规格/编码/单价快照、数量和行金额 |
| `payment_attempt` | order_id、唯一尝试号、结果、金额、幂等引用、时间 |
| `shipment` | UNIQUE(order_id)、物流快照、发货和收货时间 |
| `refund_request` | UNIQUE(order_id)、原因、状态、金额、审核人、退货确认时间 |
| `idempotency_record` | UNIQUE(actor_scope, actor_id, operation, key)、规范请求摘要、资源引用 |
| `audit_event` | 操作者角色与 ID、操作、对象、请求 ID、允许记录的变更摘要、时间 |

状态和时间查询增加组合索引，至少覆盖订单 `(status, expires_at, id)`、`(customer_id, created_at, id)`、预留状态与订单、审计对象与时间。售后表本期一单一条，拒绝后可由同一申请更新重提，保留每次审计。

既有 V1～V3 Flyway 迁移保留，新增 V4 起增量迁移。现有 `CatalogService.updateProduct` 会移除未出现在请求中的 SKU，加入库存与交易后改为停用并保留原 ID。关联订单、库存、购物车的 SKU 使用 RESTRICT 外键，商品下架和规格停用影响新购买资格，已生成订单按快照履约。现有商品响应可追加字段，分页通过新增分页入口提供，既有列表入口在兼容期保留原响应结构并标记迁移计划。

种子数据升级需要保留原商品、运营修改、库存和订单。新建库和已有 V3 库分别验证。迁移以增加结构为主，删除字段安排到兼容版本退出以后。数据库恢复使用经过验证的备份及匹配的应用版本。

## 4. 下单、并发与幂等

结算预览接收 SKU 与数量，服务端返回当前商品资格、单价、总额与报价指纹。下单携带地址 ID、商品数量、预期总额、报价指纹和 Idempotency-Key。事务中重新读取当前售价、规格及商品资格，价格变化返回 `409 PRICE_CHANGED` 并让买家重新确认。地址归属由后端校验，下单时保存快照。

下单事务按以下顺序执行。

1. 校验已登录买家、请求上限，按 SKU 合并重复行并排序。认领幂等记录，相同键和相同规范请求返回原订单，相同键不同请求返回 409。
2. 买家行锁串行化同一买家下单，报价时锁定 SKU 及库存，重新检查上架、启用和价格。
3. 按 SKU 顺序获取库存悲观写锁，保留版本校验。在同一事务校验可用量、减少 available、增加 reserved，任一行失败回滚整单。
4. 保存待支付订单、快照、预留、库存流水和审计。清理本次已购买数量的购物车内容时锁定对应购物车行，保留并发新增的数量。
5. 同一事务保存幂等资源引用。提交成功后更新进程内业务指标，返回订单。

幂等键最长 128 字符，操作与操作者隔离。并发唯一冲突时结束当前事务，再开启只读事务查原结果，避免在已标记回滚的事务里继续查询。原事务回滚时幂等记录一同回滚，重试可以重新执行。首版保留已提交幂等记录，后续按业务保留窗口设计清理。请求本身非法时直接返回校验错误。

订单已存在时的库存动作统一先锁订单，再按 SKU 排序锁预留和库存。库存补货用数量增量及唯一调整请求号，人工减库存只能减少 available。数据库锁等待使用有限超时，死锁或暂时性失败返回可重试错误，客户端复用原幂等键。

## 5. 状态、支付和售后

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT
    PENDING_PAYMENT --> PAID: 模拟支付成功
    PENDING_PAYMENT --> CANCELLED: 买家取消或到期关闭
    PAID --> SHIPPED: 运营发货
    SHIPPED --> COMPLETED: 买家确认收货
    PAID --> REFUNDED: 审核通过并全额退款
    SHIPPED --> REFUNDED: 确认退货入库并退款
    COMPLETED --> REFUNDED: 确认退货入库并退款
```

| 动作 | 原子业务变化 | 重试或冲突处理 |
| --- | --- | --- |
| 支付成功 | 锁订单，检查待支付且 应用 UTC 时间早于 expires_at，记录成功支付，reserved 减少，预留变 CONSUMED，订单变 PAID | 已成功返回原结果，已取消或过期返回 409 |
| 模拟支付失败 | 保存失败尝试，订单仍待支付，保留库存至有效期 | 新尝试使用新键，同一尝试返回原结果 |
| 取消或到期 | 锁订单，预留从 RESERVED 变 RELEASED，reserved 减少、available 增加，订单变 CANCELLED | 已取消返回现态，已支付拒绝取消并进入退款流程 |
| 发货 | 锁订单，校验 PAID 且无处理中退款，保存物流快照，订单变 SHIPPED | 一单一物流，重复操作返回原记录 |
| 确认收货 | 校验归属与 SHIPPED，订单变 COMPLETED | 已完成返回原结果 |
| 退款申请 | 锁订单，保存整单退款申请，订单保留原状态，申请处于 REQUESTED | 同一订单同一申请，处理中的申请阻止发货与收货 |
| 未发货退款 | 审核通过，模拟退款成功，available 增加，订单变 REFUNDED | 已退款返回原记录，资金与库存只变更一次 |
| 已发货退款 | 审核通过后 WAITING_RETURN，买家提交退货信息，运营确认合格商品入库时模拟退款并增加 available | 拒绝申请后解除状态限制，重复入库返回原记录 |

首版采用整单全量可再次销售的退货，损坏商品处置后续扩展。退款申请状态采用 REQUESTED、WAITING_RETURN、SUCCEEDED、REJECTED，申请与订单一起加锁，支付和退款由服务端固定规则决定金额和结果。模拟支付只允许当前买家操作自己的订单，模拟失败由演示 profile 的受控参数提供。

使用 Spring 定时任务每 30 秒分批查找过期待支付订单，每批最多 50 条，再逐单事务检查状态并关闭。使用应用 UTC 时间判定过期。重启后扫描补偿，同一单被多个实例选中时由订单锁和状态检查保证一次释放。支付入口也即时检查过期，控制任务处理延迟。

真实外部支付接入时，需要补充异步通知认证、对账、已扣款但订单关闭的补偿和退款重试设计，再切换适配器。

## 6. API 与前端契约

沿用 `/api/store` 查询与 `/api/admin` 管理入口，错误沿用现有结构及请求 ID。新增操作接口使用 JSON，同源 Cookie 与 CSRF，ID 使用响应中的字符串或安全序列化方案避免 JavaScript 大整数丢失。

| 入口 | 路由与操作 | 权限与输入 |
| --- | --- | --- |
| 买家身份 | `/api/customer/auth/register,login,logout,me,csrf` | POST 注册、登录、退出，GET me/csrf，固定角色 CUSTOMER |
| 地址 | `/api/customer/addresses`、`/{id}` | GET/POST、PUT/DELETE，校验归属 |
| 购物车 | `/api/customer/cart/items`、`/{skuId}` | GET/POST、PUT/DELETE，数量及规格校验 |
| 确认订单 | `POST /api/customer/checkout/preview` | 商品、数量、地址 ID，返回报价 |
| 买家订单 | `/api/customer/orders`、`/{id}` | POST 下单、GET 分页列表与详情 |
| 订单动作 | `POST /api/customer/orders/{id}/cancel,payments,confirm-receipt,refunds` | 幂等键、资源归属、状态约束 |
| 买家退货 | `POST /api/customer/refunds/{id}/return` | 自己的申请及物流资料 |
| 运营库存 | `GET /api/admin/inventory`、`POST /api/admin/inventory/{skuId}/adjustments` | ADMIN、调整请求号、增量、原因 |
| 运营订单 | `GET /api/admin/orders`、`GET /api/admin/orders/{id}`、`POST /api/admin/orders/{id}/ship` | ADMIN、分页、物流、幂等键 |
| 运营售后 | `GET /api/admin/refunds`、`POST /api/admin/refunds/{id}/approve,reject,receive-return` | ADMIN、原因与幂等键 |
| 运营审计 | `GET /api/admin/audit-events` | ADMIN、有界分页和筛选 |

上表逗号列出各独立路由，具体 DTO 和响应样例由 Agent1 在每个模块交付时写入 OpenAPI 或仓库接口文档，包含错误码与重试语义。写操作重复请求返回原资源，状态冲突 409，数据校验 400，未登录 401，无权限 403，其他买家的资源返回 404。

管理员保留当前环境变量身份，买家使用数据库账户。认证 provider 按后台与买家入口明确选择，登录主体携带身份域及不可变主体 ID，避免同名账号跨角色匹配。同一浏览器共用会话时每次登录明确替换身份并轮换 session ID，前端以 me 结果显示当前角色。后端逐个校验角色及归属。

## 7. 监控与流量契约

Spring Boot 管理端口默认为 9091，业务端口 8080。内网管理 Service 暴露 health、info、prometheus，业务 Nginx 拒绝 `/actuator` 及子路径。Prometheus 直接采集管理 Service，抓取间隔初始 15 秒。接入前实测网络范围，仅允许监控来源访问管理端口。Flannel 当前能力下先确认 NetworkPolicy 是否有执行组件，再采用有效的网络隔离措施。

### 基础指标

| 信号 | 首批指标与解释 |
| --- | --- |
| 可用性 | Prometheus up、期望副本与可用副本、独立商城/API 探测成功率，分别覆盖采集、调度与用户路径 |
| HTTP | `http_server_requests_seconds_count/sum/bucket`，按 uri 模板、method、status 计算吞吐、5xx 和延迟 |
| JVM | `jvm_memory_used_bytes/max_bytes`、`jvm_gc_pause_seconds_*`、线程数、进程 CPU 和运行时间 |
| 连接池 | `hikaricp_connections_active/pending/max`、连接获取耗时与超时，判断排队和数据库压力 |
| MySQL | exporter 的 up、连接、Threads_running、慢查询计数、锁等待、InnoDB 读与缓存指标 |
| 容器与磁盘 | 已有 cAdvisor CPU、working set、OOM/重启及节点磁盘剩余，关联数据库卷所在文件系统 |

上表为目标指标族，Agent1 以当前依赖实际输出核对名称。HTTP 开启 histogram，初始边界 0.05、0.1、0.25、0.5、1、2、5 秒，限制只覆盖业务路由。P95 由 bucket 聚合计算，采集无流量时显示无样本。401/403、业务冲突、系统 5xx 分开呈现。Nginx 502 与静态资源故障用入口日志或探测补充。

### 自定义业务指标

| 指标 | 类型、有限标签 | 计数位置 |
| --- | --- | --- |
| `shop_order_creations_total` | Counter，traffic_source=browser/simulator | 新订单事务提交后 |
| `shop_order_rejected_total` | Counter，reason=stock/price/invalid/conflict/system | 每次下单尝试的终态失败，重试会新增尝试 |
| `shop_payment_attempts_total` | Counter，result=success/failed/expired | success/failed 提交后计数，expired 拒绝时计数（006-R 待修） |
| `shop_order_cancelled_total` | Counter，reason=buyer/expired | 真正取消事务提交后 |
| `shop_refund_completed_total` | Counter，stage=before_shipment/returned | 新退款成功提交后 |
| `shop_inventory_reservations_total` | Counter，result=success/insufficient | 每次预留操作的最终结果 |
| `shop_orders_current` | Gauge，status 为固定订单枚举 | 每 30 秒从数据库聚合刷新 |
| `shop_inventory_reserved_units` | Gauge，无 SKU 标签 | 每 30 秒聚合预留数量 |
| `shop_business_snapshot_last_success_timestamp_seconds` | Gauge | 聚合刷新成功后更新时间，失败保留旧值与时间 |

成功指标只在状态真正变化后计数，幂等重放返回原结果。afterCommit 与进程指标之间存在崩溃丢计数窗口，重启和采集间隔也会影响统计。财务金额、历史精确数量及对账从业务表计算，当前状态 Gauge 重启后重新聚合。

当前 Prometheus client 将 `_created` 保留为时间戳后缀，因此订单创建 Counter 最终采用可导出的等价名 `shop_order_creations_total`，不注册 `shop_order_created_total`；决定与验证见[架构决定](../aiops/DECISIONS.md)。

指标标签使用路由模板、结果枚举、状态和受控流量来源。请求 ID、买家 ID、订单 ID、SKU ID 和异常全文记录到脱敏日志。日志采用 JSON，包含时间、级别、应用版本、请求 ID、路由模板、状态码、耗时、错误码及必要业务引用，屏蔽地址、联系方式、密码、Cookie、Token 和 SQL 参数。

Agent1 提供 k6 脚本，支持仅浏览与完整购买两种模式。起始总速率 1 请求/秒、并发上限 2、运行 10 分钟，默认人工启动且到期退出。HTTP 超时、有限重试、合成买家、独立库存和运行 ID 随脚本交付。流量标识只用于实验筛选，前端传入值经服务端枚举归一化。运行满 1 分钟后，累计错误率高于 5% 时停止，并允许人工立即中断。高峰参数在基线记录后调整。

### 面板与告警

首批 Grafana 分业务概览、HTTP/JVM/连接池、MySQL 与容器关联三页，业务页显示下单速率、支付尝试成功率、库存失败、订单状态与快照新鲜度。支付尝试成功率的分母为支付尝试，订单支付转化率从订单数据库按创建时间窗口计算。

初始告警建议为采集 up=0 持续 2 分钟、业务探测失败 2 分钟、5 分钟内至少 20 请求且 5xx 比例大于 5%、至少 100 请求且 P95 大于 1 秒持续 5 分钟、连接等待大于零持续 2 分钟、聚合快照超过 90 秒未成功刷新。内存与磁盘告警复用现有监控并按新负载校准。每条配置 owner、影响、定位入口与恢复判定，通知目标在告警实施时确定。

## 8. S2 部署、数据与恢复

开发与首次业务验收沿用本机或 S4 Compose。S2 采用现有 containerd 与 Kubernetes，[S4 构建并离线交付](../aiops/handoffs/shop-offline.md)，前后端按唯一版本标签部署并记录内容 digest。`shop` 命名空间先运行单副本后端、前端、MySQL，Prometheus 和 Grafana 继续在 S3 采集。

| 组件 | 候选 CPU request/limit | 候选内存 request/limit |
| --- | --- | --- |
| backend | 200m / 1000m | 384Mi / 768Mi |
| mysql | 200m / 1000m | 512Mi / 768Mi |
| frontend | 20m / 200m | 32Mi / 128Mi |
| mysqld-exporter | 20m / 100m | 32Mi / 64Mi |

候选内存 requests 合计 960Mi，limits 合计 1728Mi。S2 历史总内存 3.6GiB，实际部署以最新 Allocatable、系统峰值、现有 Pod requests 和实测峰值共同决定。后端初始 Xmx=384Mi，为 metaspace、线程和直接内存留空间。MySQL 初始 buffer pool=256Mi、max_connections=30，后端连接池 max=10，按压测调优。

MySQL 使用单副本 StatefulSet、静态 local PV、PVC、Retain 回收策略和 node2 节点亲和性。预分配目录建议 `/var/lib/sre-shop/mysql`，按镜像 UID 初始化权限，并设置磁盘使用预算与告警。PV 容量声明需要配合磁盘监控，目录实际使用取决于所在文件系统。节点丢失后按备份恢复到新卷，恢复过程中业务不可用。

后端和前端首轮落在 node2。后端以 Recreate 更新避免小节点额外副本峰值，配置优雅退出和合理终止宽限期，发布存在短暂中断。后续会话共享与容量具备条件后再设计多副本。

startup probe 容忍 JVM 与迁移启动过程，liveness 只检测进程存活，readiness 显式纳入数据库连接检查。数据库不可用时后端摘除流量，定时任务等待恢复。MySQL 单独配置启动与健康检查，避免数据库故障引发后端反复重启。

内部 Service 连接 Nginx、backend 和 mysql。正式业务入口采用 HTTPS Ingress，控制器、域名和证书来源在部署任务核对，现阶段保留占位符。Cookie secure 在 HTTPS 环境启用。需要的 TLS 工作随实际入口集中解释和验证。数据库和管理端口仅走内网，凭证通过运行环境 Secret 注入，应用 ServiceAccount 关闭无用 token 挂载。

正式上线目标（007-R 暂缓，当前仅使用新建实验库）：数据库每日逻辑备份，初始保留 7 份，将备份加密副本存到独立于 S2 磁盘的受控位置 `<BACKUP_DESTINATION>`。学习环境目标 RPO 24 小时、RTO 2 小时，恢复演练后登记实测值。首次上线前执行一次独立测试卷恢复，核对订单、支付、库存与审计一致性。应用回滚选择与当前 schema 兼容的镜像，涉及业务数据恢复时先明确恢复点及期间数据影响。

## 9. 后续缓存与消息

Redis 先缓存商品读数据，短 TTL 配合提交后的失效处理，确认价格和库存始终查数据库。Redis 故障时按并发预算回源。RabbitMQ 先用于支付后通知，订单关键状态仍由本地事务完成。

接入消息时增加 outbox_event 与 consumer_inbox。Outbox 和订单事件在同一事务写入，发布器记录 broker confirm、有限重试及失败状态，事件 ID 稳定。消费者事务中以 UNIQUE(consumer, event_id) 去重，并与业务效果一起提交。重复投递和消息积压为必测场景。该阶段重新测量 S2/S3 容量，再决定组件落点。

## 10. 分阶段交付与集中验收

| 任务 | Owner | 交付 | 本阶段集中验收 |
| --- | --- | --- | --- |
| AIOPS-SHOP-003 | Agent1 | 买家身份、地址、购物车、库存基础、SKU 保留、增量迁移 | 两个买家隔离，后台权限正确，补货可售，旧 V3 升级保留数据 |
| AIOPS-SHOP-004 | Agent1 | 报价、订单、支付、取消、超时关闭与指标 | 浏览器完成购买，最后一件并发、重复请求、价格变化、支付取消竞争通过 |
| AIOPS-SHOP-005 | Agent1 | 发货、收货、全额退款、退货入库、运营审计 | 一单履约和两条退款路径通过，重复操作库存与支付记录一致 |
| AIOPS-SHOP-006 | Agent1 | 应用观测、脚本与候选配置 | 端点、短时冒烟与静态检查，整改见 [006-R](../aiops/reviews/shop-readiness.md) |
| AIOPS-SHOP-007 | Agent2 分阶段实施，Agent1 负责 I 和 K | 离线镜像、清单、持久化、交易、采集、面板、告警与演练 | 按[部署交接](../aiops/handoffs/shop-s2.md)分阶段集中验收 |
| AIOPS-SHOP-008 | Agent1 | 最小发布回滚后先 A 缓存，再 B 消息 | 分别验证缓存收益与故障回源、重复投递与积压恢复 |

Agent1 为每个交付提供前后端、迁移、接口契约、运行说明和验收脚本。交易相关并发与数据库约束使用真实 MySQL 8.4 验证，H2 可继续用于快速单测。每阶段只回归受影响流程和现有商品主路径，日常构建和接口检查可合并执行，集中提交一份结果与失败摘要。

重点验收包括以下场景。

- 同一买家使用同一幂等键并发下单只生成一个订单，同键改参数返回冲突。
- 库存仅剩 1，多买家同时购买，成功数量合计为 1，其他订单无部分占用。
- 多 SKU 下单任一缺货整单回滚，价格和地址由服务端校验及快照。
- 支付、取消、超时关闭竞争后只有一个终态，库存流水与预留一致。
- 退款与发货竞争满足状态约束，退货重复确认只补库存一次。
- 跨买家 ID 无法读取或修改订单、地址、退款，买家无法调用运营接口。
- 应用重启后过期订单得到补偿，Gauge 可重建，未完成交易状态可继续查询。
- 上架、规格编辑、迁移、商品图片与现有商城 API 保持回归通过。

## 11. 设计复核与待实施项

方案结论为有条件通过学习环境分阶段开发。Agent3 已按现有代码、数据库约束和节点记录完成设计自查，独立代码评审和运行验证在对应交付中进行。

| 风险 | 等级 | 负责人及处理时点 | 复验 |
| --- | --- | --- | --- |
| SKU 删除破坏交易历史、库存竞争 | 高 | Agent1，003/004 | V3 升级、SKU 停用和 MySQL 并发测试 |
| 买家与管理员认证混用或资源越权 | 高 | Agent1，003 | 同名账号、会话切换、跨买家与跨角色测试 |
| S2 单节点数据库和资源竞争 | 高 | Agent2，007 | 最新容量记录、负载基线与独立卷恢复 |
| 管理端点经业务入口暴露 | 高 | Agent1，006；Agent2，007 | 业务入口拒绝管理路径，监控内网抓取成功 |
| 业务成功指标在进程崩溃时丢计数 | 中 | Agent1，004/006 | 数据库聚合与指标语义说明、重启实验 |
| 消息重复和缓存陈旧 | 中 | Agent1，008 | 重复投递与更新后缓存读取实验 |

关联 [建设方案](COMMERCE_PLAN.md)、[任务表](../aiops/TASKS.md)和 [Agent1 交接](../aiops/handoffs/commerce-core-agent1.md)。
