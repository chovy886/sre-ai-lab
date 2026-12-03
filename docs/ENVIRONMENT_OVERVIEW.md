# 环境清单

公司和家庭电脑均为 Windows 11，使用 Git、VS Code、Claude Code 和 Codex。工作区为 `D:\sre-ai-lab`。

| 节点 | CPU / 内存 | 系统 | 公网 IP | 内网 IP | 内网互通 |
| --- | --- | --- | --- | --- | --- |
| S1 | 4C / 4GB | CentOS 系列，版本待补充 | 待补充 | 待补充 | S2、S3 |
| S2 | 4C / 4GB | CentOS 系列，版本待补充 | 待补充 | 待补充 | S1、S3 |
| S3 | 4C / 4GB | CentOS 系列，版本待补充 | 待补充 | 待补充 | S1、S2 |
| S4 | 4C / 4GB | CentOS 系列，版本待补充 | 待补充 | 待补充 | 与 S1–S3 无互通内网 |

S4 与 S1、S2、S3 只能通过公网通信。S4 是否另有内网 IP 待补充，公网端口可达情况也待验证。四台均可通过 SSH 登录，登录信息由用户本地保管。

每台待盘点 SSH 用户、端口和私钥路径、磁盘容量与可用空间、内核与架构、网段、云安全组、防火墙、DNS 与时间同步。用[非敏感模板](../infrastructure/servers.example.yaml)记录。Agent 默认无 SSH 权限。
