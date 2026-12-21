# SRE AI Lab 当前交接

从[全局进度](GLOBAL_STATUS.md)和[项目任务表](aiops/TASKS.md)找到用户本次目标。`AIOPS-010` 与 `AIOPS-011` 均由 Agent2 验收为 `DONE`；当前 Agent2 活动任务为 `AIOPS-SHOP-002`（S4 电商验收环境，`IN_PROGRESS`）。

## 已验证的起点

- 仓库 2026-12-17 验收记录显示，S1 为控制面，S2、S3 为工作节点。Prometheus、Grafana 和 kube-state-metrics 位于 S3。S4 独立，跨公网接入需专项评审。
- Prometheus 采集 11 个目标，全部健康。自身和 kube-state-metrics 各 1 个，Node Exporter、kubelet、kubelet-cAdvisor 各 3 个。容器 CPU 和内存指标可查，Grafana 主机概览五个面板正常。[验收记录](aiops/PROJECT_STATE.md)
- 2026-12-18，`AIOPS-011` 已验收：Grafana「AIOps 集群概览」显示 3 个节点 Ready、CPU/内存曲线、工作负载与重启数据；异常表为空属当前状态正常，原主机概览五个面板无回归。[验收交接](aiops/handoffs/2026-12-17-AIOPS-011-cluster-dashboard.md)
- 三台 kubelet 的服务端证书均由集群 CA 签发，包含节点内网 IP。Prometheus 使用专用身份 `monitoring/prometheus`，仅获 `get nodes/metrics`。续期时逐份核对服务端证书申请，人工审批。[证书与权限记录](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)
- S1 的 `/root/aiops/prometheus-config.before-010.yml` 是变更前备份，保留原文件。将来修改时按当时生效的配置另存新快照。历史草案包含已弃用的权限和 TLS 设置，勿直接重放。

## 下一次交流

当前优先推进 `AIOPS-SHOP-002`：用户手动在空闲且独立的 S4 上安装 Docker、拉取已推送代码、准备本地 `.env` 并运行 Compose；验收浏览器不使用 SSH 隧道，而是只对访问者公网 IP `/32` 放行云安全组 TCP `8088` 后直连。Agent1 已完成应用侧参数化与文档更新，Agent2 按[S4 交接](aiops/handoffs/2026-12-18-AIOPS-SHOP-002-s4-compose.md)指导，用户执行并回传脱敏摘要。验收后先删除公网规则并恢复前端回环绑定，再决定保留或回滚容器。`AIOPS-011` 已结案；后续若继续告警建设，可另立任务设计 Node、Pod、Deployment 异常规则与 Alertmanager 链路，业务指标仍待电商部署后接入。开始前按[工作流](.ai/WORKFLOW.md)登记唯一 Owner 与写集；用户手动执行，回传脱敏摘要。

若用户选择学习集群面板，可以在 Grafana Explore 里从[按 Pod 看内存](docs/learning/09-kubelet-cadvisor.md)开始。扩展采集范围时再复核 S3 的内存和磁盘余量。

电商后端已确定采用 Java。`AIOPS-SHOP-001` / Agent1 / `REVIEW`：商品模块首轮贯通已交付至 [applications/shop/](applications/shop/README.md)（Spring Boot 3.5.16 + Flyway + MySQL、Vue 3 商城与运营双入口、Compose）。本机已通过后端 5 个测试、前端类型检查与构建、临时 MySQL 8.0.28 空库迁移及上架/展示/重启持久化验证。用户已确认改用空闲且独立的 S4 做 Docker Compose 验收，并选择云安全组受控直连：`AIOPS-SHOP-002` / Agent2 / `IN_PROGRESS`，完整步骤见 [S4 验收交接](aiops/handoffs/2026-12-18-AIOPS-SHOP-002-s4-compose.md)。Agent1 已完成应用侧 S4 适配（Dockerfile 国内构建源、Compose 内存上限与日志轮转）并新增 `SHOP_HTTP_BIND_ADDRESS` 参数：默认回环，只有 S4 本地 `.env` 临时设 `0.0.0.0`；MySQL 与后端始终不对外。应用与台账已随用户授权提交推送，待用户拉取并在 S4/安全组执行验收，通过后可结案；临时明文 HTTP 入口验收后必须关闭。Agent2 可在应用上线后接入 JVM、HTTP 与业务指标。[电商建设方案](docs/COMMERCE_PLAN.md)

2026-12-21 演示目录追加：V3 将商城扩充为 8 个品类、27 个已上架商品、59 个启用规格，商品均有中文描述和本地 WebP 图片；后台可编辑可选图片，商城改为图文首页。Maven 6 个测试、前端生产构建、MySQL 8.0.28 V2→V3 升级和 Vite 预览静态/API 链路通过；computer-use 浏览器截图被 Escape 中断，未完成像素级视觉与移动端检查。本次变更已按用户授权提交推送；S4 拉取后应包含新增 V3 与 `frontend/public/images/products/`，并在本地 `.env` 配置前端绑定后启动 Compose。
