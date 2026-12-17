# SRE AI Lab 当前交接

从[全局进度](GLOBAL_STATUS.md)和[项目任务表](aiops/TASKS.md)找到用户本次目标。AIOps 最近一次服务器实施为 AIOPS-010，状态为 DONE；当前 `AIOPS-011` 由 Agent2 执行中，已交付集群概览面板补丁。用户确认尚未在 S1 执行，计划 2026-12-18 操作；当前环境未变更。

## 已验证的起点

- 仓库 2026-12-17 验收记录显示，S1 为控制面，S2、S3 为工作节点。Prometheus、Grafana 和 kube-state-metrics 位于 S3。S4 独立，跨公网接入需专项评审。
- Prometheus 采集 11 个目标，全部健康。自身和 kube-state-metrics 各 1 个，Node Exporter、kubelet、kubelet-cAdvisor 各 3 个。容器 CPU 和内存指标可查，Grafana 主机概览五个面板正常。[验收记录](aiops/PROJECT_STATE.md)
- 三台 kubelet 的服务端证书均由集群 CA 签发，包含节点内网 IP。Prometheus 使用专用身份 `monitoring/prometheus`，仅获 `get nodes/metrics`。续期时逐份核对服务端证书申请，人工审批。[证书与权限记录](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)
- S1 的 `/root/aiops/prometheus-config.before-010.yml` 是变更前备份，保留原文件。将来修改时按当时生效的配置另存新快照。历史草案包含已弃用的权限和 TLS 设置，勿直接重放。

## 下一次交流

`AIOPS-011` 计划 2026-12-18 按[集群概览交接](aiops/handoffs/2026-12-17-AIOPS-011-cluster-dashboard.md)执行：先只读核对 provider 与现有 ConfigMap，再备份、追加 `cluster-overview.json`，等待 provider 扫描后在浏览器集中验收。当前尚未执行，不能视为已部署。按[Agent2 实施指导](.ai/ROLE_OPS.md)默认先讲原理，普通操作集中验收一次。用户手动执行，回传脱敏摘要。只对影响本次判断的变化补查。跨 Agent 接手按[交接模板](.ai/HANDOFF_TEMPLATE.md)确认 Owner。

若用户选择学习集群面板，可以在 Grafana Explore 里从[按 Pod 看内存](docs/learning/09-kubelet-cadvisor.md)开始。扩展采集范围时再复核 S3 的内存和磁盘余量。

电商后端已确定采用 Java。Agent1 从 `AIOPS-SHOP-001` 开始，本机验收运营上架与商城展示。Agent2 可独立用现有指标完成集群概览，业务上线后再接入 JVM 和交易指标。[电商建设方案](docs/COMMERCE_PLAN.md)
