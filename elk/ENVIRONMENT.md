# ELK 日志分析平台 环境

参见[全局环境](../docs/ENVIRONMENT_OVERVIEW.md)和[候选架构](../docs/ARCHITECTURE.md)。S4 是独立单节点 ELK 候选，与 Jenkins 错峰。Filebeat 候选部署在 Linux 主机及 S1–S3 集群侧。跨公网日志接入等待 TLS、身份和来源限制评审。

尚未部署。目标组件版本、数据盘、端口、资源预算及验证证据待补充。真实凭证仅在本机安全保存，Agent 默认无 SSH 权限，实施由用户手动执行。
