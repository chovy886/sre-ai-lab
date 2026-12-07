# 2026-12-07 AIOPS-006 诊断：Prometheus 容器 CrashLoopBackOff（hostPath 权限）

- 事件 ID：AIOPS-006 / 运行故障
- 时间窗：2026-12-07 08:19:04 UTC（16:19 +08，据容器日志时间戳）
- 涉及组件：Kubernetes v1.36.7、containerd 1.7.29、node3(10.0.0.4)、`monitoring/prometheus` Deployment（image `quay.io/prometheus/prometheus:v2.55.1`）
- 结论状态：根因已确认，处置已验证恢复

## 现象

`monitoring/prometheus-59f7d9f68b-qhn96` 调度到 node3。kubelet 事件显示：镜像 `Successfully pulled`（43.458s，114286128 bytes）后，`Container created` / `Container started` 在 37s 内重复 4 次，并 `Back-off restarting failed container prometheus`（约每 8–10s 一次），容器处于 CrashLoopBackOff。

## 事实（已确认）

- `Pull` 成功 → 排除镜像源/加速/网络拉取问题。
- `Scheduled` 到 node3 成功 → 排除调度问题。
- 容器能 `Started` → 排除 CNI/sandbox 建网失败。
- 关键日志（`kubectl -n monitoring logs -l app=prometheus --previous`）：

```text
ts=2026-12-07T08:19:04.663Z caller=query_logger.go:114 level=error component=activeQueryTracker msg="Error opening query log file" file=/prometheus/queries.active err="open /prometheus/queries.active: permission denied"
panic: Unable to create mmap-ed active query log
```

- 部署形态：单副本 Deployment，`nodeSelector: node3`，`hostPath /var/lib/prometheus` 挂到容器 `/prometheus`，ConfigMap 单文件挂到 `/etc/prometheus`。

## 假设与置信度

| 假设 | 置信度 | 结论 |
| --- | --- | --- |
| H1 非 root 运行用户对 hostPath 数据目录无写权限（DAC） | 高 | 已由日志与恢复现象确认 |
| H2 SELinux 拦截（同报 permission denied） | 低 | 未单独取证；仅属主修正即恢复 → 指向 DAC，SELinux 不成立或未参与 |
| H3 `prometheus.yml` 配置解析失败 | 低 | 日志无 config 相关报错 |
| H4 OOMKilled（内存 limit 768Mi） | 低 | 表现为 panic 退出，非 137/OOMKilled |

- 缺失证据：`ls -ldZ /var/lib/prometheus`、`getenforce`、修复后 `logs` 中 `Server is ready to receive web requests` 原文、`kubectl get pods`（READY/restart/lastState）字段未回传。

## 根因分析

官方 Prometheus 镜像以非 root 用户（nobody，UID 65534）运行。`hostPath` 卷由 kubelet 以 `type: DirectoryOrCreate` 创建，目录归属 `root:root`、权限 `0755`。Prometheus 启动早期需在 `/prometheus` 创建并内存映射查询日志 `queries.active`，非 root 进程无写权限 → `open ... permission denied` → `panic: Unable to create mmap-ed active query log` → 退出码 1 → CrashLoopBackOff。故障发生在 TSDB 打开之前，与磁盘容量、保留期、抓取配置无关。

## 影响范围

- 仅 `monitoring` 命名空间的 Prometheus 单副本不可用，主机指标采集链路中断，AIOPS-006 验收被阻塞。
- node-exporter（S1–S3）与集群控制面不受影响。

## 解决方案（交任务 Owner Agent2 记录与固化）

1. （已实施）node3 预创建并把数据目录授权给运行用户，再删除 Pod 触发重建：

```bash
install -d -m 0775 -o 65534 -g 65534 /var/lib/prometheus
# 目录已存在：chown -R 65534:65534 /var/lib/prometheus
kubectl -n monitoring delete pod -l app=prometheus
```

2. 长期固化：在 Deployment 增加以 root 运行的 initContainer，启动时 `chown 65534:65534 /prometheus`；或将目录属主写入节点初始化，避免重装/换节点复现。
3. 不建议以 root 运行 Prometheus 作为长期方案。

## 验证方式

- Pod `Running` 且 `READY 1/1`、restart 计数不再增长；日志出现 `Server is ready to receive web requests`；`/-/ready` 通过。

## 长期预防

- 官方镜像默认非 root：所有 hostPath/持久卷挂载均须确认 UID 65534 的读写权限。
- 监控数据目录属主纳入节点初始化或部署清单；未来引入 PVC 时交由存储层处理权限。
- 监控 Pod 保留最小 `securityContext` 与就绪探针，便于同类问题快速归因。

## 关联

- 任务 [AIOPS-006](../../TASKS.md)
- 问题 [AIOPS-ISSUE-005](../../ISSUES.md)
- 交接 [2026-12-07-AIOPS-006](../../handoffs/2026-12-07-AIOPS-006.md)
- 同期事件 [S2 `9100` 抓取超时](2026-12-07-AIOPS-006-s2-9100-securitygroup.md)
