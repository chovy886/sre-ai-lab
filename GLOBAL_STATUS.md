# 全局状态

记录日期 2026-12-04。AIOps 的 Kubernetes 集群底座已就绪（S1 控制面 + S2/S3 worker），进入主机层监控。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-005](aiops/TASKS.md) 主机层监控：Node Exporter | Agent2 | TODO |
| CI/CD | [CICD-001](cicd/TASKS.md) 最小发布链路评审 | Agent3 | TODO |
| ELK | [ELK-001](elk/TASKS.md) 日志链路与资源评审 | Agent3 | TODO |

- 最近完成工作区、角色、路线图、项目台账与基础设施模板的编写。
- `AIOPS-001` 环境基线盘点已完成：用户确认 S1–S3 同一 VPC且路由允许互通，S4 独立隔离且不接入其私网，并确认云服务配置和安全策略符合要求。云侧配置未做独立审计；详见[环境记录](docs/ENVIRONMENT_OVERVIEW.md)。当前无跨 Agent 交接。
- 用户确认四机统一 OpenCloudOS 9；S1–S3 重装后基线已复核，节点标识唯一、私网六向复测通过。
- `AIOPS-002` 已验收：S2 当前启用的软件源可见 `containerd 1.7.29` 和 `runc 1.3.3` 的 RPM，但无匹配的 `containerd.io`、`kubeadm`、`kubelet` 或 `kubectl`。从[候选软件源核验](aiops/handoffs/2026-12-04-AIOPS-003.md)继续。
- `AIOPS-004` 已验收：S1–S3 组成集群并全部 `Ready`，核心组件 Running。
- `AIOPS-005` 已备好方案但用户暂缓执行。恢复时按[监控交接](aiops/handoffs/2026-12-04-AIOPS-005.md)继续。
- 同步：2026-12-04 本地已提交本次进展，但推送 GitHub 因当前网络（SSH 22/443 均被重置）未成功，待网络可用时在本机执行 `git push origin main`。
