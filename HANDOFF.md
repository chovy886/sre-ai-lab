# SRE AI Lab 当前交接

当前从[商城隔离现场记录](aiops/handoffs/shop-s2.md)接手。Agent2 的 `007-A`、`007-B`、`007-C` 均已 `DONE`：容量与镜像来源、实验 MySQL、商城部署、三台 NRI 与执行器、Prometheus 生命周期写接口关闭、六条 NetworkPolicy 及允许/拒绝回归均有现场验收证据。后续正常发布使用 GitHub Actions 与私有 GHCR；`007-I` 的离线 r2 仅保留为历史与临时回退材料。Agent1 的 `007-K` 仍为 `REVIEW`，待 Agent3 复核；Agent2 下一项为 `007-D` 应用与数据库采集接线。

从[全局进度](GLOBAL_STATUS.md)和[项目任务表](aiops/TASKS.md)找到用户本次目标。2026-12-26，用户完成 `default-deny` 服务端 dry-run 后实际创建，`shop` 共六条 NetworkPolicy；3 个节点 Ready，4 个商城 Pod Running/Ready/restarts 0；frontend→backend 分类 API 返回 372 字节，backend→MySQL `3306` 成功，monitoring→frontend、backend-management 与 mysql-exporter 的允许路径正常，原 11 个 Prometheus 目标保持 `health=up` 且无错误、`up=1` 序列 11 条。`007-A` 转为 `DONE`，`AIOPS-ISSUE-015` 关闭。Agent2 已登记下一项 `007-D` 为 `IN_PROGRESS`，当前先保存 S1 的 Prometheus 只读基线，不修改集群；`AIOPS-SHOP-002` 仍为 `REVIEW`，待确认 S4 临时入口、绑定与环境保留策略。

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
