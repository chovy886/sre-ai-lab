# AIOps 智能运维平台 架构决定

## 电商部署前复核（基线 37c78f0）

按用户确认的第二轮优化方向，006 验收应用交付，007 负责现场数据、告警与恢复。006-R 整改与 007-A 盘点并行，S2 统一采集业务基线。先完成发布与回滚，再分别评估 Redis 和 RabbitMQ。阶段依赖见[任务表](TASKS.md)，容量和隔离条件见[交接](handoffs/shop-s2.md)。多副本或跨节点数据库方案变更时重评会话、采集和数据恢复。

## 初始提案 001

- 状态为拟议，待环境数据与评审确认。
- 建议。优先走 S1–S3 内网采集，先主机再集群和业务。S4 远端指标暂不接入。
- 影响。先完成基础盘点。未经评审不跨公网开放监控端口。
- 复核依据为 [候选架构](../docs/ARCHITECTURE.md)和 [reviews/](reviews/README.md) 中的后续评审证据。

后续决定记录日期、背景、备选方案、采用理由、影响、状态与复核条件。

## 2026-12-03：长期学习实验与首个验收场景

用户已统一到 OpenCloudOS 9，避免为短期统一而把 S3 换回 CentOS Stream 9。学习重点是部署、调度、升级、排障及监控，业务复杂度不是验收目标。

用户确认需要调度到 S3，因此首期按 S1 单控制面、S2/S3 双 worker 设计，不采用“S3 只做集群外监控”的备选。S3 监控须给测试 Pod 留余量；S4 保持独立，拟用 NGINX 作入口、Ansible 按需人工运行。首个验收目标已认可：从 S4 请求同一 URL，观察 S2 的测试 Pod 被替代、新 Pod 在 S3 就绪，用事件和指标解释实际中断。以上是设计与目标，不是部署结果。

版本是候选而非锁定：拟从 Kubernetes 1.36.7 向 1.37.x 做升级实验，优先核验 containerd 2.3.x 和 Flannel VXLAN。以 S2 的包来源及实施日的支持矩阵为准；若无匹配包，停在选型，不自行添加源。单控制面的备份恢复、S4 的公网 HTTPS 业务端点与运维身份隔离均为后续放行条件。

## 2026-12-04：境外源不可达，统一改用国内镜像

- 现象：`pkgs.k8s.io` 可访问，但 `registry.k8s.io` 拉镜像 `TLS handshake timeout`，GitHub release 下载 `curl (56)` 失败；境外源在本环境不稳定或不可达。
- 决定：镜像、清单、软件包统一走国内源。Kubernetes 组件镜像用 `registry.aliyuncs.com/google_containers`；容器运行时用 `AppStream` 的 `containerd`；`docker.io` 镜像经 containerd 镜像加速器拉取；GitHub 上的清单/二进制经国内代理获取。
- 影响：引入第三方镜像与代理依赖，可用性随其变化。每个来源记入[项目环境](ENVIRONMENT.md)，失效时便于替换；不因换源而跳过签名或校验。

## 2026-12-04：改用轩辕镜像（xuanyuan.run）专属域名

- 用户提供轩辕镜像的个人专属加速域名，按目标仓库分别映射。已知映射（前缀 `<XUANYUAN_ID>`）：Docker Hub `<XUANYUAN_ID>.xuanyuan.run`（无后缀）、`-ghcr`、`-quay`、`-elastic`、`-k8s`、`-nvcr`、`-gitlab`。
- 决定：containerd 按目标 registry 配置镜像加速，覆盖 `docker.io`、`registry.k8s.io`、`ghcr.io`、`quay.io`、`docker.elastic.co`、`nvcr.io`、`registry.gitlab.com`。
- 安全：专属域名前缀视同凭证，仓库内只保留占位符 `<XUANYUAN_ID>`，真实值只存在于服务器配置与用户本机。

## 2026-12-07：Prometheus 采集形态与部署位置（拟议，随本轮执行验证）

- 背景：`AIOPS-005` 已验收，主机层 `9100` 可读；需要先打通采集链路，再谈面板与告警。三台各 3.6 GiB 内存，S3 还要留给测试 Pod。
- 备选与取舍：
  - 集群内单副本 Deployment + `hostPath` 数据目录（采用）。集群无 StorageClass，`AIOPS-003` 也未部署 CSI；`hostPath` 是当前唯一不引入新组件的持久化方式，因此必须用 `nodeSelector` 把 Pod 钉在固定节点上。
  - PVC + 动态供给（暂不采用）。需要先引入 local-path 或云盘 CSI，属额外组件与依赖，留待有真实持久化需求或升级实验时再评估。
  - 集群外/宿主机进程运行 Prometheus（暂不采用）。集群故障时仍可观测是优点，但会绕开 Kubernetes 部署、调度与排障的学习目标。
  - Prometheus Operator / kube-prometheus 全家桶（暂不采用）。资源与组件数量超出当前节点余量，与"一次一个可验证阶段"冲突。
- 采用细节：单副本、`nodeSelector` 指向 node3（候选监控节点）、数据目录 `/var/lib/prometheus`、静态 target 指向三个节点内网 IP 的 `9100`、保留 15 天、不加认证也不对公网开放。
- 影响与风险：单副本无高可用，节点故障即监控中断，指标数据不备份、随节点丢失；监控与测试 Pod 争用 S3 内存；`Quay` 镜像标签与加速依赖第三方源。
- 复核条件：节点内存出现挤压或驱逐、需要保留更长期数据、需要跨节点高可用，或决定升级到 Prometheus 3.x 时，重新评估形态与位置。

## 2026-12-07：Grafana 形态与凭证管理（拟议，随本轮执行验证）

- 背景：`AIOPS-006` 已建立 Prometheus 采集，`PROJECT.md` 第 1 层要求主机层指标用 Grafana 展示。
- 采用：单副本 Deployment，落在 node3，与 Prometheus 同节点；数据目录 `/var/lib/grafana` 用 `hostPath`；数据源通过 ConfigMap provisioning 声明式注册，指向集群内 `prometheus.monitoring.svc:9090`；面板后续沿用同一 provisioning 方式管理，不手工点选。
- 凭证：admin 密码由用户指定，在服务器上通过 `read -s` 输入并写入 Secret，仓库只记录 Secret 名称与创建方式，不记录账号密码，也不使用默认 `admin/admin`。
- 不采用：部署到 S1 控制面（控制面单点不宜再承载展示负载）；把 `3000` 暴露到公网（评审已明确未经评审不跨公网开放监控端口，查看面板走本机 SSH 隧道）；引入 Grafana Operator（组件成本超过当前余量）。
- 影响与风险：单副本无高可用；面板与账号哈希存于节点本地目录，随节点丢失；与 Prometheus 同节点，node3 故障时采集与展示一并中断；`GF_SECURITY_ADMIN_PASSWORD` 只在首次初始化时生效。
- 复核条件：需要高可用、多用户权限分层、对外访问或集中身份认证时，重新评估并走评审。

## 2026-12-08：Grafana 面板管理方式（拟议，随本轮执行验证）

- 背景：`AIOPS-007` 已打通 Grafana → Prometheus 数据源，`PROJECT.md` 第 1 层要求主机层指标用 Grafana 展示，需要落地面板。
- 采用（第一阶段，`AIOPS-008`）：面板走文件式 provisioning——provider ConfigMap 指向 `/var/lib/grafana/dashboards`，面板 JSON 由 ConfigMap 提供，改动以 `kubectl apply` 版本化。数据源 uid 固定为 `prometheus`，面板按 uid 引用，避免随机 uid 变化导致面板失联。
- 采用（第二阶段，`AIOPS-009`）：先把 provisioning 跑通，再在浏览器 Grafana 面板编辑器里手写 PromQL 建面板，用于练习查询语言与可视化配置；练习成果导出 JSON 后回灌为 ConfigMap，才算纳入版本管理。
- 边界：provisioned 仪表盘 `AIOps 主机概览` 为只读（provider 设 `allowUiUpdates: false`），手工面板另建新仪表盘，两者互不覆盖。
- 迁移：`AIOPS-007` 建的数据源为随机 uid，本轮用 provisioning 的 `deleteDatasources` 按名称删除后以固定 uid 重建；当前无面板、无告警规则引用旧 uid。
- 不采用：从 `grafana.com` 导入面板 ID（依赖境外网络，本环境不稳）。
- 影响与风险：面板随 ConfigMap 版本化，改动需 `apply` 并随 Deployment 重建生效；`deleteDatasources` 在每次 Grafana 启动时先删后建数据源（uid 稳定，无实质影响），uid 稳定后可移除该项；手工面板存于 node3 `/var/lib/grafana`（`grafana.db`），不在 Git，随节点重建或数据目录丢失而消失。
- 复核条件：需要多数据源、跨环境模板变量或面板归他人维护时，重新评估。

## 2026-12-10：集群层采集采用 kube-state-metrics 与 kubelet 直抓（拟议，随本轮执行验证）

状态注记（2026-12-13）：本节为历史草案，未部署、未验收。其中 `monitoring/default` 授权、`insecure_skip_verify` 与 kube-state-metrics 版本标签受后续决策覆盖，下一会话须先复核。

- 背景：主机层 node-exporter 只能提供操作系统指标，`PROJECT.md` 第 2 层要求覆盖 Node、Pod、Deployment、StatefulSet、容器 CPU/内存、资源使用率、重启与异常状态。
- 采用：单副本 kube-state-metrics 部署在 node3，通过 API Server list/watch 生成对象状态指标；Prometheus 直接抓取三台 kubelet 的 `/metrics` 与 `/metrics/cadvisor`，使用 Pod 内挂载的 ServiceAccount token 认证，并为读取 kubelet 指标设置最小 RBAC。
- 取舍：kube-state-metrics 负责“集群对象期望/实际状态”，cAdvisor 负责“容器实际资源消耗”，node-exporter 继续负责“主机资源”，三者不重复。暂不引入 Prometheus Operator、kube-prometheus 或中继代理，避免在当前 3.6 GiB 节点上增加组件与运行复杂度。
- 安全：kubelet 与 kube-state-metrics 端口只走 S1–S3 内网；kubelet 自签名证书在本学习环境使用 `insecure_skip_verify`，生产环境必须换成正确 CA 和主机名校验。
- 影响与风险：kubelet 指标比 node-exporter 更重，增加 Prometheus 存储与内存消耗；kube-state-metrics 依赖 API Server 可用；三台节点间安全组需放行内网 `10250/tcp`。
- 复核条件：出现 Prometheus 内存压力、kubelet 指标量过大、节点扩大到多控制面，或需要按租户隔离采集权限时，重新评估采集范围、采样间隔与组件形态。

## 2026-12-13：AIOPS-010 分阶段实施，授权与 TLS 参数先复核

- 背景：`AIOPS-010` 已完成前置检查和 Prometheus 配置备份，集群采集组件尚未部署。原交接草案中的 kubelet RBAC 与 TLS 参数是在未完成独立复核的情况下起草，不能视为已批准的生产配置。
- 采用：下一会话按“复核当前兼容性与现场条件 → 单独部署 kube-state-metrics → 单独接入并验证抓取 → 复核 kubelet 认证/TLS → 单独实施 kubelet/cAdvisor → 完整验收”的顺序推进。每阶段保留回滚点，并确认原有 node-exporter 与 Prometheus 主机采集继续可用。
- 安全边界：不把 `monitoring/default` 的宽泛 `nodes/proxy`、`services/proxy` 权限和 `insecure_skip_verify: true` 直接应用到服务器。优先为 Prometheus 使用专用 ServiceAccount 和最小 RBAC，并优先使用可信 CA、证书 SAN 与主机名校验；如学习环境必须例外，须记录原因、影响与回退条件并获得用户确认。
- 兼容性边界：`kube-state-metrics v2.14.0` 只是草案标签，尚未证明适用于 Kubernetes `1.36.7`；实施前必须依据当前官方发布与兼容信息选择镜像，不从旧清单自动沿用。
- 影响与风险：分阶段会增加若干轮验证，但能区分“对象指标未部署”“RBAC 不足”“TLS 不匹配”“端口未放行”等问题，避免一次修改 Prometheus、kubelet 权限和三台节点网络后难以回滚。
- 复核条件：kube-state-metrics 与 kubelet/cAdvisor 均通过验收后，可将 `AIOPS-010` 的实施方案固化为已完成决策；若后续引入多控制面、按租户隔离或更强认证要求，再次评审权限和采集形态。

## 2026-12-13：kube-state-metrics 选用 v2.20.0 与最小权限

- 背景：集群为 Kubernetes `v1.36.7`，阶段 3 需要先单独部署 kube-state-metrics；原草案的 `v2.14.0` 仅凭旧标签，不能作为兼容性证据。
- 采用：按官方兼容矩阵选用 kube-state-metrics `v2.20.0`，其 Kubernetes `client-go` 为 `v1.36`；镜像为 `registry.k8s.io/kube-state-metrics/kube-state-metrics:v2.20.0`，仍由现有 containerd 国内镜像映射拉取。单副本 Deployment 固定到 node3，Service 仅暴露 `8080/tcp`。
- 权限：使用独立 `monitoring/kube-state-metrics` ServiceAccount，ClusterRole 仅允许 core/v1 `nodes`、`pods` 与 apps/v1 `deployments`、`statefulsets` 的 `list/watch`。未启用 ConfigMap、Secret、Service、RBAC、TokenReview、SubjectAccessReview、`nodes/proxy` 或 `services/proxy`，因此没有照抄官方完整示例中的无关权限。
- 资源与安全：requests 为 `50m CPU / 64Mi`，limits 为 `200m CPU / 256Mi`；非 root、只读根文件系统、丢弃全部 capabilities、禁止提权并使用 `RuntimeDefault` seccomp。
- 执行边界：阶段 3 只创建 kube-state-metrics 自身对象，不修改 Prometheus 配置，不触碰 `monitoring/default`，也不处理 kubelet/cAdvisor。
- 影响与风险：对象覆盖限于当前验收所需四类；若后续需要 Job、HPA、PV 等指标，必须按实际需求单独扩权。版本不是最新版，但与本集群的 client-go 主版本对齐；升级 Kubernetes 时须重新核对兼容矩阵。
- 复核条件：阶段 3 出现兼容性、内存或拉镜像问题，或集群升级 / 指标范围变化时重评版本、资源和权限。只有直接指标与最小权限验证通过，才进入 Prometheus 接入阶段。

## 2026-12-13：暂缓 kube-state-metrics 接入 Prometheus

- 背景：阶段 3 已完成，kube-state-metrics 运行、最小 RBAC、日志、版本和直接对象指标均验证通过。阶段 4 方案已准备，用户决定暂不执行。
- 决定：保持现有 Prometheus ConfigMap 和 Deployment 不变，不重启 Prometheus；保留[Prometheus 接入方案](handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)供以后恢复。
- 影响：kube-state-metrics 目前只在容器内暴露对象指标，尚未进入 Prometheus 的抓取目标、TSDB 或 Grafana 查询链路。`AIOPS-010` 保持 `IN_PROGRESS`，阶段 4、kubelet/cAdvisor 和完整验收均未完成。
- 复核条件：用户决定恢复 `AIOPS-010` 时，先重新检查节点、工作负载、Endpoints、Prometheus 配置和目标健康，再按方案执行；不能把当前方案视为已部署。

## 2026-12-14：恢复阶段 4，先重新取证再变更

- 背景：阶段 3 已验收，用户曾在 2026-12-13 暂缓 Prometheus 接入，并于 2026-12-14 明确要求继续阶段 4。
- 决定：恢复阶段 4，但先重新检查节点、kube-state-metrics、Prometheus、Endpoints 和当前 ConfigMap，保存修改前完整快照；旧快照不能替代当前状态证据。
- 边界：阶段 4 只增加 kube-state-metrics 的 Service DNS 抓取任务，不处理 kubelet/cAdvisor、不扩权、不使用 TLS 跳过校验。
- 验收：必须提供双视角证据，即快速字段摘要与完整 YAML/目标详情；确认新增目标 `health=up`，原 node-exporter 与 Prometheus 自抓不回归。配置变更后才能进入阶段 5。

## 2026-12-14：阶段 4 采用 ConfigMap 补丁与生命周期热加载

- 背景：候选配置通过差异核对和 Prometheus 容器内 `promtool check config`；Deployment 确认 `--config.file=/etc/prometheus/prometheus.yml`，配置卷来自 `prometheus-config` ConfigMap，容器参数已启用 `--web.enable-lifecycle`。
- 采用：先保存修改前完整 ConfigMap 快照，再用只修改 `data.prometheus.yml` 的补丁更新配置；随后通过本机转发的 `POST /-/reload` 让运行中的 Prometheus 重新加载。相比滚动重启，热加载可减少短暂中断，且满足当前 Deployment 已启用生命周期接口的前提。
- 影响：配置无需重建 Pod；Prometheus 新增 `kube-state-metrics` 目标且 `up=1`，Prometheus Pod 保持 `Running`、`ready=true`、`restartCount=0`。三个 node-exporter 与 Prometheus 自抓目标也全部 `up`、`lastError` 为空；`count(kube_node_info)=3`。Pod、Deployment 和容器重启指标查询仍待补齐。
- 复核条件：所有新增对象指标查询通过后，阶段 4 才能标记完成；若热加载失败或目标异常，回滚使用修改前完整 ConfigMap 快照。

## 2026-12-15：kubelet 使用 serverTLSBootstrap 与人工审批服务端 CSR

- 背景：三台 kubelet 原有服务端证书由各节点自签 CA 签发，SAN 仅含主机名，不含节点内网 IP；Prometheus 使用集群 CA 通过 `https://<节点IP>:10250` 校验失败，而把自签名 CA 复制进 Prometheus 或关闭证书校验都会扩大信任范围。
- 采用：逐台开启 `serverTLSBootstrap: true`，让 kubelet 通过 `kubernetes.io/kubelet-serving` CSR 获取集群 CA 签发的服务端证书。每次变更前备份 kubelet 配置，重启后先检查 requestor、signer、SAN 和用途，再由人工批准；依次处理 node2、node3，node1 留在最后。
- 验证：node1、node2、node3 新证书 issuer 均为 `CN=kubernetes`，SAN 分别包含 `10.0.4.8`、`10.0.0.3`、`10.0.0.4`；node3 使用集群 CA 访问三台 `10250` 返回 `HTTP 401`，`openssl s_client` 返回 `Verify return code: 0 (ok)`。`HTTP 401` 表示 TLS 与证书校验通过，但请求尚未携带 kubelet 认可的 ServiceAccount Token。
- 影响：Prometheus 可以继续使用 Pod 内已有的集群 CA，不需要 `insecure_skip_verify`、额外自签 CA 或 `nodes/proxy` 权限。证书有效期约一年，后续轮换需要再次处理 serving CSR；当前没有自动审批控制器。
- 模板：三台通过后，把 `serverTLSBootstrap: true` 写入 `kube-system/kubelet-config` ConfigMap，供以后 `kubeadm join` 或升级生成 kubelet 配置时使用；它不会反向覆盖当前节点已生效的配置。
- 复核条件：证书轮换或自动审批需求出现时，重新评估审批机制。

## 2026-12-17：Prometheus 使用专用身份与最小 kubelet 读取权限

- 背景：阶段 5A 完成后，三台 kubelet 的 `10250` 已能用集群 CA 校验，但 Prometheus 仍使用 `monitoring/default`，尚未具备读取 kubelet 指标的专用身份和 RBAC。
- 采用：新建 `monitoring/prometheus` ServiceAccount，并把 Prometheus Deployment 的 `serviceAccountName` 切换为该身份；创建 `aiops-prometheus-kubelet-reader` ClusterRole，只允许 core/v1 的 `nodes/metrics` 执行 `get`，并通过 ClusterRoleBinding 绑定到 `monitoring/prometheus`。
- 验证：`kubectl auth can-i get nodes --subresource=metrics` 返回 `yes`；`nodes --subresource=proxy` 与 `services --subresource=proxy` 返回 `no`。Prometheus 追加 `kubelet`、`kubelet-cadvisor` 抓取任务后，11 个目标全部 `health=up`、`lastError` 为空，`container_memory_working_set_bytes` 与 `container_cpu_usage_seconds_total` 均返回 69 条。
- 安全边界：不授予 `nodes/proxy`、`services/proxy` 或 `nodes` 全量读取权限；不设置 `insecure_skip_verify`。Prometheus 使用 Pod 内集群 CA 校验 kubelet 证书，RBAC 只控制对 kubelet 指标路径的访问。
- 影响：Prometheus 不再依赖 `monitoring/default` 的隐式权限；后续若通过 API Server 代理排障，需另行评审 `nodes/proxy`，不得直接扩权。阶段 6 已确认 Grafana「AIOps 主机概览」五个面板正常，`AIOPS-010` 已结案为 `DONE`。

## 业务载体采用完整的 Java 电商系统

交易阶段细化见[交易与可观测性架构](../docs/COMMERCE_ARCHITECTURE.md)。用户已授权沿此方向设计，细化设计处于 REVIEW。采用 Spring Boot 模块化单体与 MySQL 事务，首版整单支付、发货和退款，支付物流模拟，监控随业务交付。Redis 和 RabbitMQ 在交易与基础观测验收后接入。设计默认值、替换外部支付的复核点、数据恢复与 S2 容量条件记录在架构内，实施结果按任务验证。

- 采用。用户熟悉 Java，指定用 Java 开发电商后端，并交付前端、后端、数据库和中间件。AIOps、CI/CD、ELK 共用这一套系统。早期单服务演示仍可作为分步验收方式。
- 候选设计。首版按单商户 B2C 规划。Spring Boot 模块化单体、Vue 前端、MySQL、Redis 与 RabbitMQ 的分工及实施顺序见[电商建设方案](../docs/COMMERCE_PLAN.md)。
- 复核。首轮核对本机依赖和商品数据模型。部署前实测资源余量，评审有状态组件的持久化及恢复。真实支付、物流外部接入作为独立需求评估。

## 2026-12-17：集群概览复用现有 Grafana provisioning 和只读面板包

- 背景：`AIOPS-010` 已让 kube-state-metrics 与 kubelet/cAdvisor 指标进入 Prometheus，现有主机盘只覆盖主机资源，集群对象和容器资源尚无统一展示。
- 采用：在现有 provider 扫描的 `/var/lib/grafana/dashboards` 内新增独立 JSON 文件 `cluster-overview.json`，仪表盘 uid 为 `aiops-cluster`、标题为 `AIOps 集群概览`，沿用 `allowUiUpdates: false`。通过向现有 `grafana-dashboard-hosts` ConfigMap 合并追加新键交付，不修改 provider、Deployment 或现有 `hosts-overview.json`。
- 取舍：不为单份新面板另建 provider 或修改 Deployment 挂载，避免 Grafana 重建和额外配置面；代价是 ConfigMap 名称仍含 `hosts`，但其内容按实际用途理解为 Grafana 声明式面板包。
- 影响与风险：补丁只增加一个文件，provider 定时扫描后无需重启 Grafana 即可加载；若 JSON 无法解析或面板查询异常，仅回滚新增键即可，主机盘不受影响。该盘只展示指标，不改变采集、权限或网络边界。
- 复核条件：若后续面板数量使单份 ConfigMap 接近 1 MiB、需要按团队拆分，或引入不同 provider 配置，再迁移为独立 ConfigMap 与 projected volume。

## 2026-12-18：S4 电商验收入口采用安全组受控直连

- 背景：Java 电商商品模块需在空闲且独立的 S4 上用 Docker Compose 做浏览器验收；用户明确不使用 SSH 隧道，选择通过云安全组临时开放入口直连。
- 采用：仅对 `AIOPS-SHOP-002` 临时验收开放前端 TCP `8088`，云安全组入方向来源限制为访问者公网 IP `/32`。Compose 的前端绑定地址参数化为 `SHOP_HTTP_BIND_ADDRESS`，默认仍为 `127.0.0.1`；只有 S4 本地忽略提交的 `.env` 显式设为 `0.0.0.0`。MySQL `3306`、后端 `8080` 与开发端口 `5173` 不对外开放；若 S4 主机防火墙启用，也按同一来源限制。
- 安全边界：这是短期验收入口，不是生产发布方案。直连使用明文 HTTP，只允许合成数据与一次性强口令；验收后删除云安全组及主机防火墙规则、恢复回环绑定，并在确认不需保留数据后回滚容器。不得在仓库、日志或交接中记录真实公网 IP、口令或镜像加速专属标识。
- 复核与后续：目前只完成应用侧参数化和静态校验，S4 安装、监听、云安全组生效与浏览器直连均由用户执行并回传脱敏证据后才能标记 `DONE`。正式部署仍采用 Kubernetes、HTTPS/TLS、Ingress、Secret 管理与 CI/CD，不沿用本临时公网入口。

## 2026-12-21：订单创建从报价起按 SKU 顺序锁定库存

- 背景：AIOPS-SHOP-004 在 MySQL 8.0.28 上并发抢最后一件时，一份请求成功，另一份虽然最终未超卖，却因先普通读取库存、稍后才悲观加锁而命中 Hibernate `StaleObjectStateException`，返回 500。MySQL `REPEATABLE READ` 下的既有快照不能代替带锁的当前读；只删除 `@Version` 还可能让持久化上下文继续使用旧库存。
- 采用：创建订单的报价阶段按已规范化的 SKU 顺序对库存行执行悲观写锁，并在同一事务、同一持久化上下文中完成可售校验、预占、流水和购物车清理。预览仍为只读普通查询；库存 `@Version` 继续保留作越界更新的保护。调整、预占、消费和释放仍使用库存行悲观锁。
- 验证：H2 与 MockMvc 的 13 项回归通过；MySQL 8.0.28 上两个独立买家并发抢最后一件，恰好得到一次 `201` 与一次 `409 STOCK_INSUFFICIENT`，竞争后库存 `0/1`，取消后 `1/0`；同一真实数据库上的并发支付/取消只落一个终态。
- 复核条件：新增库存修改入口必须遵循同一行锁与 SKU 排序；若以后改用条件更新或队列串行化，需要重新证明整单原子性与多 SKU 锁顺序。

## 2026-12-21：订单创建 Counter 改用可导出的名称

- 背景：架构草案使用 `shop_order_created_total`，但当前 Prometheus client 将 `_created` 保留为时间戳后缀，直接注册会导致 `/actuator/prometheus` 抓取失败。
- 采用：保留 Counter 语义和业务字段，将订单创建成功计数命名为 `shop_order_creations_total`；其他约定指标名不变。README、测试和抓取结果统一使用新名称。
- 验证：H2 测试断言能从 `/actuator/prometheus` 读取该名称；MySQL 8.0.28 实际运行的应用端点可返回该指标。若后续升级监控客户端支持兼容导出，也应先更新查询与面板，不能并行暴露两个同义计数。

## 2026-12-21：整单售后一单一条申请，资金与库存只结算一次

- 背景：`AIOPS-SHOP-005` 需要在不引入部分退款的前提下支持未发货退款、已发货/已完成退货退款与驳回重提，并保证并发或重复点击不会重复退款或回补库存。
- 采用：`refund_request` 对 `order_id` 唯一，同一订单只保留一条申请，驳回后由买家补充原因沿原记录重开并保留每次审计；只有 `REQUESTED` 可被驳回，`WAITING_RETURN`/`SUCCEEDED` 不可再驳回。未发货订单审核通过即把申请置 `SUCCEEDED` 并将订单置 `REFUNDED`；已发货/已完成订单先进入 `WAITING_RETURN`，买家提交退货物流、运营确认入库时才置 `SUCCEEDED` 与 `REFUNDED`。发货和确认收货都会检查处理中申请。
- 库存与资金：退款回补库存使用固定请求号 `ord-{orderId}-refund-restock-{skuId}` 落在 `inventory_movement` 上防重复入账；支付记录只保留原支付成功一次，退款仅改变退款申请与订单状态，不新增支付扣款。售后写接口全部要求 `Idempotency-Key`，重复审核、重复入库或换键重放只返回现态，不再改库存与金额。
- 审计与指标：业务变更同事务写入 `audit_event`，摘要不包含地址、联系方式、密码或令牌；`shop.refund.completed{stage=before_shipment|returned}` Counter 在事务提交后计数。
- 验证：后端 16 项测试通过，其中 `FulfillmentRefundIntegrationTest` 覆盖两条退款路径、重复操作、跨买家隔离、角色限制、缺幂等键与审计筛选；MySQL 8.0.28 上完成 V5→V6 原地升级与真实 HTTP 退货退款闭环，库存 `10/0→9/0→10/0`、回补流水 1 条、支付 1 条、审计 9 条，重启后数据保留。
- 复核条件：若后续支持部分退款、拆单、多仓或真实支付渠道，需重新设计申请与订单的一对一关系及退款幂等键，不在本决策上直接叠加。

## 2026-12-22：Harbor 延后到 CI/CD，移出 AIOps 商城部署范围

- 背景：007-A 盘点后曾讨论在 S4 自建 Harbor。用户明确该设施属于后续 CI/CD 项目，当前 AIOps 商城部署不需要自建 Harbor。
- 决定：S4 Harbor 的资源、安装、证书、权限、可用性和升级方案全部留到 CI/CD 项目立项时评审。AIOps 的 007-A 至 007-K 不把 Harbor 作为前置条件，不在 S4 安装 Harbor，也不为 Harbor 清理现有容器或构建缓存。
- 边界：该决定只确定 Harbor 的项目归属。AIOps 的 S2、S3 仍需要一种可追溯的镜像交付方式，具体方式在当前项目中单独确定并验证，不能据此把任意本地镜像或未固定版本视为最终交付。

## 商城内网实验：S4 构建，S2 离线导入（用户确认）

- S4 复用 Docker 串行构建；由用户电脑经已授权 SFTP 中转，S2 导入 containerd 的 `k8s.io`，S1 管理发布。避免编译占用业务节点资源，不新增 S2 构建服务、S4 到集群的凭证或公网入口。Harbor 仍归 CI/CD。
- 前后端固定 node2，以提交号和构建序号作不可复用标签，记录内容摘要，仅使用本地镜像。接受节点重建需重新导入的代价；跨节点调度或频繁发布前重评仓库方案。第三方镜像另行锁定来源和摘要。
- 新建 S2 实验库，不搬 S4 订单、用户、卷或口令。独立备份与恢复单列，正式上线前必须验收。见[脚本与迁移交接](handoffs/shop-offline.md)，本决定取代此前镜像路径待定的描述，不代表现场通过。
- 验证：本决定依据用户的范围澄清记录，没有执行 Harbor 部署或可用性验证。CI/CD 后续规划读取此条恢复范围。

## 2026-12-23：批准引入 NetworkPolicy 执行器并关闭 Prometheus 生命周期写接口

- 背景：S1–S3 仅部署 Flannel，不能执行商城候选 NetworkPolicy。现有 Prometheus 又启用 `--web.enable-lifecycle`，集群内缺少来源授权。用户批准分阶段变更：保存回滚材料，关闭 Prometheus 生命周期接口并验证原抓取，再安装固定摘要的 `kube-network-policies:v1.1.3`，最后逐条应用隔离规则、验证允许与拒绝路径。
- 范围：先在无商城策略时安装执行器并验证三节点与原业务。任一阶段出现持续连接失败、节点异常或拒绝规则不能回退，即停止并撤销新策略和组件。该批准覆盖按 Agent2 指导由用户手动执行，未授权自动 SSH 或一次性应用全部商城清单。
- 回滚：变更前在 S1 仓库外保存当前 Prometheus Deployment、Service、ConfigMap、节点、DaemonSet 与 NetworkPolicy 快照。官方实现对服务终止信号的处理取决于 fail-open 设置。默认 fail-open 会保留绕过规则以避免中断，Pod 消失不能证明规则已清理。计划内卸载先恢复通行，再核验内核规则；是否残留及如何清理以现场证据为准。

## 2026-12-23：商城后续发布改为 GitHub Actions 构建并推送私有 GHCR

- 背景：007-I 的离线链路需要 S4 构建、用户电脑中转、S2 校验和导入；用户明确认为逐次搬迁归档复杂，要求端到端简化。Harbor 仍归后续 CI/CD 项目，本次不新增自建仓库。
- 采用：使用 `.github/workflows/publish-shop-images.yml`，向 `main` 推送后端或前端代码时由 GitHub Actions 构建两个 `linux/amd64` 镜像，并以仓库级 `GITHUB_TOKEN` 推送到私有 GHCR。工作流标签为 `sha-<完整提交号>`，并在 Actions Summary 输出不可变 `@sha256` 摘要。
- 部署：node2 已创建私有拉取 Secret `ghcr-pull`，前后端 Pod 通过 `imagePullSecrets` 使用它。首次前端拉取验证在 node2 完成且摘要一致；S1 的清单固定 GHCR 摘要。r2 离线镜像保留为历史证据和临时回退材料，后续正常发布由 GHCR 提供镜像。
- 验证与边界：首次 Actions 提交 `8444c8730bec4cbcc90cd3ab842510e0f445be2a` 已产出前后端镜像；mysql-exporter 另由官方 Docker Hub 固定摘要拉取，两者来源和用途独立。GitHub Actions 只发布镜像，不修改 S1 清单或集群；每次应用代码发布仍需把新摘要写入 Deployment 并执行 `kubectl apply`。Harbor、自动部署和 GitOps 不在此决定内。
