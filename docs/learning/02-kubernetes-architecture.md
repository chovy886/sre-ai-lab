# 谁决定 Pod 跑在哪台机器？

Pod 是 Kubernetes 调度的一组容器。以 Prometheus 为例，从提交配置到看到进程有四步。

1. S1 上的 API Server 接收 Deployment，记录希望运行的副本数和 Pod 模板。
2. Deployment 控制器管理 ReplicaSet，后者按副本数创建 Pod。
3. 调度器筛选满足标签、资源等要求的节点，把 Pod 分配给其中一台。
4. 目标节点上的 kubelet 协调挂载和容器启动，向控制面报告状态。

本实验的 `nodeSelector` 指定 `kubernetes.io/hostname: node3`，这是为了让 Prometheus 持续使用 S3 上的本地数据。代价是 S3 离线后，即使 S2 空闲，新 Pod 也会受节点选择条件限制。[部署记录](../../aiops/handoffs/2026-12-07-AIOPS-006.md)

**复盘**　看到 `Pending` 先看 Pod 是否已分配节点。还没分配时看调度事件，已分配时看镜像拉取、挂载和容器启动事件。
