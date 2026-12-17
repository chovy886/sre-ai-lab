# 三台机器为什么有 11 个采集目标？

Prometheus 按配置定期向目标请求指标。`job` 是一组采集任务的名称，`instance` 通常标识具体地址。同一台机器可以提供多个指标接口。

| 采集任务 | 取到的数据 | 实验目标数 |
| --- | --- | ---: |
| prometheus | 采集器自身的运行情况 | 1 |
| node-exporter | 主机资源 | 3 |
| kube-state-metrics | 集群对象的状态 | 1 |
| kubelet | 三台节点的 kubelet 运行指标 | 3 |
| kubelet-cadvisor | 同三台节点的容器资源指标 | 3 |

`up` 是 Prometheus 为每个目标生成的指标。最近一次抓取成功为 1，失败为 0。在 Grafana Explore 用一次即时查询查看每组成功数。

```promql
sum by (job) (up)
```

对照表中五行看是否缺组或数量偏少。若某一组少了一个，展开该组的 `up` 看是目标报 0 还是缺少序列。实际指标内容用对应的业务查询确认。[采集验收](../../aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)

**复盘**　Prometheus 在 S3 读取挂载的配置文件。更新 ConfigMap 后，先等文件内容同步，再触发配置重载，最后看新目标和旧目标的结果。这样能区分配置已保存、进程已加载、采集已成功三个状态。
