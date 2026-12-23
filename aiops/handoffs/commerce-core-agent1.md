# Java 电商交易开发交接

| 字段 | 当前内容 |
| --- | --- |
| 项目和任务 | AIOps，AIOPS-SHOP-003 至 008，见[任务表](../TASKS.md) |
| 原 Owner 与接手者 | Agent3 提供架构，Agent1 为 003～006、008 的开发 Owner，领取时记录接手与分支 |
| 状态和基线 | 003 DONE、004 DONE、005 DONE、006 REVIEW、006-R REVIEW、007-K REVIEW；实际分支 `main`，006 开发基线 `3d791f1`，恢复基线 `37c78f0`。003～004 已随 `fda5fde` 提交推送，运营后台快捷导航与商品分页已随 `db5b689` 提交推送，005 已随 `3d791f1` 提交推送；006 已随 `cd44691` 提交推送。006-R 已随 `6d83fc0` 提交推送；007-K 第三轮定稿修改保留在工作区未提交，详见[交付交接](shop-006r-007k.md) |
| 已完成 | 商品模块可运行；003 的买家身份域、地址、持久化购物车、库存/幂等流水、SKU 停用保留、V4 迁移及前后台界面已提交；004 的报价、订单快照、库存预留、模拟支付、取消、超时补偿、订单页面和业务指标已提交；005 的整单发货收货、未发货直接退款、退货入库退款、拒绝重提、库存回补、运营审计、V6 迁移及前后台页面已提交；自动化、真实 MySQL 8.0.28 与 S4 集中验收通过；006 已交付管理端口隔离、HTTP SLO 直方图、ECS JSON 访问日志、快照新鲜度 Gauge、k6 浏览/购买脚本、三页面板、抓取片段与六条告警候选；006-R 完成应用整改且后端 27 项/前端构建/契约测试通过；007-K 完成候选清单和规则静态验证 |
| 下一步 | 006-R 与 007-K 等待 Agent3 独立复核；Agent2 按 007-B～G 在 S2 实拉第三方镜像、部署商城、应用六条 NetworkPolicy 并做正反实测及采集验收。当前完整证据见[006-R/007-K 交接](shop-006r-007k.md)。 |
| 设计依据 | [交易与可观测性架构](../../docs/COMMERCE_ARCHITECTURE.md) |
| 写集 | 003～006、008 使用 applications/shop/、任务/项目/全局状态及本任务交接；006 可新增 aiops/manifests/shop/ 下的监控候选配置，沿用现有面板 provisioning |
| 实施 Owner | Agent2 负责 007，用户执行 S2 及网络变更，开始时再登记准确清单和实施写集 |
| 验证 | 2026-12-22：后端 18 项通过；前端 `npm run build` 通过；k6 `v2.4.0` 短时浏览与完整购买冒烟失败率 0；MySQL 8.0.28 上 V3→V4、V4→V5、V5→V6 保真升级及交易/售后闭环通过；用户确认 S4 集中验收通过，少量非阻塞 bug 待补充细节。006 的 10 分钟流量、集群抓取和面板实查仍待 S4/S2 |

## AIOPS-SHOP-006 交付与待验收

2026-12-22，Agent1 在 `main` 上以 `3d791f1` 为开发基线完成应用侧观测与部署候选；写集为 `applications/shop/`、`aiops/manifests/shop/`、任务/项目/全局状态和本交接。实现与首轮文档已随提交 `cd44691`（`feat(shop): add observability and load simulation`）提交并推送到 `origin/main`。

### 已交付

| 范围 | 内容 | 本地证据 |
| --- | --- | --- |
| 端口与安全边界 | Spring Boot 管理端口为 `SHOP_MANAGEMENT_PORT`（默认 `9091`），业务端口仍为 `8080`；Compose 将 `9091` 映射为宿主 `127.0.0.1`；Nginx 对 `/actuator` 及子路径返回 404；Vite 开发代理分开指向业务和管理端口 | `ObservabilityEndpointIntegrationTest` 同时启动真实随机业务/管理端口：业务端口 `/actuator/prometheus` 为 404，管理端口为 200，`/actuator/info` 为 200 |
| HTTP 指标 | `http_server_requests_seconds_*` 开启 SLO histogram，边界 `0.05/0.1/0.25/0.5/1/2/5` 秒；MeterFilter 排除 `uri` 以 `/actuator` 开头的记录；路由使用模板 | 同一集成测试实际抓取到 histogram bucket（含 `le="0.05"`、`le="0.1"`）、`uri="/api/store/categories"`，且无业务 `/actuator` 序列 |
| 结构化日志 | 控制台改为 ECS JSON，服务名/版本/环境由配置注入；每个 `/api/` 请求输出一条 `com.sreai.shop.access`，MDC 包含 requestId、httpMethod、route、httpStatus、durationMs、errorCode；不读取或输出查询串、请求体、Cookie、Authorization 或任意响应正文 | `AccessLogIntegrationTest` 验证 200 与 401 事件字段；带敏感标记的 query/header/cookie 未进入事件；`GlobalExceptionHandler` 与 `SecurityErrorWriter` 均写入受控错误码 |
| 业务快照新鲜度 | 新增 `shop_business_snapshot_last_success_timestamp_seconds`；仅在订单/库存聚合成功后推进，失败保留上次时间与旧 Gauge | Prometheus 抓取测试看到该指标；原聚合异常处理和 Counter 去重规则未变 |
| k6 脚本 | `browse.js` 每次迭代恰发 1 个 GET，默认 1 请求/秒；`purchase.js` 以 9 个正常路径请求组成注册→地址→购物车→报价→下单→支付闭环，默认每 9 秒一笔、均值约 1 请求/秒；两者 10m、2 VU、5s timeout、读重试 1、runId、合成买家、`X-Shop-Traffic-Source: simulator`、专用 SKU/库存前置校验、错误率阈值与 Ctrl+C | k6 `v2.4.0` `inspect` 通过；临时 H2 后端 4 秒浏览冒烟 0 失败；7 秒购买冒烟完成 4 笔、36 个请求、0 失败，SKU `100→96`，`shop_order_creations_total{traffic_source="simulator"}=4`、`shop_payment_attempts_total{result="success"}=4` |
| Grafana 候选 | `aiops/manifests/shop/grafana-shop-dashboards.patch.yaml` 可合并进现有 `grafana-dashboard-hosts`：业务概览 10 面板、HTTP/JVM/连接池 12 面板、MySQL 与容器 12 面板；数据源 uid 为 `prometheus`，schema 39 | 三个内嵌 JSON 均由解析脚本成功解析并核对 uid/面板数；未导入 Grafana，PromQL 尚未在集群数据源执行 |
| 抓取与告警候选 | `prometheus-shop-scrape.yaml` 指向 `backend.shop.svc.cluster.local:9091`，间隔 15s；`prometheus-shop-alerts.yaml` 含目标 down、业务探测失败、5xx、P95、Hikari pending、快照过期六条，带 owner/impact/locate/recovery；MySQL 与容器面板假设 MySQL Exporter job=`mysql` | 清单已交付；没有修改 S1–S3 的 Prometheus、Grafana 或 Alertmanager，需 007 实施并实测 |
| 自动化与构建 | 新增两个观测集成测试；原订单测试不再从业务 MockMvc 访问已隔离的管理端点，改为断言 MeterRegistry 并保留观测测试的真实 HTTP 导出 | Maven `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0`；`npm run build` 成功（`vue-tsc --noEmit` + Vite，双入口产物） |

`simulation_flow_failed` 与 `http_req_failed` 是 k6 客户端指标：前者在 `browse.js`/`purchase.js` 中用 `new Rate('simulation_flow_failed')` 定义，按一次浏览或完整购买流程记录成功/失败；后者由 k6 内置。二者只用于 k6 摘要与阈值停机，不由 Java 定义，也不会出现在应用的 `/actuator/prometheus`。服务端仍以 `http_server_requests_seconds_*`、`shop_*`、JVM 与 Hikari 指标准确观测。

### 环境侧待验收（007-C 至 F）

1. 本机没有 Docker。未运行 Compose 构建/启动，也未在 S4 上拉取本轮代码验证容器侧 `9091` 回环映射与 Nginx 404。
2. k6 冒烟不是 10 分钟基线。需在 S4 或 S2 的合规入口按默认 1 请求/秒、2 VU、10 分钟分别运行浏览与购买，并保存摘要；专用购买 SKU 库存按运行时长准备。
3. k6 的 `abortOnFail` 在运行至少 1 分钟后按累计错误率判断是否超过 5%，不是严格的 1 分钟滑动窗口；若验收要求滑动窗口，由后续观测控制器补充。
4. 三页 JSON、查询文本和告警规则只完成静态解析/检查，尚未在 Prometheus 数据集上逐条执行；MySQL Exporter 未接入，`mysql_*` 指标名和 job 标签需 007 按实际 exporter 版本核对。
5. 既有少量非阻塞业务 bug 仍缺现象，不在 006 中推断或扩大修复范围。

### 给 AIOPS-SHOP-007 的实施输入

1. 在 `shop` 命名空间部署应用时保留业务 `8080` 与独立管理 `9091`；为后端创建仅集群内可达的管理 Service（9091），不要把管理端口经 Ingress/NodePort/公网入口暴露。确认监控 namespace 到该 Service 的网络路径；在 Flannel/NetworkPolicy 能力未确认前使用当前已验证的控制面网络隔离。
2. 备份现有 `monitoring/prometheus-config`，把 `prometheus-shop-scrape.yaml` 合并进 `scrape_configs`，用 `promtool check config` 校验后热加载；验收 `up{job="shop-backend"}=1`、业务路由 histogram 与业务 Counter/Gauge 可查。
3. 备份 `monitoring/grafana-dashboard-hosts`，用 `--type=merge` 应用三页 patch，确保原 `hosts-overview.json`、`cluster-overview.json` 和新三键都保留且长度非零；等待 provider 扫描后逐页核对查询。
4. 按实际部署方式挂载 `prometheus-shop-alerts.yaml`，确认规则文件被 `rule_files` 加载。业务探测规则假设 `probe_success{job="shop-business-probe"}`；007 必须部署并命名探测任务，否则不要把该规则当成已生效。MySQL/容器面板假设 job=`mysql`、`kube-state-metrics`、`kubelet-cadvisor`、`node-exporter`，部署前核对标签。
5. 为 007 验收准备独立的合成专用商品/库存，在 S4 或 S2 外部受控入口运行 k6 10 分钟；不回传密码、Cookie、CSRF 令牌或真实买家信息。

## AIOPS-SHOP-005 集中验收结果

实现基线 `db5b689`，工作分支 `main`，已随提交 `3d791f1` 提交推送。新增 V6 迁移 `shipment`（一单一条物流快照）、`refund_request`（一单一条整单退款申请）与 `audit_event`（脱敏运营审计）；新增 `fulfillment`、`refund`、`audit` 模块和 `AfterSalesService`、`OrderViewService`，扩展订单响应包含 `shipment`、`refund`。买家端「我的订单」与运营端「订单与售后 / 运营审计」页面已接入。

| 用例 | 本地结果 | 证据 |
| --- | --- | --- |
| 整单发货与确认收货 | 通过 | 仅 `PAID` 且无处理中退款可发货，保存物流快照后订单变 `SHIPPED`，一单一物流；买家本人确认收货后变 `COMPLETED`。重复发货、重复确认收货或换幂等键重放不产生第二条物流记录，也不重复改状态 |
| 未发货全额退款 | 通过 | `PAID` 订单申请退款为 `REQUESTED`；审核通过即模拟退款成功、订单变 `REFUNDED` 并按 SKU 顺序回补可售库存；审核前处理中申请阻止发货与收货；重复审核/重复申请只回补一次 |
| 已发货/已完成退货退款 | 通过 | 已发货或已完成订单审核通过进入 `WAITING_RETURN`，不立即回补库存；买家提交退货物流后运营确认入库才模拟退款并回补库存；订单 `COMPLETED → REFUNDED`，退款 `WAITING_RETURN → SUCCEEDED` |
| 驳回与重提 | 通过 | 只有 `REQUESTED` 可驳回；驳回后买家补充原因沿同一 `refund_request` 重提并保留审计；`WAITING_RETURN`、`SUCCEEDED` 申请驳回返回 `REFUND_NOT_REJECTABLE` / `REFUND_ALREADY_SUCCEEDED` |
| 幂等、隔离与身份 | 通过 | 所有售后写接口要求 `Idempotency-Key`，同键同内容返回原结果、同键改内容返回 `IDEMPOTENCY_CONFLICT`；跨买家确认收货、退款、退货返回 404；买家调用运营售后接口 403；缺少幂等键 400 |
| 库存与支付一致性 | 通过 | 退款回补使用 `inventory_movement.request_no = ord-{orderId}-refund-restock-{skuId}` 防重复入账；重复入库、换键重放只产生一条 `REFUND_RESTOCK`；支付记录仍只有原支付成功一条，不产生第二次扣款 |
| 审计与指标 | 通过 | 下单、支付成功/失败、取消、超时关闭、库存调整、发货、收货、退款申请/审核/驳回/退货物流/入库/完成均写 `audit_event`，摘要不含地址、联系方式、密码或令牌；`shop.refund.completed{stage=before_shipment|returned}` 在事务提交后计数；`GET /api/admin/audit-events` 支持动作、对象类型、对象 ID 与有界分页 |
| 自动化与前端构建 | 通过 | 后端 `Tests run: 16, Failures: 0, Errors: 0, Skipped: 0`（新增 `FulfillmentRefundIntegrationTest` 3 项：服务层两条退款路径与 HTTP/安全/审计）；`npm run build` 通过（`vue-tsc --noEmit` + Vite 生产构建，包含 `index.html` 与 `admin.html`） |
| MySQL 8.0.28 V5→V6 与真实 HTTP | 通过 | 旧 `shop` 库 V5、28 商品、60 SKU、1 订单、60 库存原地升级 V6，存量数据保留并通过 Hibernate `validate`；真实 HTTP 完成新买家注册、地址、对已上架 SKU 2 报价下单、支付成功、运营发货、确认收货、申请退款、审核待退货、提交退货物流、确认入库退款；最终订单 `REFUNDED`、退款 `SUCCEEDED`，SKU 2 库存 `10/0 → 9/0 → 10/0`，回补流水 1 条、支付尝试 1 条、审计 9 条；相同幂等键重放库存不变，`shop_refund_completed_total{stage="returned"}=1`；重启后端后 Flyway 无新迁移，退款、审计与 `shop_orders_current{status="refunded"}=1` 仍在 |

2026-12-21 用户确认 S4 集中验收通过，`AIOPS-SHOP-005` 已随提交 `3d791f1` 提交推送并转为 `DONE`；`AIOPS-SHOP-003`、`AIOPS-SHOP-004` 随同批 S4 验收一并转 `DONE`。用户反馈仍有少量非阻塞 bug，具体现象待补充后另立修复项，不阻塞进入下一阶段 `AIOPS-SHOP-006`。

## AIOPS-SHOP-004 集中验收结果

| 用例 | 本地结果 | 证据 |
| --- | --- | --- |
| 服务端报价与快照 | 通过 | 结算按地址、启用 SKU 和服务端价格重算总额与指纹；旧价格/地址指纹返回 `PRICE_CHANGED`；订单保存商品、SKU、成交价与收货地址快照，后续修改不影响历史展示 |
| 下单与支付幂等 | 通过 | `Idempotency-Key` 重放返回原订单或支付结果，同键改参数返回冲突；顾客订单、取消和支付只作用于本人，跨买家为 404；运营接口只读并需 ADMIN |
| 整单库存预留 | 通过 | 买家行锁、SKU 固定顺序锁、库存行锁与唯一约束共同控制并发；任一 SKU 不可售或不足则整单回滚；支付成功消费预留，失败保留；重复取消及超时补偿只释放一次 |
| 最后一件并发 | 通过 | H2 自动化通过；MySQL 8.0.28 用两个独立买家真实并发抢同一 SKU 数量 1，结果一个 `201`、一个 `409 STOCK_INSUFFICIENT`，库存 `0/1`，仅一单一条 `RESERVED`；取消后 `1/0` 且预留为 `RELEASED`。实测曾发现报价先普通读库存、后悲观锁定导致 500，已改成创建报价起按 SKU 顺序锁库存并复测 |
| 支付与取消竞争 | 通过 | H2 自动化覆盖两个终态分支；MySQL 8.0.28 用同一买家两个独立会话并发，取消成功时支付返回 `409 ORDER_NOT_PAYABLE`，库存 `1/0`，只存在一次释放，未同时消费与回补 |
| 超时补偿与重启 | 通过 | 30 秒调度扫描、每单独立 `REQUIRES_NEW` 事务、重启后重新扫描；过期幂等、支付过期、并发状态竞争由自动化覆盖；真实 MySQL 后端重启后订单、支付结果、库存与流水仍在 |
| 前后台与指标 | 通过 | 商城完成购物车结算、地址选择、订单列表、模拟支付成功/失败和取消；运营可只读查看订单快照。`npm run build` 通过；Counter 在事务提交后记录，Gauge 定期刷新，Prometheus 实际输出可抓取 |
| MySQL 8.0.28 升级与闭环 | 通过 | 旧 V4 库原地升级 V5 后保留 28 商品、60 SKU、2 买家、1 地址、1 购物车和原库存；真实 HTTP 完成新买家注册、地址、购物车、报价、幂等下单、支付失败/成功和运营查询。S4、Compose MySQL 8.4、真实浏览器尚未在本轮执行 |

指标命名保留一项有意偏差：当前 Prometheus client 将 `_created` 保留为时间戳后缀，`shop_order_created_total` 会使抓取端点返回 500，因此订单创建成功 Counter 使用等价名 `shop_order_creations_total`。其余约定名称未变，决定见[架构决定](../DECISIONS.md)。

## AIOPS-SHOP-003 集中验收结果

| 用例 | 本地结果 | 证据 |
| --- | --- | --- |
| 买家 A/B 隔离 | 通过 | 地址和购物车只按会话中的买家 ID 查询；越权地址/购物车返回 404，A/B 购物车独立；地址旧版本返回 `ADDRESS_VERSION_CONFLICT` |
| 身份域隔离 | 通过 | 同名 `admin` 可分别注册为买家、登录管理员；入口选择独立认证 provider，登录轮换 session ID 并替换当前身份；跨角色访问返回 403 |
| 库存与幂等 | 通过 | 库存只允许非零增减、不能降为负数；同一 `requestNo` 同内容重放返回原流水，同号不同内容返回 `ADJUSTMENT_REQUEST_CONFLICT` |
| SKU 历史保留 | 通过 | 编辑请求移除规格时置 `enabled=false`，原 SKU ID/编码、库存和购物车引用保留；商城隐藏，历史购物车返回 `purchasable=false`；商品关联已取消 orphan removal |
| V3→V4 保真 | 通过 | MySQL 8.0.28：迁移前后 28 商品、60 SKU 的计数、ID 范围和 ID 合计一致，商品及 SKU 内容 MD5 相同，27 张图片保留；新增 60 条零库存，旧 SKU 外键改为 RESTRICT |
| 空库初始化 | 通过 | MySQL 8.0.28 全新库应用 V1～V4：8 分类、27 商品/27 图、59 SKU、59 条零库存；H2 空库同样通过 |
| 重启持久化 | 通过 | 真实 MySQL 后端重启后重新登录，买家地址、数量 2 的购物车、库存 12 仍在；原库存请求号重放仍返回 `0 → 12`。文件库自动化同时验证商品、BCrypt 账号、地址、购物车与库存 |
| 现有商品回归与前端 | 通过 | 原有商品/分类/权限测试保留；后端合计 9 项无失败；商城和运营双入口 TypeScript 检查及 Vite 生产构建通过 |

本轮没有执行 S4 拉取/发包、Compose 的 MySQL 8.4 镜像或真实浏览器像素/交互走查。因此 003 保持 `REVIEW`，不标记 `DONE`。下一轮由用户按[电商 README](../../applications/shop/README.md)的“集中验收步骤”执行并回传脱敏结果。

## 003～005 历史开发要求

003～005 已完成。当前以[任务表](../TASKS.md)和[部署交接](shop-s2.md)为准。

接手先看根规则、开发角色、项目台账及架构。当前工作区已有 S4 收尾记录与本轮架构文档修改，重叠台账按具体条目合并。代码仍从现有 Spring Boot 和 Vue 项目扩展。V1～V3 迁移保留，新 schema 从 V4 开始。

重点落实 SKU 停用替代删除、身份域隔离、资源归属校验、报价重新确认、订单锁与库存条件更新、幂等唯一约束、过期补偿和事务提交后指标。MySQL 并发验收需要覆盖真实事务行为。

## 首个交付的验收

1. 买家 A/B 可注册登录，维护各自地址并使用持久化购物车，越权访问返回约定错误。
2. 同名管理员和买家按入口正确认证，会话切换后角色明确，运营接口只有 ADMIN 可用。
3. 运营可增减可用库存，重复调整请求只生效一次，SKU 停用保留原 ID。
4. 旧 V3 库能升级且保留原商品和图片，空库可初始化，重启后地址、购物车和库存存在。
5. 前端构建、后端针对性测试、现有商品主路径通过，记录真实 MySQL 版本与结果。

## 设计默认值与后续确认

首版单仓、人民币、整单支付/发货/退款，30 分钟未支付自动取消，模拟支付物流。域名、证书来源、镜像仓库和独立备份目的地由部署任务补齐。003 的本地开发可以直接按本文和架构推进。
