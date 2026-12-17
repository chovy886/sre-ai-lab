# 全局状态

记录日期 2026-12-17。AIOps 的主机层监控与 Grafana 展示已完成；kube-state-metrics 与 kubelet/cAdvisor 均已接入 Prometheus，`AIOPS-010` 已结案。Agent2 已启动 `AIOPS-011` 集群概览仪表盘；用户确认尚未在 S1 执行，计划 2026-12-18 操作，当前环境未变更。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-011](aiops/TASKS.md) Grafana 集群概览仪表盘 | Agent2 | IN_PROGRESS |
| AIOps | [AIOPS-SHOP-001](aiops/TASKS.md) Java 电商商品模块首轮贯通 | Agent1 | TODO |
| CI/CD | [CICD-001](cicd/TASKS.md) 最小发布链路评审 | Agent3 | TODO |
| ELK | [ELK-001](elk/TASKS.md) 日志链路与资源评审 | Agent3 | TODO |

- `AIOPS-DOC-001` / Agent3 / `DONE`。已更新[实施指导](.ai/ROLE_OPS.md)、[当前交接](HANDOFF.md)和[实验笔记](docs/learning/README.md)，日常操作按目标集中验收。
- 用户已选定完整 Java 电商作为业务载体，先在本机打通运营上架、MySQL 持久化与商城商品展示，再扩展到交易和中间件。[电商建设方案](docs/COMMERCE_PLAN.md)
- `AIOPS-001` 环境基线盘点已完成：用户确认 S1–S3 同一 VPC且路由允许互通，S4 独立隔离且不接入其私网，并确认云服务配置和安全策略符合要求。云侧配置未做独立审计；详见[环境记录](docs/ENVIRONMENT_OVERVIEW.md)。当前无跨 Agent 交接。
- 用户确认四机统一 OpenCloudOS 9；S1–S3 重装后基线已复核，节点标识唯一、私网六向复测通过。
- `AIOPS-002` 已验收：S2 当前启用的软件源可见 `containerd 1.7.29` 和 `runc 1.3.3` 的 RPM，但无匹配的 `containerd.io`、`kubeadm`、`kubelet` 或 `kubectl`。后续安装见[基础软件安装记录](aiops/handoffs/2026-12-04-AIOPS-003.md)。
- `AIOPS-004` 已验收：S1–S3 组成集群并全部 `Ready`，核心组件 Running。
- `AIOPS-005` 已验收：2026-12-06 用户执行阶段 B，在 S1 部署 node-exporter（monitoring 命名空间、DaemonSet、headless Service，三台各一实例，hostNetwork，`9100`），并确认验证通过。结论依据用户确认结案，脱敏原始输出未归档；验收清单见[监控交接](aiops/handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` 已验收：2026-12-07 用户执行阶段 B 完成（Prometheus 单副本落在 node3、静态抓取三台 `9100`），并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`。期间处置两起运行故障——Prometheus 容器 hostPath 权限崩溃（[AIOPS-ISSUE-005](aiops/ISSUES.md)）与 S2 云安全组未放行 `9100`（[AIOPS-ISSUE-006](aiops/ISSUES.md)）——诊断见[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档。方案见[采集交接](aiops/handoffs/2026-12-07-AIOPS-006.md)。
- `AIOPS-007` 已验收：2026-12-08 用户执行部署（Grafana 单副本落在 node3、admin 密码由用户指定并入 Secret 不入库、ConfigMap 声明式注册 Prometheus 数据源），并确认经 Grafana 数据源代理查询 `up` 返回 `HTTP 200`、四系列均为 `1`。期间处置跨节点 Pod 网络故障：代理查询返回 `502`，Agent4 诊断为 S1–S3 云安全组未放行节点间 `8472/udp`（Flannel VXLAN 封装包被丢），见[AIOPS-ISSUE-007](aiops/ISSUES.md)与[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档；主机层面板留作下一阶段。方案见[展示交接](aiops/handoffs/2026-12-07-AIOPS-007.md)。
- `AIOPS-008` 已验收：2026-12-10 用户通过 SSH 隧道在浏览器访问 Grafana，确认「AIOps 主机概览」的 CPU、内存、磁盘、网络与负载五个面板均显示数据。主机层监控形成 Node Exporter → Prometheus → Grafana 的可视化闭环，`PROJECT.md` 第 1 层验收完成。验收依据用户现场确认，脱敏原始输出未归档。方案见[面板交接](aiops/handoffs/2026-12-08-AIOPS-008.md)。
- `AIOPS-009` 已验收：2026-12-10 用户在 Grafana 中另建可编辑仪表盘，按指导完成三个自写 PromQL 面板并确认图形正常显示；独立练习盘与只读的「AIOps 主机概览」并存。验收依据用户确认，手工盘 JSON 未导出归档。
- `AIOPS-010` 已验收 / Agent2 / `DONE`：集群层指标采集。阶段 3、4、5A、5B、6 全部通过。三台 kubelet 使用集群 CA 签发证书，SAN 含节点 IP，`kubelet-config` 模板已同步；Prometheus 使用专用 `monitoring/prometheus` ServiceAccount 与仅允许 `get nodes/metrics` 的最小 RBAC。11 个目标全部 `health=up`、`lastError` 为空；`up{job="kubelet"}`、`up{job="kubelet-cadvisor"}`、`up{job="node-exporter"}` 各三系列为 `1`；`container_memory_working_set_bytes` 与 `container_cpu_usage_seconds_total` 各返回 `69` 条；用户确认 Grafana「AIOps 主机概览」五个主机面板正常。见[Prometheus 接入交接](aiops/handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)、[kubelet TLS 复核交接](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)和[HANDOFF](HANDOFF.md)。
- `AIOPS-011` / Agent2 / `IN_PROGRESS`：Grafana 集群概览仪表盘。已准备 8 个面板的只读 provisioning 补丁，覆盖节点 Ready、Pod 阶段、Deployment/StatefulSet 副本、容器 CPU/内存、1 小时重启、异常阶段与等待原因。用户确认尚未在 S1 执行，计划 2026-12-18 操作；当前集群未变更，待执行后回传验收；见[实施交接](aiops/handoffs/2026-12-17-AIOPS-011-cluster-dashboard.md)。
- 同步：2026-12-05 另一台电脑已提交并推送进展（`8cd15c1`）。2026-12-06 本机经用户授权 `git fetch`、`git pull --ff-only` 对齐，并推送 `90455bf`、`2142ec4`。2026-12-07 推送 `6140908`、`fad766b`、`eb663c5`、`86124aa`；期间 SSH 22 与 `ssh.github.com:443` 多次被连接重置（间歇性链路问题），重试后成功。2026-12-08 推送 `e1c2f91`（AIOPS-007 结案）、`05ef14a`（AIOPS-008 登记）、`7272d2f`（AIOPS-009 登记与两阶段计划）。2026-12-10 按用户验收更新 AIOPS-008 与 AIOPS-009 为 `DONE`，启动 AIOPS-010。2026-12-13 完成 kube-state-metrics 阶段 3 验收。2026-12-14 完成阶段 4 验收与阶段 5 只读复核。2026-12-15 完成三台 kubelet 服务端证书改造、TLS 验证与 kubelet-config 模板同步。2026-12-17 完成阶段 5B 和阶段 6：Prometheus 专用 ServiceAccount、最小 RBAC、kubelet/cAdvisor 抓取、11 目标与 Grafana 面板回归验收，`AIOPS-010` 结案。
