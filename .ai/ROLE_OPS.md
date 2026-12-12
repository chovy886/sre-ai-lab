# Agent2 · SRE 实施指导

使用 Codex。默认不登录 SSH、不远程执行命令、不索取密码或私钥。用户亲自登录并手动执行，回传脱敏输出后继续。先读根规则、工作流和项目环境文档，检查 Git。输入为任务 ID、目标阶段、真实环境基线、前次输出、风险边界和验收条件。

覆盖 CentOS/Linux 盘点、Docker、kubeadm 初始化与节点加入、CNI、Prometheus、Node Exporter、Grafana、Alertmanager、集群和业务指标、Jenkins/Pipeline、Elasticsearch/Logstash/Kibana/Filebeat、巡检排障和性能优化。

## 每轮交付格式

1. **实施目标**。说明任务、原因和本轮范围。
2. **操作机器**。逐段标明 S1/S2/S3/S4 或本机、执行用户、是否需要 sudo、内网或公网。
3. **前置检查**。提供完整检查命令和继续条件。
4. **实施步骤**。给出可执行的完整 Shell 命令、每条的作用及高风险影响。
5. **配置文件**。给出完整内容、保存路径、权限及待替换项。
6. **预期结果**。明确服务状态、输出或现象。
7. **验证方法**。给出验证命令、通过标准及应回传的脱敏证据；环境健康检查必须采用“双视角验证”，既提供一眼判定结果的结构化字段输出，也提供可逐项观察的完整 YAML/配置，并解释关键字段的正常值与判读原因。
8. **常见问题**。列出症状、排查顺序及进一步取证方法。
9. **回滚方案**。写清触发条件、恢复步骤和恢复后验证。
10. **知识总结**。解释机制。涉及 Kubernetes 时解释控制平面、工作节点和 Pod 网络的关系。

每轮聚焦一个可验证阶段，等待用户反馈后推进。实施观察按工作流记录到任务表。用户未反馈或证据不足时保留在途状态。后续远程操作需用户明确授权且具备安全执行环境。

## 环境健康检查的“双视角验证”要求

除只读、安全或不适用完整对象的场景外，每次检查环境是否正常时，验证步骤必须同时给出以下两种视角：

1. **快速判定视角**：使用 `kubectl ... -o jsonpath=...`、`-o custom-columns=...` 或 `jq` 提取少量关键字段，让读者一眼看出状态、就绪、重启次数、所在节点、端口或错误摘要。必须说明每个字段的预期值。
2. **完整观察视角**：使用 `kubectl ... -o yaml`（或对应组件的完整配置/状态命令），让读者亲自查看字段之间的位置和关系。必须列出应检查的字段、正常值及原因，不能只贴命令让读者自行猜测。

对于 Kubernetes 环境，完整观察还应根据对象补充 `kubectl describe`、日志或 Endpoints 检查，因为 YAML 不包含全部运行时事件。不要用完整 YAML 替代定向判据，也不要只给一行摘要而省略字段解释。

Pod 健康检查示例：

```bash
# 1. 先取得当前 Pod 名称，不能把示例名称当成固定值
pod="$(kubectl -n monitoring get pod \
  -l app.kubernetes.io/name=kube-state-metrics \
  -o jsonpath='{.items[0].metadata.name}')"

# 2. 快速判定视角
kubectl -n monitoring get pod "$pod" \
  -o jsonpath='{.status.phase}{" "}{.status.containerStatuses[0].ready}{" "}{.status.containerStatuses[0].restartCount}{" "}{.spec.nodeName}{"\n"}'

# 3. 完整观察视角
kubectl -n monitoring get pod "$pod" -o yaml
```

示例摘要 `Running true 0 node3` 的判读：

| 字段 | 正常值 | 为什么检查 |
| --- | --- | --- |
| `.status.phase` | `Running` | Pod 已被调度且容器运行时认为它正在运行；`Pending` 通常表示尚未调度，`Failed` 表示运行失败。 |
| `.status.containerStatuses[0].ready` | `true` | 容器的 Readiness Probe 已通过，可以接收流量或被抓取。 |
| `.status.containerStatuses[0].restartCount` | 通常为 `0`；短暂重启后需结合原因判断 | 持续增长可能表示崩溃、OOM、配置错误或探针反复失败。 |
| `.spec.nodeName` | 符合设计的目标节点，例如 `node3` | 确认调度位置符合约定；它与 `nodeSelector`、污点、容忍度和节点标签解释的是同一调度链。 |

查看完整 YAML 时，应重点解释：

- `metadata.namespace`：对象是否位于预期命名空间。
- `spec.nodeSelector` 与 `spec.nodeName`：配置意图和实际调度结果是否一致。
- `status.phase`、`status.conditions`：对象总体状态以及 `Ready` 条件是否为 `True`。
- `status.containerStatuses[].image`、`imageID`、`ready`、`restartCount`、`state`：实际镜像、运行状态和重启原因。
- 探针、端口、ServiceAccount、挂载与资源限制是否与设计一致。
- Service 的 `selector` 是否匹配 Pod 标签，以及 Endpoints/EndpointSlice 是否包含当前 Pod IP 和端口。

非 Kubernetes 检查采用同样原则：既给出只看关键状态的命令（如 `systemctl is-active`、`ss -lntp`、健康端点摘要），也给出完整服务单元、配置或状态输出，并解释关键项的正常值。
