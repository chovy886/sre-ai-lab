# 2026-12-14 AIOPS-010：kubelet 认证、授权与 TLS 只读复核

- 项目与 Owner：[AIOps](../PROJECT.md)、[AIOPS-010](../TASKS.md)，Agent2。
- 当前状态：阶段 5A 已部分实施。node2、node3 已开启 `serverTLSBootstrap`，经人工审批 `kubernetes.io/kubelet-serving` CSR 后使用集群 CA 签发的新服务端证书；两台均已通过集群 CA 的 TLS 校验。node1 仍使用节点自签证书，尚未处理。`AIOPS-010` 保持 `IN_PROGRESS`。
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

后续还需要处理 node1、单独实施 Prometheus 专用 ServiceAccount、最小 RBAC 和 `/metrics`、`/metrics/cadvisor` 两个抓取任务，并做完整验收。

## 6. 待确认与风险

- 2026-12-15 前置检查确认 `kube-controller-manager` 满足 CSR 签发条件，node2、node3 的 CSR 均已成功签发。
- node2、node3 重启 kubelet 后节点恢复 `Ready`，现有工作负载保持运行；node1 仍需按同样方式逐台验证。
- kubelet 服务端证书默认有效期约一年，证书轮换需要再次审批 CSR；当前未规划自动审批控制器。
- 未安装 firewalld 不代表云安全组已放行；`10250` 当前连通，但后续如调整安全组需重新验证。
- 不采用 `insecure_skip_verify: true`；如确需例外，必须记录原因、影响与回退条件并获得用户确认。

## 7. 下一步

1. 5A 前置检查和 node2、node3 的证书改造已完成；
2. 处理 node1：先保存变更前后状态，再备份配置、只追加 `serverTLSBootstrap: true`、重启并审批 node1 的 serving CSR；
3. 三台通过后，将 `serverTLSBootstrap: true` 写入 `kube-system/kubelet-config` 模板，供新节点加入和升级使用；
4. 三台 TLS 通过后，创建 Prometheus 专用 ServiceAccount 与最小 kubelet 读取 RBAC；
5. 追加 `/metrics` 与 `/metrics/cadvisor` 抓取任务，完成阶段 6 完整验收后才可标记 `AIOPS-010` 为 `DONE`。
