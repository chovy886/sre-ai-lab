# AIOps 智能运维平台 项目状态

- 部署前环境基线盘点已完成；`AIOPS-001` 由 Agent2 执行指导，状态为 `DONE`。尚无项目实现或部署。
- 2026-12-03 已在[环境清单](../docs/ENVIRONMENT_OVERVIEW.md)区分最初四机快照与 S1–S3 统一镜像后的实测。用户确认新基线节点标识唯一、私网六向复测通过。
- 学习目标：Kubernetes 部署、调度、升级、排障与监控；以轻量测试服务为载体。节点角色与首个验收场景见[决策记录](DECISIONS.md)。
- `AIOPS-002` 已验收：2026-12-04 用户回传完整查询证据，六个包均未安装，现有软件源的候选与缺口已录入[项目环境](ENVIRONMENT.md)。
- `AIOPS-003` 已验收：S1–S3 安装 kubeadm/kubelet/kubectl `1.36.7` 与 containerd。运行时改自 `AppStream` 的 `containerd 1.7.29`（GitHub 静态包下载不稳定），后续再评估升级。
- `AIOPS-004` 已验收：S1 控制面 + S2/S3 worker，三台 `Ready`，Flannel/kube-proxy/CoreDNS 正常。
- `AIOPS-005` 已验收 / Agent2 / `DONE`：主机层监控 Node Exporter。2026-12-06 用户跳过部署前预检、直接执行阶段 B（`monitoring` 命名空间、node-exporter DaemonSet 与 headless Service，三台各一实例，hostNetwork，`9100`）并确认验证通过。结论依据用户确认，脱敏原始输出未归档。下一步可在集群层指标（kube-state-metrics、kubelet/cAdvisor）或接入 Prometheus 采集中选择，需新建任务并指定唯一 Owner。方案见[监控交接](handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` / Agent2 / `DONE`：Prometheus 采集主机指标。2026-12-07 用户执行阶段 B 并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`。期间处置两起运行故障：Prometheus 容器 hostPath 权限崩溃（[AIOPS-ISSUE-005](ISSUES.md)）与 S2 云安全组未放行内网 `9100`（[AIOPS-ISSUE-006](ISSUES.md)），诊断见[诊断历史](diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档。方案见[采集交接](handoffs/2026-12-07-AIOPS-006.md)。
- `AIOPS-007` / Agent2 / `DONE`：Grafana 展示主机层指标。2026-12-08 用户执行部署（Grafana 单副本在 node3、admin 密码由用户指定并用 `read -s` 写入 Secret、ConfigMap 声明式注册 Prometheus 数据源），并确认经 Grafana 数据源代理查询 `up` 返回 `HTTP 200`、四系列均为 `1`，链路 Grafana → Prometheus → node-exporter 打通。期间处置跨节点 Pod 网络故障：代理查询返回 `502`，Agent4 诊断为 S1–S3 云安全组未放行节点间 `8472/udp`（Flannel VXLAN 封装包被丢，跨节点 Pod 网络中断），见[AIOPS-ISSUE-007](ISSUES.md)与[诊断](diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md)。结案依据用户确认，脱敏原始输出未归档。主机层面板（CPU、内存、磁盘、网络、负载）留作下一阶段，见[展示交接](handoffs/2026-12-07-AIOPS-007.md)与[决策记录](DECISIONS.md)。
- `AIOPS-008` / Agent2 / `TODO`：Grafana 主机层面板（CPU、内存、磁盘、网络、负载），闭合 `PROJECT.md` 第 1 层"主机层指标用 Grafana 展示"。2026-12-08 Agent2 已登记任务并提供阶段 B 指导（数据源 uid 固定为 `prometheus`、文件式 provisioning 面板、`kubectl apply` 与 API 验收、回滚），用户尚未执行，任务保持 `TODO`。见[面板交接](handoffs/2026-12-08-AIOPS-008.md)与[决策记录](DECISIONS.md)。
- `AIOPS-009` / Agent2 / `TODO`：Grafana 浏览器手写 PromQL 练习面板。用户 2026-12-08 确定分两步：先跑通 `AIOPS-008` 的 YAML provisioning，再用浏览器面板编辑器手写 PromQL 手动建面板。provisioned 仪表盘为只读，练习面板另建独立仪表盘；手工面板存于 node3 `grafana.db`，需长期保留时导出 JSON 回灌 ConfigMap。待 `AIOPS-008` 验收后提供阶段指导。见[决策记录](DECISIONS.md)。
- S1–S3 同一 VPC，云侧子网/路由允许互通；六个私网方向 Ping 均为 3 发 3 收，TCP 22 均可建立连接，但不代表 SSH 身份验证成功。用户确认 S4 独立、不接入 S1–S3 私网，S3/S4 地址重复因网络隔离而正常，并确认云服务配置和安全策略符合要求。该安全策略结论依据用户确认，未对具体云规则进行独立审计。环境盘点问题已关闭，记录见[问题记录](ISSUES.md)。
