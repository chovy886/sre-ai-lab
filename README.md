# SRE AI Lab

统一的 SRE 工程工作区。两台 Windows 11 电脑、四个独立 Agent，围绕同一套 Java 电商系统建设可部署、可验证、可演示、可复盘的作品集。业务范围包括商城前台、运营后台、交易后端、数据库和中间件。[电商建设方案](docs/COMMERCE_PLAN.md)

| 项目 | 交付目标 |
| --- | --- |
| [AIOps](aiops/PROJECT.md) | 主机、集群和业务监控，告警与辅助诊断 |
| [CI/CD](cicd/PROJECT.md) | 从提交、测试、构建到发布验证和回滚 |
| [ELK](elk/PROJECT.md) | 日志采集、结构化、检索、关联与诊断 |

| Agent | 工具 | 职责 |
| --- | --- | --- |
| [Agent1](.ai/ROLE_DEV.md) | Codex | 开发代码、配置、测试与部署文档 |
| [Agent2](.ai/ROLE_OPS.md) | Codex | 分段指导实施，由用户手动执行并回传证据 |
| [Agent3](.ai/ROLE_ARCHITECT.md) | Codex | 评审架构、资源、安全和恢复设计 |
| [Agent4](.ai/ROLE_ANALYST.md) | Codex | 分析脱敏日志、截图和跨组件故障 |

四台 CentOS 系列云主机各为 4C4G，均有公网 IP。S1–S3 内网互通，S4 与前三台仅通过公网通信，建议独立使用。Agent 默认无 SSH 权限。见[环境清单](docs/ENVIRONMENT_OVERVIEW.md)和[候选架构](docs/ARCHITECTURE.md)。

## 开始与同步

1. 读取[规则](AGENTS.md)、[工作流](.ai/WORKFLOW.md)和[状态](GLOBAL_STATUS.md)，选定项目、任务、Agent。
2. 参考[模型配置](docs/AGENT_MODEL_CONFIGURATION.md)设置客户端并启动独立会话，显式加载对应角色文件。
3. GitHub Private 是唯一工程状态共享中心。由用户创建私库并纳入本地初始化成果。两台电脑从私库克隆到 `D:\sre-ai-lab`。当前目录可直接作为首次发布的本地源工作区。
4. 换电脑前验证任务、更新状态和交接、检查暂存内容并提交，由用户决定推送。另一台电脑检出同一分支，快进同步后从 Markdown 恢复状态。详见[协作指南](docs/AGENT_COLLABORATION.md)。

按[十阶段路线图](docs/ROADMAP.md)推进。先盘点 Linux、验证容器和 Kubernetes，再做 AIOps 监控与告警、CI/CD、ELK、智能分析和集成演练。

## 工作区文件索引

| 目录 | 文件与用途 |
| --- | --- |
| 根目录 | `README.md` 使用入口，`AGENTS.md` 全局规则，`CLAUDE.md` 可选的 Claude Code 入口，`GLOBAL_STATUS.md` 总体进度，`.gitignore` 本地凭证与产物排除规则 |
| `.ai/` | `WORKFLOW.md` 任务流转，`ROLE_DEV.md` 开发，`ROLE_OPS.md` 实施指导，`ROLE_ARCHITECT.md` 架构评审，`ROLE_ANALYST.md` 故障诊断，`HANDOFF_TEMPLATE.md` 接力模板 |
| `docs/` | `ARCHITECTURE.md` 候选架构，`ROADMAP.md` 建设顺序与验收，`ENVIRONMENT_OVERVIEW.md` 环境事实与待补项，`AGENT_COLLABORATION.md` 双机协作，`AGENT_MODEL_CONFIGURATION.md` 客户端配置 |
| `infrastructure/` | `README.md` 模板说明，`servers.example.yaml` 主机清单，`ssh-config.example` 用户本地 SSH 模板 |
| `scripts/` | `README.md` 脚本约定，`windows/README.md` 工作站工具入口，`linux/README.md` 巡检与验收入口 |
| `aiops/`、`cicd/`、`elk/` 各一套 | `README.md` 项目入口，`AGENTS.md` 项目规则，`PROJECT.md` 目标与范围，`PROJECT_STATE.md` 工程事实，`TASKS.md` 待办与 Owner，`DECISIONS.md` 架构决定，`ISSUES.md` 问题跟踪，`ENVIRONMENT.md` 部署约束 |
| 各项目记录目录 | `reviews/README.md` 评审，`diagnostics/history/README.md` 诊断，`handoffs/README.md` 交接 |
