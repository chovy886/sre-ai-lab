# 全局状态

记录日期 2026-12-14。AIOps 的主机层监控与 Grafana 展示已完成；kube-state-metrics 已接入 Prometheus，新增及原有目标均健康，阶段 4 已验收，下一步为 kubelet/cAdvisor。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-010](aiops/TASKS.md) 集群层指标采集 | Agent2 | IN_PROGRESS |
| CI/CD | [CICD-001](cicd/TASKS.md) 最小发布链路评审 | Agent3 | TODO |
| ELK | [ELK-001](elk/TASKS.md) 日志链路与资源评审 | Agent3 | TODO |

- 最近完成工作区、角色、路线图、项目台账与基础设施模板的编写。
- `AIOPS-001` 环境基线盘点已完成：用户确认 S1–S3 同一 VPC且路由允许互通，S4 独立隔离且不接入其私网，并确认云服务配置和安全策略符合要求。云侧配置未做独立审计；详见[环境记录](docs/ENVIRONMENT_OVERVIEW.md)。当前无跨 Agent 交接。
- 用户确认四机统一 OpenCloudOS 9；S1–S3 重装后基线已复核，节点标识唯一、私网六向复测通过。
- `AIOPS-002` 已验收：S2 当前启用的软件源可见 `containerd 1.7.29` 和 `runc 1.3.3` 的 RPM，但无匹配的 `containerd.io`、`kubeadm`、`kubelet` 或 `kubectl`。从[候选软件源核验](aiops/handoffs/2026-12-04-AIOPS-003.md)继续。
- `AIOPS-004` 已验收：S1–S3 组成集群并全部 `Ready`，核心组件 Running。
- `AIOPS-005` 已验收：2026-12-06 用户执行阶段 B，在 S1 部署 node-exporter（monitoring 命名空间、DaemonSet、headless Service，三台各一实例，hostNetwork，`9100`），并确认验证通过。结论依据用户确认结案，脱敏原始输出未归档；验收清单见[监控交接](aiops/handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` 已验收：2026-12-07 用户执行阶段 B 完成（Prometheus 单副本落在 node3、静态抓取三台 `9100`），并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`。期间处置两起运行故障——Prometheus 容器 hostPath 权限崩溃（[AIOPS-ISSUE-005](aiops/ISSUES.md)）与 S2 云安全组未放行 `9100`（[AIOPS-ISSUE-006](aiops/ISSUES.md)）——诊断见[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档。方案见[采集交接](aiops/handoffs/2026-12-07-AIOPS-006.md)。
- `AIOPS-007` 已验收：2026-12-08 用户执行部署（Grafana 单副本落在 node3、admin 密码由用户指定并入 Secret 不入库、ConfigMap 声明式注册 Prometheus 数据源），并确认经 Grafana 数据源代理查询 `up` 返回 `HTTP 200`、四系列均为 `1`。期间处置跨节点 Pod 网络故障：代理查询返回 `502`，Agent4 诊断为 S1–S3 云安全组未放行节点间 `8472/udp`（Flannel VXLAN 封装包被丢），见[AIOPS-ISSUE-007](aiops/ISSUES.md)与[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档；主机层面板留作下一阶段。方案见[展示交接](aiops/handoffs/2026-12-07-AIOPS-007.md)。
- `AIOPS-008` 已验收：2026-12-10 用户通过 SSH 隧道在浏览器访问 Grafana，确认「AIOps 主机概览」的 CPU、内存、磁盘、网络与负载五个面板均显示数据。主机层监控形成 Node Exporter → Prometheus → Grafana 的可视化闭环，`PROJECT.md` 第 1 层验收完成。验收依据用户现场确认，脱敏原始输出未归档。方案见[面板交接](aiops/handoffs/2026-12-08-AIOPS-008.md)。
- `AIOPS-009` 已验收：2026-12-10 用户在 Grafana 中另建可编辑仪表盘，按指导完成三个自写 PromQL 面板并确认图形正常显示；独立练习盘与只读的「AIOps 主机概览」并存。验收依据用户确认，手工盘 JSON 未导出归档。
- `AIOPS-010` 进行中：集群层指标采集。阶段 3（kube-state-metrics 部署）与阶段 4（Prometheus 接入）均已验收。阶段 4：`promtool`、ConfigMap 更新和 `/-/reload` 通过；`up{job="kube-state-metrics"}=1`，三台 `node-exporter` 与 Prometheus 自抓全部 `up`、`lastError` 为空，Prometheus 未重启且 `restartCount=0`；用户回传对象查询 `count(kube_node_info)=3`、`count(kube_pod_info)=18`、`count(kube_deployment_spec_replicas)=4`、`count(kube_pod_container_status_restarts_total)=18` 均成功，`up{job="node-exporter"}` 三系列均为 `1`。阶段 5 只读复核完成、变更未执行：三台 kubelet 均 `active` 且监听 `*:10250`，`anonymous=false`、`webhook=true`、`authorization=Webhook`；Prometheus Pod 已注入可读 Token 与集群 CA；node3 到三台 `10250` 跳过校验均为 `HTTP 401`，集群 CA 校验均为 `curl (60) self-signed certificate in certificate chain`，根因为 kubelet 服务端证书由各节点自签 CA 签发且 SAN 仅含主机名。下一步先执行 5A（`serverTLSBootstrap` + CSR 审批），再做专用 ServiceAccount、最小 RBAC 与 kubelet/cAdvisor 抓取。见[Prometheus 接入交接](aiops/handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)、[kubelet TLS 复核交接](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)和[HANDOFF](HANDOFF.md)。
- 同步：2026-12-05 另一台电脑已提交并推送进展（`8cd15c1`）。2026-12-06 本机经用户授权 `git fetch`、`git pull --ff-only` 对齐，并推送 `90455bf`、`2142ec4`。2026-12-07 推送 `6140908`、`fad766b`、`eb663c5`、`86124aa`；期间 SSH 22 与 `ssh.github.com:443` 多次被连接重置（间歇性链路问题），重试后成功。2026-12-08 推送 `e1c2f91`（AIOPS-007 结案）、`05ef14a`（AIOPS-008 登记）、`7272d2f`（AIOPS-009 登记与两阶段计划）。2026-12-10 按用户验收更新 AIOPS-008 与 AIOPS-009 为 `DONE`，启动 AIOPS-010。2026-12-13 完成 kube-state-metrics 阶段 3 验收，按用户决定暂缓 Prometheus 接入并更新仓库。2026-12-14 完成阶段 4 验收与阶段 5 只读复核，记录 TLS 证书阻塞，5A 变更尚未执行。
