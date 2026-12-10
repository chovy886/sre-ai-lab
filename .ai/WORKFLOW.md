# Agent 工作流

1. **恢复**。按根规则读取项目记录。运行 `git status --short --branch`、`git branch -vv`、`git diff` 和 `git diff --cached`。已有上游且允许同步时先 `git fetch`，再看 `git status -sb` 或 `git rev-list --left-right --count 'HEAD...@{upstream}'`。干净分支可用 `git pull --ff-only`。发生分叉或写入冲突时先协调。
2. **领取**。登记唯一 Owner、分支或 Worktree、写入范围、依赖和验收证据。`TODO` 为待办，`IN_PROGRESS` 为执行中，`BLOCKED` 记录原因与解除条件，`REVIEW` 等待评审或验证，`DONE` 表示已实际验证。评审未过退回执行或阻塞状态。
3. **执行**。遵守角色权限，并发工作先约定写集，尤其协调 `GLOBAL_STATUS.md` 的合并。重要变动先提案，获确认后记录决策。按任务 ID 关联证据、评审、提交。

| Agent2 实施观察 | 任务状态 |
| --- | --- |
| 已提供指导，用户尚未执行 | `IN_PROGRESS`，有阻塞时 `BLOCKED` |
| 用户已经执行，等待验证 | `REVIEW` |
| 用户执行失败，正在排障 | `IN_PROGRESS`，有阻塞时 `BLOCKED` |
| 用户执行完成，已经验证 | 验收项全通过后 `DONE` |

4. **验收**。记录检查方法、环境、结果、脱敏证据和待验证项。仅生成代码或命令不足以结案。更新任务、项目和全局状态，按需更新问题与决策。
5. **交接与同步**。使用[交接模板](HANDOFF_TEMPLATE.md)。接手确认后切换唯一 Owner。检查暂存差异和敏感数据。日常推进把修改保留在工作区，由用户统一说“提交”后再执行 `git add` 与提交；推送按用户当次指令执行。接手者按分支、任务和证据恢复进度。
