# SRE 实验笔记

按遇到的问题选一篇。已有实验的结果引用对应任务，查询示例可以在 Grafana Explore 中选 Prometheus 数据源试读。先猜结果代表什么，再看实际数值。

| 想弄明白的问题 | 对应实验 |
| --- | --- |
| [01 容器为什么能启动却写不了文件？](01-linux-and-containerd.md) | Linux、containerd 与目录权限 |
| [02 谁决定 Pod 跑在哪台机器？](02-kubernetes-architecture.md) | 控制面、调度器、kubelet |
| [03 节点 Ready，为什么 Grafana 还会返回 502？](03-flannel-network.md) | Flannel 与跨节点 DNS |
| [04 本机指标可读，为什么 Prometheus 抓取超时？](04-node-exporter.md) | Node Exporter 和访问路径 |
| [05 三台机器为什么有 11 个采集目标？](05-prometheus.md) | Prometheus 的 job、目标和 up |
| [06 面板上的线从哪里来？](06-grafana.md) | Grafana 数据源与仪表盘 |
| [07 怎么从 CPU 的累计秒数算出百分比？](07-promql.md) | PromQL 的速率与聚合 |
| [08 如何知道应用还缺几个副本？](08-kube-state-metrics.md) | Kubernetes 对象状态 |
| [09 怎么找出内存用得多的 Pod？](09-kubelet-cadvisor.md) | kubelet 与 cAdvisor |
| [10 为什么换好证书还返回 401？](10-tls-and-certificates.md) | TLS、证书签发和地址校验 |
| [11 Prometheus 能读指标，还能做什么？](11-rbac-serviceaccount.md) | ServiceAccount 与 RBAC |

想复盘证书实验，按 09 → 10 → 11 阅读。想练习看图，按 05 → 06 → 07 阅读。历史命令以当时的环境为背景，具体操作以当前任务为准。
