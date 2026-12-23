# S2 商城部署清单（007-K 候选）

本目录是 `AIOPS-SHOP-007-K` 的可审查草稿。`registry.invalid` 镜像、`s2-node-pending-007a` 节点和 `ingress-nginx-pending-007a` 命名空间是有意设置的不可用哨兵值，不能直接应用到集群。Agent2 的 `AIOPS-SHOP-007-A` 结果和 007-B～G 的现场验证到齐后再定稿。

## 目录与入口

| 文件 | 内容 |
| --- | --- |
| `kustomization.yaml` | 同时渲染 `shop` 与 `monitoring`，两个子目录分别保持命名空间 |
| `shop/` | Namespace、无权限 ServiceAccount、静态 local PV/PVC、MySQL StatefulSet 与 Exporter sidecar、前后端 Deployment、四个 Service、NetworkPolicy 候选 |
| `monitoring/` | Blackbox Exporter、探测模块；Alertmanager 路由为单独的未接线占位文件 |
| `prometheus-shop-scrape.yaml` | 三个 Prometheus job：后端管理端口、MySQL Exporter、经前端业务入口的只读商品探测 |
| `prometheus-shop-alerts.yaml` | 15 条告警候选，含目标中断、序列缺失、业务探测异常、过期补偿和库存对账 |
| `prometheus-shop-rules.test.yaml` | Prometheus 规则单元测试，覆盖正常、失败、缺失与恢复 |
| `grafana-shop-dashboards.patch.yaml` | 原有三页面板候选，007-D/E 合并后实查 |

`kubectl kustomize aiops/manifests/shop` 只做本地渲染。渲染结果中 21 个资源均带字段 schema 校验；当前工具不能替代集群 API discovery、准入控制、CNI 或实际镜像拉取验证。

## 007-A 后必须替换

| 哨兵或候选 | 定稿来源 | 约束 |
| --- | --- | --- |
| `registry.invalid/sre-shop/{backend,frontend}:pending-007a` | 007-A 镜像来源、可追溯构建提交与镜像仓库 | 使用提交与内容 digest；前端和后端分别记录 digest，不能只写 `latest` |
| `registry.invalid/mysql:8.4.4-pending-007a` | 007-A 可访问镜像与 007-B 在目标机的恢复验证 | 当前应用自动化仅用 H2，既有实库证据为 MySQL 8.0.28；8.4 是 Compose 候选，未由本轮声称已验证 |
| `registry.invalid/prom/{mysqld-exporter:v0.17.1,blackbox-exporter:v0.26.0}-pending-007a` | 007-A 镜像盘点 | 版本只是候选，必须记录来源 digest 并核对 S3 可拉取 |
| `s2-node-pending-007a` | 007-A 节点名、Allocatable、系统与现有 requests、峰值 | PV 的 node affinity 和三个工作负载的 nodeSelector 必须相同；不能把 S4 当作 S2 节点 |
| local PV `10Gi`、`/var/lib/sre-shop/mysql` | 007-A 节点磁盘余量与选定路径 | `Retain`、RWO、固定节点；路径存在且预算留出数据库增长与日志空间 |
| `backend`、`mysql`、`frontend`、`mysql-exporter` 资源 | 007-A 余量与 007-E 实测峰值 | 初始值来自架构候选：后端 200m/1、384Mi/768Mi；MySQL 200m/1、512Mi/768Mi；前端 20m/200m、32Mi/128Mi；Exporter 20m/100m、32Mi/64Mi |
| `ingress-nginx-pending-007a` | 007-A 入口控制器及命名空间、域名和 TLS 来源 | 只替换为实际控制器命名空间；Ingress、证书与 DNS 在 007-C/D 单独交付验证 |
| `pending-007a` 版本、`shop-staging` 环境 | 镜像构建提交和实际环境 | `SHOP_APP_VERSION` 与镜像标签必须对应，Cookie 的 `secure=true` 保留到 HTTPS 入口验证 |

MySQL 主数据卷初始 10Gi 是容量候选，不代表实际已申请或已存在。Backend/Frontend 与数据库同节点是首轮单副本方案；若 007-A 显示资源不足，先调整节点、预算和容量方案并评审，不能直接改成多副本或跨节点数据库。

## 密钥引用

仓库不含 Secret 值。Agent2 在目标集群创建或由受控外部系统注入以下名称：

| Secret | 必需键 | 使用方 |
| --- | --- | --- |
| `shop-db-credentials` | `MYSQL_DATABASE=shop`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD` | MySQL 初始化；后端只读取业务用户键，不注入 root 密码 |
| `shop-admin-credentials` | `username`、`password` | 后端环境变量；密码至少 8 字符 |
| `shop-mysql-exporter` | `username`、`password` | 同 Pod Exporter sidecar |

业务用户只拥有 `shop` 库所需权限。Exporter 使用单独的最小权限账号；007-B 在首次初始化或恢复验证时创建并验证，密码不得出现在命令行参数、仓库或日志。任何真实凭证只存储在约定 Secret，不写入本目录。

## 部署与隔离检查

部署前 Agent2 先只读核对节点名、磁盘目录、镜像 digest、现有 `monitoring` 命名空间与 Prometheus 配置。保留实时 Prometheus、Alertmanager 和 Grafana 配置备份。按 Namespace/Secret/存储与 MySQL/后端/前端/监控的顺序执行，首次初始化和删除操作不在无人复核时运行。

1. 静态 PV 目录由 Agent2 在 S2 准备并核对挂载点。StatefulSet 的 initContainer 只修正该目录属主，MySQL 容器以 UID/GID 999 运行；Exporter 与 MySQL 在同一 Pod，经回环地址读取数据库，不暴露 root 密码。
2. 后端启动/存活探针只访问管理端口 `9091/actuator/health/liveness`，就绪探针访问 `9091/actuator/health/readiness`。存活只反映进程状态，就绪显式包含 `readinessState,db`。数据库断开时 Kubernetes 应只摘除后端业务流量。
3. 业务 Service `backend:8080` 只路由到就绪实例。独立 `backend-management:9091` 设置 `publishNotReadyAddresses=true`，Prometheus 抓取它而非业务 Service。单副本先用静态目标；扩容前改为逐 Pod 发现并重新验证标签和告警。
4. Nginx 业务入口对 `/actuator`、`/livez`、`/readyz` 返回 404，且只代理 `/api/` 到后端业务端口。业务只读探测经 `frontend` Service 访问指定已发布商品，并匹配 JSON 中的 slug，不能把 Nginx 的 200 HTML 当成 API 健康。
5. NetworkPolicy 候选只允许 DNS、Nginx→后端、后端→MySQL 和 `monitoring` 抓取管理/Exporter 端口。Flannel 默认不执行 NetworkPolicy 时这些对象不会产生隔离效果；`007-A/007-C/007-D` 必须确认是否存在执行组件，并分别验证业务正常、管理路径拒绝和摘流后仍可采集。

外部 Ingress、DNS、证书、HTTPS 与强制安全 Cookie 未由本目录创建。在 007-A 给出控制器和入口前，前端 Service 只是集群内入口；需要临时排障时由 Agent2 提供受控的端口转发步骤，不能把管理端口写入业务 Ingress。

## Prometheus、Alertmanager 与 Grafana 接线

`monitoring/kustomization.yaml` 只直接创建 Blackbox Exporter 和它的配置。`prometheus-shop-scrape.yaml`、`prometheus-shop-alerts.yaml` 是唯一语法源，避免 ConfigMap 内复制规则造成漂移。007-D 从这两个文件生成/合并 ConfigMap，再挂载到现有 Prometheus：

```text
kubectl -n monitoring create configmap prometheus-shop-rules \
  --from-file=shop-alerts.yml=aiops/manifests/shop/prometheus-shop-alerts.yaml \
  --dry-run=client -o yaml
```

生成的 YAML 先作为候选保留，由 Agent2 与实时配置备份比较。将规则文件路径加入 `rule_files`，将 `prometheus-shop-scrape.yaml` 的列表项追加到 `scrape_configs`，不是把列表直接当成完整 `prometheus.yml`。执行 `promtool check config`、重载后检查目标 `up`、配置版本和既有目标回归。Blackbox 只读探测模块检查 `Content-Type`、HTTP 200 和 `"slug":"nebula-studio-headphones"`；若演示商品更换，需要在 `configmaps.yaml` 和抓取目标同步修改。

`monitoring/alertmanager-route.pending.yaml` 是有默认接收器的独立占位文档，不代表可直接替换实时 Alertmanager 配置。007-F 用户选定通知目标后，把 shop 子路由合并到实时根路由并保留原默认接收器；当前空接收器会丢弃通知，不能作为通知验收证据。通知 Secret、路由集成与故障/恢复演练归 007-F。

Grafana 继续复用现有 provisioning ConfigMap。先备份现有 DataNode，再按原 `grafana-shop-dashboards.patch.yaml` 说明合并数据键；007-D/E 核对三页、标签、业务快照和 10 分钟流量窗口。面板没有在这个候选目录重新部署 Grafana。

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

`kubectl create --dry-run=client` 仍可能访问 API discovery；无集群连接时以渲染和 OpenAPI schema 检查为静态证据，不把它表述成已部署。实际 `apply --dry-run=server`、镜像拉取、PVC 绑定、探针、网络策略与数据恢复必须在目标集群由 Agent2 执行。

## 发布与回滚

首次上线前保留实时 Prometheus、Alertmanager、Grafana 和 Existing workload 的状态快照，记录旧/新镜像 digest 与 Flyway 当前版本。MySQL 升级前完成独立恢复验证。后端使用 `Recreate`，更新会有业务短暂中断；先确认 readiness 变绿和已有商品/订单回归，再切业务入口。

应用回滚只切换到仍与当前数据库 schema 兼容的旧镜像，保留数据库卷和已执行迁移，不在故障中自动 down migration。数据库数据恢复或版本回退属于明确恢复操作：保留原卷和证据，停止业务写入，按 [backup-restore.md](backup-restore.md) 恢复到新卷并核对，再决定切换。网络策略、采集规则和通知路由各自从变更前快照回滚。
