# 全局 Agent 规则

1. 开工先读本文件、`.ai/WORKFLOW.md`、`GLOBAL_STATUS.md` 和当前角色文件。
2. 再读项目的 `AGENTS.md`、`PROJECT.md`、`PROJECT_STATE.md`、`TASKS.md`、`DECISIONS.md`。环境操作加读 `ENVIRONMENT.md` 和全局环境清单。历史诊断加读 `ISSUES.md` 与 `diagnostics/history/`。评审读取 `reviews/`，有在途交接时读取 `handoffs/`。
3. 检查 Git 分支、上游同步、工作区、暂存与未暂存修改。对照任务 Owner、交接和差异排除写入冲突。尚无 Git 或上游时如实记录。

- GitHub Private 是双电脑唯一的工程状态共享中心。从仓库 Markdown 和 Git 证据恢复进度，禁止用聊天记忆代替。
- 保留他人未提交修改。重要任务建议独立分支，并发写入建议使用 Git Worktree 并预先划定写集。禁止 force push。由用户决定是否推送。
- Git 提交由用户统一发起。日常更新只修改并保留在工作区，不逐次 `git add`、`git commit` 或 `git push`；收到用户明确说“提交”后，再统一检查差异并提交。推送仍按用户当次指令执行。
- 每项任务仅有一个 Owner。状态只用 `TODO`、`IN_PROGRESS`、`BLOCKED`、`REVIEW`、`DONE`。实际验证后才能标记 `DONE`。
- 更新 `TASKS.md`、`PROJECT_STATE.md`、`GLOBAL_STATUS.md`。有问题更新 `ISSUES.md`，有架构决定更新 `DECISIONS.md`，需要接力时新增 `handoffs/`。重要架构调整先提案评审。
- 所有 Agent 默认无 SSH 权限。Agent2 提供目标机器、执行身份、完整命令、配置、验证与回滚，由用户手动执行和反馈。未来远程操作须有用户明确授权和安全的执行环境。
- S1–S3 优先走内网。S4 与前三台仅走公网。不得假设 S4 可访问前三台内网地址或四台主机可直接组成同一 Kubernetes 集群。公网链路需审查安全组、防火墙、TLS、访问控制。
- 未知的主机与 API 信息保留占位符。密码、私钥、API Key、中转 Token、数据库凭证、生产敏感信息不得进入仓库。日志与截图先脱敏再共享。记录真实 IP 前评估私库访问权限和暴露风险。
