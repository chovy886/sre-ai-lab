# 电商部署前第二轮复核

Agent3 · AIOPS-SHOP-ARCH-001 · REVIEW · main 基线 37c78f0。静态评审结论为有条件通过部署准备。交易与售后已有 S4 验收记录，006 已有应用端点和短时脚本证据。[原始交付](../handoffs/commerce-core-agent1.md)

## Agent1 接手 AIOPS-SHOP-006-R

在 applications/shop/ 内完成以下改动。优先做前四项，复用原测试和演示数据，最后汇总一次测试结果。领取时在任务表记录分支与写集。原 006 按端点、构建、短时脚本和静态配置证据独立复核。

| 风险 | 代码依据与改动 | 复验 |
| --- | --- | --- |
| 高 · 业务就绪 | application.yml 已开 probes。readiness 明确包含 db，liveness 只反映进程状态。业务端口提供探针路径并限制外部路由 | 隔离测试库断连时就绪失败、存活正常、9091 可采集，恢复后就绪自动恢复 |
| 中 · 过期事件漏计 | OrderApplicationService.pay 两处过期拒绝随后抛异常，ShopBusinessMetrics 使用 afterCommit。将 expired 按每次明确拒绝计数，成功和失败支付流水按提交计数 | 覆盖已过期未扫描和已自动取消两种 409，每次增加一次 expired，成功数及库存符合预期 |
| 中 · 快照混用 | ShopBusinessMetrics.refreshGauges 在第二次查询前写入订单数。使用同一一致性读事务加载全部值，成功后一并替换不可变快照和时间戳 | 模拟第二条查询失败，所有值与时间保持上次成功结果，恢复后一起推进 |
| 中 · 购买误报 | loadtest/purchase.js 仅校验 HTTP 200。核对 result=SUCCESS、order.status=PAID、订单 ID 及 amountCents 与报价一致 | 200 携带失败结果、错单、金额异常均计入 simulation_flow_failed，正常流程只消耗预期库存 |
| 中 · 库存占用积压 | OrderExpiryService 每轮最多处理 50 单。增加过期待支付数、扫描最后成功时间和失败数，低频分批核对 reserved 与有效预留合计 | 构造逾期与库存偏差样例，覆盖空批、部分失败、补偿和恢复。仅在完整扫描成功后更新时间 |

交接给 007-K 时附实际指标样本、探针路径与测试摘要。支付成功率分母沿用 success + failed，expired 单列。标签限定为枚举，订单与 SKU 标识只进脱敏日志。监控端点读取缓存快照，对账由后台定时执行。

## 部署条件

高风险项由 Agent2 在 007-A/B 核实 S2 单点存储、独立备份与恢复，007-C/D 验证业务与管理流量隔离。Agent1 在 007-K 配齐探测和数据库采集，Agent2 在 007-E/F 验证仪表盘及告警。验收方法见[部署交接](../handoffs/shop-s2.md)。
