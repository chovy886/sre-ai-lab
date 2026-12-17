# AIOps 智能运维平台 项目状态

- 用户已选定 Java 电商作为业务载体。商城前台、运营后台、交易后端、数据库和中间件按阶段交付，首项开发 `AIOPS-SHOP-001` 待执行。[建设方案](../docs/COMMERCE_PLAN.md)
- 2026-12-17，`AIOPS-DOC-001` / Agent3 / `DONE`。实施指导默认先解释原理，按风险集中验收。见[实验笔记](../docs/learning/README.md)和[当前交接](../HANDOFF.md)。
- 部署前环境基线盘点已完成；`AIOPS-001` 由 Agent2 执行指导，状态为 `DONE`。
- 2026-12-03 已在[环境清单](../docs/ENVIRONMENT_OVERVIEW.md)区分最初四机快照与 S1–S3 统一镜像后的实测。用户确认新基线节点标识唯一、私网六向复测通过。
- 学习目标：Kubernetes 部署、调度、升级、排障与监控；以轻量测试服务为载体。节点角色与首个验收场景见[决策记录](DECISIONS.md)。
- `AIOPS-002` 已验收：2026-12-04 用户回传完整查询证据，六个包均未安装，现有软件源的候选与缺口已录入[项目环境](ENVIRONMENT.md)。
- `AIOPS-003` 已验收：S1–S3 安装 kubeadm/kubelet/kubectl `1.36.7` 与 containerd。运行时改自 `AppStream` 的 `containerd 1.7.29`（GitHub 静态包下载不稳定），后续再评估升级。
- `AIOPS-004` 已验收：S1 控制面 + S2/S3 worker，三台 `Ready`，Flannel/kube-proxy/CoreDNS 正常。
- `AIOPS-005` 已验收 / Agent2 / `DONE`：主机层监控 Node Exporter。2026-12-06 用户跳过部署前预检、直接执行阶段 B（`monitoring` 命名空间、node-exporter DaemonSet 与 headless Service，三台各一实例，hostNetwork，`9100`）并确认验证通过。结论依据用户确认，脱敏原始输出未归档。下一步可在集群层指标（kube-state-metrics、kubelet/cAdvisor）或接入 Prometheus 采集中选择，需新建任务并指定唯一 Owner。方案见[监控交接](handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` / Agent2 / `DONE`：Prometheus 采集主机指标。2026-12-07 用户执行阶段 B 并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`。期间处置两起运行故障：Prometheus 容器 hostPath 权限崩溃（[AIOPS-ISSUE-005](ISSUES.md)）与 S2 云安全组未放行内网 `9100`（[AIOPS-ISSUE-006](ISSUES.md)），诊断见[诊断历史](diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档。方案见[采集交接](handoffs/2026-12-07-AIOPS-006.md)。
- `AIOPS-007` / Agent2 / `DONE`：Grafana 展示主机层指标。2026-12-08 用户执行部署（Grafana 单副本在 node3、admin 密码由用户指定并用 `read -s` 写入 Secret、ConfigMap 声明式注册 Prometheus 数据源），并确认经 Grafana 数据源代理查询 `up` 返回 `HTTP 200`、四系列均为 `1`，链路 Grafana → Prometheus → node-exporter 打通。期间处置跨节点 Pod 网络故障：代理查询返回 `502`，Agent4 诊断为 S1–S3 云安全组未放行节点间 `8472/udp`（Flannel VXLAN 封装包被丢，跨节点 Pod 网络中断），见[AIOPS-ISSUE-007](ISSUES.md)与[诊断](diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md)。结案依据用户确认，脱敏原始输出未归档。主机层面板（CPU、内存、磁盘、网络、负载）留作下一阶段，见[展示交接](handoffs/2026-12-07-AIOPS-007.md)与[决策记录](DECISIONS.md)。
- `AIOPS-008` 已验收 / Agent2 / `DONE`：Grafana 主机层面板。2026-12-10 用户通过 SSH 隧道访问 Grafana，确认 CPU、内存、磁盘、网络与负载五个主机面板均显示数据，主机层 Node Exporter → Prometheus → Grafana 的可视化闭环完成，闭合 `PROJECT.md` 第 1 层。验收依据用户现场确认，脱敏原始输出未归档；见[面板交接](handoffs/2026-12-08-AIOPS-008.md)。
- `AIOPS-009` 已验收 / Agent2 / `DONE`：Grafana 浏览器手写 PromQL 练习。用户另建可编辑仪表盘，完成 CPU 忙碌率、接收流量、磁盘使用率三个自写 PromQL 面板并确认图形显示；provisioned 只读的「AIOps 主机概览」保留。验收依据用户确认，手工盘 JSON 未归档，见[练习交接](handoffs/2026-12-10-AIOPS-009.md)。
- `AIOPS-010` / Agent2 / `DONE`：集群层指标采集。阶段 3、4、5A、5B、6 全部通过。三台 kubelet 使用集群 CA 签发证书，SAN 含节点 IP，`kubelet-config` 模板已同步。Prometheus 使用专用 `monitoring/prometheus` ServiceAccount 与仅允许 `get nodes/metrics` 的最小 RBAC；追加 `kubelet` 与 `kubelet-cadvisor` 抓取任务后，11 个目标全部 `health=up`、`lastError` 为空；`up{job="kubelet"}`、`up{job="kubelet-cadvisor"}`、`up{job="node-exporter"}` 各三系列为 `1`；`container_memory_working_set_bytes`、`container_cpu_usage_seconds_total` 各返回 69 条；用户确认 Grafana「AIOps 主机概览」CPU、内存、磁盘、网络、负载五个面板正常。见[Prometheus 接入交接](handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)、[阶段 3 交接](handoffs/2026-12-13-AIOPS-010-kube-state-metrics.md)与[kubelet TLS 复核交接](handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)。
- S1–S3 同一 VPC，云侧子网/路由允许互通；六个私网方向 Ping 均为 3 发 3 收，TCP 22 均可建立连接，但不代表 SSH 身份验证成功。用户确认 S4 独立、不接入 S1–S3 私网，S3/S4 地址重复因网络隔离而正常，并确认云服务配置和安全策略符合要求。该安全策略结论依据用户确认，未对具体云规则进行独立审计。环境盘点问题已关闭，记录见[问题记录](ISSUES.md)。
