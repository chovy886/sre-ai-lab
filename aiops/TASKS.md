# AIOps 智能运维平台 任务

| 任务 ID | 任务 | 唯一 Owner | 状态 | 依赖 | 验收 | 分支、写集、证据 |
| --- | --- | --- | --- | --- | --- | --- |
| AIOPS-001 | 只读盘点 Linux、网络和容量 | Agent2 | DONE | 无 | 四台主机基线、S1–S3 私网 ICMP/TCP 22 连通性、VPC/路由关系、S4 独立边界及用户对云服务配置和安全策略的确认均已记录 | `main`；写集：任务、项目和全局状态、项目环境、环境总览及问题记录；2026-12-03 用户回传主机与网络测试结果，并确认云服务配置和安全策略符合要求；详见[环境基线](../docs/ENVIRONMENT_OVERVIEW.md)。云侧规则未独立审计 |
| AIOPS-002 | S2 软件源与候选版本预检 | Agent2 | DONE | AIOPS-001；重装后标识和私网复测已确认 | 用户回传三条查询与分包补查的脱敏输出，已核对安装情况、版本、仓库和无匹配项；不含安装 | `main`；2026-12-04 已核对首轮及补查结果，见[环境记录](ENVIRONMENT.md) |
| AIOPS-003 | S1–S3 Kubernetes 节点基础软件安装 | Agent2 | DONE | AIOPS-002 | S1–S3 安装 kubeadm/kubelet/kubectl 1.36.7、containerd、runc 与 CNI plugins，containerd 服务启动 | `main`；2026-12-04 三台均回传安装完成；containerd 改自 `AppStream` 1.7.29；见[环境记录](ENVIRONMENT.md) |
| AIOPS-004 | S1 集群初始化与 S2/S3 加入 | Agent2 | DONE | AIOPS-003 | kubeadm init 成功，Flannel 就绪，S2/S3 加入并 Ready | `main`；2026-12-04 三台 Ready，coredns/flannel/kube-proxy 均 Running，见[环境记录](ENVIRONMENT.md) |
| AIOPS-005 | 主机层监控：Node Exporter | Agent2 | REVIEW | AIOPS-004 | node-exporter DaemonSet 在三台 Running，9100 可返回主机指标 | `main`；2026-12-06 用户跳过预检直接执行阶段 B 并报告完成；Agent2 已给出验收证据清单（DaemonSet/Pod 与 Endpoints、本机及跨节点 `9100` 指标、镜像拉取、`firewalld` 状态），脱敏输出尚未回传，未做独立验证，故列 `REVIEW` 而非 `DONE`。方案见[交接清单](handoffs/2026-12-04-AIOPS-005.md) |

新任务沿用此表，记录依赖与验收证据。状态按全局工作流维护。实施任务补充用户执行和验证观察，交接确认后更新唯一 Owner。
