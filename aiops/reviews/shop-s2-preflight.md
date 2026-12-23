# 商城应用整改与 S2 部署前复核

Agent3 · AIOPS-SHOP-ARCH-001 · main 基线 `a8a5e5a`，同时采用工作区内的 [007-A 现场记录](../handoffs/shop-s2.md) 和 [006-R / 007-K 交付证据](../handoffs/shop-006r-007k.md)。

**结论为有条件通过部署准备。** 006-R 退回 Agent1 修订过期计数。007-A 的机器盘点通过，下一步确定镜像交付路径。007-K 可并行修订。当前清单仍含占位镜像与节点，007-B 的恢复验收随独立备份方案暂缓。

## 复核结果

本地离线复跑 Maven 测试 27 项、Node 支付契约测试 7 项、promtool 原有 6 组规则用例全部通过。首轮 JUnit 清理系统临时目录遇到权限错误，指定后端 target 为测试临时目录后全量通过。Kustomize 渲染 21 个资源。数据库故障测试使用 H2 数据源代理。真实 MySQL 8.4、Kubernetes 摘流、存储恢复、业务流量与通知分别在 B 至 F 取证。

应用已做到过期拒绝立即计数、支付结果提交后计数、快照完整发布、分批库存对账、k6 校验订单和金额。探针使用管理端口 9091，H2 断连时就绪 503、存活 200，恢复后就绪 200。业务监听与用户路径由 C 的交易和 F 的入口探测补验。

| 等级与归属 | 复现与影响 | 修订及复验 |
| --- | --- | --- |
| 中 · Agent1 006-R | 定时关单同时增加过期取消和过期支付。现有测试期望两次支付拒绝加一次扫描共计 3 次。即使买家从未付款，也会记录一次支付尝试。支付成功率分母已限定为 success 和 failed。 | 定时关单仅计取消。测试无付款自动关单时支付过期增量 0，取消增量 1。两次明确拒绝夹一次自动关单时分别为 2 和 1。重跑订单及库存测试。[关单逻辑](../../applications/shop/backend/src/main/java/com/sreai/shop/order/service/OrderExpiryTransactionService.java) · [现有断言](../../applications/shop/backend/src/test/java/com/sreai/shop/OrderFlowIntegrationTest.java) |
| 高 · Agent1 007-K | 抓取与规则采用 `mysql-exporter`，Grafana 有 10 条查询筛选 `job="mysql"`。按候选接线后这些查询取不到该目标。 | 统一为 `mysql-exporter`，对照抓取 job 校验面板选择器，D/E 实查连接数、mysql_up 和慢查询。[采集](../manifests/shop/prometheus-shop-scrape.yaml) · [面板](../manifests/shop/grafana-shop-dashboards.patch.yaml) |
| 高 · Agent1 007-K | 当探测 job 的 up=0 且 probe_success 消失时，up 序列仍存在，现有业务探测失败及目标缺失规则都可能静默。 | 分别覆盖采集失败、目标消失、返回结果缺失、业务探测失败与恢复，避免同一故障重复通知。[告警](../manifests/shop/prometheus-shop-alerts.yaml) |
| 中 · Agent1 007-K | 对账时间初值为 0，首轮延迟 300 秒。重启后时间差立即超过 900 秒，现有持续 2 分钟条件可在首次对账前触发。 | 区分首次等待、首次长时间未成功和已成功后停滞。测试正常启动、一直为 0、已发布后超时和恢复。[对账调度](../../applications/shop/backend/src/main/java/com/sreai/shop/order/service/InventoryReconciliationService.java) |
| 高 · Agent1 007-K，Agent2 007-B | Exporter 与数据库同 Pod，Exporter readiness 访问 /metrics。采集容器失去就绪可能连带影响 MySQL Service 可用端点。 | 首选独立 Exporter 工作负载，配套调整访问路径和授权。验收采集器异常期间数据库仍可读写，监控单独告警。[MySQL 清单](../manifests/shop/shop/mysql.yaml) |

额外使用 promtool 对原规则做两组临时模拟，结果描述当前行为。后续回归用例应断言修复后的预期。

- 三个 job 持续存在，应用和 MySQL 的 up=1，探测 up=0，缺少 probe_success。第 5 分钟查看 ShopBusinessProbeFailed 和 ShopMonitoringSeriesMissing，触发数为 0。
- 每分钟采样，对账时间前 20 分钟正常推进，第 20～24 分钟重置为 0，第 25 分钟恢复。ShopInventoryReconciliationStale 在第 23 分钟触发，第 26 分钟恢复。

## 007-A 与 007-K 的下一步

S2 快照可用内存约 2.83 GiB、根盘可用约 55 GiB。候选商城 requests 加既有申请合计 690m、1144Mi。认可 node2 单副本、10Gi 静态 local PV 和 `/var/lib/sre-shop/mysql` 首轮预算。S3 可用约 2.66 GiB，S4 可串行构建。峰值留给 E 验证。

1. Agent2 复用现场快照，按[范围决定](../DECISIONS.md)将 Harbor 留到 CI/CD，正式域名和独立备份暂缓。首轮建议评估 S4 串行构建、用户通过受控渠道转交镜像归档、按需在 S2/S3 导入的路径。记录提交、平台、归档校验值与镜像摘要，核对目标节点运行时可见的引用及回滚版本。该路径为候选，待用户选择和实测。
2. 现有 Flannel 盘点缺少策略执行组件，Agent2 需明确有效的隔离方式，跟进 [ISSUE-011](../ISSUES.md) 并在接入业务前验证管理路径和 Prometheus 生命周期控制。
3. Agent1 用已确认参数校准清单。K 交付以可渲染、接口一致、镜像来源可追溯、按阶段可执行和回滚说明为准。B 至 G 的现场结果由 Agent2 分阶段记录，避免 K 与 B 互相等待。
4. 恢复 B 时用隔离样例数据和新卷，写清建库迁移及样例来源。核对节点标签、卷目录与权限、数据库镜像 digest、隔离及备份目标。C 交易验收后补核订单、退款与库存备份恢复。正式入口 TLS 待域名确定后验证。
