# 2026-12-17 AIOPS-011：Grafana 集群概览仪表盘

- Owner：Agent2
- 状态：`DONE`。2026-12-18 用户回传验收通过：3 个节点 Ready、CPU/内存有曲线、工作负载正常、重启面板有数据、异常表无数据，原「AIOps 主机概览」五个面板正常。验收依据用户浏览器确认，脱敏原始输出未归档。
- 目标：把已进入 Prometheus 的 Kubernetes 对象、容器资源和重启信息放到一份只读仪表盘中，补齐 `PROJECT.md` 第 2 层的展示缺口。
- 写集：`aiops/manifests/`、任务/项目/全局状态、决策和本交接。

## 原理

kube-state-metrics 把 Kubernetes API 中的期望状态和实际状态转成 `kube_*` 指标；kubelet/cAdvisor 提供 `container_*` 资源指标；Prometheus 保存时间序列，Grafana 读取并显示它们。

Grafana 的 dashboard provider 会定时扫描 `/var/lib/grafana/dashboards`。该目录当前由 `grafana-dashboard-hosts` ConfigMap 挂载，其中已有 `hosts-overview.json`。本次只追加 `cluster-overview.json`，不覆盖原文件，也不改 Deployment。provider 最多约一分钟感知新文件，因此不需要重启 Grafana。

## 变更内容

本地清单：[grafana-dashboard-cluster-patch.yaml](../manifests/grafana-dashboard-cluster-patch.yaml)

新仪表盘：

- uid：`aiops-cluster`
- 标题：`AIOps 集群概览`
- 位置：`AIOps` 文件夹
- 权限：继续只读，不能在浏览器中覆盖
- 刷新：30 秒；默认查看最近 1 小时

8 个面板：

1. 节点 Ready：三台节点应各显示 `1`。
2. Pod 生命周期阶段：Running、Pending、Succeeded、Failed、Unknown。
3. 工作负载副本：Deployment 与 StatefulSet 的就绪数和期望数。
4. Pod CPU 使用量 Top 10，单位是核。
5. Pod 内存工作集 Top 10。
6. 最近 1 小时容器重启次数 Top 10。
7. Pending、Failed、Unknown 阶段的 Pod 表。
8. 容器等待原因表。

当前没有 StatefulSet 或异常容器时，相应面板显示空结果是正常现象。

## 操作前检查

先在本地仓库根目录把清单传到 S1。把 `<S1_SSH_ADDRESS>` 换成你现有的 SSH 目标，不要把真实地址写入仓库：

```powershell
scp .\aiops\manifests\grafana-dashboard-cluster-patch.yaml root@<S1_SSH_ADDRESS>:/root/aiops/aiops-011-cluster-dashboard.patch.yaml
```

以下命令在 S1 的 root 终端执行，全部只读，不改集群：

```bash
set -euo pipefail
PATCH=/root/aiops/aiops-011-cluster-dashboard.patch.yaml
test -s "$PATCH"

echo '--- dashboard provider ---'
kubectl -n monitoring get cm grafana-dashboards-provider \
  -o go-template='{{index .data "provider.yaml"}}{{"\n"}}'

echo '--- grafana dashboard volume ---'
kubectl -n monitoring get deploy grafana \
  -o go-template='{{range .spec.template.spec.volumes}}{{if eq .name "dashboards"}}volume={{.name}} configMap={{.configMap.name}}{{"\n"}}{{end}}{{end}}'

echo '--- current dashboard keys ---'
kubectl -n monitoring get cm grafana-dashboard-hosts \
  -o go-template='{{range $k,$v := .data}}{{$k}} {{len $v}}{{"\n"}}{{end}}'

echo '--- grafana pod ---'
kubectl -n monitoring get pods -l app=grafana -o wide
```

预期结果：

- provider 包含 `/var/lib/grafana/dashboards` 和 `allowUiUpdates: false`；
- Deployment 的 `dashboards` 卷来自 ConfigMap `grafana-dashboard-hosts`；
- 当前键包含 `hosts-overview.json`，不包含 `cluster-overview.json`；
- Grafana Pod 为 `1/1 Running`。

任一项不符就停止，不执行补丁并回传区别。

## 备份并执行

预检通过后，在 S1 继续执行。备份先保存到 `/root/aiops`，不写入仓库；补丁只合并新增键：

```bash
set -euo pipefail
PATCH=/root/aiops/aiops-011-cluster-dashboard.patch.yaml
BACKUP=/root/aiops/grafana-dashboard-hosts.before-011.yaml

kubectl -n monitoring get cm grafana-dashboard-hosts -o yaml > "$BACKUP"
test -s "$BACKUP"
kubectl -n monitoring patch cm grafana-dashboard-hosts \
  --type=merge --patch-file "$PATCH"

echo '--- dashboard keys after patch ---'
kubectl -n monitoring get cm grafana-dashboard-hosts \
  -o go-template='{{range $k,$v := .data}}{{$k}} {{len $v}}{{"\n"}}{{end}}'
```

执行后应同时看到 `hosts-overview.json` 与 `cluster-overview.json`，且两者长度都大于 0。若命令失败或只剩一个新键，立即按下方回滚范围处理并回传输出。

## 集中验收

2026-12-18 验收结果：通过。用户确认 3 个节点 Ready、CPU/内存有曲线、工作负载正常、重启面板有数据、异常表无数据；原「AIOps 主机概览」五个面板正常。以下步骤保留作复验记录。

等待约 60 秒，让 kubelet 更新挂载文件和 Grafana provider 扫描。在 S1 执行：

```bash
sleep 60
echo '--- grafana pod ---'
kubectl -n monitoring get pods -l app=grafana -o wide

echo '--- provisioned files ---'
kubectl -n monitoring exec deploy/grafana -- \
  sh -c 'ls -l /var/lib/grafana/dashboards'

echo '--- recent provisioning errors ---'
kubectl -n monitoring logs deploy/grafana --since=2m |
  grep -Ei 'provision|dashboard.*error|failed' || true
```

预期：

- Grafana Pod 仍为 Ready，未因本变更重建；
- 容器内能看到 `hosts-overview.json` 和 `cluster-overview.json`；
- 日志没有新的 provisioning 错误。若文件尚未出现，再等 60 秒复查一次。

通过现有 SSH 隧道打开 Grafana，在 `Dashboards` 中确认：

1. `AIOps` 文件夹出现「AIOps 集群概览」；
2. 节点 Ready 显示 `node1`、`node2`、`node3`，三个值均为 `1`；
3. CPU 与内存面板都有 Pod 曲线；
4. Deployment 的就绪数和期望数一致；StatefulSet 当前为空不判失败；
5. 重启面板有 Pod 序列，通常值为 0；两张异常表无数据也不判失败；
6. 原有「AIOps 主机概览」仍可打开，五个主机面板仍有数据。

最少回传：一句“集群概览已出现，3 节点 Ready，CPU/内存有数据，主机概览仍正常”，再加未能符合的预期或完整脱敏错误。不要在聊天或仓库回传 Grafana 密码。

## 回滚

触发条件：新盘 JSON 解析失败、Grafana readiness 变差、原有主机盘消失或无数据。

只删除本次新增的 ConfigMap 键，不删除整个 ConfigMap，也不要删除 `/var/lib/grafana`：

```bash
kubectl -n monitoring patch cm grafana-dashboard-hosts --type=json \
  --patch='[{"op":"remove","path":"/data/cluster-overview.json"}]'
```

等待约 90 秒后确认：

- 容器内不再有 `cluster-overview.json`；
- 「AIOps 集群概览」消失；
- 「AIOps 主机概览」和五个主机面板仍正常；
- Grafana Pod 保持 Ready。

若回滚时提示键不存在，说明该键已被删除，不要重复执行；改查主机盘和 Grafana 日志。

## 排障提示

- 找不到新盘：先确认 ConfigMap 两个键都在、容器目录出现新文件、provider 日志无解析错误。
- 新盘出现但单个面板空：先用相同 PromQL 在 Explore 查询，并确认 KSM/cAdvisor 目标仍为 `up`。
- 主机盘消失：优先检查 `hosts-overview.json` 键是否仍存在；恢复时使用备份内容，避免覆盖当前配置。
