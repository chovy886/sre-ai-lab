# 全局状态

记录日期 2026-12-21。AIOps 的主机层、集群层指标采集与 Grafana 展示已完成；`AIOPS-010` 与 `AIOPS-011` 均已结案。用户确认 `AIOPS-SHOP-002`（S4 电商验收环境）已完成验收且应用能够正常启动，当前为 `REVIEW`，待确认临时入口已关闭与环境保留策略。

| 项目 | 当前任务 | Owner | 状态 |
| --- | --- | --- | --- |
| AIOps | [AIOPS-SHOP-ARCH-001](docs/COMMERCE_ARCHITECTURE.md) 交易与可观测性架构 | Agent3 | REVIEW |
| AIOps | [AIOPS-SHOP-003](aiops/handoffs/commerce-core-agent1.md) 买家与交易基础 | Agent1 | REVIEW |
| AIOps | [AIOPS-SHOP-004](aiops/handoffs/commerce-core-agent1.md) 订单、库存预留与模拟支付 | Agent1 | REVIEW |
| AIOps | [AIOPS-SHOP-001](aiops/TASKS.md) Java 电商商品模块首轮贯通 | Agent1 | REVIEW |
| AIOps | [AIOPS-SHOP-002](aiops/TASKS.md) S4 Docker Compose 验收环境 | Agent2 | REVIEW |
| CI/CD | [CICD-001](cicd/TASKS.md) 最小发布链路评审 | Agent3 | TODO |
| ELK | [ELK-001](elk/TASKS.md) 日志链路与资源评审 | Agent3 | TODO |

- `AIOPS-DOC-001` / Agent3 / `DONE`。已更新[实施指导](.ai/ROLE_OPS.md)、[当前交接](HANDOFF.md)和[实验笔记](docs/learning/README.md)，日常操作按目标集中验收。
- 用户已选定完整 Java 电商作为业务载体，先在本机打通运营上架、MySQL 持久化与商城商品展示，再扩展到交易和中间件。[电商建设方案](docs/COMMERCE_PLAN.md)
- `AIOPS-SHOP-001` / Agent1 / `REVIEW`：商品模块首轮贯通已交付，见[项目 README](applications/shop/README.md)（Spring Boot 3.5.16、Flyway、MySQL、Vue 3 商城与运营双入口、Compose）。本机实测后端 5 个测试全部通过、前端类型检查与构建通过；临时 MySQL 8.0.28 空库迁移、上架→商城展示→下架、后端与数据库重启后数据保留均验证通过；`vite preview` 双入口与 API 代理通过。前端绑定已参数化（`SHOP_HTTP_BIND_ADDRESS`，默认 `127.0.0.1`）。待用户在 S4 用 Docker Compose + 浏览器完成最终验收（Compose/Dockerfile 未实际构建，MySQL 8.4 镜像未运行）。见[交付交接](aiops/handoffs/2026-12-18-AIOPS-SHOP-001.md)。
- `AIOPS-SHOP-002` / Agent2 / `REVIEW`：2026-12-21 用户确认已完成 S4 Docker Compose 验收且应用能够正常启动。待确认临时 TCP `8088` 公网规则已删除、前端绑定恢复 `127.0.0.1`、容器保留或回滚及 S4 基线信息后结案；见[S4 交接](aiops/handoffs/2026-12-18-AIOPS-SHOP-002-s4-compose.md)。
- `AIOPS-SHOP-003` / Agent1 / `REVIEW`：2026-12-21 交付买家/管理员身份域隔离、地址版本控制、持久化购物车、SKU 库存与幂等调整流水、SKU 停用保留、V4 迁移，以及商城买家中心和后台库存界面。后端 9 个测试与前端生产构建通过；MySQL 8.0.28 旧 V3 升级保留 28 商品/60 SKU 的内容校验值和 27 张图片并生成 60 条零库存，空库 V1～V4 得到 8 分类/27 商品/59 SKU/59 库存；后端重启后地址、购物车、库存与请求号幂等结果保留。Compose 的 MySQL 8.4、S4 拉取和真实浏览器集中验收待用户执行；详见[开发交接](aiops/handoffs/commerce-core-agent1.md)。本轮未提交、未推送。
- `AIOPS-SHOP-004` / Agent1 / `REVIEW`：2026-12-21 交付报价与订单快照、库存预留、模拟支付、取消、超时补偿、顾客/运营订单页面及业务指标。后端 13 项测试 0 失败，前端生产构建通过；MySQL 8.0.28 完成 V4→V5 保真升级、购买支付、重启持久化、最后一件真实并发和支付/取消竞态。并发实测发现并修复创建报价先普通读库存、后加锁导致 MySQL 返回 500 的问题；修复后两个买家抢最后一件恰一方 `201`、另一方 `409 STOCK_INSUFFICIENT`，库存 `0/1`，取消后 `1/0`。S4 拉取、Compose MySQL 8.4 与真实浏览器集中验收待用户执行，故为 `REVIEW`；保留 003 与既有修改，本轮未提交、未推送。
- 2026-12-21，`AIOPS-SHOP-001` / Agent1 / `REVIEW`：应用侧新增 Flyway V3 演示目录和商品图片能力。当前种子为 8 个品类、27 个已上架商品、59 个启用规格；全部商品有中文描述、至少 2 个规格和本地 WebP 商品图。前端新增 27 张 900×900 图片（约 2.5 MB）、图文商城和后台图片编辑/缩略图；图片来源及仅作展示声明见 `applications/shop/frontend/public/images/products/CREDITS.md`。验证：H2 下 Maven 6 个测试通过，`npm run build` 通过，真实 MySQL 8.0.28 旧 V2 库升级 V3 成功并保留原商品，Vite 预览页面/图片/API 正常。浏览器视觉走查因 computer-use 被本机 Escape 中断尚未完成，Docker 实测仍待 S4；本次变更已按用户授权提交推送。
- `AIOPS-001` 环境基线盘点已完成：用户确认 S1–S3 同一 VPC且路由允许互通，S4 独立隔离且不接入其私网，并确认云服务配置和安全策略符合要求。云侧配置未做独立审计；详见[环境记录](docs/ENVIRONMENT_OVERVIEW.md)。当前无跨 Agent 交接。
- 用户确认四机统一 OpenCloudOS 9；S1–S3 重装后基线已复核，节点标识唯一、私网六向复测通过。
- `AIOPS-002` 已验收：S2 当前启用的软件源可见 `containerd 1.7.29` 和 `runc 1.3.3` 的 RPM，但无匹配的 `containerd.io`、`kubeadm`、`kubelet` 或 `kubectl`。后续安装见[基础软件安装记录](aiops/handoffs/2026-12-04-AIOPS-003.md)。
- `AIOPS-004` 已验收：S1–S3 组成集群并全部 `Ready`，核心组件 Running。
- `AIOPS-005` 已验收：2026-12-06 用户执行阶段 B，在 S1 部署 node-exporter（monitoring 命名空间、DaemonSet、headless Service，三台各一实例，hostNetwork，`9100`），并确认验证通过。结论依据用户确认结案，脱敏原始输出未归档；验收清单见[监控交接](aiops/handoffs/2026-12-04-AIOPS-005.md)。
- `AIOPS-006` 已验收：2026-12-07 用户执行阶段 B 完成（Prometheus 单副本落在 node3、静态抓取三台 `9100`），并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`。期间处置两起运行故障——Prometheus 容器 hostPath 权限崩溃（[AIOPS-ISSUE-005](aiops/ISSUES.md)）与 S2 云安全组未放行 `9100`（[AIOPS-ISSUE-006](aiops/ISSUES.md)）——诊断见[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档。方案见[采集交接](aiops/handoffs/2026-12-07-AIOPS-006.md)。
- `AIOPS-007` 已验收：2026-12-08 用户执行部署（Grafana 单副本落在 node3、admin 密码由用户指定并入 Secret 不入库、ConfigMap 声明式注册 Prometheus 数据源），并确认经 Grafana 数据源代理查询 `up` 返回 `HTTP 200`、四系列均为 `1`。期间处置跨节点 Pod 网络故障：代理查询返回 `502`，Agent4 诊断为 S1–S3 云安全组未放行节点间 `8472/udp`（Flannel VXLAN 封装包被丢），见[AIOPS-ISSUE-007](aiops/ISSUES.md)与[诊断历史](aiops/diagnostics/history/README.md)。结案依据用户确认，脱敏原始输出未归档；主机层面板留作下一阶段。方案见[展示交接](aiops/handoffs/2026-12-07-AIOPS-007.md)。
- `AIOPS-008` 已验收：2026-12-10 用户通过 SSH 隧道在浏览器访问 Grafana，确认「AIOps 主机概览」的 CPU、内存、磁盘、网络与负载五个面板均显示数据。主机层监控形成 Node Exporter → Prometheus → Grafana 的可视化闭环，`PROJECT.md` 第 1 层验收完成。验收依据用户现场确认，脱敏原始输出未归档。方案见[面板交接](aiops/handoffs/2026-12-08-AIOPS-008.md)。
- `AIOPS-009` 已验收：2026-12-10 用户在 Grafana 中另建可编辑仪表盘，按指导完成三个自写 PromQL 面板并确认图形正常显示；独立练习盘与只读的「AIOps 主机概览」并存。验收依据用户确认，手工盘 JSON 未导出归档。
- `AIOPS-010` 已验收 / Agent2 / `DONE`：集群层指标采集。阶段 3、4、5A、5B、6 全部通过。三台 kubelet 使用集群 CA 签发证书，SAN 含节点 IP，`kubelet-config` 模板已同步；Prometheus 使用专用 `monitoring/prometheus` ServiceAccount 与仅允许 `get nodes/metrics` 的最小 RBAC。11 个目标全部 `health=up`、`lastError` 为空；`up{job="kubelet"}`、`up{job="kubelet-cadvisor"}`、`up{job="node-exporter"}` 各三系列为 `1`；`container_memory_working_set_bytes` 与 `container_cpu_usage_seconds_total` 各返回 `69` 条；用户确认 Grafana「AIOps 主机概览」五个主机面板正常。见[Prometheus 接入交接](aiops/handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)、[kubelet TLS 复核交接](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)和[HANDOFF](HANDOFF.md)。
- `AIOPS-011` / Agent2 / `DONE`：Grafana 集群概览仪表盘。2026-12-18 用户回传验收通过：3 个节点 Ready、CPU/内存有曲线、工作负载正常、重启面板有数据、异常表无数据，原「AIOps 主机概览」五个面板正常。主机与集群对象/容器资源已形成 Grafana 展示闭环，`PROJECT.md` 第 2 层展示验收完成；验收依据用户浏览器确认，脱敏原始输出未归档。见[实施交接](aiops/handoffs/2026-12-17-AIOPS-011-cluster-dashboard.md)。
- 同步：2026-12-05 另一台电脑已提交并推送进展（`8cd15c1`）。2026-12-06 本机经用户授权 `git fetch`、`git pull --ff-only` 对齐，并推送 `90455bf`、`2142ec4`。2026-12-07 推送 `6140908`、`fad766b`、`eb663c5`、`86124aa`；期间 SSH 22 与 `ssh.github.com:443` 多次被连接重置（间歇性链路问题），重试后成功。2026-12-08 推送 `e1c2f91`（AIOPS-007 结案）、`05ef14a`（AIOPS-008 登记）、`7272d2f`（AIOPS-009 登记与两阶段计划）。2026-12-10 按用户验收更新 AIOPS-008 与 AIOPS-009 为 `DONE`，启动 AIOPS-010。2026-12-13 完成 kube-state-metrics 阶段 3 验收。2026-12-14 完成阶段 4 验收与阶段 5 只读复核。2026-12-15 完成三台 kubelet 服务端证书改造、TLS 验证与 kubelet-config 模板同步。2026-12-17 完成阶段 5B 和阶段 6：Prometheus 专用 ServiceAccount、最小 RBAC、kubelet/cAdvisor 抓取、11 目标与 Grafana 面板回归验收，`AIOPS-010` 结案。2026-12-18 同步 `5644e32`：`AIOPS-011` 结案记录、`AIOPS-SHOP-001` 商品模块交付并转 `REVIEW`、`AIOPS-SHOP-002` S4 验收方案登记为 `IN_PROGRESS`；当前尚无 S4 实际执行证据。
- 同步：2026-12-21 用户确认 `AIOPS-SHOP-002` 已完成 S4 Compose 验收且应用可正常启动，任务转为 `REVIEW`并待核对入口关闭与部署保留策略；`AIOPS-SHOP-003` 完成本地前后端、自动化与 MySQL 8.0.28 验证后转为 `REVIEW`。本轮按用户要求保留工作区既有修改，不提交、不推送，待用户验收后再统一处理 Git。
