# 独立模型、认证与会话

所有占位符由用户按真实中转站填充。角色提示词独立放在 `.ai/`。以下适用于本地 CLI，先用 `claude --help`、`codex --help` 核对本机版本。配置目录均放在仓库外。

| Agent / 角色 | 工具 | API 类型 | 模型 ID | Base URL | 凭证环境变量 | 启动 | 工作目录 | 配置目录相对用户主目录 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Agent1 / DEV | Claude Code | Anthropic Messages | `<AGENT1_MODEL_ID>` | `<ANTHROPIC_BASE_URL>` | `ANTHROPIC_AUTH_TOKEN` 或 `ANTHROPIC_API_KEY` | `claude --model` + 模型 | `D:\sre-ai-lab` 或 DEV Worktree | `.sre-ai-lab/agent1/claude` |
| Agent2 / OPS | Codex | OpenAI Responses | `<AGENT2_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT2_API_KEY` | `codex` | `D:\sre-ai-lab` 或 OPS Worktree | `.sre-ai-lab/agent2/codex` |
| Agent3 / ARCHITECT | Codex | OpenAI Responses | `<AGENT3_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT3_API_KEY` | `codex` | `D:\sre-ai-lab` 或 ARCHITECT Worktree | `.sre-ai-lab/agent3/codex` |
| Agent4 / ANALYST | Claude Code | Anthropic Messages | `<AGENT4_MODEL_ID>` | `<ANTHROPIC_BASE_URL>` | `ANTHROPIC_AUTH_TOKEN` 或 `ANTHROPIC_API_KEY` | `claude --model` + 模型 | `D:\sre-ai-lab` 或 ANALYST Worktree | `.sre-ai-lab/agent4/claude` |

## Claude Code（Agent1 示例）

在 Agent1 独立 PowerShell 中执行。Agent4 用自己的目录、模型和凭证，在另一窗口启动。

```powershell
Set-Location 'D:\sre-ai-lab'
$env:CLAUDE_CONFIG_DIR = Join-Path $env:USERPROFILE '.sre-ai-lab\agent1\claude'
$env:ANTHROPIC_BASE_URL = '<ANTHROPIC_BASE_URL>'
# 网关若用 Bearer，就选 ANTHROPIC_AUTH_TOKEN。若用 x-api-key，就选 ANTHROPIC_API_KEY。
# 仅将选中的变量注入当前进程。确认另一种凭证与默认登录未干扰路由。
claude --model '<AGENT1_MODEL_ID>'
```

确认网关支持 Anthropic Messages、流式响应和工具调用，Agent4 额外验证截图输入与所需上下文长度。首条消息指定项目、任务 ID 和角色文件 `ROLE_DEV.md` 或 `ROLE_ANALYST.md`，要求先按仓库规则恢复任务状态。

## Codex（Agent2 示例）

为 Agent2 创建本地 `%USERPROFILE%\.sre-ai-lab\agent2\codex\config.toml`，填入以下内容。Agent3 在自己的目录使用 `<AGENT3_MODEL_ID>` 和 `SRE_AGENT3_API_KEY`。

```toml
model = '<AGENT2_MODEL_ID>'
model_provider = 'lab_gateway'

[model_providers.lab_gateway]
name = 'SRE Lab Gateway'
base_url = '<OPENAI_COMPATIBLE_BASE_URL>'
env_key = 'SRE_AGENT2_API_KEY'
wire_api = 'responses'
```

```powershell
Set-Location 'D:\sre-ai-lab'
$env:CODEX_HOME = Join-Path $env:USERPROFILE '.sre-ai-lab\agent2\codex'
# 从本地凭证管理器注入 SRE_AGENT2_API_KEY 到这个 PowerShell 进程后启动。
codex
```

向网关确认 Responses 协议、正确的请求基地址、SSE 和工具调用。仅提供 Chat Completions 的中转接口无法使用该模板。首条消息指定 `.ai/ROLE_OPS.md` 或 `.ai/ROLE_ARCHITECT.md` 及任务 ID。先用非敏感小样验证认证和工具调用，再处理项目文件。

## 四类隔离

- **模型配置**。每角色使用对应本地配置目录和模型选择。换模型只改配置，角色提示词保持独立。
- **认证**。各独立 PowerShell 只注入当前 Agent 的凭证，确认凭证来源和网关权限。使用本机凭证管理器避免在命令历史、项目配置和日志出现明文。
- **会话**。每个 Agent 启动新会话。恢复时确认选择了本角色的会话。跨电脑只通过 Markdown 和 Git 恢复工程状态。
- **代码**。配置目录不改变工作目录。并发修改时按[协作指南](AGENT_COLLABORATION.md)使用独立 Worktree，以及不同分支和约定写集。

参考 [Codex 配置参考](https://developers.openai.com/codex/config-reference/)、[Claude Code 网关](https://code.claude.com/docs/en/llm-gateway)、[CLI 参数](https://code.claude.com/docs/en/cli-reference)与[环境变量](https://code.claude.com/docs/en/env-vars)。
