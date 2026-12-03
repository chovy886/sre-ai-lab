# 基础设施模板

`servers.example.yaml` 仅放非敏感事实与占位符。`ssh-config.example` 供用户复制到个人 SSH 配置目录，替换所有占位符并核对目标地址、端口、账号和已验证的主机指纹。S1–S3 服务间通信优先用内网，本机手动登录按已确认的访问路径选择地址。

私钥和真实登录配置留在本机。Agent 默认无 SSH 权限。当前阶段仅记录模板及[环境基线](../docs/ENVIRONMENT_OVERVIEW.md)，节点规划为[候选方案](../docs/ARCHITECTURE.md)。
