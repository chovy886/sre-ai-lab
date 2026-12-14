# 2026-12-13 AIOPS-010：将 kube-state-metrics 接入 Prometheus

- 项目与 Owner：[AIOps](../PROJECT.md)、[AIOPS-010](../TASKS.md)，Agent2。
- 当前状态：2026-12-14 阶段 4 已验收为 `DONE`。候选配置保留原有两个任务、只追加 `kube-state-metrics`，`promtool check config` 通过；ConfigMap 已更新，`/-/reload` 完成且 Prometheus 未重建。新增目标 `up=1`；三台 node-exporter 和 Prometheus 自抓全部 `up`、`lastError` 为空；Prometheus 为 `Running`、`ready=true`、`restartCount=0`。用户回传对象查询均 `status=success`：`count(kube_node_info)=3`、`count(kube_pod_info)=18`、`count(kube_deployment_spec_replicas)=4`、`count(kube_pod_container_status_restarts_total)=18`，`up{job="node-exporter"}` 三系列均为 `1`。父任务保持 `IN_PROGRESS`，下一步为 kubelet/cAdvisor。
- 前置：阶段 3 已通过。kube-state-metrics `v2.20.0` 在 node3 为 `1/1 Running`，Endpoints 为 `10.244.1.7:8080`，直接指标已返回 3 个节点、18 个 Pod、4 个 Deployment 和 18 个容器重启系列。

## 1. 实施目标

在现有 Prometheus 中只追加 `kube-state-metrics` 一个抓取任务，验证：

- 新目标 `health=up`；
- Prometheus 已能查询 kube-state-metrics 的对象指标；
- 原有 node-exporter 与 Prometheus 自身抓取继续正常；
- 不引入 kubelet/cAdvisor、RBAC 扩权或 TLS 例外。

## 2. 操作机器

在 S1 / node1 执行，使用可管理 `monitoring` 命名空间的账户。所有访问限于集群内部，`9090` 只做本机端口转发，不开放公网。

## 3. 前置检查

以下基线检查按“双视角”组织：先快速查看关键状态，再查看完整对象；变更前必须全部通过。

### 3.1 节点、工作负载与 Endpoints 快速判据

```bash
kubectl get nodes -o custom-columns='NODE:.metadata.name,READY:.status.conditions[?(@.type=="Ready")].status,VERSION:.status.nodeInfo.kubeletVersion'

kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o custom-columns='NAME:.metadata.name,READY:.status.containerStatuses[0].ready,RESTARTS:.status.containerStatuses[0].restartCount,PHASE:.status.phase,NODE:.spec.nodeName'

kubectl -n monitoring get deploy prometheus \
  -o custom-columns='NAME:.metadata.name,DESIRED:.spec.replicas,READY:.status.readyReplicas,AVAILABLE:.status.availableReplicas'

kubectl -n monitoring get endpoints kube-state-metrics \
  -o wide
```

判读要求：

- 三节点 `READY=True`；
- kube-state-metrics 的 `READY=true`、`PHASE=Running`，重启次数不应持续增加；
- Prometheus 的 `DESIRED`、`READY`、`AVAILABLE` 应为 `1`；
- Endpoints 必须指向当前 Pod IP 的 `8080/tcp`。

### 3.2 完整对象与事件

先获取资源名称，再查看完整 YAML 与 Describe：

```bash
ksm_pod="$(kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o jsonpath='{.items[0].metadata.name}')"

prom_pod="$(kubectl -n monitoring get pod \
  -l app=prometheus -o jsonpath='{.items[0].metadata.name}')"

printf 'ksm_pod=%s\nprom_pod=%s\n' "$ksm_pod" "$prom_pod"

kubectl -n monitoring get pod "$ksm_pod" -o yaml \
  > /tmp/kube-state-metrics-pod.before-stage4.yaml
kubectl -n monitoring describe pod "$ksm_pod" \
  > /tmp/kube-state-metrics-pod.before-stage4.describe.txt

kubectl -n monitoring get pod "$prom_pod" -o yaml \
  > /tmp/prometheus-pod.before-stage4.yaml
kubectl -n monitoring describe pod "$prom_pod" \
  > /tmp/prometheus-pod.before-stage4.describe.txt
```

查看完整文件时，重点自行核对：

- `metadata.namespace` 与对象名称是否符合预期；
- `spec.nodeName` 是否为 node3，`spec.serviceAccountName` 是否分别为 kube-state-metrics 和 default；
- `status.phase` 为 `Running`，`status.conditions` 中 `Ready=True`；
- `status.containerStatuses[0].ready=true`，`restartCount` 是否稳定；
- image/imageID、资源限制、端口和挂载是否与已部署清单一致；
- `describe` 的 Events 是否有重复 OOMKilled、Unhealthy、FailedMount、ImagePullBackOff 等事件。

完整 YAML 用来观察结构和实际运行字段，但配置语法仍需 `promtool` 校验。

### 3.3 当前 Prometheus 配置的快速观察

```bash
configmap_uid="$(kubectl -n monitoring get configmap prometheus-config -o jsonpath='{.metadata.uid}')"
job_names="$(kubectl -n monitoring get configmap prometheus-config \
  -o jsonpath='{.data.prometheus\.yml}' \
  | awk '/^[[:space:]]*-[[:space:]]*job_name:/ {print $2}' \
  | paste -sd, -)"

printf 'configmap_uid=%s\njob_names=%s\n' "$configmap_uid" "$job_names"

kubectl -n monitoring get configmap prometheus-config \
  -o jsonpath='{.data.prometheus\.yml}'; echo
```

判读要求：

- `job_names` 必须至少包含现有抓取任务；阶段 4 前不应包含 `kube-state-metrics`；
- `configmap_uid` 用于确认后续补丁是否作用于同一 ConfigMap；
- 如果已经出现 `kube-state-metrics`，停止并回传现状，不重复追加。

### 3.4 现有抓取目标的快速基线

在终端 A 保持端口转发：

```bash
kubectl -n monitoring port-forward \
  --address 127.0.0.1 \
  svc/prometheus 9091:9090
```

在终端 B 执行：

```bash
curl -fsS http://127.0.0.1:9091/-/healthy; echo

curl -fsS http://127.0.0.1:9091/api/v1/targets \
  > /tmp/prometheus-targets.before-stage4.json

python3 - <<'PY'
import json

data = json.load(open("/tmp/prometheus-targets.before-stage4.json"))
for target in sorted(
    data["data"]["activeTargets"], key=lambda item: item["labels"]["job"]
):
    print(
        target["labels"]["job"],
        target["scrapeUrl"],
        target["health"],
        repr(target["lastError"]),
    )
PY

curl -fsSG http://127.0.0.1:9091/api/v1/query \
  --data-urlencode 'query=up{job="node-exporter"}'
```

判读要求：

- `/-/healthy` 返回 `Prometheus Server is Healthy.`；
- `node-exporter` 三目标为 `health=up` 且 `lastError` 为空；
- `prometheus` 自抓目标为 `health=up`；
- `up{job="node-exporter"}` 返回三系列且值均为 `1`；
- 此时不应出现 `kube-state-metrics` 目标。

### 3.5 完整配置与目标详情

完整保存原始对象与目标详情，供本人逐项观察：

```bash
kubectl -n monitoring get configmap prometheus-config -o yaml \
  > /tmp/prometheus-config.before-stage4.yaml

kubectl -n monitoring get deploy prometheus -o yaml \
  > /tmp/prometheus-deployment.before-stage4.yaml

kubectl -n monitoring get svc prometheus -o yaml \
  > /tmp/prometheus-service.before-stage4.yaml

python3 -m json.tool \
  /tmp/prometheus-targets.before-stage4.json \
  > /tmp/prometheus-targets.before-stage4.pretty.json
```

查看完整配置时，重点解释：

- `data.prometheus.yml` 的缩进、`global` 与 `scrape_configs` 结构；
- 已有 job 的 `static_configs`、目标地址和 labels；
- Prometheus Deployment 的 ConfigMap 挂载路径 `/etc/prometheus` 与 `--config.file` 是否一致；
- 目标 JSON 中 `labels.job`、`scrapeUrl`、`health`、`lastError`、`lastScrape` 的对应关系；
- 为什么修改 ConfigMap 后需加载进程，以及回滚时应恢复 ConfigMap 而非历史数据。

2026-12-14 用户确认阶段 4 基线正常，可以继续生成候选配置。用户已核对候选配置顶层结构和尾部、确认只有原两个任务，随后追加目标地址 `kube-state-metrics.monitoring.svc.cluster.local:8080`。`diff` 显示仅新增一个 `layer=cluster` 的 `kube-state-metrics` 任务；Prometheus Pod 内 `promtool check config` 返回 `SUCCESS`，容器临时文件已删除。

```bash
set -eu

kubectl get nodes -o wide
kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o wide
kubectl -n monitoring get endpoints kube-state-metrics -o wide
kubectl -n monitoring rollout status deploy/prometheus --timeout=60s

test -s /root/aiops/prometheus-config.before-010.yml
wc -l -- /root/aiops/prometheus-config.before-010.yml
grep -nE '^[[:space:]]*-[[:space:]]*job_name:' \
  /root/aiops/prometheus-config.before-010.yml
```

继续条件：三台节点 `Ready`；kube-state-metrics 为 `1/1 Running` 且有 Endpoints；Prometheus 正常；备份文件存在。不要覆盖既有备份。

## 4. 保留当前配置并生成候选配置

先立即保存修改前的完整 ConfigMap 快照。该文件与阶段 1 的备份用途不同：本文件包含 ConfigMap 元数据和当前实际状态，用于阶段 4 精确回滚：

```bash
install -d -m 0755 /root/aiops

kubectl -n monitoring get configmap prometheus-config \
  -o yaml > /root/aiops/prometheus-config.before-ksm.configmap.yaml

test -s /root/aiops/prometheus-config.before-ksm.configmap.yaml
```

从 ConfigMap 的实际 `prometheus.yml` 展开当前内容：

```bash
python3 - <<'PY'
import pathlib
import subprocess

cm = subprocess.check_output([
    "kubectl", "-n", "monitoring", "get", "configmap",
    "prometheus-config", "-o", "jsonpath={.data.prometheus\\.yml}"
], text=True)

path = pathlib.Path("/root/aiops/prometheus-config.after-ksm.yml")
path.write_text(cm + ("" if cm.endswith("\n") else "\n"), encoding="utf-8")
print(path, path.stat().st_size)
PY
```

如果 S1 没有 `python3`，停止并告知，不要手工凭旧草案重写配置。

查看当前配置的顶层结构和尾部，确认 `scrape_configs` 的列表缩进，并确认文件末尾仍位于该任务列表中：

```bash
grep -nE '^[A-Za-z_][A-Za-z0-9_]*:' \
  /root/aiops/prometheus-config.after-ksm.yml
tail -40 /root/aiops/prometheus-config.after-ksm.yml
grep -nE '^[[:space:]]*-[[:space:]]*job_name:' \
  /root/aiops/prometheus-config.after-ksm.yml
```

## 5. 只追加一个抓取任务

下面使用 `prometheus.yml` 已有的 `scrape_configs`，追加在文件末尾：

```yaml
  - job_name: kube-state-metrics
    static_configs:
      - targets:
          - kube-state-metrics.monitoring.svc.cluster.local:8080
        labels:
          layer: cluster
```

实际追加命令：

```bash
cat >> /root/aiops/prometheus-config.after-ksm.yml <<'YAML'

  - job_name: kube-state-metrics
    static_configs:
      - targets:
          - kube-state-metrics.monitoring.svc.cluster.local:8080
        labels:
          layer: cluster
YAML
```

> 追加片段已经带两个空格缩进，适用于 `scrape_configs:` 下的列表项。直接追加前必须查看 `tail -40` 的结果，确认 YAML 没有在文件末尾结束 `scrape_configs` 或改用其他结构。

如果顶层结构显示 `scrape_configs` 之后还有其他配置段，停止并回传结构；不得把任务机械追加到文件末尾。

对比配置变化：

```bash
diff -u \
  <(kubectl -n monitoring get configmap prometheus-config \
      -o jsonpath='{.data.prometheus\.yml}'; echo) \
  /root/aiops/prometheus-config.after-ksm.yml || true
```

预期差异只增加上面 `kube-state-metrics` 任务；原有 `node-exporter` 和 `prometheus` 任务必须原样保留。

## 6. 配置语法校验

优先使用 Prometheus 自带的 `promtool`。先把候选配置复制到运行容器的临时路径，校验后立即删除：

```bash
prom_pod="$(kubectl -n monitoring get pod \
  -l app=prometheus -o jsonpath='{.items[0].metadata.name}')"

test -n "$prom_pod"

kubectl -n monitoring cp \
  /root/aiops/prometheus-config.after-ksm.yml \
  "$prom_pod":/tmp/prometheus-candidate.yml

kubectl -n monitoring exec "$prom_pod" -- \
  promtool check config /tmp/prometheus-candidate.yml

kubectl -n monitoring exec "$prom_pod" -- \
  rm -f /tmp/prometheus-candidate.yml
```

通过标准：`SUCCESS: ... config is valid`。

如果 `kubectl cp`、`rm` 或 `promtool` 不可用，停止并回传完整错误，不跳过校验直接覆盖 ConfigMap。`rm -f` 只删除本次校验使用的容器临时文件，不涉及 Prometheus 数据目录或服务器文件。

## 7. 更新 ConfigMap 并加载配置

2026-12-14 执行前，先确认 Deployment 使用 `prometheus-config` ConfigMap、`--config.file=/etc/prometheus/prometheus.yml`，并已启用 `--web.enable-lifecycle`。生成只修改 `data.prometheus.yml` 的合并补丁。这样不会重建 ConfigMap，也不会丢失原有标签或其他元数据：

```bash
python3 - <<'PY'
import json
import pathlib

config = pathlib.Path(
    "/root/aiops/prometheus-config.after-ksm.yml"
).read_text(encoding="utf-8")

patch = {"data": {"prometheus.yml": config}}
path = pathlib.Path("/root/aiops/prometheus-config.patch.json")
path.write_text(json.dumps(patch), encoding="utf-8")
print(path, path.stat().st_size)
PY

kubectl -n monitoring patch configmap prometheus-config \
  --type merge \
  --patch-file /root/aiops/prometheus-config.patch.json

prom_pod="$(kubectl -n monitoring get pod \
  -l app=prometheus -o jsonpath='{.items[0].metadata.name}')"

test -n "$prom_pod"
```

这是阶段 4 的第一次实际配置变更。ConfigMap 改变不会立即让现有 Prometheus 进程加载。当前 Deployment 已启用 `--web.enable-lifecycle`，因此优先通过 `POST /-/reload` 热加载，避免 Pod 重启；确认卷内文件已同步后再触发。

2026-12-14 实际执行补充：用户先生成 `prometheus-configmap.after-ksm.yaml`，核对其中已有新任务后 `patch` ConfigMap，确认 ConfigMap YAML 更新，再通过本机 `19090` 转发执行 `curl -fsS -X POST http://127.0.0.1:19090/-/reload`。

## 8. 验证

在终端 A 建立本地只读转发：

```bash
kubectl -n monitoring port-forward \
  --address 127.0.0.1 \
  svc/prometheus 9091:9090
```

在终端 B 验证健康与目标：

```bash
curl -fsS http://127.0.0.1:9091/-/healthy; echo

curl -fsS http://127.0.0.1:9091/api/v1/targets \
  > /tmp/prometheus-targets.json

python3 - <<'PY'
import json

data = json.load(open("/tmp/prometheus-targets.json"))
active = data["data"]["activeTargets"]

for t in sorted(active, key=lambda x: x["labels"]["job"]):
    print(
        t["labels"]["job"],
        t["scrapePool"],
        t["health"],
        t["lastError"]
    )
PY
```

通过标准：

- `kube-state-metrics` 目标 `health=up`，`lastError` 为空；
- `node-exporter` 仍三目标 `health=up`；
- `prometheus` 自抓目标仍 `health=up`；
- 不修改 kubelet 抓取。

查询新指标：

```bash
for q in \
  'count(kube_node_info)' \
  'count(kube_pod_info)' \
  'count(kube_deployment_spec_replicas)' \
  'count(kube_pod_container_status_restarts_total)'
do
  echo "QUERY $q"
  curl -fsSG http://127.0.0.1:9091/api/v1/query \
    --data-urlencode "query=$q"
  echo
done
```

预期四个查询均为成功，节点计数为 3，其余为正数。再确认原有主机采集：

```bash
curl -fsSG http://127.0.0.1:9091/api/v1/query \
  --data-urlencode 'query=up{job="node-exporter"}'
```

预期三系列，值均为 `1`。

## 9. 预期结果

Prometheus 重启后恢复 `1/1 Running`；新增一个 kube-state-metrics 目标并保持 `health=up`；能从 Prometheus 查询 Node、Pod、Deployment 和重启指标；原有四个主机相关目标继续正常。阶段 4 完成后，才允许开始 kubelet/cAdvisor 的授权、TLS 与网络复核。

## 10. 回滚

触发条件：配置校验失败、Prometheus 无法恢复 Running、kube-state-metrics 目标持续失败，或原有 node-exporter 目标掉线。

使用刚才保存的完整 ConfigMap 回滚：

```bash
kubectl apply -f /root/aiops/prometheus-config.before-ksm.configmap.yaml
kubectl -n monitoring rollout restart deploy/prometheus
kubectl -n monitoring rollout status deploy/prometheus --timeout=180s
```

然后验证原有链路：

```bash
curl -fsS http://127.0.0.1:9091/-/healthy; echo
curl -fsSG http://127.0.0.1:9091/api/v1/query \
  --data-urlencode 'query=up{job="node-exporter"}'
```

2026-12-14 的实际快照路径采用 `prometheus-configmap.before-ksm-<timestamp>.yaml`，不覆盖 `prometheus-config.before-010.yml`。回滚只恢复 Prometheus 配置，不删除 kube-state-metrics Pod、Service 或 RBAC；本阶段无需删除这些对象。不得删除 `/root/aiops/prometheus-config.before-010.yml`。

## 11. 待回传的脱敏证据

1. 阶段 4 前置检查结果；
2. 候选配置与当前 ConfigMap 的 `diff`，确认只追加新任务；
3. `promtool check config` 的结果；
4. Prometheus rollout 状态与 Pod 状态；
5. 所有抓取目标的 `job`、`health` 与 `lastError`；
6. 四条 kube-state-metrics 查询及 `up{job="node-exporter"}` 的结果；
7. 如有异常，回传错误类别与对应日志，不粘贴密码、Token 或专属镜像前缀。

## 12. 知识总结

Prometheus 的 `scrape_configs` 是目标定义的列表。阶段 4 只增加 `kube-state-metrics` 一项，抓取地址使用 `monitoring` 命名空间内的 **Service DNS**，而不是阶段 3 查到的 Pod IP。Pod IP 会随重建变化，Service 名称则保持稳定。

Prometheus 不监视 ConfigMap 并自动加载；当前 Deployment 启用了 `--web.enable-lifecycle`，因此在确认 ConfigMap 已同步到容器卷后可通过 `/-/reload` 热加载。数据保留在 `/var/lib/prometheus`，热加载和滚动重启都不应删除历史指标。kube-state-metrics 端无需 RBAC 改动，因为 Prometheus 只读其 `/metrics`，实际对象读取由 kube-state-metrics 自己的专用身份完成。

## 13. 2026-12-14 当前执行进度

- 候选配置：已保留 `node-exporter` 与 `prometheus`，只追加 `kube-state-metrics`；diff、`promtool` 校验和临时文件删除均通过。
- ConfigMap：用户已保存带时间戳的修改前完整快照，生成只含新 `prometheus.yml` 的补丁并 `patch`。
- 加载：已通过 `127.0.0.1:19090` 转发触发 `POST /-/reload`。
- 已确认证据：`up{job="kube-state-metrics"}=1`；目标列表共五项且全部 `health=up`，`lastError` 均为空；node-exporter 三系列全部为 `1`；Prometheus Pod 为 `Running`、`ready=true`、`restartCount=0`；`count(kube_node_info)=3`。
- 缺失证据：`count(kube_pod_info)`、`count(kube_deployment_spec_replicas)`、`count(kube_pod_container_status_restarts_total)` 的 Prometheus 查询结果。
