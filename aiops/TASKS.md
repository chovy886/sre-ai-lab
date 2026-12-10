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
| AIOPS-009 | Grafana 浏览器手写 PromQL 练习面板 | Agent2 | IN_PROGRESS | AIOPS-008 | 在浏览器面板编辑器用自写 PromQL 新建独立仪表盘并保存，至少三个面板查询到 node-exporter 指标并正常渲染 | `main`；2026-12-10 Agent2 提供独立练习仪表盘、三个 PromQL 练习、验收与持久化建议；待用户手动执行并回传结果，未验收前不标记 `DONE`。方案见[练习交接](handoffs/2026-12-10-AIOPS-009.md)与[决策记录](DECISIONS.md) |

新任务沿用此表，记录依赖与验收证据。状态按全局工作流维护。实施任务补充用户执行和验证观察，交接确认后更新唯一 Owner。
