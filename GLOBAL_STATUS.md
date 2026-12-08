# 全局状态

记录日期 2026-12-08。AIOps 的集群底座、主机层 Node Exporter、Prometheus 采集与 Grafana 展示层均已就绪；进入主机层面板。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-008](aiops/TASKS.md) Grafana 主机层面板 | Agent2 | TODO |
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
- `AIOPS-008` 已登记：Grafana 主机层面板（CPU、内存、磁盘、网络、负载）。2026-12-08 Agent2 提供阶段 B 指导（数据源 uid 固定为 `prometheus`、文件式 provisioning 面板、`kubectl apply` 与 API 验收、回滚），用户尚未执行，任务保持 `TODO`；方案见[面板交接](aiops/handoffs/2026-12-08-AIOPS-008.md)。
- `AIOPS-009` 已登记：Grafana 浏览器手写 PromQL 练习面板。用户 2026-12-08 确定先跑通 `AIOPS-008` 的 YAML provisioning，再做图形化手工面板；练习面板另建独立仪表盘（provisioned 面板只读），待 `AIOPS-008` 验收后提供阶段指导。见[决策记录](aiops/DECISIONS.md)。
- 同步：2026-12-05 另一台电脑已提交并推送进展（`8cd15c1`）。2026-12-06 本机经用户授权 `git fetch`、`git pull --ff-only` 对齐，并推送 `90455bf`、`2142ec4`。2026-12-07 推送 `6140908`、`fad766b`、`eb663c5`、`86124aa`；期间 SSH 22 与 `ssh.github.com:443` 多次被连接重置（间歇性链路问题），重试后成功。2026-12-08 推送 `e1c2f91`（AIOPS-007 结案）、`05ef14a`（AIOPS-008 登记）、`7272d2f`（AIOPS-009 登记与两阶段计划），`main` 与 `origin/main` 一致。
