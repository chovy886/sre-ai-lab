# 2026-12-13 AIOPS-010：独立部署 kube-state-metrics

- 项目与 Owner：[AIOps](../PROJECT.md)、[AIOPS-010](../TASKS.md)，Agent2。
- 阶段状态：`DONE`。2026-12-13 用户已在 S1 完成部署与全部验证。Pod `1/1 Running` 位于 node3、重启 `0`；headless Service 的 Endpoints 为 `10.244.1.7:8080`；镜像与 telemetry build info 均为 `v2.20.0`；日志过滤无 `forbidden`、`unauthorized`、`panic`、`fatal`、`oom` 或 `error`。RBAC 与直接对象指标也通过。父任务 `AIOPS-010` 仍为 `IN_PROGRESS`；用户随后决定暂缓阶段 4，因此本阶段完成不表示已接入 Prometheus。
- 分支与写入范围：`main`；本阶段新增本交接、[部署清单](../manifests/kube-state-metrics-v2.20.0.yaml)，并更新任务、项目、全局、问题与决策记录。
- 前置依据：现有 Prometheus 配置已备份至 S1 的 `/root/aiops/prometheus-config.before-010.yml`；三台节点 `Ready`，Prometheus 与 Grafana 正常运行。

## 1. 本轮目标与边界

在 `monitoring` 命名空间、node3 上单独部署 kube-state-metrics `v2.20.0`，验证它能够从 API Server 读取 Node、Pod、Deployment、StatefulSet 的对象状态。

本轮明确不做以下操作：

- 不修改 Prometheus ConfigMap，不重启 Prometheus；
- 不修改 `monitoring/default` 的权限；
- 不授予 Secret、ConfigMap、Service、RBAC、TokenReview 或 SubjectAccessReview 权限；
- 不使用 `nodes/proxy`、`services/proxy`，不配置 kubelet 或 cAdvisor 抓取；
- 不关闭 TLS 校验，不开放公网端口，不部署告警或 Grafana 面板；
- 不覆盖已有配置备份。

## 2. 版本与权限复核结论

### 2.1 版本

截至 2026-12-13，官方兼容矩阵为：

| kube-state-metrics | Kubernetes client-go |
| --- | --- |
| v2.19.0 | v1.35 |
| **v2.20.0** | **v1.36** |
| v2.21.0 | v1.37 |

集群为 Kubernetes `v1.36.7`，所以本阶段采用 `v2.20.0`。镜像为：

```text
registry.k8s.io/kube-state-metrics/kube-state-metrics:v2.20.0
```

镜像不在清单中写死专属加速前缀；kubelet 仍按现有 containerd 的 `registry.k8s.io` 映射拉取。专属前缀只保留在服务器配置中。

### 2.2 权限

本阶段使用专用 ServiceAccount `monitoring/kube-state-metrics`。ClusterRole 只允许对以下四类资源执行 `list/watch`：

- core/v1：`nodes`、`pods`
- apps/v1：`deployments`、`statefulsets`

这覆盖当前验收要求中的节点、Pod、Deployment、StatefulSet 和 Pod 容器重启指标。官方完整示例还允许多种资源并包含认证/授权审查接口；本阶段未启用对应资源，因此没有复制这些权限。

资源限制为 requests `50m CPU / 64Mi`、limits `200m CPU / 256Mi`。官方通用建议是 `0.1 CPU / 250Mi`；当前三节点均为 3.6 GiB，限制值留出突发余量，实际用量在验证时记录。

## 3. 操作机器与身份

全部命令在 S1 / node1 执行，使用可管理 `monitoring` 命名空间的账户。仅查看 Pod 和集群对象时需要相应 Kubernetes 权限；不需要 SSH 到 node2 或 node3。

## 4. 前置检查

在 S1 执行：

```bash
set -eu

kubectl get nodes -o wide
kubectl -n monitoring get pods -o wide
kubectl get node node3 --show-labels
kubectl get --raw='/readyz?verbose' | tail -20

test -s /root/aiops/prometheus-config.before-010.yml
wc -l -- /root/aiops/prometheus-config.before-010.yml
grep -nE '^[[:space:]]*-[[:space:]]*job_name:' \
  /root/aiops/prometheus-config.before-010.yml
```

继续条件：

- node1、node2、node3 均为 `Ready`；
- Prometheus、Grafana 和三台 node-exporter 均 `Running`；
- node3 具有 `kubernetes.io/hostname=node3` 标签；
- `readyz` 通过；
- 备份文件存在、非空并包含原有抓取任务。

确认没有同名对象或残留对象：

```bash
kubectl -n monitoring get deployment,service,pod \
  -l app.kubernetes.io/name=kube-state-metrics -o wide

kubectl get serviceaccount kube-state-metrics -n monitoring
kubectl get clusterrole,clusterrolebinding aiops-kube-state-metrics
```

预期前三类查询没有名为 `kube-state-metrics` 的工作负载；两条单资源查询应分别返回 `NotFound`。如果发现已有对象，停止并回传现状，不删除或覆盖。

## 5. 配置文件

清单已版本化到 [kube-state-metrics-v2.20.0.yaml](../manifests/kube-state-metrics-v2.20.0.yaml)。在 S1 创建目录后，把该文件的完整内容保存为：

```text
/root/aiops/kube-state-metrics-v2.20.0.yaml
```

权限建议：

```bash
chmod 0644 /root/aiops/kube-state-metrics-v2.20.0.yaml
```

清单会创建：

- `monitoring/kube-state-metrics` ServiceAccount；
- `aiops-kube-state-metrics` ClusterRole 和 ClusterRoleBinding；
- 单副本 Deployment，固定到 node3；
- 只暴露 `8080/tcp` 指标端口的 headless Service。

## 6. 实施步骤

### 6.1 本地校验

```bash
cd /root/aiops

kubectl apply --dry-run=server \
  -f kube-state-metrics-v2.20.0.yaml
```

通过标准：显示 ServiceAccount、ClusterRole、ClusterRoleBinding、Deployment 和 Service 已完成 server-side dry-run，没有语法、API 或权限错误。

### 6.2 应用清单

```bash
kubectl apply -f /root/aiops/kube-state-metrics-v2.20.0.yaml
kubectl -n monitoring rollout status \
  deploy/kube-state-metrics --timeout=180s
kubectl -n monitoring get pods,svc,endpoints \
  -l app.kubernetes.io/name=kube-state-metrics -o wide
```

预期结果：

- Deployment 为 `1/1`，Pod 在 node3 为 `Running` 且 Readiness 通过；
- Service 为 headless，Endpoints 指向该 Pod 的 `8080/tcp`；
- 无 ImagePullBackOff、CrashLoopBackOff、CreateContainerConfigError。

2026-12-13 用户实测通过：Deployment 成功滚动完成，Pod `1/1 Running`，重启 `0`，位于 node3；Endpoints 为 `10.244.1.7:8080`。`v1 Endpoints is deprecated` 仅为 Kubernetes 1.33+ 的提示，Service 选择器和 Endpoints 结果均正常。

## 7. 验证方法

### 7.1 RBAC 最小权限

```bash
sa='system:serviceaccount:monitoring:kube-state-metrics'

kubectl auth can-i list nodes --as="$sa"
kubectl auth can-i list pods --as="$sa"
kubectl auth can-i list deployments.apps --as="$sa"
kubectl auth can-i list statefulsets.apps --as="$sa"

kubectl auth can-i list secrets --as="$sa"
kubectl auth can-i list configmaps --as="$sa"
kubectl auth can-i get nodes/proxy --as="$sa"
kubectl auth can-i get services/proxy --as="$sa"
```

前四条预期均为 `yes`；后四条预期均为 `no`。如果任一敏感权限为 `yes`，停止并回传结果。

2026-12-13 用户实测符合预期。`nodes` 查询提示 `resource 'nodes' is not namespace scoped` 属于集群级资源的正常提示，不是权限失败。

### 7.2 Pod 与日志

```bash
pod="$(kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o jsonpath='{.items[0].metadata.name}')"

kubectl -n monitoring get pod "$pod" -o wide
kubectl -n monitoring describe pod "$pod" | tail -80
kubectl -n monitoring logs "$pod" --tail=200
```

应能看到启动与 list/watch 正常，不应持续出现 `forbidden`、`unauthorized`、`panic`，也不应因内存限制被 OOMKilled。

2026-12-13 用户实测：Pod `Running true 0 node3`；日志过滤后无匹配错误。

### 7.3 直接检查指标

在终端 A 保持 exposition 端口转发：

```bash
kubectl -n monitoring port-forward \
  --address 127.0.0.1 \
  svc/kube-state-metrics 18080:8080
```

在终端 B 执行。官方 kube-state-metrics 是精简镜像，容器内没有 `wget`（也可能没有 `sh`、`curl`、`awk`）；应通过 `port-forward` 从 S1 读取，不要在容器内 `exec`：

```bash
curl -fsS http://127.0.0.1:18080/metrics \
  -o /tmp/kube-state-metrics.metrics

awk '/^kube_node_info\{/ {n++} END {print "kube_node_info_series=" n+0}' \
  /tmp/kube-state-metrics.metrics
awk '/^kube_pod_info\{/ {n++} END {print "kube_pod_info_series=" n+0}' \
  /tmp/kube-state-metrics.metrics
awk '/^kube_deployment_spec_replicas\{/ {n++} END {print "deployment_series=" n+0}' \
  /tmp/kube-state-metrics.metrics
awk '/^kube_pod_container_status_restarts_total\{/ {n++} END {print "restart_series=" n+0}' \
  /tmp/kube-state-metrics.metrics
```

2026-12-13 用户回传：

```text
kube_node_info=3
kube_pod_info=18
deployment=4
restarts=18
```

通过标准：

- `kube_node_info_series=3`；
- `kube_pod_info_series` 大于 0；
- `deployment_series` 大于 0；
- `restart_series` 大于 0；
- 从 telemetry 端口确认 `kube_state_metrics_build_info` 的 `version="v2.20.0"`。

`kube_state_metrics_build_info` 是自身遥测指标，不在 exposition 端口 `8080/metrics`，而在默认的 `8081/metrics`。Service 只暴露 exposition 端口，因此改为端口转发 Pod 的 telemetry 端口：

```bash
pod="$(kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o jsonpath='{.items[0].metadata.name}')"

kubectl -n monitoring port-forward \
  --address 127.0.0.1 \
  pod/"$pod" 18081:8081

# 另开终端：
curl -fsS http://127.0.0.1:18081/metrics \
  -o /tmp/kube-state-metrics-telemetry.metrics

grep -m1 '^kube_state_metrics_build_info{' \
  /tmp/kube-state-metrics-telemetry.metrics
```

2026-12-13 用户实测 build info：

```text
kube_state_metrics_build_info{...client_go_version="v0.36.3",...version="v2.20.0"} 1
```

如果版本指标确实缺失，也可以只读查看镜像配置和实际容器镜像 ID：

```bash
kubectl -n monitoring get deployment kube-state-metrics \
  -o jsonpath='{.spec.template.spec.containers[0].image}{"\n"}'

pod="$(kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o jsonpath='{.items[0].metadata.name}')"

kubectl -n monitoring get pod "$pod" \
  -o jsonpath='{.status.containerStatuses[0].imageID}{" "}{.status.containerStatuses[0].ready}{"\n"}'
```

如果当前集群尚无 StatefulSet，不会出现 `kube_statefulset_*` 系列，这是“资源已启用但暂时无对象”，不是失败。

完成后在终端 A 按 `Ctrl+C` 停止端口转发。

## 8. 预期结果与本阶段不验收项

本阶段通过时，kube-state-metrics 已独立运行，专用身份权限符合预期，直接指标端点能返回 3 个节点、多种 Pod、现有 Deployment 和 Pod 容器重启指标。

本阶段尚不能证明：

- Prometheus 已抓取 kube-state-metrics；
- kubelet `/metrics` 与 `/metrics/cadvisor` 可用；
- 全局 Prometheus 查询能返回 `kube_node_info` 等指标；
- `AIOPS-010` 已整体完成。

这些必须依次进入阶段 4 和阶段 5。

## 9. 常见问题

| 症状 | 排查顺序 |
| --- | --- |
| `ImagePullBackOff` | 在 node3 用现有 CRI 配置只读执行 `crictl pull --hosts-dir /etc/containerd/certs.d registry.k8s.io/kube-state-metrics/kube-state-metrics:v2.20.0`；检查专线映射是否命中，不回传专属前缀 |
| Pod `Pending` | 检查 node3 污点、标签、CPU/内存余量及既有调度限制 |
| Readiness 失败 | 检查 Pod 事件与 `8081/readyz`；确认 telemetry 端口未被镜像或安全策略覆盖 |
| 日志持续 `forbidden` | 用 `kubectl auth can-i` 核对四类资源；不要通过扩大至 Secret 或 `cluster-admin` 解决 |
| 无指标但 Pod Ready | 检查 headless Service selector、Endpoints 与端口转发目标是否指向当前 Pod |
| `OOMKilled` | 先记录 `kubectl top pod`、事件与内存曲线；当前限制 `256Mi`，不要未经证据直接放宽 |

## 10. 回滚

触发条件：Pod 持续无法就绪、RBAC 检查发现额外权限，或 node3 出现明确资源压力。

```bash
kubectl delete -f /root/aiops/kube-state-metrics-v2.20.0.yaml \
  --ignore-not-found=true

kubectl get clusterrole,clusterrolebinding aiops-kube-state-metrics \
  --ignore-not-found
kubectl -n monitoring get pods,svc \
  -l app.kubernetes.io/name=kube-state-metrics
```

预期所有本阶段对象被删除，且主机监控不受影响。本阶段没有改 Prometheus，所以回滚无需恢复 ConfigMap 或重启 Prometheus。不得删除 `/root/aiops/prometheus-config.before-010.yml`。

## 11. 用户回传材料

请回传以下脱敏结果：

1. 前置检查中的节点、Pod、node3 标签和备份行数；
2. server-side dry-run 和 `rollout status` 结果；
3. Pod、Service、Endpoints 状态；
4. 八条 RBAC `can-i` 结果；
5. 过滤后的 Pod 日志与事件；
6. 四个指标 series 计数及 build version；
7. 如有异常，给出错误类别和已执行命令，不粘贴密码、Token、专属镜像前缀或完整集群对象清单。

## 12. 知识总结

kube-state-metrics 不直接读取 kubelet，而是通过 Kubernetes API 的 list/watch 获取对象快照，再把对象状态转换成 Prometheus 指标。最小权限的关键是把“资源范围”和“动作”同时收窄：本阶段只用专用 ServiceAccount 读取四类对象，因此即使工作负载被利用，也不能读取 Secret、修改对象或代理访问 kubelet。

node3 上的 kube-state-metrics 通过 ServiceAccount token 向 API Server 认证；Prometheus 暂未加入该链路。下一阶段才让 node3 上的 Prometheus 经集群内 Service 抓取 `8080/metrics`。kubelet/cAdvisor 是另一条认证链：Prometheus 必须访问每台节点的 `10250/tcp`，并同时满足认证、RBAC、网络与证书条件，不能与 kube-state-metrics 部署合并验收。
