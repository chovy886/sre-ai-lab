# S2 商城部署交接

AIOps · main 基线 37c78f0。Agent3 交付架构复核，Agent1 负责 006-R 和 007-K，Agent2 负责 007-A～G。新任务均为 TODO，接手时在[任务表](../TASKS.md)登记分支、时间和证据。006 的交付见[应用记录](commerce-core-agent1.md)。

## 当前交接

用户已选定[离线交付](shop-offline.md)，后续正常发布改用 GitHub Actions 与私有 GHCR。007-A、B、C 均已完成；六条商城 NetworkPolicy 已实际执行并通过正反及最终回归，`AIOPS-ISSUE-015` 已关闭。Agent2 已登记 007-D 为 `IN_PROGRESS`，当前只保存 Prometheus 配置与目标只读基线，尚未修改监控配置；独立恢复转 007-R 暂缓。下文按时间保留现场恢复过程，当前状态以本节和[任务表](../TASKS.md)为准。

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

### 2026-12-23 步骤一现场结果：回滚快照已保存，Prometheus 参数已核对

用户在 S1 以 root 手动执行只读查询并回传脱敏输出，Agent 未 SSH、未远程执行。**本轮只保存材料，没有修改任何集群对象、没有重启 Prometheus**；生命周期参数关闭与执行器安装均未执行。脱敏原始输出未入库。

- 快照目录 `/root/aiops/shop-007a-before-isolation-20261223-203233`，最新路径记在 `/root/aiops/shop-007a-before-isolation.latest`；目录在仓库外，不提交 Git。包含 `deploy-prometheus.yaml`（3943 字节）、`svc-prometheus.yaml`（872 字节）、`cm-prometheus-config.yaml`（2287 字节）、`nodes.yaml`（15432 字节）、`daemonsets-all.yaml`（12965 字节）、`networkpolicies-all.yaml`（68 字节）、`pods-all-wide.txt`、`deploy-args.json`、`pod-args.json`、`proc1-cmdline.txt`、`targets-before.json`、`up-before.json`，均为非空文件。旧备份 `/root/aiops/prometheus-config.before-010.yml` 及其他 `before-ksm-*` 保留未动。
- Prometheus Deployment `monitoring/prometheus`：副本 `1`，`Available` 与 `Progressing` 条件均为 `True`，`observedGeneration=2`，`strategy.type=Recreate`，`nodeSelector` 为 `node3`，`serviceAccountName=prometheus`，镜像 `quay.io/prometheus/prometheus:v2.55.1`，挂载卷 `config`（ConfigMap `prometheus-config`）与 `data`（hostPath `/var/lib/prometheus`），readiness 为 `/-/ready:9090`，requests `200m/256Mi`、limits `500m/768Mi`。
- 生效参数：Deployment 期望参数、运行中 Pod `prometheus-5fc7bb8b58-vh965` 的 `spec.containers[0].args` 与容器内 `/proc/1/cmdline` 三处一致，均为 `--config.file=/etc/prometheus/prometheus.yml`、`--storage.tsdb.path=/prometheus`、`--storage.tsdb.retention.time=15d`、`--web.enable-lifecycle`；未见 `--web.enable-admin-api`。容器内命令末尾的 `--web.enable-lifecycle` 即为下一步要移除的唯一参数。
- `prometheus-config` 仍有 5 个 `job_name`：`prometheus`、`node-exporter`、`kube-state-metrics`、`kubelet`、`kubelet-cadvisor`；kubelet/cAdvisor 任务经 HTTPS `10250` 用集群 CA 校验，未设置 `insecure_skip_verify`。
- 抓取基线：`up` 值为 `1` 的序列 **11** 条；`targets` 中 `"health":"up"` **11** 个（每个目标在 `TARGET` 与 `DISCOVERED` 两个数组各出现一次，故按 `"job"` 全文计数为 2 倍，对应目标数为 `prometheus` 1、`node-exporter` 3、`kube-state-metrics` 1、`kubelet` 3、`kubelet-cadvisor` 3）。回传内容未逐项列出目标 `lastError`，留待变更后复验时一并核对为空。
- `networkpolicies-all.yaml` 为 68 字节、`networkpolicies-all.stderr` 为空，说明集群未返回任何 NetworkPolicy（仅有 `kubectl get` 的空列表提示）；DaemonSet 清单未见 `kube-network-policies`，执行器尚未安装。回传未逐项列出 DaemonSet 名称、节点 `Ready` 与 Pod `ready/restartCount/node` 字段，台账不补录这些值。

结论：回滚基准与修改前参数已具备，可进入下一步——仅移除 `--web.enable-lifecycle`，重建单副本 Pod，验证生命周期写请求被拒绝且 11 个目标与原抓取恢复正常。隔离规则与执行器安装仍在本步之后。

### 2026-12-23 步骤二现场结果：Prometheus 生命周期写接口已关闭并通过负向验证

用户在 S1 以 root 手动执行；Agent 未 SSH、未远程执行。脱敏原始输出未入库。

- 变更：对 `monitoring/prometheus` 执行 JSON patch，只删除 `containers[0].args` 索引 `3` 的 `--web.enable-lifecycle`，未改镜像、探针、挂载或 ConfigMap。`rollout status` 成功（旧 Pod `prometheus-5fc7bb8b58-vh965` 按 `Recreate` 被替换）。
- 变更后：Deployment 期望参数 `["--config.file=/etc/prometheus/prometheus.yml","--storage.tsdb.path=/prometheus","--storage.tsdb.retention.time=15d"]`；容器内 `/proc/1/cmdline` 为 `/bin/prometheus --config.file=/etc/prometheus/prometheus.yml --storage.tsdb.path=/prometheus --storage.tsdb.retention.time=15d`。两处一致，均不含 `--web.enable-lifecycle`。
- 新 Pod `prometheus-67b8bbdb4-b76hw`：`Running`、`ready=true`、`restartCount=0`、位于 `node3`；Deployment `1/1`、`UP-TO-DATE 1`、`AVAILABLE 1`。
- 负向验证：`/-/healthy` 与 `/-/ready` 均为 `HTTP 200`；`POST /-/reload` 与 `POST /-/quit` 均为 **`HTTP 403`**（已停用路由的拒绝方式，非预期中的 `404`，属于通过）；请求前后 Pod uid 均为 `aaa0488c-20e0-4585-9ac0-3088d53a5cea`、`restartCount` 均为 `0`，说明请求被拒绝、进程未被关闭、Pod 未重建。
- 回归：`"health":"up"` **11**；`"lastError":""` **11**；`up=1` 序列 **11**；`prometheus-config` 的 `resourceVersion` 仍为 `1798906`，抓取配置未变。证据存于快照目录的 `targets-after-lifecycle.json` 与 `up-after-lifecycle.json`。

结论：[AIOPS-ISSUE-011](../ISSUES.md) 所需的功能验证通过（写接口被拒、原抓取正常），可按已解决关闭。回滚方式为向 args 追加原参数并重新 rollout，本轮未触发。

### 2026-12-23 步骤三现场结果：执行器已安装但 **未通过**，NRI socket 未创建

用户在 S1 以 root 手动写入清单并 `kubectl apply`；Agent 未 SSH、未远程执行。脱敏原始输出未入库。

已创建四个对象（`kube-system`）：

- `ClusterRole/kube-network-policies`：仅 `pods`、`namespaces`、`networkpolicies` 的 `list/watch`；`ClusterRoleBinding` 绑定 `kube-system/kube-network-policies`；`ServiceAccount/kube-system/kube-network-policies`。
- `DaemonSet/kube-system/kube-network-policies`：`DESIRED 3 / CURRENT 3 / READY 3 / UP-TO-DATE 3 / AVAILABLE 3`；3 个 Pod 全部 `Running`、`ready=true`、`restartCount=0`，分别位于 node1/node3/node2；三节点 `imageID` 均为 `registry.k8s.io/networking/kube-network-policies@sha256:d9350ce205a63ba85c67795191304cef0318d084422ca44da49c4655eeba300d`，与清单固定摘要一致。
- 清单字段核对：`hostNetwork: true`、`tolerations: [{operator: Exists, effect: NoSchedule}]`、`args` 为 `/bin/netpol --hostname-override=$(MY_NODE_NAME) --v=2 --nfqueue-id=98`、`resources.requests` 为 `100m/50Mi`（无 limits）、`securityContext.privileged=true` 且 `capabilities.add=[NET_ADMIN]`、`volumeMounts` 挂载 `/var/run/nri` 与 `/var/run/netns`（HostToContainer）、`nodeSelector kubernetes.io/os=linux`、Pod 模板已注入 `MY_NODE_NAME`。
- 日志（node1 Pod `kube-network-policies-476qx`，`--tail=80`）显示启动参数：`disable-nri=false`、`fail-open=true`、`hostname-override=node1`、`nfqueue-id=98`、`strict-mode=true`、`netfilter-bug-1766-fix=true`、`metrics-bind-address=:9080`、`log-verdicts=deny`；随后 `Policy engine is ready.`、`Syncing nftables rules` 完成，但反复出现
  `nri plugin exited, retrying N times in 5 seconds: failed to connect to NRI service: dial unix /var/run/nri/nri.sock: connect: no such file or directory`，从 `retrying 9` 递减到 `retrying 0` 后变成 `restart to reconnnect` 循环；并有一条 `read nfqueue stats: open /proc/net/netfilter/nfnetlink_queue: no such file or directory`。
- 节点侧：`ls -l /var/run/nri` 在 node1 输出为空，**`nri.sock` 不存在**（node2/node3 尚未回传该检查，但三台 Pod 日志报同一错误）。
- 回归正常：三节点 `Ready=True`；`"health":"up"` 11、`"lastError":""` 11、`up=1` 序列 11；`kubectl get netpol -A` 仍为 `No resources found`；`monitoring` 各 Pod 均 `Running/0 重启`。

**判定：步骤三未通过。** 执行器容器在跑，但 NRI 插件没有连接到 containerd，管理端口/数据库的 NetworkPolicy 拦截在生产流量路径上不可信，不能进入隔离规则应用。

**定位依据（外部源码只读核对）**：containerd `v1.7.29` 的 NRI 配置 `DefaultConfig()` 中 `Disable: true`（NRI 默认关闭）；`pkg/nri/nri.go` 的 `New()` 在 `cfg.Disable` 为真时直接返回并记 `NRI interface is disabled by configuration.`、`Start()` 不做任何事；只有 `disable = false` 才会走到 `startListener()`，由 containerd 自己执行 `os.MkdirAll(filepath.Dir(socketPath), 0700)` 并用 `net.ListenUnix` 创建 `/var/run/nri/nri.sock`。若 `disable_connections = true`，`startListener()` 会记录 `connection from external plugins disabled` 并直接返回，同样不创建 socket。因此 socket 缺失指向：**三台 containerd 实际生效配置中 NRI 仍处于关闭状态，或 `disable_connections` 为真，或 containerd 自该配置生效后从未重启**；仅凭之前“配置文件里有 `disable_connections = false`”的只读片段不足以证明 NRI 已启用，需按步骤四的只读检查重新核对。

结论：先只读定位 NRI 为何没启动（见下一步），修复后重新验收执行器与正反路径，通过后才应用商城隔离规则。在未修复前若需完全回退，按前一轮给出的删除顺序撤销 DaemonSet、ClusterRoleBinding、ClusterRole、ServiceAccount，并检查内核 NFQUEUE 98 残留。

### 2026-12-23 步骤四只读定位：三台 containerd 的 NRI 均为 `disable = true`

用户在 node1、node2、node3 分别以 root 执行只读检查并回传，Agent 未 SSH、未远程执行。脱敏原始输出未入库。

| 检查项 | node1 | node2 | node3 |
| --- | --- | --- | --- |
| `/var/run/nri/nri.sock` | `No such file or directory` | 同左 | 同左 |
| `[plugins."io.containerd.nri.v1.nri"].disable` | **`true`** | **`true`** | **`true`** |
| `disable_connections` | `false` | `false` | `false` |
| `socket_path` | `/var/run/nri/nri.sock` | 同左 | 同左 |
| `ExecMainStartTimestamp` | 2026-12-04 15:46:59 CST | 2026-12-04 15:44:45 CST | 2026-12-04 15:47:08 CST |
| `/etc/containerd/config.toml` mtime | 2026-12-04 15:46 | 2026-12-04 15:47 | 2026-12-04 15:47 |
| `ActiveState` / containerd PID | `active` / 237748 | `active` / 232180 | `active` / 226546 |
| `journalctl -u containerd` NRI 行 | 近 300 行无 NRI 日志 | 启动时记录 `NRI interface is disabled by configuration.` | 近 300 行无 NRI 日志 |

判定：三台配置文件明确写着 `disable = true`，与 containerd `v1.7.29` 源码“`Disable: true` 时 NRI 不初始化、不创建 socket”的行为一致；`disable = false`、`disable_connections = false` 两项一旦改好并在每台重启 containerd，socket 才会被创建。此前只读记录“配置已包含 NRI 段、`disable_connections = false`”只看到一半，未核对 `disable` 的真实取值，是本次误判的原因；台账据实修正。

下一步：三台逐台备份 `config.toml`、把 NRI 段的 `disable` 由 `true` 改为 `false`、重启 containerd，确认 `nri.sock` 出现且执行器日志不再重试；三台全部通过后才进入隔离规则步骤。本轮定位为只读，未改任何节点配置。

### 2026-12-23 步骤五现场结果：node2 已启用 NRI 并创建 socket，待补验收其余项

用户在 node2 以 root 手动执行，Agent 未 SSH、未远程执行。脱敏原始输出未入库。

- 备份：`/root/aiops/containerd-config.before-nri.node2.toml` 已保存（8455 字节，`Dec 4 15:47`，与改前原文件一致）。
- 改动：用 Python 正则只在 `[plugins."io.containerd.nri.v1.nri"]` 段内把第一处 `disable = true` 替换为 `disable = false`，输出 `PATCHED_OK`；`containerd config dump >/dev/null` 返回 `CONFIG_OK`；改后该段为 `disable = false`、`disable_connections = false`、其余参数未动。
- 重启：`systemctl restart containerd` 后 `systemctl is-active containerd` 输出 `active`。
- socket：`ls -l /var/run/nri/nri.sock` 输出 `srwxr-xr-x 1 root root 0 Dec 23 21:31 /var/run/nri/nri.sock`，由 containerd 创建。
- journal（`node2 containerd[645809]`，12-23 21:31:52）：`loading plugin "io.containerd.nri.v1.nri"` → `created NRI interface` → `using experimental NRI integration - disable nri plugin to prevent this` → `Registered namespace "k8s.io" with NRI` → `Synchronizing NRI (plugin) with current runtime state`；改后不再出现 `NRI interface is disabled by configuration.`（行内其余 `skip plugin`、旧 PID `232180` 的 12-04 记录属于重启前历史）。
- 执行器 Pod：`kubectl -n kube-system get pod -o wide | grep kube-network-policies` 显示 3 个 Pod 均 `1/1 Running`、`RESTARTS 0`：`kube-network-policies-476qx`（node1）、`kube-network-policies-qzbbw`（node3）、`kube-network-policies-trpt5`（node2），AGE 约 17m（未重建）。

**尚待回传**：S1 侧 `kubectl -n kube-system logs -l app=kube-network-policies --tail=30 --prefix` 的输出在回传中被截断（只见 `[pod/kube-network-policies-476qx/kube-network-policies] I1223 13:1…` 开头），因此 node2 的 `trpt5` 是否已停止报 `dial unix /var/run/nri/nri.sock: no such file or directory` 尚未确认；node2 的 `kubectl get nodes`、节点上 Pod 回归、11 个抓取目标与 `up` 序列复验也未包含在本轮回传中，台账不补录这些结果。node1、node3 的 `disable` 仍为 `true`，尚未变更。

判定：node2 的 root cause 修复已生效（NRI 已创建并注册 k8s.io 命名空间、socket 存在、containerd 正常），但按通过标准需补齐“node2 对应 Pod 日志不再重试”与节点/监控回归后才能对该台判定通过，再继续 node3、node1。

### 2026-12-23 步骤五补验：node2 执行器已耗尽重试，需重建该 Pod 才能重连

用户在 S1 以 root 执行只读日志查询并回传；Agent 未 SSH、未远程执行。脱敏原始输出未入库。

- 对 `kube-network-policies-trpt5`（node2）执行 `kubectl -n kube-system logs "$POD2" --tail=25` 及 `--tail=15`，最后一条日志为 `I1223 13:15:52Z`（CST 21:15:52）的 `nri plugin exited, restart to reconnnect: failed to connect to NRI service: dial unix /var/run/nri/nri.sock: connect: no such file or directory`；此前从 `retrying 9` 递减至 `0`、再打印该行。**21:31:52 containerd 重启、socket 创建之后，该 Pod 没有任何新日志**（无 `Synchronized state`、无重试、无报错）。
- 源码依据（只读，`v1.1.3`）：`pkg/podinfo/nri/resolver.go` 的重试 goroutine 设 `initialMaxRetries = 10`、每 5 秒一次，循环结束仅打印 `nri plugin exited, restart to reconnnect: %v` 即返回，**不会自动再试**；`pkg/cmd/cmd.go` 的进程主体是 `networkPolicyController.Run(ctx)` 与 dataplane，NRI resolver 只是辅助的 IP 解析 goroutine，退出不会让主进程退出。因此 Pod 仍 `Running`、`RESTARTS 0`，但执行器实际已放弃连接 NRI。
- 修正此前“Pod 会自行重连、无需重建”的判断：`retrying ...` 只在 10 次内成立，耗尽后必须**重建该节点的 kube-network-policies Pod**（滚动重启 DaemonSet，或删除该 Pod 由 DaemonSet 重建）来重新发起连接。

判定：node2 的 containerd NRI 已修好，但 node2 的执行器 Pod 仍是旧实例、未连上 NRI；isolated 验收仍未通过，不能进入隔离规则步骤。

### 2026-12-23 步骤五重建验证：node2 执行器连上 NRI，**node2 通过**

用户在 S1 以 root 手动执行，Agent 未 SSH、未远程执行。脱敏原始输出未入库。

- 删除旧 Pod `kube-network-policies-trpt5` 触发 DaemonSet 重建；`kubectl -n kube-system rollout status ds/kube-network-policies --timeout=120s` 输出 `daemon set "kube-network-policies" successfully rolled out`。
- 新 Pod：`kube-network-policies-mtmlg`，`1/1 Running`、`RESTARTS 0`、`NODE node2`、`IP 10.0.0.3`（hostNetwork，AGE 30s）。
- 执行器日志（末尾 100 行筛 `Synchronized state|retrying|restart to reconnnect|Created plugin`）：`Created plugin 10-kube-network-policies-podip-resolver (netpol, handles RunPodSandbox,StopPodSandbox,RemovePodSandbox)`；`I1223 13:43:43.053312 1 resolver.go:125] Synchronized state with the runtime (6 pods, 5 containers)...`。**无 `retrying`、无 `restart to reconnnect`**，说明新 Pod 已连上 containerd NRI 并拿到当前 Pod/容器列表。
- 节点与工作负载回归：`kubectl get nodes` → node1/node2/node3 均 `Ready=True`。`kubectl get pods -A -o wide --field-selector spec.nodeName=node2` → `kube-flannel-ds-xspx9`、`coredns-6b5f954497-689kg`、`kube-network-policies-mtmlg`、`kube-proxy-knzlf`、`node-exporter-ph2k5` 全部 `1/1 Running`、`RESTARTS 0`。
- 抓取回归：`"health":"up"` **11**、`"lastError":""` **11**、`up=1` 序列 **11**。

判定：**node2 通过**（NRI 已启用、socket 存在、新执行器 Pod 连上并完成 `Synchronized state`、节点与 Pod 回归正常、11 目标全 `up`）。node3、node1 的 `disable` 仍为 `true`、执行器仍为旧 Pod（未重连），尚未变更；隔离规则尚未应用。

下一步：对 node3、node1 逐台重复“备份 → 改 `disable = false` → 重启 containerd → 确认 socket 与 `created NRI interface` → 重建该节点执行器 Pod → 等 `Synchronized state` → 节点与 11 目标回归”；前一台通过再动下一台。三台全过后整体确认，再进入商城 NetworkPolicy 步骤。

### 2026-12-23 步骤六现场结果：node3、node1 启用 NRI 并重建执行器，**三台全部通过**

用户在 node3、node1 本机及 S1 以 root 手动执行，Agent 未 SSH、未远程执行。脱敏原始输出未入库。

**node3**：

- 备份 `/root/aiops/containerd-config.before-nri.node3.toml`（8455 字节，`Dec 4 15:47`）；改 `disable = false` → `PATCHED_OK`、`CONFIG_OK`、`systemctl is-active containerd` 为 `active`；`/var/run/nri/nri.sock` 为 `srwxr-xr-x`（21:46）；journal `node3 containerd[657516]` 21:46:13 有 `created NRI interface`、`Registered namespace "k8s.io" with NRI`。
- 旧执行器 Pod `kube-network-policies-qzbbw` 删除后重建为 `kube-network-policies-qxfrz`：`1/1 Running`、`RESTARTS 0`、`NODE node3`、`IP 10.0.0.4`；日志 `Created plugin 10-kube-network-policies-podip-resolver` 与 `Synchronized state with the runtime (9 pods, 8 containers)...`，`retrying_count=0`。
- 回归：node3 上 8 个 Pod（flannel、coredns、kube-network-policies、kube-proxy、grafana、kube-state-metrics、node-exporter、prometheus）全部 `1/1 Running`、`RESTARTS 0`；3 节点 `Ready=True`；`health=up` 11、`lastError` 全空、`up=1` 序列 11。

**node1（控制面）**：

- 备份 `/root/aiops/containerd-config.before-nri.node1.toml`（8482 字节，`Dec 4 15:46`）；改 `disable = false` → `PATCHED_OK`、`CONFIG_OK`、`systemctl is-active containerd` 为 `active`；`/var/run/nri/nri.sock` 为 `srwxr-xr-x`（21:47）；journal `node1 containerd[1157511]` 21:47:41 有 `created NRI interface`、`Registered namespace "k8s.io" with NRI`。
- 旧执行器 Pod `kube-network-policies-476qx` 删除后重建为 `kube-network-policies-zkrbx`：`1/1 Running`、`RESTARTS 0`、`NODE node1`、`IP 10.0.4.8`；日志 `Created plugin 10-kube-network-policies-podip-resolver` 与 `Synchronized state with the runtime (9 pods, 8 containers)...`，`retrying_count=0`。
- 回归：node1 上 8 个 Pod（flannel、etcd-node1、kube-apiserver-node1、kube-controller-manager-node1、kube-network-policies、kube-proxy、kube-scheduler-node1、node-exporter）全部 `1/1 Running`、`RESTARTS 0`；3 节点 `Ready=True`；`health=up` 11、`lastError` 全空、`up=1` 序列 11。

**整体确认（S1）**：

| Pod | PHASE | READY | RESTARTS | NODE | `Synchronized state` 计数 | `retrying` 计数 |
| --- | --- | --- | --- | --- | --- | --- |
| `kube-network-policies-mtmlg` | Running | true | 0 | node2 | 1 | 0 |
| `kube-network-policies-qxfrz` | Running | true | 0 | node3 | 1 | 0 |
| `kube-network-policies-zkrbx` | Running | true | 0 | node1 | 1 | 0 |

`kubectl get netpol -A` → `No resources found`（零 NetworkPolicy，默认放行）；3 节点 `Ready=True`。

判定：**执行器安装与 NRI 接入验收通过**。三台 NRI 已启用、三台执行器均连上并完成初始同步、原有工作负载与 11 个抓取目标无回归、仍为 0 条 NetworkPolicy。`AIOPS-ISSUE-015` 的执行器与 NRI 部分已解除，剩余“应用商城隔离规则并做允许/拒绝正反实测”仍 `TODO`。

下一步：等待 Agent1 按 `007-K` 摘要更新 MySQL/Exporter/Blackbox 镜像引用（当前候选仍含占位引用与 `shop` 命名空间尚未部署）；与商城部署（`007-B/C/D`）配合后再应用 `services-network.yaml` 中的 6 条 NetworkPolicy 并做正反路径实测。

### 2026-12-23 007-K 定稿后开始 007-B：实验 MySQL 初始化与持久化

Agent1 已将 `007-K` 定稿并转 `REVIEW`：MySQL（initContainer 与主容器）、MySQL Exporter、Blackbox Exporter 三处镜像固定为官方“标签 + 完整 sha256 摘要”（`IfNotPresent`），前后端仍为已导入的 `r2` 本地引用（`Never`）。`007-K` 的遗留现场项归 007-B～G。Agent2 于 2026-12-23 登记 `007-B` 为 `IN_PROGRESS`。

**007-B 范围**（按清单在集群逐步下发；凭证不写入仓库）：

> 以下为 007-B 启动时的操作计划。实际执行证据见本节末尾的“现场结果”，未完成项不因计划存在而视为通过。

1. 在 node2 准备 `/var/lib/sre-shop/mysql`（1000 权限、属主交给 initContainer；保留 `shop` 命名空间之外的同级目录 `/var/lib/sre-shop`）。
2. 在 S1 创建 `shop` 命名空间所需的三条 Secret：`shop-db-credentials`（`MYSQL_DATABASE=shop`、`MYSQL_USER`、`MYSQL_PASSWORD`、`MYSQL_ROOT_PASSWORD`）、`shop-admin-credentials`（`username`、`password`，至少 8 字符）、`shop-mysql-exporter`（`username`、`password`）。真实值只在 S1 的受控输入中产生，不落仓库。
3. 首次只应用 `namespace.yaml`、`storage.yaml`、`mysql.yaml`（以及独立 `mysql-exporter.yaml` 与 exporter 账号），先确认 mysql 镜像实际拉取（`docker.io/library/mysql:8.4.4@sha256:23818b7d…879091` → S2 的 containerd 镜像映射）、initContainer 与 MySQL 启动、PVC/PV `Bound`。
4. 用一次性受控样例（不迁 S4 数据）写入一张 `shop_b` 临时样例表并记录行，`kubectl -n shop delete pod mysql-0`（或 `rollout restart statefulset mysql`）后确认数据仍在卷中、Flyway 版本未变。
5. 创建 exporter 最小权限账号（`PROCESS, REPLICATION CLIENT, SELECT ON *.*` 或更小范围，参考 v0.17.1 README），确认 exporter 可用；再模拟 exporter 故障（缩到 0 副本或停 Pod）时对 MySQL 执行 `INSERT`/`SELECT` 仍成功，`kubectl -n shop get svc,endpoints mysql` 仍指向 MySQL Pod；恢复 exporter 后其 `/metrics` 返回 `mysql_up`。
6. 回传：MySQL Pod 状态/所在节点/实际镜像摘要、PVC/PV `Bound`、`mysql` 样例重启前后行、Exporter 故障期间 MySQL 读写结果与恢复后的 `mysql_up`、MySQL `SELECT VERSION()`（应 8.4.4）、`flyway_schema_history` 版本数（若后端尚未启动则注明）。

不在 007-B 内：6 条 NetworkPolicy（007-C/D）、后端/前端 Deployment（007-C）、Prometheus 抓取接线（007-D）、独立备份/新卷恢复（007-R 暂缓）。

### 2026-12-23 007-B 现场结果：MySQL 初始化、持久化与 Exporter 隔离全部通过

#### GHCR 发布与 node2 拉取

用户在 GitHub 推送提交 `8444c8730bec4cbcc90cd3ab842510e0f445be2a` 后，Actions 发布：

- 后端 `ghcr.io/chovy886/sre-ai-lab-backend@sha256:d41683657513698ba9ae1ed69391dc3a6ae9e2eec060609a0de130b8e08d7705`
- 前端 `ghcr.io/chovy886/sre-ai-lab-frontend@sha256:9c0c615952e18ac8effafe08c352e8e8e0fc1ed9bbc6dd34d7e33eaa895e10e9`

S1 在 `shop` 命名空间创建 `ghcr-pull` 和三条业务 Secret，真实值未写入仓库、日志或交接。临时 Pod `ghcr-pull-check` 在 node2 以 `imagePullSecrets: ghcr-pull` 拉取前端固定摘要，状态 `Succeeded`、日志 `GHCR_PULL_OK`、`imageID` 为上述前端 GHCR 摘要；验证后删除 Pod。随后仓库清单把前后端改为 GHCR 固定摘要、`IfNotPresent`，并将后端 `SHOP_APP_VERSION` 设为该提交的 `sha-8444...`。前后端尚未部署。

#### MySQL 初始化、容量与持久化

- node2 初始目录 `/var/lib/sre-shop/mysql` 为 `root:root`、`0750`、空目录，位于根 XFS。初始化后为 `999:999`、`2750`（Kubernetes `fsGroup=999` 设置 setgid），`du -sh` 为 `213M`。node1 不存在该目录，符合 local PV 固定 node2 的布局。
- S1 的 `shop/mysql-data` 与静态 PV `shop-mysql-data-pv` 为 `Bound`，容量 `10Gi`、RWO、`Retain`、StorageClass `shop-local`。MySQL 实际镜像摘要为 `docker.io/library/mysql@sha256:23818b7d7de427096ab1427b2e3d9d5e14a5b933f9a4431a482d6414bc879091`。
- `mysql-0` 位于 node2，状态 `Running`、`READY 1/1`、`restarts=0`；`SELECT VERSION()` 返回 `8.4.4`，业务用户 `shop_app@%` 可进入 `shop` 库。
- 在 `shop_b_persistence_probe` 写入 `id=1, marker=007-B-before-restart`。删除 `mysql-0` 后 StatefulSet 自动重建，Pod UID 从 `538ede0a-d7eb-49af-beb1-29d31dfe214f` 变为 `9d2e441a-f5f5-4b52-a7d9-44c1dbf3dab3`，新 Pod 位于 node2、`READY 1/1`、`restarts=0`。重建后查询仍得到 `ROW_AFTER=1|007-B-before-restart`，MySQL 版本仍为 `8.4.4`。持久化验收通过。

#### MySQL Exporter 与待完成隔离测试

- S1 创建 Headless `mysql` Service 与 `mysql-exporter` Service。MySQL 内创建 `shop_exporter@%`，限定最多 3 条连接并授予 `PROCESS, REPLICATION CLIENT, SELECT ON *.*`；密码由 `shop-mysql-exporter` Secret 受控读取，未输出。
- Exporter 首次启动失败，事件为镜像 `USER nobody` 非数值，kubelet 不能验证 `runAsNonRoot=true`。清单保留非 root 限制并显式指定 `runAsUser=65534`、`runAsGroup=65534` 后重建。用户确认 Pod 正常，API Service 代理读取 `/metrics` 得到 `mysql_up 1`。仓库 `mysql-exporter.yaml` 已同步该修复。
- 故障隔离：用户将 Exporter 缩到 0 后确认 `shop_app` 仍可对 MySQL 写入和读取，`mysql` Service Endpoints 仍指向 MySQL；恢复 Exporter 后 `mysql_up` 恢复为 `1`，临时表 `shop_b_persistence_probe` 已清理。该结论依据用户集中确认，原始终端输出未归档。

**结论**：`AIOPS-SHOP-007-B` 转为 `DONE`。实验 MySQL 使用 node2 本地卷，单副本、无独立备份的边界不变；007-R 仍在正式上线前完成。下一步进入 `AIOPS-SHOP-007-C`：创建前后端 Service 与 GHCR 固定摘要 Deployment，验证 Flyway、探针和内部访问后再逐条应用 NetworkPolicy。

### 2026-12-25 007-C 现场结果：商城交易与重启持久化验收通过

用户完成 S1 清单应用及浏览器验收，Agent2 未 SSH、未远程执行。脱敏页面和终态终端输出未归档，最终交易与重启结论依据用户确认。

- `Deployment/backend`、`Deployment/frontend`、`Deployment/mysql-exporter` 均为 `1/1`，`StatefulSet/mysql` 为 `1/1`。四个 Pod 均位于 node2、`Running`、Ready 且 `RESTARTS=0`；backend 与 frontend 实际运行的 GHCR 摘要分别为 `sha256:d41683657513698ba9ae1ed69391dc3a6ae9e2eec060609a0de130b8e08d7705` 和 `sha256:9c0c615952e18ac8effafe08c352e8e8e0fc1ed9bbc6dd34d7e33eaa895e10e9`，与清单一致。
- `backend`、`backend-management`、`frontend`、`mysql`、`mysql-exporter` 五个 Service 均有对应 Endpoints。Flyway V1～V6 共 6 条迁移成功，`shop` 库有 17 张表；经前端 Nginx 调用商品分类 API 返回 8 个分类。
- 经前端访问 `/actuator/health` 返回 HTTP `404`，商城业务入口未代理管理接口；`backend-management:9091` 的 `/actuator/health/readiness` 返回 `{"status":"UP"}`。这验证了当前端口与应用路径隔离，不代表 NetworkPolicy 已生效。
- 用户确认在浏览器中能够正常完成下单购买，并在重启后端后仍能查询到订单。至此 007-C 的浏览器交易和重启后数据持久化验收通过，任务转为 `DONE`。

**结论**：`AIOPS-SHOP-007-C` 转为 `DONE`。当前三节点 NRI 与 `kube-network-policies` 执行器已经就绪，但 `shop` 仍为 0 条 NetworkPolicy，所有 Pod 流量按默认放行。下一步是关闭 `AIOPS-SHOP-007-A`：先保存商城运行后的 Prometheus、节点和工作负载基线，再应用业务连通策略并实测允许/拒绝路径，最后应用 `default-deny`。每步若既有 11 个抓取目标、工作负载 Ready 状态或允许路径异常，立即删除本轮策略并确认网络恢复。007-A 完成后再进入 007-D 采集接线。

### 2026-12-25 商城上线后的隔离前基线与变更顺序修正

S1 以 root 保存快照 `/root/aiops/shop-007a-baseline-20261225-145522`，未修改集群。首次命令漏执行保存 `nodes.txt` 的单行，因此 `READY_NODES` 汇总为空；同次命令直接查询 `kubectl get nodes` 已确认 node1、node2、node3 均为 `Ready`。其余证据完整：

- `shop` 的 backend、frontend、mysql-0、mysql-exporter 四个 Pod 均 Running/Ready、`RESTARTS=0`，均位于 node2；三个 Deployment 和 mysql StatefulSet 均 `1/1`，五个 Service 均有 Endpoints。
- `shop` 当前 0 条 NetworkPolicy；`kube-network-policies` DaemonSet 为 `3/3`，三个节点各一 Pod，全部 Running、`RESTARTS=0`；当前容器日志无 NRI 重试或连接错误。
- Prometheus targets 中 `health=up` 11、`lastError=""` 11，`up` 查询中值为 `1` 的序列 11。快照保留配置、目标、节点、监控对象、商城对象和执行器日志。

**顺序修正**：`allow-dns` 的 `podSelector: {}` 选择 `shop` 所有 Pod，且 `policyTypes: [Egress]`。NetworkPolicy 对已选方向的未列流量默认拒绝，所以 `allow-dns` 单独生效时只允许 DNS，前端→后端、后端/Exporter→MySQL 等出站也会被拒绝。不能按“先单独应用 allow-dns，再逐条补业务规则”的顺序实施。应把 `allow-dns`、`frontend`、`backend`、`mysql-exporter`、`mysql` 五条作为一个相互依赖的变更集完成服务端 dry-run 后应用，确认工作负载、商城业务链和原 11 个目标正常，再执行允许/拒绝路径测试。业务连通策略通过后单独应用 `default-deny` 并再次回归。任何阶段异常时删除本轮已应用的 NetworkPolicy，恢复默认放行并确认业务与原有监控恢复。

### 2026-12-25 五条业务连通策略实际应用与基础回归

用户在 S1 以 root 手动执行，Agent2 未 SSH、未远程执行。服务端 dry-run 接受五条对象后，实际应用 `mysql`、`frontend`、`backend`、`mysql-exporter`、`allow-dns`，`default-deny` 尚未应用。

- `shop` 中共有 5 条 NetworkPolicy；backend、frontend、mysql-0、mysql-exporter 四个 Pod 仍 Running/Ready、`RESTARTS=0`。
- 从 frontend Pod 使用 Service 名称访问 `http://backend:8080/api/store/categories` 成功，返回 372 字节 JSON，前缀包含 8 个商品分类。该请求同时证明 frontend 的 DNS 出站、frontend→backend `8080` 出站与 backend 入口规则没有阻断正常业务链。
- Prometheus 原有 targets 中 `health=up` 11、`lastError=""` 11，`up` 值为 `1` 的序列 11；执行器日志无 NRI 重试或连接错误。
- 若界面、数据库或原有监控出现异常，立即删除五条策略，`shop` 回到默认放行状态。以上仅完成实际应用和基础回归，尚不能替代 `monitoring`、外部命名空间和越权端口的允许/拒绝正反实测。

### 2026-12-25 五条业务连通策略的正反实测

用户按 Agent2 指导在 S1 以 root 手动执行，Agent2 未 SSH、未远程执行。为隔离来源端影响，创建了两个临时来源 Pod，均位于 node2 且使用已缓存的 frontend 固定摘要：`monitoring/netpol-monitoring-probe` 与独立命名空间 `sre-netpol-negative` 中的 `neg-probe`。两个来源命名空间均确认 0 条 NetworkPolicy。测试只建立临时连接，不修改商城数据。

- monitoring 来源：访问 frontend `80` 的只读分类 API 成功，返回 372 字节 JSON；访问 backend-management `9091/actuator/health/readiness` 成功并返回 `{"status":"UP"}`；访问 mysql-exporter `9104/metrics` 成功并取得 `mysql_up 1`，同时证明 Exporter→MySQL。monitoring 来源直连 backend 业务端口 `8080` 被拒绝，直连 MySQL `3306` 被拒绝。
- 未授权来源：从 `sre-netpol-negative` 访问 frontend `80`、backend `8080`、backend-management `9091`、mysql-exporter `9104` 和 MySQL `3306` 全部被拒绝。
- frontend 出站：访问 backend `8080` 成功，访问 backend-management `9091`、mysql-exporter `9104` 和 MySQL `3306` 全部被拒绝。
- backend 出站：连接 MySQL `3306` 成功，连接 frontend `80` 与 mysql-exporter `9104` 被拒绝。

**结论**：五条业务连通策略的允许路径和越权拒绝路径均符合设计，三节点 NRI 与 `kube-network-policies:v1.1.3` 实际执行策略。`default-deny` 尚未应用，007-A 保持 `IN_PROGRESS`。下一步只创建 `default-deny` 并重复关键允许路径、商城 Pod 状态及原有 11 个 Prometheus 目标回归。

### 2026-12-26 `default-deny` 现场结果：六条策略与最终回归全部通过

用户在 S1 以 root 手动执行，Agent2 未 SSH、未远程执行。仓库外清单 `/root/aiops/shop-007a-default-deny.yaml` 先通过服务端 dry-run，再实际创建 `shop/default-deny`；没有重放其余五条策略，也没有修改工作负载。

- 终态：node1、node2、node3 均为 `Ready`；backend、frontend、mysql-0、mysql-exporter 四个 Pod 均 `Running/Ready`、`RESTARTS=0`，均在 node2。
- 策略：`shop` 中存在 `allow-dns`、`backend`、`default-deny`、`frontend`、`mysql`、`mysql-exporter` 六条 NetworkPolicy，`default-deny` 选择全部 Pod 并同时声明 `Ingress` 与 `Egress`。
- 商城业务：frontend 经 Service 访问 `backend:8080/api/store/categories` 返回 372 字节；backend 连接 `mysql:3306` 成功并输出 `backend-to-mysql=ALLOW`。
- 监控允许路径：`monitoring/netpol-monitoring-probe` 访问 frontend 分类 API 返回 372 字节，访问 backend-management readiness 返回 `{"status":"UP"}`，访问 mysql-exporter 指标取得 `mysql_up 1`。
- 原有采集回归：Prometheus `activeTargets` 中 `health=up` 且 `lastError=""` 的目标为 11 个，`up=1` 序列为 11 条。

**结论**：`AIOPS-SHOP-007-A` 的实际验收项全部通过并转为 `DONE`，`AIOPS-ISSUE-015` 关闭。回滚动作未触发；若后续发现隔离异常，删除 `shop/default-deny` 后复验，必要时按前面已记录的策略回退路径处理。下一项为 `AIOPS-SHOP-007-D` 应用与数据库采集接线。
