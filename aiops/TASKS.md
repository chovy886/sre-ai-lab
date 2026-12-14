# AIOps 智能运维平台 任务

| 任务 ID | 任务 | 唯一 Owner | 状态 | 依赖 | 验收 | 分支、写集、证据 |
| --- | --- | --- | --- | --- | --- | --- |
| AIOPS-001 | 只读盘点 Linux、网络和容量 | Agent2 | DONE | 无 | 四台主机基线、S1–S3 私网 ICMP/TCP 22 连通性、VPC/路由关系、S4 独立边界及用户对云服务配置和安全策略的确认均已记录 | `main`；写集：任务、项目和全局状态、项目环境、环境总览及问题记录；2026-12-03 用户回传主机与网络测试结果，并确认云服务配置和安全策略符合要求；详见[环境基线](../docs/ENVIRONMENT_OVERVIEW.md)。云侧规则未独立审计 |
| AIOPS-002 | S2 软件源与候选版本预检 | Agent2 | DONE | AIOPS-001；重装后标识和私网复测已确认 | 用户回传三条查询与分包补查的脱敏输出，已核对安装情况、版本、仓库和无匹配项；不含安装 | `main`；2026-12-04 已核对首轮及补查结果，见[环境记录](ENVIRONMENT.md) |
| AIOPS-003 | S1–S3 Kubernetes 节点基础软件安装 | Agent2 | DONE | AIOPS-002 | S1–S3 安装 kubeadm/kubelet/kubectl 1.36.7、containerd、runc 与 CNI plugins，containerd 服务启动 | `main`；2026-12-04 三台均回传安装完成；containerd 改自 `AppStream` 1.7.29；见[环境记录](ENVIRONMENT.md) |
| AIOPS-004 | S1 集群初始化与 S2/S3 加入 | Agent2 | DONE | AIOPS-003 | kubeadm init 成功，Flannel 就绪，S2/S3 加入并 Ready | `main`；2026-12-04 三台 Ready，coredns/flannel/kube-proxy 均 Running，见[环境记录](ENVIRONMENT.md) |
| AIOPS-005 | 主机层监控：Node Exporter | Agent2 | DONE | AIOPS-004 | node-exporter DaemonSet 在三台 Running，9100 可返回主机指标 | `main`；2026-12-06 用户跳过预检直接执行阶段 B，并确认三台 node-exporter 部署与 `9100` 主机指标验证通过；结论依据用户确认结案，脱敏原始输出未归档，验收清单留存于交接文件可后续补档。方案见[交接清单](handoffs/2026-12-04-AIOPS-005.md) |
| AIOPS-006 | Prometheus 采集主机指标 | Agent2 | DONE | AIOPS-005 | Prometheus 单副本在 node3 运行；`/api/v1/targets` 中三个 node-exporter 目标 `health=up`；`up{job="node-exporter"}` 三系列值为 `1` | `main`；2026-12-07 用户执行阶段 B 并确认三台 node-exporter 目标 `up`、`up{job="node-exporter"}` 三系列为 `1`；期间处置两起运行故障——Prometheus hostPath 权限崩溃（[AIOPS-ISSUE-005](ISSUES.md)）与 S2 云安全组未放行 `9100`（[AIOPS-ISSUE-006](ISSUES.md)），见[诊断记录](diagnostics/history/README.md)。结论依据用户确认，脱敏原始输出未归档。方案见[采集交接](handoffs/2026-12-07-AIOPS-006.md) |
| AIOPS-007 | Grafana 展示主机层指标 | Agent2 | DONE | AIOPS-006 | Grafana 单副本在 node3 运行；数据源自动注册为 Prometheus；经 Grafana 数据源代理查询 `up` 返回四个系列 | `main`；写集：任务、项目与全局状态、决策记录、交接文件、项目环境；2026-12-08 用户执行部署，经 Grafana 数据源代理查询 `up` 返回 `HTTP 200` 且四系列均为 `1`；期间故障已由 Agent4 诊断闭环（代理查询 `502`，根因 S1–S3 云安全组未放行 `8472/udp` 致跨节点 VXLAN 中断，[AIOPS-ISSUE-007](ISSUES.md)），见[诊断记录](diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md)。结论依据用户确认，脱敏原始输出未归档。面板留作下一阶段，方案见[展示交接](handoffs/2026-12-07-AIOPS-007.md) |
| AIOPS-008 | Grafana 主机层面板（CPU、内存、磁盘、网络、负载） | Agent2 | DONE | AIOPS-007 | Grafana 在 AIOps 文件夹下出现主机概览面板，五个面板查询到 node-exporter 指标 | `main`；2026-12-10 用户通过 SSH 隧道访问 Grafana，确认「AIOps 主机概览」CPU、内存、磁盘、网络与负载五个面板均显示数据。验收依据用户现场确认，脱敏原始输出未归档；方案与验收方法见[面板交接](handoffs/2026-12-08-AIOPS-008.md) |
| AIOPS-009 | Grafana 浏览器手写 PromQL 练习面板 | Agent2 | DONE | AIOPS-008 | 在浏览器面板编辑器用自写 PromQL 新建独立仪表盘并保存，至少三个面板查询到 node-exporter 指标并正常渲染 | `main`；2026-12-10 用户在 Grafana 中另建可编辑仪表盘，完成 CPU 忙碌率、接收流量、磁盘使用率三个手写 PromQL 面板并确认图形显示；只读 provisioned 主机概览保留。验收依据用户确认，手工仪表盘 JSON 未导出归档；方案见[练习交接](handoffs/2026-12-10-AIOPS-009.md)与[决策记录](DECISIONS.md) |
| AIOPS-010 | 集群层指标采集（kube-state-metrics + kubelet/cAdvisor） | Agent2 | IN_PROGRESS | AIOPS-006 | kube-state-metrics 与 kubelet/cAdvisor 抓取目标均 `health=up`；Prometheus 可查集群对象、节点状态与容器资源指标 | `main`；阶段 3 于 2026-12-13 通过。2026-12-14 阶段 4 配置通过 `promtool`、ConfigMap 更新和 `/-/reload` 后，新增目标 `up=1`；三个 `node-exporter` 与 Prometheus 自抓均 `up`；`count(kube_node_info)=3`，Pod/Deployment/重启指标查询待补。按[Prometheus 接入交接](handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)推进。kubelet RBAC/TLS 与集群层整体验收仍未完成；阶段 3 证据见[kube-state-metrics 交接](handoffs/2026-12-13-AIOPS-010-kube-state-metrics.md) |

新任务沿用此表，记录依赖与验收证据。状态按全局工作流维护。实施任务补充用户执行和验证观察，交接确认后更新唯一 Owner。

### AIOPS-010 分阶段状态

| 顺序 | 阶段 | 当前状态 | 说明 |
| --- | --- | --- | --- |
| 1 | 集群前置检查 | 已完成 | 用户回传三台节点 `Ready`、`readyz` 通过、Prometheus 使用 `monitoring/default`。 |
| 2 | 备份现有 Prometheus 配置 | 已完成 | 备份路径 `/root/aiops/prometheus-config.before-010.yml`；用户于 2026-12-13 确认文件非空且包含原抓取任务，原始输出未归档。 |
| 3 | 部署并单独验证 kube-state-metrics | DONE | 2026-12-13 用户完成 `v2.20.0` 部署与验证：Pod `1/1 Running`、重启 `0`、位于 node3；Endpoints `10.244.1.7:8080`；镜像与 telemetry build info 均为 `v2.20.0`，日志无错误；RBAC 四类允许资源为 `yes`、敏感资源为 `no`；`kube_node_info=3`、`kube_pod_info=18`、Deployment 系列 `4`、重启系列 `18`。见[阶段 3 交接](handoffs/2026-12-13-AIOPS-010-kube-state-metrics.md)。 |
| 4 | 接入 kube-state-metrics 抓取 | IN_PROGRESS，待对象指标查询补齐 | 2026-12-14 候选配置保留原两个任务、只追加 `kube-state-metrics` Service DNS 任务；`promtool` 通过，ConfigMap patch 与 `/-/reload` 完成。新增 `up{job="kube-state-metrics"}=1`；`node-exporter` 三目标与 Prometheus 自抓全部 `up`、`lastError` 为空；Prometheus `Running`、`ready=true`、`restartCount=0`；`count(kube_node_info)=3`。Pod、Deployment 与重启指标查询待补。方案见[Prometheus 接入交接](handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)。 |
| 5 | 设计、复核并实施 kubelet/cAdvisor 采集 | 待执行 | 原交接中的 `monitoring/default` 宽权限与 `insecure_skip_verify: true` 不得直接执行，须复核专用 ServiceAccount、最小 RBAC、可信 TLS 与 `10250/tcp` 连通性。 |
| 6 | 完整验收 | 待执行 | 所有目标 `health=up`，并能查询节点、Pod、Deployment、容器资源及重启指标；只在实际验证后标记 `DONE`。 |
