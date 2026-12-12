# 2026-12-13 AIOPS-010：将 kube-state-metrics 接入 Prometheus

- 项目与 Owner：[AIOps](../PROJECT.md)、[AIOPS-010](../TASKS.md)，Agent2。
- 当前状态：阶段 4 方案已准备但经用户决定暂缓，未执行；父任务保持 `IN_PROGRESS`。本文件仅保留方案，不能视为部署或验收记录。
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

## 7. 更新 ConfigMap 并重启

生成只修改 `data.prometheus.yml` 的合并补丁。这样不会重建 ConfigMap，也不会丢失原有标签或其他元数据：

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

kubectl -n monitoring rollout restart deploy/prometheus
kubectl -n monitoring rollout status deploy/prometheus --timeout=180s
kubectl -n monitoring get pods -o wide
```

这是阶段 4 的第一次实际配置变更。ConfigMap 改变不会自动让现有 Prometheus 进程加载，所以需要重启；重启不会删除指标数据，也不影响主机监控的已有 TSDB。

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

回滚只恢复 Prometheus 配置，不删除 kube-state-metrics Pod、Service 或 RBAC；本阶段无需删除这些对象。不得删除 `/root/aiops/prometheus-config.before-010.yml`。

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

Prometheus 不监视 ConfigMap 并自动热加载；当前 Deployment 没有启用配置热加载，所以更新 ConfigMap 后必须滚动重启。重启保留 `/var/lib/prometheus` 里的历史数据。kube-state-metrics 端无需 RBAC 改动，因为 Prometheus 只读其 `/metrics`，实际对象读取由 kube-state-metrics 自己的专用身份完成。
