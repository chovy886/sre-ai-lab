# 全局状态

记录日期 2026-12-07。AIOps 的集群底座与主机层 Node Exporter 已就绪，进入 Prometheus 采集主机指标。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-006](aiops/TASKS.md) Prometheus 采集主机指标 | Agent2 | IN_PROGRESS |
| CI/CD | [CICD-001](cicd/TASKS.md) 最小发布链路评审 | Agent3 | TODO |
| ELK | [ELK-001](elk/TASKS.md) 日志链路与资源评审 | Agent3 | TODO |

- 最近完成工作区、角色、路线图、项目台账与基础设施模板的编写。
- `AIOPS-001` 环境基线盘点已完成：用户确认 S1–S3 同一 VPC且路由允许互通，S4 独立隔离且不接入其私网，并确认云服务配置和安全策略符合要求。云侧配置未做独立审计；详见[环境记录](docs/ENVIRONMENT_OVERVIEW.md)。当前无跨 Agent 交接。
- 用户确认四机统一 OpenCloudOS 9；S1–S3 重装后基线已复核，节点标识唯一、私网六向复测通过。
- `AIOPS-002` 已验收：S2 当前启用的软件源可见 `containerd 1.7.29` 和 `runc 1.3.3` 的 RPM，但无匹配的 `containerd.io`、`kubeadm`、`kubelet` 或 `kubectl`。从[候选软件源核验](aiops/handoffs/2026-12-04-AIOPS-003.md)继续。
- `AIOPS-004` 已验收：S1–S3 组成集群并全部 `Ready`，核心组件 Running。
- `AIOPS-005` 已验收：2026-12-06 用户执行阶段 B，在 S1 部署 node-exporter（monitoring 命名空间、DaemonSet、headless Service，三台各一实例，hostNetwork，`9100`），并确认验证通过。结论依据用户确认结案，脱敏原始输出未归档；验收清单见[监控交接](aiops/handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` 进行中：2026-12-07 用户要求继续下一步。Agent2 已登记任务并提供阶段 B 指导（在 S1 部署 Prometheus 单副本 Deployment（nodeSelector 指向 node3、hostPath 数据目录）、ConfigMap 抓取配置、ClusterIP Service，静态抓取三个 node-exporter 目标，用 `port-forward` 免开端口验收）。待用户回传执行与验证结果。方案与验收清单见[采集交接](aiops/handoffs/2026-12-07-AIOPS-006.md)。
- 同步：2026-12-05 另一台电脑已提交并推送进展（`8cd15c1`）。2026-12-06 本机经用户授权 `git fetch`、`git pull --ff-only` 对齐后，按用户授权提交并推送 `90455bf`（阶段 B 执行记录）及本次结案提交，`main` 与 `origin/main` 同步结果以 Git 记录为准。
