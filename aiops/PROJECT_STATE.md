# AIOps 智能运维平台 项目状态

- 部署前环境基线盘点已完成；`AIOPS-001` 由 Agent2 执行指导，状态为 `DONE`。尚无项目实现或部署。
- 2026-12-03 已在[环境清单](../docs/ENVIRONMENT_OVERVIEW.md)区分最初四机快照与 S1–S3 统一镜像后的实测。用户确认新基线节点标识唯一、私网六向复测通过。
- 学习目标：Kubernetes 部署、调度、升级、排障与监控；以轻量测试服务为载体。节点角色与首个验收场景见[决策记录](DECISIONS.md)。
- `AIOPS-002` 已验收：2026-12-04 用户回传完整查询证据，六个包均未安装，现有软件源的候选与缺口已录入[项目环境](ENVIRONMENT.md)。
- `AIOPS-003` 已验收：S1–S3 安装 kubeadm/kubelet/kubectl `1.36.7` 与 containerd。运行时改自 `AppStream` 的 `containerd 1.7.29`（GitHub 静态包下载不稳定），后续再评估升级。
- `AIOPS-004` 已验收：S1 控制面 + S2/S3 worker，三台 `Ready`，Flannel/kube-proxy/CoreDNS 正常。
- `AIOPS-005` 已验收 / Agent2 / `DONE`：主机层监控 Node Exporter。2026-12-06 用户跳过部署前预检、直接执行阶段 B（`monitoring` 命名空间、node-exporter DaemonSet 与 headless Service，三台各一实例，hostNetwork，`9100`）并确认验证通过。结论依据用户确认，脱敏原始输出未归档。下一步可在集群层指标（kube-state-metrics、kubelet/cAdvisor）或接入 Prometheus 采集中选择，需新建任务并指定唯一 Owner。方案见[监控交接](handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` / Agent2 / `IN_PROGRESS`：Prometheus 采集主机指标。2026-12-07 用户选择先打通采集链路；Agent2 已给出阶段 B 指导（Prometheus 单副本 Deployment 落在 node3、hostPath 数据目录 `/var/lib/prometheus`、ConfigMap 静态抓取三个 node-exporter 目标、ClusterIP Service 与 `port-forward` 验收方式），并记录[部署形态决策](DECISIONS.md)。待用户回传执行与验证结果，未验收前不标记 `DONE`。方案见[采集交接](handoffs/2026-12-07-AIOPS-006.md)。
- S1–S3 同一 VPC，云侧子网/路由允许互通；六个私网方向 Ping 均为 3 发 3 收，TCP 22 均可建立连接，但不代表 SSH 身份验证成功。用户确认 S4 独立、不接入 S1–S3 私网，S3/S4 地址重复因网络隔离而正常，并确认云服务配置和安全策略符合要求。该安全策略结论依据用户确认，未对具体云规则进行独立审计。环境盘点问题已关闭，记录见[问题记录](ISSUES.md)。
