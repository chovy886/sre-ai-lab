# S2 商城部署清单（007-K 候选）

本目录是 `AIOPS-SHOP-007-K` 的当前部署清单候选。Agent2 的 007-A 已确认 S2 为 `node2`，首轮 MySQL 静态卷预算为 `10Gi`、路径为 `/var/lib/sre-shop/mysql`，清单已按这些参数校准。用户选择 GitHub Actions + 私有 GHCR 后，后端与前端固定为提交 `8444c87` 构建出的 GHCR 摘要，并通过 `ghcr-pull` 在 node2 实际拉取运行；MySQL、MySQL Exporter 与 Blackbox 按 Agent2 核对的 Docker Hub 官方多架构索引摘要固定为“标签 + 摘要”引用。MySQL 8.4.4 初始化和 Pod 重建持久化、Exporter `mysql_up=1`、前后端探针与端口隔离、浏览器下单购买及后端重启后订单保留均已通过；五条业务 NetworkPolicy 已通过真实来源正反测试，`default-deny`、Blackbox、Prometheus 抓取与告警接线仍由 007-A/D～G 验证。

Harbor 留给后续 CI/CD 项目。后续正常发布由 GitHub Actions 构建并推送私有 GHCR；node2 使用 `ghcr-pull` 拉取固定摘要，完整引用和 `SHOP_APP_VERSION` 已同步到工作流提交。007-I 的离线 `r2` 镜像保留为历史证据和临时回退材料，不再代表当前清单。正式域名、外部入口控制器的域名/TLS 验证和独立备份目的地均暂缓，不作为本轮内网实验部署前置条件，也不能据此宣称生产就绪或已有可恢复备份。

## 目录与入口

| 文件 | 内容 |
| --- | --- |
| `kustomization.yaml` | 同时渲染 `shop` 与 `monitoring`，两个子目录分别保持命名空间 |
| `shop/` | Namespace、无权限 ServiceAccount、node2 静态 local PV/PVC、MySQL StatefulSet、独立 MySQL Exporter Deployment、前后端 Deployment、五个 Service、NetworkPolicy 候选 |
| `monitoring/` | Blackbox Exporter、探测模块；Alertmanager 路由为单独的未接线占位文件 |
| `prometheus-shop-scrape.yaml` | 三个 Prometheus job：后端管理端口、MySQL Exporter、经前端业务入口的只读商品探测 |
| `prometheus-shop-alerts.yaml` | 18 条告警候选，含目标中断、序列缺失、业务探测异常、过期补偿和库存对账 |
| `prometheus-shop-rules.test.yaml` | Prometheus 规则单元测试，覆盖正常、失败、缺失、首次启动宽限与恢复 |
| `grafana-shop-dashboards.patch.yaml` | 原有三页面板候选，007-D/E 合并后实查 |

`kubectl kustomize aiops/manifests/shop` 只做本地渲染。渲染结果中 23 个资源均带字段 schema 校验；当前工具不能替代集群 API discovery、准入控制、CNI 或实际镜像拉取验证。

## 已确认参数与暂缓项

| 参数或候选 | 依据 | 约束 |
| --- | --- | --- |
| S2 `node2` | 007-A 已回传节点名、Allocatable、已有申请和 MemAvailable 约 2.83 GiB | Backend、Frontend、MySQL 与独立 Exporter 的 nodeSelector 和 PV node affinity 均固定为 `node2`；实际峰值仍由 007-E 验证 |
| local PV `10Gi`、`/var/lib/sre-shop/mysql` | 007-A 确认 node2 根盘约 55 GiB 可用，同意首轮 10Gi 预算 | `Retain`、RWO、`shop-local`；PV 只记账且不执行目录配额。007-B 已准备目录并验证 MySQL 重建持久化，独立新卷恢复仍归 007-R |
| 四个商城资源的 requests/limits | 007-A 调度预算与后续 007-E 峰值验证 | 后端 200m/1、384Mi/768Mi；MySQL 200m/1、512Mi/768Mi；前端 20m/200m、32Mi/128Mi；Exporter 20m/100m、32Mi/64Mi。四项 requests 合计 440m/960Mi，加 node2 既有申请后为 690m/1144Mi |
| 后端与前端 GHCR 镜像引用 | GitHub Actions 提交 `8444c87` 的 Summary 与 node2 前端实拉结果，见[现场记录](../../handoffs/shop-s2.md) | 清单固定 `ghcr.io/chovy886/sre-ai-lab-{backend,frontend}@sha256:...`、`imagePullPolicy: IfNotPresent`，Pod 模板引用 `imagePullSecrets: ghcr-pull`；后端 `SHOP_APP_VERSION` 与工作流标签一致。每次代码发布必须更新摘要，不能用可移动标签代替回滚证据 |
| MySQL、Exporter 与 Blackbox 镜像 | Agent2 2026-12-23 从 Docker Hub 官方标签 API 核对的官方多架构索引摘要，见[现场记录](../../handoffs/shop-s2.md) | 固定为官方“标签 + 完整 sha256 摘要”，设 `imagePullPolicy: IfNotPresent`；不套用前后端的离线 `Never` 策略。MySQL 8.4.4 和 Exporter 已在 node2 实际运行，Blackbox 仍由 007-D 验证镜像拉取与探测配置；Harbor 不属于 AIOps 本轮范围 |
| MySQL `8.4.4` 候选 | Compose 候选与 Exporter 配置核对 | 当前自动化只证明 H2 行为，既有实库证据为此前 MySQL 8.0.28；目标机兼容性与恢复仍需 007-B 实测 |
| `0d2b0aab2063-r2` 版本、`shop-staging` 环境 | 007-I 发布标签和当前实验环境 | `SHOP_APP_VERSION` 与镜像标签一致；Cookie 的 `secure=true` 保留，正式 HTTPS 入口延期验证 |
| 正式域名、外部入口控制器与独立备份 | 用户决定暂缓 | 清单不创建 Ingress、证书、DNS 或备份 CronJob。当前 frontend NetworkPolicy 只允许 `monitoring` 执行集群内只读探测；将来批准外部入口时再增加选定控制器的来源规则 |

Backend、Frontend、MySQL 与 Exporter 均固定在 S2 node2 是首轮单副本方案。若 007-E 发现内存峰值或根盘增长超出预算，先调整预算或方案并评审，不能直接改成多副本或跨节点数据库。独立备份目的地、RPO/RTO 与 007-B 新卷恢复继续暂缓，[backup-restore.md](backup-restore.md) 仅保留边界和恢复检查，不能表述为已具备备份能力。

第三方镜像固定引用（均为 Docker Hub 官方多架构索引，含 `linux/amd64`；同一引用同时用于 initContainer 与主容器时保持一致）：

- MySQL（initContainer 与主容器）：`mysql:8.4.4@sha256:23818b7d7de427096ab1427b2e3d9d5e14a5b933f9a4431a482d6414bc879091`
- MySQL Exporter：`prom/mysqld-exporter:v0.17.1@sha256:1b32a902c96430246833f7afa387e687c28df9255720d45f053740e8fb946874`
- Blackbox Exporter：`prom/blackbox-exporter:v0.26.0@sha256:92e05d5fe0df01d3980518dc42f07b778a8997048b57392ebc7f7391ebd7bb06`

## 密钥引用

仓库不含 Secret 值。Agent2 在目标集群创建或由受控外部系统注入以下名称：

| Secret | 必需键 | 使用方 |
| --- | --- | --- |
| `ghcr-pull` | `.dockerconfigjson` | 前后端 Pod 的 `imagePullSecrets`，由 kubelet 向 node2 containerd 提供只读 GHCR 拉取凭证 |
| `shop-db-credentials` | `MYSQL_DATABASE=shop`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD` | MySQL 初始化；后端只读取业务用户键，不注入 root 密码 |
| `shop-admin-credentials` | `username`、`password` | 后端环境变量；密码至少 8 字符 |
| `shop-mysql-exporter` | `username`、`password` | 独立 MySQL Exporter Deployment，经 `mysql.shop.svc.cluster.local:3306` 连接数据库 |

业务用户只拥有 `shop` 库所需权限。Exporter 使用单独的最小权限账号；007-B 在首次初始化或恢复验证时创建并验证，密码不得出现在命令行参数、仓库或日志。任何真实凭证只存储在约定 Secret，不写入本目录。

## 部署与隔离检查

部署前 Agent2 先只读核对节点名、磁盘目录、镜像 digest、现有 `monitoring` 命名空间与 Prometheus 配置。保留实时 Prometheus、Alertmanager 和 Grafana 配置备份。按 Namespace/Secret/存储与 MySQL/后端/前端/监控的顺序执行，首次初始化和删除操作不在无人复核时运行。

1. 静态 PV 目录由 Agent2 在 S2 准备并核对挂载点。StatefulSet 的 initContainer 只修正该目录属主，MySQL 容器以 UID/GID 999 运行。Exporter 是独立 Deployment，通过 MySQL Service 与专用最小权限账号采集，不读取 root 密码；Exporter 停止、重启或未就绪不改变 MySQL Service 的端点。007-B 已由用户确认 Pod 重建持久化、Exporter 停止期间数据库读写和恢复后 `mysql_up=1` 全部通过。后端与前端由 node2 使用 `ghcr-pull` 拉取固定摘要，缺失或权限失败时保留拉取事件，不退回未经验证的本地镜像。
2. 后端启动/存活探针只访问管理端口 `9091/actuator/health/liveness`，就绪探针访问 `9091/actuator/health/readiness`。存活只反映进程状态，就绪显式包含 `readinessState,db`。数据库断开时 Kubernetes 应只摘除后端业务流量。
3. 业务 Service `backend:8080` 只路由到就绪实例。独立 `backend-management:9091` 设置 `publishNotReadyAddresses=true`，Prometheus 抓取它而非业务 Service。单副本先用静态目标；扩容前改为逐 Pod 发现并重新验证标签和告警。
4. Nginx 业务入口对 `/actuator`、`/livez`、`/readyz` 返回 404，且只代理 `/api/` 到后端业务端口。业务只读探测经 `frontend` Service 访问指定已发布商品，并匹配 JSON 中的 slug，不能把 Nginx 的 200 HTML 当成 API 健康。
5. 六个 NetworkPolicy 只允许 DNS、Nginx→后端、后端→MySQL、Exporter→MySQL 和 `monitoring` 抓取前端、后端管理/Exporter 端口。Agent2 已在三节点启用 containerd NRI 并部署 `kube-network-policies:v1.1.3`，三个执行器 Pod 均完成初始同步。`allow-dns` 选择 `shop` 中所有 Pod 并声明 Egress，单独应用会让所有未列出的出站流量先被拒绝。因此除 `default-deny` 外的五条相互依赖规则已作为一个变更集应用。基础回归与真实来源正反测试通过：4 个商城 Pod 仍 Ready/restarts 0，前端到后端、监控到前端/后端管理/Exporter、后端与 Exporter 到 MySQL 的允许路径正常；越权端口和未授权命名空间的访问均被拒绝，原有 11 个 Prometheus 目标仍全部 `up`。`default-deny` 尚待应用，届时完成最终验收。

正式外部 Ingress、DNS、证书与 HTTPS 由用户暂缓，未由本目录创建。前端 Service 当前只供集群内业务探测；将来增加外部入口时，先评审控制器来源和 TLS，再扩展 NetworkPolicy。需要临时排障时由 Agent2 提供受控步骤，不能把管理端口写入业务入口。

## Prometheus、Alertmanager 与 Grafana 接线

`monitoring/kustomization.yaml` 只直接创建 Blackbox Exporter 和它的配置。`prometheus-shop-scrape.yaml`、`prometheus-shop-alerts.yaml` 是唯一语法源，避免 ConfigMap 内复制规则造成漂移。007-D 从这两个文件生成/合并 ConfigMap，再挂载到现有 Prometheus：

```text
kubectl -n monitoring create configmap prometheus-shop-rules \
  --from-file=shop-alerts.yml=aiops/manifests/shop/prometheus-shop-alerts.yaml \
  --dry-run=client -o yaml
```

生成的 YAML 先作为候选保留，由 Agent2 与实时配置备份比较。将规则文件路径加入 `rule_files`，将 `prometheus-shop-scrape.yaml` 的列表项追加到 `scrape_configs`，不是把列表直接当成完整 `prometheus.yml`。执行 `promtool check config`、重载后检查目标 `up`、配置版本和既有目标回归。Blackbox 只读探测模块检查 `Content-Type`、HTTP 200 和 `"slug":"nebula-studio-headphones"`；若演示商品更换，需要在 `configmaps.yaml` 和抓取目标同步修改。

`monitoring/alertmanager-route.pending.yaml` 是有默认接收器的独立占位文档，不代表可直接替换实时 Alertmanager 配置。007-F 用户选定通知目标后，把 shop 子路由合并到实时根路由并保留原默认接收器；当前空接收器会丢弃通知，不能作为通知验收证据。通知 Secret、路由集成与故障/恢复演练归 007-F。

Grafana 继续复用现有 provisioning ConfigMap。先备份现有 DataNode，再按原 `grafana-shop-dashboards.patch.yaml` 说明合并数据键；所有数据库面板统一使用抓取 job `mysql-exporter`。007-D/E 核对三页、job 标签、连接数、`mysql_up`、慢查询、业务快照和 10 分钟流量窗口。面板没有在这个候选目录重新部署 Grafana。

## 本地检查

```text
kubectl kustomize aiops/manifests/shop > /tmp/shop-007-k-rendered.yaml
kubectl create --dry-run=client --validate=false -f /tmp/shop-007-k-rendered.yaml -o name
kubeconform -strict -summary -kubernetes-version 1.30.0 /tmp/shop-007-k-rendered.yaml
promtool check rules aiops/manifests/shop/prometheus-shop-alerts.yaml
promtool test rules aiops/manifests/shop/prometheus-shop-rules.test.yaml
amtool check-config aiops/manifests/shop/monitoring/alertmanager-route.pending.yaml
node --test applications/shop/loadtest/purchase-contract.test.mjs
k6 inspect -e SHOP_PRODUCT_SLUG=nebula-studio-headphones -e SHOP_SKU_ID=1 applications/shop/loadtest/purchase.js
```

`kubectl create --dry-run=client` 仍可能访问 API discovery；无集群连接时以渲染和 OpenAPI schema 检查为静态证据，不把它表述成已部署。实际 `apply --dry-run=server`、镜像拉取、PVC 绑定、探针、网络策略与数据恢复必须在目标集群执行并保留证据；截至 007-C，镜像、PVC、探针和交易持久化已有现场结果，五条业务 NetworkPolicy 已通过正反测试，`default-deny` 与独立恢复仍待验证。

## 发布与回滚

首次上线前保留实时 Prometheus、Alertmanager、Grafana 和 Existing workload 的状态快照，记录旧/新镜像 digest 与 Flyway 当前版本。MySQL 升级前完成独立恢复验证。后端使用 `Recreate`，更新会有业务短暂中断；先确认 readiness 变绿和已有商品/订单回归，再切业务入口。

应用回滚只切换到仍与当前数据库 schema 兼容的旧镜像，保留数据库卷和已执行迁移，不在故障中自动 down migration。数据库数据恢复或版本回退属于明确恢复操作：保留原卷和证据，停止业务写入，按 [backup-restore.md](backup-restore.md) 恢复到新卷并核对，再决定切换。网络策略、采集规则和通知路由各自从变更前快照回滚。
