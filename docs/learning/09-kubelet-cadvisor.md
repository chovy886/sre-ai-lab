# 哪个 Pod 的内存工作集最大？

Node Exporter 能告诉你 S3 整机的内存情况。要找到具体 Pod，还需要给每条内存样本附上命名空间、Pod 和容器名。每台节点的 kubelet 通过 `/metrics/cadvisor` 提供这些容器统计，Prometheus 将它们保存在 `kubelet-cadvisor` 任务下。

在 Grafana 的 Explore 选择 Prometheus 和即时查询（Instant），输入下面的表达式。结果以 MiB 表示，按数值降序排列就能找到工作集最大的 Pod。

```promql
sum by (namespace, pod) (
  container_memory_working_set_bytes{job="kubelet-cadvisor",pod!="",container!="",container!="POD"}
) / 1024 / 1024
```

- `working_set_bytes` 是容器内存工作集的字节数，可用于观察近期内存占用。
- 筛选条件保留有 Pod 和容器名的样本，排除名为 `POD` 的基础设施容器。
- `sum by` 把同一命名空间、同一个 Pod 内的容器相加。两个容器分别为 64 MiB 和 96 MiB 时，结果为 160 MiB。

**看到什么算成功**　表格有 Pod 名和内存数值即可。12 月 17 日记录的 69 是当时原始内存指标的序列数，过滤和聚合后结果行数会变化。空结果时先查 `up{job="kubelet-cadvisor"}`，目标正常再看原始样本是否带有所需标签。[采集验收](../../aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)

**复盘**　Prometheus 怎样确认指标来自正确的节点？[看证书实验](10-tls-and-certificates.md)。
