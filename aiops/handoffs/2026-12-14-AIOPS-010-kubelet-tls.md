# 2026-12-14 AIOPS-010：kubelet 认证、授权与 TLS 只读复核

- 项目与 Owner：[AIOps](../PROJECT.md)、[AIOPS-010](../TASKS.md)，Agent2。
- 当前状态：阶段 5A、5B、6 均已完成，`AIOPS-010` 已结案为 `DONE`。三台 kubelet 使用集群 CA 签发的新服务端证书并通过集群 CA 校验；`kubelet-config` 模板已同步。Prometheus 使用专用 `monitoring/prometheus` ServiceAccount 与仅允许 `get nodes/metrics` 的最小 RBAC，`kubelet` 与 `kubelet-cadvisor` 抓取任务已生效，11 个目标全部 `health=up`、`lastError` 为空；用户确认 Grafana「AIOps 主机概览」五个主机面板正常。
- 操作方式：全部命令由用户在三台节点手动执行并回传脱敏输出；Agent 未 SSH、未远程执行。

## 1. 本轮目标与边界

在接入 kubelet/cAdvisor 之前，只读确认三件事：

1. Prometheus Pod 是否具备访问 kubelet 所需的 ServiceAccount Token 和集群 CA；
2. 三台 kubelet 的监听、认证、授权和服务端证书现状；
3. Prometheus 所在 node3 到三台 `10250/tcp` 的连通性与 TLS 校验结果。

本节记录的初始复核不创建 RBAC、不修改 Prometheus 配置、不重启 kubelet、不使用 `insecure_skip_verify`。后续 5A 已按交接方案逐台修改并重启 kubelet，仍未修改 Prometheus 配置或 RBAC。

## 2. Prometheus Pod 复核结果

2026-12-14 用户回传的 S1 只读输出：

| 检查项 | 结果 | 判读 |
| --- | --- | --- |
| Pod | `prometheus-59f7d9f68b-hdkqv`，`Running`，位于 `node3` | 与设计一致 |
| `restartCount` | `0` | 无重启 |
| `status.conditions` | `Ready=True`、`ContainersReady=True` | 就绪 |
| `spec.serviceAccountName` | `default` | 当前使用 `monitoring/default` |
| 投影卷 | `kube-api-access-9wg7j` | API Server 自动注入 |
| 卷来源 | `serviceAccountToken`（`token`，`expirationSeconds=3607`）、`kube-root-ca.crt`（`ca.crt`）、`downwardAPI`（`namespace`） | Token 与集群 CA 均存在 |
| 挂载 | `/var/run/secrets/kubernetes.io/serviceaccount`，`readOnly=true` | 路径符合 Prometheus 默认约定 |
| 容器内检查 | `SA token: readable` | Token 可读 |

结论：Prometheus 已具备 Token 和集群 CA 文件，后续只需解决 kubelet 授权与 TLS 信任。

## 3. 三台 kubelet 复核结果

2026-12-14 用户在 node1、node2、node3 分别执行只读检查。

| 检查项 | node1 | node2 | node3 |
| --- | --- | --- | --- |
| `systemctl is-active kubelet` | `active` | `active` | `active` |
| `10250/tcp` | `*:10250`，kubelet | `*:10250`，kubelet | `*:10250`，kubelet |
| `firewall-cmd` | `command not found` | `command not found` | `command not found` |
| `authentication.anonymous.enabled` | `false` | `false` | `false` |
| `authentication.webhook.enabled` | `true` | `true` | `true` |
| `authorization.mode` | `Webhook` | `Webhook` | `Webhook` |
| `x509.clientCAFile` | `/etc/kubernetes/pki/ca.crt` | 同左 | 同左 |
| `rotateCertificates` | `true` | `true` | `true` |
| `tlsCertFile` | `/var/lib/kubelet/pki/kubelet.crt` | 同左 | 同左 |
| 服务端证书 subject | `CN = node1@1796369628` | `CN = node2@1796373127` | `CN = node3@1796373120` |
| 服务端证书 issuer | `CN = node1-ca@1796369628` | `CN = node2-ca@1796373126` | `CN = node3-ca@1796373120` |
| 服务端证书有效期 | 2026-12-04 至 2027-12-04 | 2026-12-04 至 2027-12-04 | 2026-12-04 至 2027-12-04 |
| 服务端证书 SAN | `DNS:node1` | `DNS:node2` | `DNS:node3` |
| 启动参数中的 node IP | `--node-ip=10.0.4.8` | `--node-ip=10.0.0.3` | `--node-ip=10.0.0.4` |

判读：

- 认证与授权配置正确：禁止匿名，Token 由 API Server 校验，权限通过 RBAC 判定。
- 三台未安装 firewalld，主机层没有 firewalld 规则；实际连通性以 node3 的 curl 结果和云安全组为准。
- kubelet 服务端证书是**每台节点各自的自签名 CA**签发的，不由集群 CA 签发。
- 服务端证书 SAN 只有主机名，没有节点内网 IP，因此用 `https://<节点IP>:10250` 直连时无法通过 IP SAN 校验。

## 4. node3 到三台 kubelet 的连通性结果

2026-12-14 用户在 node3 执行：

```bash
for ip in 10.0.4.8 10.0.0.3 10.0.0.4; do
  curl -k -sS -m 3 -o /dev/null -w 'HTTP %{http_code}\n' \
    "https://$ip:10250/metrics"
  curl -sS -m 3 -o /dev/null -w 'HTTP %{http_code}\n' \
    --cacert /etc/kubernetes/pki/ca.crt \
    "https://$ip:10250/metrics"
done
```

结果：

| 目标 | 跳过证书校验 | 集群 CA 校验 | 判读 |
| --- | --- | --- | --- |
| `10.0.4.8:10250` | `HTTP 401` | `curl (60) self-signed certificate in certificate chain` | 网络与 TLS 握手正常，证书不受集群 CA 信任 |
| `10.0.0.3:10250` | `HTTP 401` | 同上 | 同上 |
| `10.0.0.4:10250` | `HTTP 401` | 同上 | 同上 |

结论：S1–S3 内网 `10250/tcp` 连通正常，kubelet 正确要求认证。当前唯一阻塞是 kubelet 服务端证书的签发者与 SAN 不满足 `https://<节点IP>:10250` 的校验要求。

## 5. 5A 实施方案

方向：让三台 kubelet 通过 `serverTLSBootstrap: true` 向 CSR API 申请服务端证书，由集群 CA 签发，证书 SAN 包含节点内网 IP；之后 Prometheus 使用 Pod 内已有的集群 CA 校验抓取，不跳过证书校验。

关键步骤：

1. 在 S1 备份 `kube-system` 的 kubelet-config ConfigMap 与 `kube-controller-manager` 签发参数检查；
2. 先只修改 **node2** 的 `/var/lib/kubelet/config.yaml`，追加顶层 `serverTLSBootstrap: true`，重启 kubelet；
3. 在 S1 检查新生成的 `kubernetes.io/kubelet-serving` CSR：REQUESTOR 为 `system:node:node2`，SAN 含 `IP Address:10.0.0.3`，`usages` 含 `server auth`；
4. 人工 `kubectl certificate approve`；
5. 在 node2 确认 `kubelet-server-current.pem` 的 issuer 为集群 CA、SAN 含 `10.0.0.3`；
6. 在 node3 用集群 CA 访问 `https://10.0.0.3:10250/metrics`，应返回 `HTTP 401` 且无 x509 错误；
7. node2 通过后，按同样流程依次处理 node3、node1；
8. 三台通过后，再把 `serverTLSBootstrap: true` 写入 kubelet-config ConfigMap，供以后新节点加入或升级使用。

回滚：每台修改前备份 `/var/lib/kubelet/config.yaml` 到 `/root/aiops/kubelet-config.before-server-tls.<hostname>.yaml`；异常时恢复备份并重启 kubelet。

## 5.1 node2 执行与验证结果

2026-12-15 在 node2 完成：

1. 备份 `/var/lib/kubelet/config.yaml` 到 `/root/aiops/kubelet-config.before-server-tls.node2.yaml`，并用 `sha256sum` 确认备份后一致；
2. 只追加顶层 `serverTLSBootstrap: true`，`diff` 确认没有其他配置变化；
3. 重启 kubelet，服务恢复 `active/running`，节点恢复 `Ready`；
4. 检查 `csr-4bf8p`：`REQUESTOR=system:node:node2`、`SIGNERNAME=kubernetes.io/kubelet-serving`，证书请求 subject 为 `O=system:nodes, CN=system:node:node2`，SAN 为 `DNS:node2, IP Address:10.0.0.3`；
5. 人工批准 CSR，状态为 `Approved,Issued`；
6. 新证书 `/var/lib/kubelet/pki/kubelet-server-current.pem` 的 subject 为 `O=system:nodes, CN=system:node:node2`，issuer 为 `CN=kubernetes`，SAN 含 `DNS:node2` 与 `IP Address:10.0.0.3`；
7. 从 node3 使用 `/etc/kubernetes/pki/ca.crt` 访问 `https://10.0.0.3:10250/metrics` 返回 `HTTP 401`，无 TLS 证书错误；`openssl s_client` 显示 `Verification: OK`、`Verify return code: 0 (ok)`。

node2 的 5A 服务端证书改造通过。初始修改前未在 S1 保存独立的 node2 Pod 全量快照；kubelet 配置已有精确回滚备份，节点 Ready 和工作负载状态已通过后续检查确认。

## 5.2 node3 执行与验证结果

2026-12-15 在 node3 完成：

1. 在 S1 保存变更前后 `monitoring` Pod 快照：
   - `/root/aiops/monitoring-pods.before-node3-kubelet-tls.yaml`
   - `/root/aiops/monitoring-pods.after-node3-kubelet-tls.yaml`
2. 备份 `/var/lib/kubelet/config.yaml` 到 `/root/aiops/kubelet-config.before-server-tls.node3.yaml`，并用 `sha256sum` 确认备份后一致；
3. 只追加顶层 `serverTLSBootstrap: true`，`diff` 确认没有其他配置变化；
4. 重启 kubelet；Prometheus、Grafana、kube-state-metrics、三台 node-exporter 继续保持 `Running`，重启次数均为 `0`；
5. 检查 `csr-rtpk2`：`REQUESTOR=system:node:node3`、`SIGNERNAME=kubernetes.io/kubelet-serving`，证书请求 subject 为 `O=system:nodes, CN=system:node:node3`，SAN 为 `DNS:node3, IP Address:10.0.0.4`；
6. 人工批准 CSR，状态为 `Approved,Issued`；
7. 新证书 `/var/lib/kubelet/pki/kubelet-server-current.pem` 的 subject 为 `O=system:nodes, CN=system:node:node3`，issuer 为 `CN=kubernetes`，SAN 含 `DNS:node3` 与 `IP Address:10.0.0.4`；
8. node3 使用集群 CA 访问 `https://10.0.0.4:10250/metrics` 返回 `HTTP 401`，无 TLS 证书错误；`openssl s_client` 显示 `Verification: OK`、`Verify return code: 0 (ok)`。

node3 的 5A 服务端证书改造通过，现有监控工作负载未因 kubelet 重启发生重建或重启。

## 5.3 node1 执行与验证结果

2026-12-15 在 node1 完成：

1. 保存变更前后全量 Pod YAML：
   - `/root/aiops/all-pods.before-node1-kubelet-tls.yaml`
   - `/root/aiops/all-pods.after-node1-kubelet-tls.yaml`
2. 保存 `/etc/kubernetes/manifests/*.yaml` 的哈希快照：
   - `/root/aiops/static-manifests.before-node1-kubelet-tls.sha256`
3. 备份 `/var/lib/kubelet/config.yaml` 到 `/root/aiops/kubelet-config.before-server-tls.node1.yaml`；
4. 只追加顶层 `serverTLSBootstrap: true`，`diff` 确认没有其他配置变化；
5. 重启 kubelet，确认 node1 恢复 `Ready`，控制面 Pod 仍为 `Running`，`readyz check passed`，静态 Pod 清单哈希校验全部 `OK`；
6. 检查 `csr-cwkzd`：`REQUESTOR=system:node:node1`、`SIGNERNAME=kubernetes.io/kubelet-serving`，证书请求 subject 为 `O=system:nodes, CN=system:node:node1`，SAN 为 `DNS:node1, IP Address:10.0.4.8`；
7. 人工批准 CSR，状态为 `Approved,Issued`；
8. 新证书 `/var/lib/kubelet/pki/kubelet-server-current.pem` 的 subject 为 `O=system:nodes, CN=system:node:node1`，issuer 为 `CN=kubernetes`，SAN 含 `DNS:node1` 与 `IP Address:10.0.4.8`；
9. 从 node3 使用集群 CA 访问 `https://10.0.4.8:10250/metrics` 返回 `HTTP 401`，无 TLS 证书错误；`openssl s_client` 显示 `Verification: OK`、`Verify return code: 0 (ok)`。

node1 的 5A 服务端证书改造通过，控制面与现有工作负载未因 kubelet 重启受影响。

## 5.4 kubelet-config ConfigMap 模板更新

2026-12-15 在三台节点验证通过后完成：

1. 备份完整 ConfigMap 到 `/root/aiops/kubelet-config.before-server-tls.configmap.yaml`；
2. 提取 `data.kubelet` 模板到 `/root/aiops/kubelet-config.template.before-server-tls.yaml`；
3. 在候选模板的顶层追加 `serverTLSBootstrap: true`，`diff` 确认只增加这一行；
4. 通过 merge patch 更新 `kube-system/kubelet-config` ConfigMap；
5. 确认 `data.kubelet` 中的 `serverTLSBootstrap: true` 位于顶层，且 ConfigMap 内容与候选模板一致；三台节点仍为 `Ready`，`readyz check passed`。

该 ConfigMap 是 kubeadm 的 KubeletConfiguration 模板，供以后新节点加入或升级时生成 kubelet 配置；它不会自动覆盖当前三台节点已经生效的配置。后续新节点仍需要处理 `kubernetes.io/kubelet-serving` CSR。

2026-12-15 阶段 5B 只读基线：

- Prometheus Deployment 的 `spec.template.spec.serviceAccountName` 未设置，当前使用 `monitoring/default`；
- `monitoring` 命名空间仅有 `default` 与 `kube-state-metrics` 两个 ServiceAccount；
- `prometheus-config` ConfigMap 中只有 `node-exporter`、`prometheus`、`kube-state-metrics` 三个抓取任务；
- 尚无项目自定义的 Prometheus ServiceAccount、kubelet 读取 ClusterRole 或 ClusterRoleBinding；
- 5B-1 将先创建 `monitoring/prometheus` ServiceAccount、仅允许 `get nodes/metrics` 的 ClusterRole 及绑定，并把 Prometheus Deployment 切换到专用身份；kubelet 与 cAdvisor 抓取任务留到 5B-2 另行变更。

## 5.5 阶段 5B 实施与验收结果

2026-12-17 完成：

1. 创建 `monitoring/prometheus` ServiceAccount；
2. 创建 `aiops-prometheus-kubelet-reader` ClusterRole，仅允许 core/v1 的 `nodes/metrics` 执行 `get`，并绑定到 `monitoring/prometheus`；
3. 使用 `kubectl auth can-i get nodes --subresource=metrics` 确认返回 `yes`；`nodes --subresource=proxy` 与 `services --subresource=proxy` 返回 `no`；
4. 把 Prometheus Deployment 的 `serviceAccountName` 切换为 `prometheus`，确认新 Pod 为 `Running`、`ready=true`，Token 与集群 CA 文件正常挂载；原有五个目标保持 `up`；
5. 保存修改前 ConfigMap 快照，生成只追加 `kubelet` 与 `kubelet-cadvisor` 两个任务的候选配置；`promtool check config` 通过，未配置 `insecure_skip_verify`；
6. 更新 ConfigMap 并通过 `/-/reload` 热加载；
7. 验收结果：11 个目标全部 `health=up`、`lastError` 为空，分别是 `kube-state-metrics` 1 个、`prometheus` 1 个、`node-exporter` 3 个、`kubelet` 3 个、`kubelet-cadvisor` 3 个；
8. `up{job="kubelet"}`、`up{job="kubelet-cadvisor"}`、`up{job="node-exporter"}` 均各三系列为 `1`；`count(container_memory_working_set_bytes)` 与 `count(container_cpu_usage_seconds_total)` 均返回 `69`；
9. 原有 `node-exporter` 和 `kube-state-metrics` 采集未回归。

阶段 5B 通过。阶段 6 完整验收通过：用户确认 Grafana「AIOps 主机概览」五个主机面板正常，`AIOPS-010` 已标记为 `DONE`。

## 6. 待确认与风险

- 2026-12-15 前置检查确认 `kube-controller-manager` 满足 CSR 签发条件，node2、node3 的 CSR 均已成功签发。
- node1、node2、node3 重启 kubelet 后节点均恢复 `Ready`，现有工作负载保持运行；三台服务端证书均已完成切换。
- kubelet 服务端证书默认有效期约一年，证书轮换需要再次审批 CSR；当前未规划自动审批控制器。
- 未安装 firewalld 不代表云安全组已放行；`10250` 当前连通，但后续如调整安全组需重新验证。
- 不采用 `insecure_skip_verify: true`；如确需例外，必须记录原因、影响与回退条件并获得用户确认。

## 7. 下一步

1. 5A、5B、6 均已完成，11 个目标全部健康，kubelet/cAdvisor 指标查询通过；
2. 用户确认 Grafana「AIOps 主机概览」五个面板正常；
3. `TASKS.md`、`PROJECT_STATE.md`、`GLOBAL_STATUS.md`、`ISSUES.md`、`DECISIONS.md` 与交接文件已更新，`AIOPS-010` 已标记为 `DONE`。
