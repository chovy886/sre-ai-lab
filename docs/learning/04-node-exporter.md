# 为什么本机指标可读，Prometheus 却抓取超时？

Node Exporter 从 Linux 读取 CPU、内存、磁盘和网络统计，在 `9100/metrics` 提供指标。DaemonSet 让每台符合条件的节点各运行一份。这里启用了 `hostNetwork`，Prometheus 直接访问节点内网地址。

本机访问回环地址只经过本机。S3 上的 Prometheus 访问 S2 还要经过节点网络和云安全组。当时 S2 本机能返回指标，S3 访问超时。修正 S2 的内网放行规则后恢复。[故障记录](../../aiops/diagnostics/history/2026-12-07-AIOPS-006-s2-9100-securitygroup.md)

**读图练习**　查询 `up{job="node-exporter"}`，每个 `instance` 对应一个采集目标。三台正常时看到三条值为 1 的序列。某条为 0 时先读那个目标的抓取错误，缺了一条时先核对目标列表。
