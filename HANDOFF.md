# SRE AI Lab 当前交接

当前从[商城离线交付](aiops/handoffs/shop-offline.md)接手。`007-I` 已 `DONE`：修复版 r2 已完成真实构建、受控传输和 S2 containerd 导入，两条引用、配置摘要与内容 digest 核对一致，见[脚本交接](aiops/handoffs/shop-007i.md)与[现场记录](aiops/handoffs/shop-s2.md)。Agent1 已把前后端真实引用、`SHOP_APP_VERSION` 以及 MySQL、MySQL Exporter、Blackbox Exporter 的官方固定摘要引用全部写入 `007-K`，完成本地语义校验并转 `REVIEW`，见[交接](aiops/handoffs/shop-006r-007k.md)。Agent2 已现场验证 Prometheus 生命周期写接口关闭、三台 containerd NRI 与 `kube-network-policies` 执行器全部就绪；隔离规则尚未应用。Agent2 已登记开始 `AIOPS-SHOP-007-B`（实验 MySQL 初始化与持久化）；Agent3 复核 `006-R` 与 `007-K`、Agent2 按 B～G 部署验收可并行推进。

从[全局进度](GLOBAL_STATUS.md)和[项目任务表](aiops/TASKS.md)找到用户本次目标。`AIOPS-010` 与 `AIOPS-011` 均由 Agent2 验收为 `DONE`；Agent2 当前有两项在途：`AIOPS-SHOP-007-A`（隔离实测收尾，`IN_PROGRESS`）与 `AIOPS-SHOP-007-B`（实验 MySQL 初始化与持久化，`IN_PROGRESS`，**明天在另一台电脑执行，现场步骤与范围见 `aiops/handoffs/shop-s2.md` 的“007-K 定稿后开始 007-B”一节**）。2026-12-23：步骤一保存回滚快照；步骤二关闭 Prometheus 生命周期写接口并通过负向验证（`HTTP 403`、Pod 未重启、11 个目标 `up`、`lastError` 为空、ConfigMap 未变，`AIOPS-ISSUE-011` 关闭）；步骤三未通过（NRI socket 缺失）；步骤四定位三台 containerd NRI 段均为 `disable = true`；步骤五、六逐台改 `disable = false` 并重启 containerd 后，node2/node3/node1 的 `nri.sock` 与 `created NRI interface` 均出现，旧执行器重试耗尽后重建为 `kube-network-policies-mtmlg`（node2，`Synchronized state (6 pods, 5 containers)`）、`qxfrz`（node3，`9 pods, 8 containers`）、`zkrbx`（node1，`9 pods, 8 containers`），三 Pod 均 `Running/true/0`、`sync=1`、`retry=0`；各节点 Pod 全 Running 0 重启、3 节点 Ready、`health=up` 11、`lastError=""` 11、`up=1` 序列 11、`netpol` 仍 0 条。执行器与 NRI **三台全部通过**；007-K 已完成第三方镜像固定并转 `REVIEW`（待 Agent3 复核）。下一步：在另一台电脑按 007-B 现场步骤初始化 S2 MySQL 并验收，随后按 007-K 部署商城并应用 6 条 NetworkPolicy 做允许/拒绝正反实测。`AIOPS-SHOP-002` 已完成应用验收，仍为 `REVIEW` 待收尾核对。

## 已验证的起点

- 仓库 2026-12-17 验收记录显示，S1 为控制面，S2、S3 为工作节点。Prometheus、Grafana 和 kube-state-metrics 位于 S3。S4 独立，跨公网接入需专项评审。
- Prometheus 采集 11 个目标，全部健康。自身和 kube-state-metrics 各 1 个，Node Exporter、kubelet、kubelet-cAdvisor 各 3 个。容器 CPU 和内存指标可查，Grafana 主机概览五个面板正常。[验收记录](aiops/PROJECT_STATE.md)
- 2026-12-18，`AIOPS-011` 已验收：Grafana「AIOps 集群概览」显示 3 个节点 Ready、CPU/内存曲线、工作负载与重启数据；异常表为空属当前状态正常，原主机概览五个面板无回归。[验收交接](aiops/handoffs/2026-12-17-AIOPS-011-cluster-dashboard.md)
- 三台 kubelet 的服务端证书均由集群 CA 签发，包含节点内网 IP。Prometheus 使用专用身份 `monitoring/prometheus`，仅获 `get nodes/metrics`。续期时逐份核对服务端证书申请，人工审批。[证书与权限记录](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)
- S1 的 `/root/aiops/prometheus-config.before-010.yml` 是变更前备份，保留原文件。将来修改时按当时生效的配置另存新快照。历史草案包含已弃用的权限和 TLS 设置，勿直接重放。

## S4 收尾与历史记录

`AIOPS-SHOP-002` 已收到用户验收通过确认，当前为 `REVIEW`。下一步只确认收尾安全状态：临时 TCP `8088` 公网规则已删除、`SHOP_HTTP_BIND_ADDRESS` 已恢复 `127.0.0.1`、容器是保留仅供本机使用还是已 `docker compose down`，并补记 S4 的 OS、内存、磁盘与 Docker/Compose 版本；确认后结案。`AIOPS-011` 已结案；后续可另立任务设计告警规则与 Alertmanager，或接入电商业务指标。开始前按[工作流](.ai/WORKFLOW.md)登记唯一 Owner 与写集；用户手动执行，回传脱敏摘要。

若用户选择学习集群面板，可以在 Grafana Explore 里从[按 Pod 看内存](docs/learning/09-kubelet-cadvisor.md)开始。扩展采集范围时再复核 S3 的内存和磁盘余量。

商品和交易开发证据见[开发交接](aiops/handoffs/commerce-core-agent1.md)。S4 临时入口按 002 单独收尾。

后续顺序和验收依据见[路线图](docs/ROADMAP.md)。
