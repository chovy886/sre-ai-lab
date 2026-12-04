# Claude Code 工作区入口（可选）

当前四个 Agent 统一使用 Codex。Codex 会自动读取工作目录的 `AGENTS.md`，无需本文件。下面内容仅供日后临时改用 Claude Code 时使用。

@AGENTS.md
@.ai/WORKFLOW.md

确认任务所属项目和用户指定角色。Agent1 读取 `.ai/ROLE_DEV.md`，Agent4 读取 `.ai/ROLE_ANALYST.md`。导入未生效时显式读取根规则与工作流。按全局规则读取 `GLOBAL_STATUS.md`、项目状态和交接，检查 Git，保护其他 Agent 的工作并遵守角色写入边界。
