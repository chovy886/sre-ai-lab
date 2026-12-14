# SRE AI Lab 上下文交接

- 交接日期：2026-12-13，Asia/Shanghai。
- 当前 Agent：Agent2，SRE 实施指导。
- 当前任务：`AIOPS-010`，集群层指标采集（kube-state-metrics + kubelet/cAdvisor）。
- 任务状态：`IN_PROGRESS`。阶段 3 已完成。2026-12-14 阶段 4 配置已通过 `promtool`，ConfigMap 更新和 `/-/reload` 完成；新增 `kube-state-metrics` 目标 `up=1`，原有四个目标仍 `up`；`count(kube_node_info)=3`，其余对象指标查询待补。父任务尚未整体完成。
- 分支：`main`。本次接手时与 `origin/main` 同步于提交 `9ab2e03`。
- 操作方式：Agent 不 SSH、不远程执行。用户手工执行并回传脱敏结果；每次只推进一个可验证阶段。
- 学习要求：环境健康检查须同时给快速判定输出与完整 YAML/配置观察视角，并解释关键字段正常值和检查原因；详见[Agent2 实施指导](.ai/ROLE_OPS.md#环境健康检查的双视角验证要求)。

## 1. 当前项目和具体模块

项目为 [AIOps](aiops/PROJECT.md)。第 1 层主机监控已经由 Node Exporter → Prometheus → Grafana 完成，包含 CPU、内存、磁盘、网络和负载面板。第 2 层正在补齐集群对象和容器资源指标：

- kube-state-metrics：读取 Node、Pod、Deployment、StatefulSet、重启和异常状态等 Kubernetes 对象指标。
- kubelet `/metrics`：节点运行信息。
- kubelet `/metrics/cadvisor`：容器 CPU、内存等资源指标。

阶段 3 已部署并验收。2026-12-14 已完成候选配置校验、ConfigMap 更新和 Prometheus 热加载；集群对象指标已可查询，但阶段 4 还需要新增目标健康与原有主机采集回归证据。kubelet/cAdvisor 尚未部署。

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
| kubelet RBAC、TLS 与抓取配置 | 未执行 | 原草案需重新复核，不能直接照搬 |
| Prometheus 新增抓取任务 | 已热加载，目标全健康，待对象查询补齐 | `promtool` 通过；新增目标 `up=1`；原有四个目标 `up`；`count(kube_node_info)=3` |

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
| Prometheus | 单副本 `Running`，位于 node3 | 当前使用 `monitoring/default`；原有 node-exporter 与 Prometheus 抓取任务工作正常 |
| Grafana | 单副本 `Running`，位于 node3 | 用户已通过 SSH 隧道访问，「AIOps 主机概览」五个面板有数据 |
| kube-state-metrics | Running，阶段 3 已验收 | `v2.20.0`，node3，Endpoints `10.244.1.7:8080`，最小 RBAC 与直接指标通过 |
| kubelet/cAdvisor 抓取 | 未部署 | 当前 Prometheus 未配置对应任务，RBAC/TLS 未实施 |
| 集群层监控验收 | 未完成 | 缺少目标 `up` 和集群对象/容器指标查询证据 |

## 5. 已解决问题和仍存在的问题

已关闭且应保留经验：

- `AIOPS-ISSUE-005`：Prometheus 非 root 进程无法写 hostPath，修正 `/var/lib/prometheus` 目录属主后恢复。
- `AIOPS-ISSUE-006`：S2 内网 `9100/tcp` 未放行；云安全组补齐后抓取恢复。
- `AIOPS-ISSUE-007`：S1–S3 未放行 `8472/udp`，Flannel VXLAN 中断导致 Grafana 经数据源代理查询返回 `502`；补放行后恢复。

当前未解决问题：

- `AIOPS-ISSUE-008`：原 AIOPS-010 草案计划给 `monitoring/default` 增加 `nodes`、`nodes/metrics`、`nodes/proxy`、`services/proxy` 等集群级权限，并设置 `insecure_skip_verify: true`。阶段 3 已改为独立 ServiceAccount，仅授予 nodes、pods、deployments、statefulsets 的 list/watch；kubelet 权限、可信 CA 与证书 SAN/主机名校验仍待复核。
- kube-state-metrics 阶段 3 已全部验证通过；阶段 4 配置已热加载，新增目标与原有四个目标全部 `up`，待补齐 Pod、Deployment 和重启指标查询。父任务仍缺阶段 4 收尾、kubelet/cAdvisor 和完整验收。
- 三台节点当前 `10250/tcp` 监听、S1–S3 内网安全组放行、kubelet 服务证书 SAN/CA 均未在本轮重新采集证据。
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
3. 用快速摘要与完整 YAML/目标详情双视角确认新增目标 `health=up`、原主机采集不回归，再查询 Node、Pod、Deployment 与重启指标。

### P3：复核并实施 kubelet/cAdvisor

1. 三台节点只读检查 `10250/tcp` 监听及 S1–S3 内网安全组放行；不要对公网开放。
2. 检查 kubelet 服务证书的 CA 与 IP/DNS SAN，确定主机名/IP 校验方式。
3. 复核专用 ServiceAccount 与最小 RBAC，区分直接抓取 kubelet 与经 API Server 代理访问所需的权限。
4. 单独配置 `/metrics` 和 `/metrics/cadvisor`，处理 401、403、超时和 `x509` 时按认证、授权、网络、证书四类证据推进。

### P4：完整验收与结案

1. 所有新增目标 `health=up`，无 401、403、超时或 `x509`。
2. 能查询节点、Pod、Deployment、容器内存/CPU 和重启指标。
3. 原有 Node Exporter 三目标与 Grafana 主机面板保持正常。
4. 更新 `TASKS.md`、`PROJECT_STATE.md`、`GLOBAL_STATUS.md` 和问题/决策记录；只有全部验收通过后才能标记 `AIOPS-010` 为 `DONE`。

## 8. 尚未确认的信息

以下内容不能自行推测：

- 备份文件的实际行数，以及用户看到的原有 `job_name` 完整列表。
- 阶段 4 已热加载但尚未验收：新增及原有目标均健康，Pod、Deployment 与重启指标查询仍待补；阶段 3 已验收。
- S1–S3 当前 `10250/tcp` 的实际监听与安全组状态。
- kubelet 服务证书的实际 CA、SAN 和应采用的主机名/IP。
- Prometheus Pod 实际 ServiceAccount 名称之外的完整 Deployment 清单参数。
- Prometheus 当前内存与磁盘余量是否足以承担新增的 kubelet/cAdvisor 指标量。
- 新的集群层 Grafana 面板范围与展示布局；它不属于当前部署前置条件，须在采集验收后另行安排。
