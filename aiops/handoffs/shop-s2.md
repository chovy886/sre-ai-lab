# S2 商城部署交接

AIOps · main 基线 37c78f0。Agent3 交付架构复核，Agent1 负责 006-R 和 007-K，Agent2 负责 007-A～G。新任务均为 TODO，接手时在[任务表](../TASKS.md)登记分支、时间和证据。006 的交付见[应用记录](commerce-core-agent1.md)。

## 当前交接

用户已选定[离线交付](shop-offline.md)，007-A 复用下方快照，只补缺失参数、隔离与首次导入证据。B 初始化新实验库，独立恢复转 007-R 暂缓。下文早期的待选项与阶段依赖以[任务表](../TASKS.md)为准。

## 初始分工（历史）

- Agent1 先按[复核清单](../reviews/shop-readiness.md)处理 006-R。清单 007-K 可使用占位符起草，等 A 的环境结果和整改后的接口确定后定稿。
- Agent2 从 007-A 开始。用现有 Grafana 面板和用户一次只读回传，汇总 S2/S3 的 Allocatable、已申请资源、实际峰值、磁盘与卷路径、存储类、镜像来源及访问方式。记录入口、监控隔离能力、独立备份位置及待确认项。S4 的 8088 收尾归 002。
- Agent1 写应用、部署配置和开发交接，Agent2 写本交接的现场结果。共享台账按各自任务行串行合并。服务器命令由 Agent2 说明目标、身份、目的、预期和回滚，用户执行。

## 007-K 配置交付

写集为 aiops/manifests/shop/。提供命名空间、Secret 引用、静态 local PV/PVC、MySQL StatefulSet、前后端 Deployment、Service、探针、资源配置、备份与独立卷恢复说明。以 A 的实测值校准[候选预算](../../docs/COMMERCE_ARCHITECTURE.md)。使用可追溯镜像，记录兼容数据库版本及回滚方式。

业务 Service backend:8080 只路由到就绪实例。管理 Service 单独命名 backend-management:9091，抓取片段同步改为 backend-management.shop.svc.cluster.local:9091。管理端点需在业务摘流后仍可发现，可在专用管理 Service 配置 publishNotReadyAddresses，实测来源限制与故障时采集。单副本阶段用静态目标，扩副本前改逐 Pod 采集。

补齐 mysql 与 shop-business-probe 两个 job、MySQL Exporter、Blackbox Exporter、探测模块、规则挂载、Alertmanager 路由占位。探测经过商城入口读取商品 API 并匹配专用商品。为抓取中断、预期序列缺失、业务返回异常分别配置规则，用规则测试覆盖正常、失败、缺失和恢复。校验清单渲染、Service 选择器、端口、面板标签、promtool 配置与规则，附结果。

## Agent2 每阶段一次集中反馈

| 阶段 | 可观察结果 | 异常时处理 |
| --- | --- | --- |
| B 数据 | 测试数据重启后保留，独立备份恢复至新卷，核对订单、支付、库存并记录恢复耗时 | 保留源卷与备份，停止切换 |
| C 交易 | 浏览器完成一笔购买，重启后可查。受控环境验证探针与管理路径隔离 | 恢复兼容镜像，保留业务卷 |
| D 采集 | S3 抓到应用与 MySQL，原目标正常，业务摘流时管理采集仍在 | 用变更前快照恢复采集配置 |
| E 基线 | 浏览和购买各运行 10 分钟，默认每秒约 1 请求、最多 2 VU，专用 SKU 至少 100 件。核对实际成功笔数、库存差值、三页面板和请求日志 | 停止模拟，记录首个失败环节，按需恢复面板 |
| F 告警 | 用户选定通知目标后，用隔离测试目标验证入口失败、探测缺失、通知和恢复 | 恢复规则与路由快照 |
| G 演练 | 用户确认范围与停止条件后，先做一次可恢复的应用重建，记录影响、发现和恢复时间 | 达到停止条件即恢复原版本并验收 |

每次反馈只需版本、目标、结果、异常摘要及下一项。复用同版本同环境证据。S2 基线安排在 D 后，让面板与流量共用同一时间窗口。高峰与长期运行前准备合成用户池、库存补充、数据保留和停止上限。后续最小发布与回滚通过后再分别评估 Redis、RabbitMQ。

## AIOPS-SHOP-007-A 只读盘点

### 2026-12-22 S1 集群与调度快照

用户从 S1 执行只读查询并回传脱敏结果；S2、S3 主机实时数据、S4 构建条件、镜像仓库、商城域名与备份目的地尚未回传。任务保持 `IN_PROGRESS`，以下数字不能替代运行时容量验收。

- 三节点 `Ready`，现有 Pod 均为 `Running`。node1 为控制面。Grafana、Prometheus、kube-state-metrics 均位于 node3，与监控架构一致。监控工作负载的 CPU、内存限制足以解释 node3 已申请量。
- 每节点 CPU Allocatable `4`、内存 Allocatable 约 `3.47 GiB`、Pod Allocatable `110`。node2 已申请 CPU `250m`、内存 `184Mi`，限额 `200m`、`298Mi`；若加入候选商城 requests `440m`、`960Mi`，调度申请合计为 `690m`、`1144Mi`，分别约占节点可分配量 `17.3%`、`32.2%`。这是调度余量结论，实际内存压力须等 S2 `MemAvailable` 和历史使用证据。
- node3 已申请 CPU `600m`、内存 `696Mi`，限额 `1200m`、`1834Mi`。Blackbox Exporter、Alertmanager 及后续业务流量增量尚未计入节点余量，须与 S3 实时数据一起判断。node1 已申请 CPU `800m`、内存 `214Mi`，不承载商城。
- 三节点 ephemeral-storage Allocatable 均为 `57920698273` 字节，约 `53.94 GiB`，当前申请为 `0`。节点容量与实际文件系统可用空间不同；MySQL `hostPath/local PV`、镜像和容器日志均消耗真实根盘，仍须 S2、S3 的 `df`、`lsblk` 与挂载输出。不能据此确认 MySQL 容量。
- 无 StorageClass、PV、PVC，也无备份 CronJob。007-K 采用静态 local PV/PVC 符合现场能力；备份、恢复点与新卷恢复须在 007-B 另行实施与验收。
- 无 IngressClass、Ingress、NodePort 或 LoadBalancer Service，现有 Service 均为 ClusterIP。商城 HTTPS 入口尚无控制器、域名和证书证据。Prometheus/Grafana 也未通过 Service 对外暴露，现有访问方式不能作为商城正式入口。
- 工作负载中只有 Flannel `v0.28.11` 承担 Pod 网络，无已部署的 NetworkPolicy 执行组件。现有 NetworkPolicy 为空只能说明未配置规则，不能证明隔离有效。商城 `9091` 不能依靠 Flannel 执行 NetworkPolicy；须在 007-K/C 定稿并验证有效的来源限制，或先评审引入具备执行能力的网络插件。
- Prometheus 位于 node3，未使用 hostNetwork，Service 为 ClusterIP `9090`，数据目录 hostPath `/var/lib/prometheus`，保留期参数 `15d`，当前启用 `--web.enable-lifecycle`。生命周期关闭接口对本集群可访问 `9090` 的所有 Pod 没有内建身份授权；不存在执行型网络策略时不能限制来源。007-A 只记录现状，未修改运行参数。上线商城前应关闭不需要的生命周期写接口或落实可信来源隔离，并以重载/关闭请求被拒绝及原抓取恢复作为验证；登记为 [AIOPS-ISSUE-011](../ISSUES.md)。

### 2026-12-22 S2、S3 主机实时快照与候选预算

用户分别在 node2、node3 以 root 执行只读检查并回传脱敏结果。以下为单次快照，不能证明压测峰值或长期容量。

| 指标 | node2 / S2 | node3 / S3 |
| --- | --- | --- |
| 逻辑 CPU 与负载 | 4 核，`0.03 0.06 0.02` | 4 核，`0.08 0.05 0.07` |
| `vmstat` 最后采样空闲率 | 99%，等待 0% | 98%，等待 0% |
| 内存总量 / `MemAvailable` | `3742608 kB` / `2962952 kB`，约 3.57 / 2.83 GiB | `3742604 kB` / `2794368 kB`，约 3.57 / 2.66 GiB |
| Swap | 未配置 | 未配置 |
| 根盘 | XFS、单盘约 60G、已用 5.1G、可用 55G、使用率 9%、inode 使用率 1% | XFS、单盘约 60G、已用 7.2G、可用 53G、使用率 12%、inode 使用率 1% |
| 服务与镜像工具 | containerd、kubelet 为 `active`；未发现 Docker 与 crictl 可执行文件 | containerd、kubelet 为 `active`；未发现 Docker 与 crictl 可执行文件 |

- node2 加候选商城后，调度 requests 为 CPU `690m`、内存 `1144Mi`，调度余量充足。候选四项全部达到限额时 CPU 上限合计 `2300m`、内存上限合计 `1728Mi`；以当前约 2.83 GiB 的 `MemAvailable` 粗算，全部内存限额同时吃满后仍余约 1.14 GiB。99% CPU 空闲也留有运行余量。该结论支持首轮单副本落 node2，不能代替 007-E 压测，也不能把无 swap 当作可超卖的依据。
- node3 当前约 2.66 GiB 可用、98% CPU 空闲，足以继续评估轻量采集和通知组件；Blackbox Exporter、Alertmanager 的镜像、资源和实际新增曲线仍需 007-D/F 验收。监控数据保留 15 天，新增业务指标会增加 Prometheus 内存和磁盘消耗，S3 余量需随接入复测。
- 两节点均只有一块约 60G 的 vda 根盘及其 vda1 分区，`/var/lib`、containerd、kubelet 均在同一 XFS 文件系统，无独立 MySQL 数据盘或独立卷。现有 `/var/lib/sre-shop` 与 MySQL 目录不存在，符合未部署状态。K 候选 `/var/lib/sre-shop/mysql` 与 `10Gi` 静态 PV 可从 node2 的 55G 可用空间中批准为首轮预算。PV 只记账，不执行目录配额；需在 007-B 初始化目录、为宿主盘设置预算和告警。恢复用的新卷也须位于不同路径并仍有根盘余量。
- S2、S3 通过 containerd/kubelet 运行，无 Docker CLI 符合架构。containerd 配置目录存在公共仓库映射目录名，但目录存在不等于某个私有仓库已配置、认证通过或可以拉取；本轮未读取可能含凭据的映射内容，也未执行拉取/推送。crictl 未安装只影响当前便捷查看镜像，尚无清单部署阻断证据，后续由 007-C 以 CRI 实际拉取和容器运行验证。
- 尚待 S4 Docker 构建快照、镜像仓库域名与权限边界、商城域名/证书/入口控制器，以及独立备份目的地与容量。上述未回传前只能批准 node2、10Gi 路径和资源预算作为候选，不能宣布集群已完成全部部署条件，也不能替换 K 的镜像、入口和备份哨兵。

### 2026-12-22 S4 构建快照与 007-A 阻塞项

用户从 node4 回传只读查询，未执行构建、拉取、推送、清理或配置变更。

- S4 为 4 核节点，内存总量 `3742616 kB`、`MemAvailable 2119448 kB`，约 3.57 / 2.02 GiB，无 Swap；根盘 XFS 约 60G，已用 9.7G、可用 51G，使用率 17%。
- Docker 服务 `active`，客户端与服务端均为 `29.10.2`，存储驱动 `overlayfs`，数据根 `/var/lib/docker`，cgroup 驱动 `systemd`。Buildx `v0.39.1` 可用。
- Docker 当前 5 个镜像占 1.813GB，3 个容器均运行，1 个本地卷占 221MB；Build Cache 为 4.051GB，其中 3.45GB 标记可回收。当前只读盘点未执行 `docker system prune`，现有运行负载与缓存继续保留。51G 可用根盘足以安排首轮串行构建与增量缓存，不能按可回收量预先扣除。
- S4 同时承担轮换的实验负载，可用内存约 2.02 GiB，无 Swap。商城构建须串行安排，避免与重型实验同时运行；首次 Maven、Node 构建及最终镜像写入后复核 Docker 数据占用和主机可用内存。本轮没有实际构建或推送证据，不能据工具存在判定镜像供应链已通。
- 007-A 的机器只读盘点已完成。任务转 `BLOCKED`，解除条件有三项。确定 S4 可推送且 S2、S3 可拉取的镜像仓库域名与权限边界；确定商城域名、证书来源及入口控制器；确定容量足够且位于 S2 磁盘故障影响域之外的备份目的地。部署真实地址按私库规则处理，凭证和私钥只保留在受控运行环境。三项明确后由 Agent1 定稿 007-K，再进入 007-B。

### 2026-12-22 后续方向：S4 Harbor、入口与备份暂缓

用户提出后续可在 S4 自建 Harbor，商城域名以后再定，备份暂缓。这些输入尚未形成可实施的部署参数，007-A 保持 `BLOCKED`，不把暂缓项记为已验收。

- S4 Harbor 作为后续候选。S4 当前约 2.02 GiB `MemAvailable`、无 Swap，51G 根盘可用，同时运行构造负载。Harbor 包含入口代理、核心服务、镜像仓库、数据库、缓存和任务服务，会增加常驻内存、磁盘与升级维护成本；需另行核查兼容版本、组件与端口，在维护窗口安排资源及部署，不能从当前 S4 快照直接判定可安装。Harbor 启用后属于独立于商城部署的公共镜像供给设施，须评估单点故障和镜像丢失影响。现阶段不安装，也不清理现有容器或缓存。
- S4 与 S2、S3 只走公网。若启用 Harbor，S2、S3 通过受控公网 HTTPS 域名拉取，S4 仅允许必要来源访问仓库入口，不能把 Harbor 管理页、数据库或 Redis 暴露公网。S2、S3 的 containerd 须信任该仓库证书并使用最小拉取权限，S4 的构建设施使用独立推送权限。镜像仓库域名与证书是启用 Harbor 时必需的技术输入，可与商城对客域名分开决定。
- 商城域名、证书、入口控制器与云负载均衡选择均保留占位，不影响继续完成资源预算和自建 Harbor 方案评估，但不能据此执行 007-C 的正式 HTTPS 入口验收。
- 独立备份目的地与保留容量暂缓。此决定只调整开展顺序，不改变 S2 单节点数据库的故障风险，也不表示 MySQL 已有可恢复备份。007-B 的独立卷恢复与 RPO/RTO 验收在备份方案确定后执行；007-C 可以验证临时受控访问，不能以长期无备份作为生产就绪依据。

### 2026-12-22 范围澄清：Harbor 归后续 CI/CD

用户进一步明确 Harbor 等后续 CI/CD 项目再做，当前 AIOps 暂不需要。上节关于 S4 Harbor 的候选和资源评估转交 CI/CD 后续规划，不再作为当前 AIOps 部署方案或 007-A 的待办。AIOps 只在自身范围内确定商城定制镜像如何可追溯地到达 S2、S3，具体交付方式仍待定。详情见[架构决定](../DECISIONS.md)。

### 2026-12-23 离线导入前置工具复查

用户按 Agent2 命令在 node2 以 root 执行只读检查。Python `3.11.6`、`sha256sum`、`awk`、`df`、`stat` 均有可执行文件。

- 交互终端的 `ctr` 是早期为拉取镜像设置的 alias，自动追加 `--hosts-dir /etc/containerd/certs.d`。该参数不适用于 `version` 等子命令，因此 `ctr version` 在客户端参数解析时失败，未证明 containerd 服务异常。脚本以非交互 shell 启动，shell alias 不会继承，导入参数独立指定 `-n k8s.io`。现场仍须用 `\ctr version` 或真实可执行文件确认客户端与服务端连接，再验证 `k8s.io` 命名空间可读；不修改现有拉取别名。
- `/var/lib/containerd` 位于 node2 的 XFS 根盘。`df -B1` 显示文件系统容量 `64356331520` 字节、已用 `5394862080` 字节、可用 `58961469440` 字节，约 `54.91 GiB` 可用。足以进入实际归档大小检查；导入脚本仍按归档大小乘二加 `512 MiB` 计算门槛，真实归档大小与导入耗时待首次交付。
- 用户以 `\ctr version` 和 `\ctr namespaces ls` 绕过交互别名复验。客户端与服务端均为 `1.7.29-3.oc9`，服务端连接成功，命名空间列表存在 `k8s.io`。输出提示 containerd 1.7 的旧式 `mirrors` 属性已弃用并建议 `config_path`，当前版本仍可运行；未来升级至 2.1 前须另行复核镜像配置迁移，本次只读盘点不修改配置。
- 用户随后完成统一提交并推送，验证时 `main` 与 `origin/main` 对齐且工作区干净。完整提交为 `6d83fc0abec2422ed1fc199ca3a66acacebcb705`，12 位短提交为 `6d83fc0abec2`。提交包含前后端修订、离线脚本、说明和模拟测试，可作为首次 S4 构建候选。包文件存在尚不能替代真实现场构建证据，007-A 转 `IN_PROGRESS`。
- 2026-12-23，S4 从 `/opt/sre-ai-lab` 创建独立 worktree `/var/tmp/sre-shop-source-6d83fc0abec2`，`git rev-parse HEAD` 与目标完整提交一致，指定提交内存在 `build-shop.sh`。构建前 `MemAvailable` 为 `2175533056` 字节，约 2.03 GiB，Swap 为 0；根盘与 `/var/tmp` 均为 XFS，约 60G 中可用 51G。进入首次真实构建。
- 用户在 S4 执行真实 Docker 构建并回传产物、校验值、清单与构建后资源。清单格式 `shop-offline-release-v1`，提交 `6d83fc0abec2422ed1fc199ca3a66acacebcb705`，标签 `6d83fc0abec2-r1`，平台 `linux/amd64`。归档 `shop-6d83fc0abec2-r1-linux-amd64.tar` 为 `181371392` 字节（约 172.97 MiB），S4 `sha256sum` 与清单的 `archive_sha256` 均为 `c72125d2afe795106603288a201ebcd3ebf6de8f404279e6b6218f3589256c11`。用户回传了成功产物与运行后检查，未附 `build_result` 原始行；成功最终结论待 S2 导入时独立校验归档。
- S4 构建产物引用为 `localhost/sre-shop/backend:6d83fc0abec2-r1`，清单配置摘要 `sha256:b5e232423bf2ec10b757e0ad3d10ce8649db528f2b71baa586c22139b3961e43`；前端引用 `localhost/sre-shop/frontend:6d83fc0abec2-r1`，配置摘要 `sha256:62ab536dac68d09b4431f59f5e477bc6987bc15f7d90b85eaaf62b213ccc6203`。这些是构建端清单值，containerd 内容摘要须在 S2 导入后另取。
- 构建后 S4 `MemAvailable` 为 `2134695936` 字节，约 1.99 GiB，较构建前减少约 38.9 MiB。根盘 `/` 与 `/var/tmp` 显示已用约 11G、可用 50G、使用率 18%。Docker 报告 7 个镜像共 1.943GB，3 个容器仍运行，1 个卷 221MB，构建缓存 4.487GB，其中 3.756GB 标记可回收。本轮未清理容器、镜像或缓存。接下来通过用户电脑将归档、同版本清单和导入脚本送至 S2。
- 用户经电脑中转将归档、同版本清单和导入脚本放入 S2 `/var/tmp/sre-shop-transfer`。S2 `sha256sum` 回传归档为 `c72125d2afe795106603288a201ebcd3ebf6de8f404279e6b6218f3589256c11`，与 S4 可信值和清单一致；导入脚本为 `8f1b141068101856e20913f4d9d373d45c930448706aacea1af4da0f16151e44`，与已提交脚本在 Windows 计算值一致。传输完整性通过，尚未导入 containerd。
- 首次 S2 导入在 `archive preflight` 阶段失败并退出，耗时约 0.56 秒，尚未调用 `ctr images import`，未产生新镜像引用或占用导入内容。归档 SHA-256 已通过，失败项为后端配置摘要不一致：归档内配置内容实际 SHA-256 为 `sha256:abfb822f01c5d8b5dcbf14dd52b88c297a080b53980c978b519eea0dda18143a`，S4 的 `docker image inspect .Id` 写入清单为 `sha256:b5e232423bf2ec10b757e0ad3d10ce8649db528f2b71baa586c22139b3961e43`。导入脚本在校验边界阻止了不一致内容，属于脚本对 Docker 29 真实导出格式或镜像 ID 语义的适配缺口，登记为 [AIOPS-ISSUE-014](../ISSUES.md)。保留既有归档、镜像、标签与清单，待只读证据交给 Agent1 修订后生成新序号发布，不手工绕过校验。
- 后续只读复核中，S4 `docker image inspect` 和 `docker image ls --digests --no-trunc` 对后端均报告 `sha256:b5e232...961e43`，对前端均报告 `sha256:62ab536...c6203`，两镜像平台均为 `linux/amd64`。S2 在 `k8s.io` 查询未发现 `6d83fc0abec2-r1` 标签，输出 `NOT_IMPORTED`。证据进一步指向归档内 `manifest.json` 配置内容与 Docker 构建端配置 ID 的差异，需检查 Docker 29 归档是否同时包含 OCI index 与兼容清单，以及后端实际引用的是哪个配置 blob。未手工修改清单、归档或导入内容。
- Agent1 已提交并推送修复 `0d2b0aab206303c8a2fbcabeaac0e6e2a5a15fb9`（短提交 `0d2b0aab2063`）。修复后的构建脚本从导出归档的实际配置 blob 计算清单镜像 ID，Docker `.Id` 只作诊断。2026-12-23 工作区与该远端提交对齐；现场用新提交和序号 `2` 重新构建 `r2`，保留 `r1` 取证，不修改既有归档或清单。
- S4 用修复提交真实构建成功，输出 `build_result=SUCCESS`。归档 `shop-0d2b0aab2063-r2-linux-amd64.tar`，SHA-256 `7289eefd19d69d02f4025c93ddab490eb8fbaf5f25a14b07a95b4ffbb37e2e26`，独立 `sha256sum` 与清单一致。后端引用 `localhost/sre-shop/backend:0d2b0aab2063-r2`，清单配置摘要 `sha256:abfb822f01c5d8b5dcbf14dd52b88c297a080b53980c978b519eea0dda18143a`；前端引用 `localhost/sre-shop/frontend:0d2b0aab2063-r2`，配置摘要 `sha256:f0e7a26c33c91eff1281ab7edc01b89f1f606144e32dfe3b1f5dd2efa9dfac5c`。Docker 诊断 ID 分别为 `sha256:e49f4233...adfb929f`、`sha256:a20bbb5a...c9878fb63`，脚本按修订保留为诊断信息，未写入发布清单。当前仅证明 S4 真实构建与清单逻辑通过，尚待 S2 导入。
- `0d2b0aab2063` 相比上次修改了构建脚本、说明与测试，`import-shop.sh` 的 Git blob 未变化，S2 已校验的脚本仍适用于 `r2`。转移仅需新版归档和清单。
- 用户将新版归档和清单转至 S2 `/var/tmp/sre-shop-transfer`。清单 `612` 字节，归档约 `173M`。S2 `sha256sum` 回传 `7289eefd19d69d02f4025c93ddab490eb8fbaf5f25a14b07a95b4ffbb37e2e26`，与 S4 独立值和清单一致。进入 `r2` 实际导入。
- 2026-12-23 用户执行修复版真实导入，输出 `import_result=IMPORTED_VERIFIED`，耗时约 `9.279` 秒。containerd 实际解包并验证两条引用：`localhost/sre-shop/backend:0d2b0aab2063-r2` 的配置摘要为 `sha256:abfb822f01c5d8b5dcbf14dd52b88c297a080b53980c978b519eea0dda18143a`、内容 digest 为 `sha256:e49f4233ccf20be81097ca717f92d587e7f3a53f1070657361e03467adfb929f`；`localhost/sre-shop/frontend:0d2b0aab2063-r2` 的配置摘要为 `sha256:f0e7a26c33c91eff1281ab7edc01b89f1f606144e32dfe3b1f5dd2efa9dfac5c`、内容 digest 为 `sha256:a20bbb5a282969c35fca6cb50f7142f183f54d79e4019ea7229491c09878fb63`。内容 digest 与 S4 Docker 诊断值一致，配置摘要与修复版清单一致。没有删除旧镜像、修改 Kubernetes 或启动业务。描述符弃用警告与此前盘点一致，不阻断本次导入。
- 离线镜像交付现场证据已经形成。待补导入后根盘 `df -B1` 数值以量化归档保存与解包占用；007-A 仍待第三方镜像固定来源和有效隔离方案，随后由 Agent1 用上述真实引用与摘要定稿 007-K。正式入口、独立备份与 Harbor 继续按用户决定暂缓或归后续项目。
- 导入后 S2 `df -B1` 显示根盘容量 `64356331520` 字节、已用 `6406815744` 字节、可用 `57949515776` 字节，使用率 10%。与中转前已用 `5394862080`、可用 `58961469440` 相比，已用增加 `1011953664` 字节，约 `965.07 MiB`，可用同量减少。差值包含 S2 保留的 `r1`、`r2` 归档及导入内容，不能全部归到解包镜像。离线构建、两次传输校验、修复版真实导入、配置摘要与内容摘要、耗时和磁盘影响证据均已取得；007-I 可由 Agent1 复核结案，007-A 余项为第三方镜像可信来源/固定 digest 与有效隔离方案。

### 2026-12-23 第三方镜像固定来源与隔离候选

Agent2 从 Docker Hub 官方标签 API 只读核对三个标签，以下均为当日标签指向的 linux/amd64 可用官方多架构索引摘要。当前只完成来源与摘要核对，尚未在 S2、S3 拉取，007-K 可据此替换 `registry.invalid` 指纹。

| 组件 | 可信来源与固定引用 | 索引/清单摘要 |
| --- | --- | --- |
| MySQL | Docker Hub 官方 `library/mysql:8.4.4` | `mysql:8.4.4@sha256:23818b7d7de427096ab1427b2e3d9d5e14a5b933f9a4431a482d6414bc879091` |
| MySQL Exporter | Docker Hub `prom/mysqld-exporter:v0.17.1` | `prom/mysqld-exporter:v0.17.1@sha256:1b32a902c96430246833f7afa387e687c28df9255720d45f053740e8fb946874` |
| Blackbox Exporter | Docker Hub `prom/blackbox-exporter:v0.26.0` | `prom/blackbox-exporter:v0.26.0@sha256:92e05d5fe0df01d3980518dc42f07b778a8997048b57392ebc7f7391ebd7bb06` |

来源依据为 Docker Hub 标签 API `https://hub.docker.com/v2/repositories/{library/mysql,prom/mysqld-exporter,prom/blackbox-exporter}/tags/{8.4.4,v0.17.1,v0.26.0}`。摘要为多架构索引，包含 amd64 条目；部署仍需 S2/S3 实拉与运行验证。使用镜像标签加摘要引用，既固定内容也保留版本可读性。

- 隔离事实未变。Flannel 不执行 NetworkPolicy，现有候选策略不能作为有效控制。建议评审 Kubernetes SIG Network 的 `kube-network-policies` 作为集群 NetworkPolicy 用户态执行器，拟议版本 `v1.1.3`。其官方安装清单在 `kube-system` 部署 DaemonSet，使用 hostNetwork、privileged/NET_ADMIN、NFQUEUE，挂载 `/var/run/nri` 与 `/var/run/netns`，每节点申请 `100m` CPU、`50Mi` 内存，无显式 limits。它是全集群网络控制变更，运行前须由用户确认范围和回滚，评审资源、NRI 兼容与拒绝路径；本轮没有安装或修改 CNI。
- 在安装任何策略执行器前，三节点只读核对 containerd 的 NRI 支持与配置、`/var/run/nri`、`nft` 可用性。另需单独处理 [AIOPS-ISSUE-011](../ISSUES.md)，关闭 Prometheus 不需要的生命周期写接口或证明仅有可信来源可调用。两项均完成并实测正反路径后，才进入商城部署。
- 2026-12-23 三节点只读核对通过。S1、S2、S3 的 containerd 配置均包含 `[plugins."io.containerd.nri.v1.nri"]`，`disable_connections = false`，配置 `/etc/nri/conf.d`、`/opt/nri/plugins` 与 socket `/var/run/nri/nri.sock`。当前 `/var/run/nri` 与 socket 不存在，符合还没有 NRI 插件注册；`/var/run/netns` 存在。三台主机均没有 `nft` 命令，但 `nf_tables` 模块已加载。官方组件镜像使用 distroless 静态二进制，通过内核接口管理规则，主机 CLI 缺失不构成阻断；候选内核为 6.6.119，组件文档说明其默认兼容分支针对 6.12 之前的 conntrack 竞争问题。实际安装与拒绝路径仍须现场验证。
- 拟议执行器固定版本从官方 `main/install.yaml` 查得 `registry.k8s.io/networking/kube-network-policies:v1.1.3`，registry 标签摘要为 `sha256:d9350ce205a63ba85c67795191304cef0318d084422ca44da49c4655eeba300d`。建议评审通过后使用摘要引用。官方 Dockerfile 为 distroless 静态二进制，安装清单请求每节点 `100m` CPU、`50Mi` 内存，无 limits，使用 hostNetwork、privileged、NET_ADMIN、NFQUEUE 和 NRI。以上为外部资料与只读检查，不代表安装或策略执行已验收。
- 放行范围拟分两步。先只安装执行器，保持商城策略未应用，确认三节点 Running、原业务和监控正常。再应用隔离规则，分别验证允许的 Prometheus 到后端 `9091`、后端到 MySQL `3306` 成功，未授权 Pod 到管理端口与数据库端口被拒绝，原有 DNS、监控抓取和跨节点 Pod 网络保持。任一步出现持续连接失败、节点异常或拒绝规则不能回退时停止，撤销新策略和组件，确认基础网络恢复。正式执行前另存当前正在生效的 Prometheus Deployment、Service、ConfigMap 和网络组件清单。删除 DaemonSet 是否清理全部 nftables 规则尚须作为实施前验证项，不能只以 Pod 消失判定回滚成功。
- 用户随后明确批准按五步推进，并说明回滚快照和变更步骤尚未执行。后续从回滚快照与 Prometheus 参数核对开始，未将批准视为安装成功；每阶段须保留修改前后参数、运行状态、原抓取与连接验证。官方源码确认默认 `fail-open=true` 时退出会保留带绕过标志的 NFQUEUE 规则，避免代理不在时黑洞流量；因此计划内回滚先用该路径恢复通行，再单独处理内核规则，不能只凭 Pod 删除判定完成。
