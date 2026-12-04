# 独立模型、认证与会话

四个 Agent 统一使用 Codex，角色提示词独立放在 `.ai/`。所有占位符由用户按真实中转站填充。以下适用于本地 CLI，先用 `codex --help` 核对本机版本。配置目录均放在仓库外。

| Agent / 角色 | 工具 | API 类型 | 模型 ID | Base URL | 凭证环境变量 | 启动 | 工作目录 | 配置目录相对用户主目录 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Agent1 / DEV | Codex | OpenAI Responses | `<AGENT1_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT1_API_KEY` | `codex` | `D:\sre-ai-lab` 或 DEV Worktree | `.sre-ai-lab/agent1/codex` |
| Agent2 / OPS | Codex | OpenAI Responses | `<AGENT2_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT2_API_KEY` | `codex` | `D:\sre-ai-lab` 或 OPS Worktree | `.sre-ai-lab/agent2/codex` |
| Agent3 / ARCHITECT | Codex | OpenAI Responses | `<AGENT3_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT3_API_KEY` | `codex` | `D:\sre-ai-lab` 或 ARCHITECT Worktree | `.sre-ai-lab/agent3/codex` |
| Agent4 / ANALYST | Codex | OpenAI Responses | `<AGENT4_MODEL_ID>` | `<OPENAI_COMPATIBLE_BASE_URL>` | `SRE_AGENT4_API_KEY` | `codex` | `D:\sre-ai-lab` 或 ANALYST Worktree | `.sre-ai-lab/agent4/codex` |

## 每个 Agent 一个独立窗口

四者方法相同，只换模型 ID、凭证变量和配置目录。为每个 Agent 建一个独立配置目录与 `config.toml`。以 Agent1 为例，文件为 `%USERPROFILE%\.sre-ai-lab\agent1\codex\config.toml`：

```toml
model = '<AGENT1_MODEL_ID>'
model_provider = 'lab_gateway'

[model_providers.lab_gateway]
name = 'SRE Lab Gateway'
base_url = '<OPENAI_COMPATIBLE_BASE_URL>'
env_key = 'SRE_AGENT1_API_KEY'
wire_api = 'responses'
```

启动时用独立 `CODEX_HOME`，并在该进程内注入对应凭证：

```powershell
Set-Location 'D:\sre-ai-lab'
$env:CODEX_HOME = Join-Path $env:USERPROFILE '.sre-ai-lab\agent1\codex'
# 从本机凭证管理器把 SRE_AGENT1_API_KEY 注入当前进程后启动
codex
```

对应关系：

| Agent | config.toml 目录 | 凭证变量 |
| --- | --- | --- |
| Agent1 / DEV | `.sre-ai-lab/agent1/codex` | `SRE_AGENT1_API_KEY` |
| Agent2 / OPS | `.sre-ai-lab/agent2/codex` | `SRE_AGENT2_API_KEY` |
| Agent3 / ARCHITECT | `.sre-ai-lab/agent3/codex` | `SRE_AGENT3_API_KEY` |
| Agent4 / ANALYST | `.sre-ai-lab/agent4/codex` | `SRE_AGENT4_API_KEY` |

Codex 启动时会自动读取工作目录的 `AGENTS.md`。首条消息指明本次角色文件（`.ai/ROLE_DEV.md` 等）与任务 ID，并要求先按仓库规则恢复状态。向网关确认 Responses 协议、正确的请求基地址、SSE 和工具调用；仅提供 Chat Completions 的中转接口无法使用该模板。先跑非敏感小样验证认证和工具调用，再处理项目文件。Agent4 额外确认截图输入与所需上下文长度。

## 四类隔离

- **模型配置**。每角色使用对应本地配置目录和模型选择。换模型只改配置，角色提示词保持独立。
- **认证**。各独立窗口只注入当前 Agent 的凭证，确认凭证来源和网关权限。使用本机凭证管理器避免在命令历史、项目配置和日志出现明文。
- **会话**。每个 Agent 启动新会话。恢复时确认选择了本角色的会话。跨电脑只通过 Markdown 和 Git 恢复工程状态。
- **代码**。配置目录不改变工作目录。并发修改时按[协作指南](AGENT_COLLABORATION.md)使用独立 Worktree，以及不同分支和约定写集。

参考 [Codex 配置参考](https://developers.openai.com/codex/config-reference/)。
