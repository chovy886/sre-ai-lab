# ELK 日志分析平台 Agent 规则

继承[全局规则](../AGENTS.md)和[工作流](../.ai/WORKFLOW.md)。先确认任务 Owner 和写入范围，读取本项目状态、任务与决策，按任务查阅环境、评审、诊断和交接。

本项目边界。S4 是独立单节点 ELK 候选，与 Jenkins 错峰。Filebeat 候选部署在 Linux 主机及 S1–S3 集群侧。跨公网日志接入等待 TLS、身份和来源限制评审。 Agent2 仅指导用户手动执行。Agent3 和 Agent4 分别在评审和诊断目录记录结果，工程变更交给任务 Owner。推进后同步项目台账及全局状态。
