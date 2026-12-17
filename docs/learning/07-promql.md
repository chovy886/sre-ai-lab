# 怎么从 CPU 的累计秒数算出百分比？

PromQL 是 Prometheus 的查询语言。Node Exporter 给每个 CPU 核心分别累计处于各个状态的秒数。`idle` 表示空闲，在最近 5 分钟内累计了 240 秒空闲时间，空闲比例就约为 240 ÷ 300 = 80%。

```promql
100 * (1 - avg by (instance) (
  rate(node_cpu_seconds_total{job="node-exporter",mode="idle"}[5m])
))
```

从内到外读这条表达式。

1. 花括号选出主机采集任务中每个核心的空闲计数器，`[5m]` 取过去 5 分钟样本。
2. `rate` 估算每秒增加多少空闲秒，也会处理计数器重置。
3. `avg by (instance)` 把同一台机器上的核心取平均。
4. 用 1 减去平均空闲比例，再乘 100 得到非空闲时间百分比。Grafana 单位选 Percent (0–100)。

**复盘**　四个核里只有一个核满载，另外三个完全空闲，整机约为 25%。想找具体忙的是哪个核，可以观察按核心保留的序列。[练习记录](../../aiops/handoffs/2026-12-10-AIOPS-009.md)
