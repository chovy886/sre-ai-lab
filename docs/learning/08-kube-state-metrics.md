# 如何知道应用还缺几个副本？

Deployment 声明应用希望运行多少份，Kubernetes 会持续更新当前可用份数。kube-state-metrics（KSM）从 API Server 获取这些对象，把字段转换成 Prometheus 可以采集的指标。

```promql
kube_deployment_spec_replicas{job="kube-state-metrics"}
  - kube_deployment_status_replicas_available{job="kube-state-metrics"}
```

前者代表期望副本数，后者代表可用副本数。期望 3、可用 2，结果为 1。发布过程中可能短暂出现缺口，也可能因为新旧副本同时可用而得到负值。持续为正时，检查该 Deployment 的发布进度和 Pod 就绪情况。

**复盘**　实验中的 KSM 只读取 Node、Pod、Deployment、StatefulSet 四类对象。`list` 获取一份现状，`watch` 持续接收变化。若集群没有 StatefulSet，对应查询会为空。要判断采集是否健康，可结合 KSM 的 `up` 和已知存在的对象一起看。[KSM 清单](../../aiops/manifests/kube-state-metrics-v2.20.0.yaml)
