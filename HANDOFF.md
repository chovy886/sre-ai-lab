# SRE AI Lab 上下文交接

- 交接日期：2026-12-17，Asia/Shanghai。
- 当前 Agent：Agent2，SRE 实施指导。
- 当前任务：`AIOPS-010`，集群层指标采集（kube-state-metrics + kubelet/cAdvisor）。
- 任务状态：`DONE`。阶段 3、4、5A、5B、6 全部通过。Prometheus 已使用专用 `monitoring/prometheus` ServiceAccount 与仅允许 `get nodes/metrics` 的 ClusterRole；11 个抓取目标全部 `health=up`、`lastError` 为空，kubelet/cAdvisor 指标已可查询；Grafana「AIOps 主机概览」五个面板回归正常。`AIOPS-010` 已结案。
- 分支：`main`。2026-12-17 重新拉取后与 `origin/main` 同步于提交 `5442409`。
- 操作方式：Agent 不 SSH、不远程执行。用户手工执行并回传脱敏结果；每次只推进一个可验证阶段。
- 学习要求：环境健康检查须同时给快速判定输出与完整 YAML/配置观察视角，并解释关键字段正常值和检查原因；详见[Agent2 实施指导](.ai/ROLE_OPS.md#环境健康检查的双视角验证要求)。

## 1. 当前项目和具体模块

项目为 [AIOps](aiops/PROJECT.md)。第 1 层主机监控已经由 Node Exporter → Prometheus → Grafana 完成，包含 CPU、内存、磁盘、网络和负载面板。第 2 层正在补齐集群对象和容器资源指标：

- kube-state-metrics：读取 Node、Pod、Deployment、StatefulSet、重启和异常状态等 Kubernetes 对象指标。
- kubelet `/metrics`：节点运行信息。
- kubelet `/metrics/cadvisor`：容器 CPU、内存等资源指标。

阶段 3、4、5A、5B、6 全部完成。kube-state-metrics 经 Service DNS 被 Prometheus 抓取；三台 kubelet 使用集群 CA 签发的服务端证书；Prometheus 使用专用 ServiceAccount 与最小 `nodes/metrics` 读取权限，`kubelet`、`kubelet-cadvisor`、`node-exporter`、`kube-state-metrics` 和自抓共 11 个目标全部健康；Grafana「AIOps 主机概览」五个面板正常。`AIOPS-010` 已结案，见[kubelet TLS 复核交接](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)。

## 2. 已完成工作与文件路径

| 工作 | 状态 | 证据或文件 |
| --- | --- | --- |
| Linux、Kubernetes 集群与主机监控基础 | 已完成 | [项目状态](aiops/PROJECT_STATE.md)、[任务表](aiops/TASKS.md) |
| AIOPS-005 至 AIOPS-009 | 已完成 | Node Exporter、Prometheus、Grafana、主机面板和手动 PromQL 练习已验收 |
| AIOPS-010 前置检查 | 已完成 | 用户回传三台节点 `Ready`、`readyz` 通过、Prometheus 的 ServiceAccount 为空，即当前使用 `monitoring/default` |
| 备份现有 Prometheus 配置 | 已完成 | S1 上 `/root/aiops/prometheus-config.before-010.yml` |
| 检查备份文件 | 已完成，用户确认通过 | 用户确认文件非空并保留原有抓取任务；具体行数和任务名输出未回传 |
| kube-state-metrics 复核与清单 | 已完成并部署 | 选定 `v2.20.0`（client-go `v1.36`）；专用 ServiceAccount 仅授予 nodes、pods、deployments、statefulsets 的 list/watch。见[kube-state-metrics 交接](aiops/handoffs/2026-12-13-AIOPS-010-kube-state-metrics.md) |
| kube-state-metrics 阶段 3 | DONE | Pod `1/1 Running`、重启 `0`、位于 node3；Endpoints `10.244.1.7:8080`；最小 RBAC、日志、`v2.20.0` 版本与直接对象指标均验证通过 |
| kubelet 服务端证书改造（阶段 5A） | DONE | node1、node2、node3 均使用集群 CA 签发证书，SAN 含节点 IP，TLS 校验通过；`kubelet-config` 模板已同步。见[kubelet TLS 复核交接](aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md) |
| kubelet RBAC 与抓取配置（阶段 5B） | DONE | 已创建 `monitoring/prometheus` ServiceAccount、`aiops-prometheus-kubelet-reader` ClusterRole/ClusterRoleBinding（仅 `get nodes/metrics`）；Deployment 已切换；11 个目标全部 `up`，kubelet/cAdvisor 容器指标可查询 |
| Prometheus 新增抓取任务（阶段 4） | DONE | `promtool` 通过；新增目标 `up=1`；原有四个目标 `up`；对象查询 `kube_node_info=3`、`kube_pod_info=18`、`kube_deployment_spec_replicas=4`、`kube_pod_container_status_restarts_total=18`；`up{job="node-exporter"}` 三系列均为 `1`。见[Prometheus 接入交接](aiops/handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md) |

本轮需要接续的台账文件：

- [项目整体状态](aiops/PROJECT_STATE.md)
- [任务表及 AIOPS-010 分阶段状态](aiops/TASKS.md)
- [问题与风险](aiops/ISSUES.md)，其中 `AIOPS-ISSUE-008` 是 kubelet 权限与 TLS 待复核项。
- [技术决策](aiops/DECISIONS.md)
- [全局状态](GLOBAL_STATUS.md)
- [原 AIOPS-010 实施方案](aiops/handoffs/2026-12-10-AIOPS-010.md)

## 3. 已执行的关键命令和验证结果

以下命令由用户在 S1 手动执行。原始输出没有完整归档，因此这里只记录用户明确回传或确认的结论。

```bash
kubectl get nodes -o wide
kubectl -n monitoring get pods -o wide
kubectl get --raw='/readyz?verbose' | tail -20
kubectl -n monitoring get deploy prometheus \
  -o jsonpath='{.spec.template.spec.serviceAccountName}'; echo
```

已确认结果：

- node1 为 control-plane，node2、node3 为 worker，三台均为 `Ready`，Kubernetes v1.36.7。
- `readyz check passed`。
- Prometheus 使用 `monitoring/default`。
- `monitoring` 中 Grafana、Prometheus 和三台 Node Exporter 均 `Running`；Prometheus 与 Grafana 位于 node3。

已完成配置备份：

```bash
install -d -m 0755 /root/aiops
kubectl -n monitoring get cm prometheus-config \
  -o jsonpath='{.data.prometheus\.yml}' > /root/aiops/prometheus-config.before-010.yml
```

随后进行了只读完整性检查：

```bash
backup=/root/aiops/prometheus-config.before-010.yml

if [ -s "$backup" ]; then
  wc -l -- "$backup"
  grep -nE '^[[:space:]]*-[[:space:]]*job_name:' -- "$backup"
else
  printf '备份文件不存在或为空：%s\n' "$backup"
fi
```

用户于 2026-12-13 确认此检查通过，即文件存在、非空且能看到原有抓取任务。用户没有回传实际行数和任务名列表，本文件不推测其具体值。

## 4. 当前组件实际运行状态

下表是用户此前回传并能由仓库记录互相印证的最后状态。本次交接没有重新登录服务器，也没有独立采集新的 Kubernetes 状态。

| 组件 | 最后确认状态 | 说明 |
| --- | --- | --- |
| Kubernetes 节点 | node1、node2、node3 均 `Ready` | v1.36.7；containerd 1.7.29；OpenCloudOS 9.6 |
| Node Exporter | 三个 Pod `Running`，每台一个 | 使用 hostNetwork，监听 `9100/tcp` |
| Prometheus | 单副本 `Running`，位于 node3 | 使用专用 `monitoring/prometheus` ServiceAccount 与最小 `nodes/metrics` RBAC；11 个目标全部 `up` |
| Grafana | 单副本 `Running`，位于 node3 | 用户已通过 SSH 隧道访问，「AIOps 主机概览」五个面板有数据 |
| kube-state-metrics | Running，阶段 3 已验收 | `v2.20.0`，node3，Endpoints `10.244.1.7:8080`，最小 RBAC 与直接指标通过 |
| kubelet/cAdvisor 抓取 | DONE | `kubelet` 与 `kubelet-cadvisor` 各三目标全部 `up`；容器 CPU/内存指标已进入 Prometheus |
| 集群层监控验收 | DONE | 11 个目标全部健康，集群对象/容器指标可查询，Grafana 主机面板回归正常；`AIOPS-010` 已结案 |

## 5. 已解决问题和仍存在的问题

已关闭且应保留经验：

- `AIOPS-ISSUE-005`：Prometheus 非 root 进程无法写 hostPath，修正 `/var/lib/prometheus` 目录属主后恢复。
- `AIOPS-ISSUE-006`：S2 内网 `9100/tcp` 未放行；云安全组补齐后抓取恢复。
- `AIOPS-ISSUE-007`：S1–S3 未放行 `8472/udp`，Flannel VXLAN 中断导致 Grafana 经数据源代理查询返回 `502`；补放行后恢复。
- `AIOPS-ISSUE-008`：原草案拟给 `monitoring/default` 授予宽泛的 `nodes`、`nodes/metrics`、`nodes/proxy`、`services/proxy` 权限并关闭证书校验；未采用。kube-state-metrics 与 Prometheus 使用专用 ServiceAccount，Prometheus 仅获 `get nodes/metrics`，kubelet 使用集群 CA 证书。该项已随阶段 5B、6 验收关闭。

仍需保留的边界与风险：

- kube-state-metrics、kubelet、kubelet-cadvisor 均已进入 Prometheus；Grafana 五个主机面板回归正常；`AIOPS-010` 已完成结案。
- node1、node2、node3 的服务端证书均已由集群 CA 签发，SAN 含节点内网 IP，三台集群 CA 校验通过。云安全组未独立审计，当前连通性以 curl 结果为准。
- node3 操作时保存了监控 Pod 前后快照；node1 操作时保存了全量 Pod 快照和静态 Pod 清单哈希。node2 当时没有保存独立的 Pod 全量快照，但保留了 kubelet 配置回滚备份，后续检查确认节点和工作负载正常。
- 阶段 5B 已完成：Prometheus 使用 `monitoring/prometheus`；`aiops-prometheus-kubelet-reader` 只允许 `get nodes/metrics`；`prometheus-config` 现有 `node-exporter`、`prometheus`、`kube-state-metrics`、`kubelet`、`kubelet-cadvisor` 五个 job；11 个目标全部 `up`。
- 备份检查只得到用户“通过”的确认，具体行数和原有任务名输出尚未归档。

## 6. 禁止重复操作和风险

- 不要重新执行 `kubectl ... > /root/aiops/prometheus-config.before-010.yml` 覆盖现有备份。需要复查时只读取该文件。
- 不要把 [原 AIOPS-010 方案](aiops/handoffs/2026-12-10-AIOPS-010.md)中的第 5.1、5.2 节整套原样应用。其 ServiceAccount、ClusterRole、kubelet TLS 和镜像版本必须先复核。
- 不要在 kube-state-metrics 尚未单独验证时同时修改 Prometheus 抓取配置和 kubelet RBAC；否则无法区分故障来源。
- 不要给 `monitoring/default` 扩权，也不要关闭 kubelet 证书校验，除非基于现场只读证据形成例外方案并获得用户确认。
- 不要把 `9100`、`10250`、Prometheus 或 Grafana 管理端口暴露到公网。只允许受控内网访问，浏览器查看继续使用 SSH 隧道。
- 不要向仓库写入密码、私钥、Token、Grafana 密码、镜像加速专属前缀或完整敏感日志。
- 不要通过聊天记忆替代仓库记录；后续状态以 GitHub Private、项目台账和用户新的脱敏回传为准。
- 不要 force push。只有用户明确说“提交”时才统一暂存和提交；推送按用户当次明确指令执行。

## 7. 下一会话的执行顺序

### P0：恢复并确认边界

1. 先读根与项目规则、本文件、`TASKS.md`、`PROJECT_STATE.md`、`ISSUES.md`、`DECISIONS.md`、`GLOBAL_STATUS.md`。
2. 执行 `git status --short --branch`、`git branch -vv`、`git diff`、`git diff --cached`，确认接手前没有他人未合并修改或分叉。
3. 请用户只读检查现有备份 `/root/aiops/prometheus-config.before-010.yml`；除非文件确实缺失，不覆盖。

### P1：先独立部署并验证 kube-state-metrics

1. 已依据官方兼容矩阵选定 kube-state-metrics `v2.20.0`（client-go `v1.36`）和官方镜像路径。
2. 已给出专用 ServiceAccount、仅四类对象的最小 list/watch 权限、Deployment 和 Service；清单与执行说明见[kube-state-metrics 交接](aiops/handoffs/2026-12-13-AIOPS-010-kube-state-metrics.md)。
3. 阶段 3 已全部通过。
4. 用户于 2026-12-14 要求恢复阶段 4，已完成现场检查、候选配置校验和 ConfigMap 更新。

### P2：单独接入 kube-state-metrics 到 Prometheus

1. 阶段 4 基线正常；已按[Prometheus 接入交接](aiops/handoffs/2026-12-13-AIOPS-010-prometheus-ksm.md)保存精确回滚快照，生成候选配置并通过 `promtool` 校验。
2. 已在保留原有抓取任务的前提下只追加 kube-state-metrics Service DNS 任务，更新 ConfigMap 并通过 `/-/reload` 热加载。
3. 已用快速摘要与完整 YAML/目标详情双视角确认新增目标 `health=up`、原主机采集不回归，并完成 Node、Pod、Deployment 与重启指标查询（2026-12-14 验收通过）。

### P3：复核并实施 kubelet/cAdvisor

1. 已完成只读检查：三台 `10250/tcp` 监听，认证与授权模式正确，node3 到三台均为 `HTTP 401`；不开放公网。
2. 5A 已完成：三台节点的 `serverTLSBootstrap` 已开启，CSR 已审批，证书 issuer 为集群 CA 且 SAN 含节点内网 IP，ConfigMap 模板已同步。
3. 5B-1、5B-2 已完成：专用 ServiceAccount、最小 RBAC、Prometheus 身份切换和两个抓取任务均已通过验证，11 个目标全部 `up`。
4. 阶段 6 已完成：用户确认 Grafana「AIOps 主机概览」五个面板正常；`AIOPS-010` 已更新为 `DONE`。

### P4：完整验收与结案

1. 所有新增目标 `health=up`，无 401、403、超时或 `x509`。
2. 能查询节点、Pod、Deployment、容器内存/CPU 和重启指标。
3. 原有 Node Exporter 三目标与 Grafana 主机面板保持正常。
4. 更新 `TASKS.md`、`PROJECT_STATE.md`、`GLOBAL_STATUS.md` 和问题/决策记录；只有全部验收通过后才能标记 `AIOPS-010` 为 `DONE`。

## 8. 尚未确认的信息

以下内容不能自行推测：

- 备份文件的实际行数，以及用户看到的原有 `job_name` 完整列表。
- 阶段 4、5A、5B、6 均已完成，`AIOPS-010` 已结案。
- `kube-controller-manager` 的 CSR 签发前置已通过三台节点的实际签发验证。
- kubelet 证书轮换后的 CSR 审批流程与是否需要自动审批控制器尚未规划。
- Prometheus Pod 实际 ServiceAccount 名称之外的完整 Deployment 清单参数。
- Prometheus 当前内存与磁盘余量是否足以承担新增的 kubelet/cAdvisor 指标量。
- 新的集群层 Grafana 面板范围与展示布局；它不属于当前部署前置条件，须在采集验收后另行安排。
