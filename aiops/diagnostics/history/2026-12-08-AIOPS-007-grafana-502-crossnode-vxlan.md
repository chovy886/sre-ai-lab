# 2026-12-08 AIOPS-007 诊断：Grafana 代理查询返回 502（跨节点 VXLAN 8472 未放行）

- 事件 ID：AIOPS-007 / 运行故障
- 时间窗：2026-12-08 22:34–23:12(+08)（据 Grafana 容器日志与用户回传时间戳）
- 涉及组件：Kubernetes v1.36.7、containerd 1.7.29、Flannel VXLAN、CoreDNS、Grafana 11.1.0（`monitoring`，node3）、node1(10.0.4.8)、node2(10.0.0.3)、node3(10.0.0.4)
- 结论状态：根因已确认，处置已验证恢复

## 现象

经 Grafana 数据源代理查询 Prometheus 时返回 `HTTP 502`：

```text
logger=data-proxy-log ... path=/api/datasources/proxy/uid/PBFA97CFB590B2093/api/v1/query ...
level=error msg="Proxy request failed" err="dial tcp: lookup prometheus.monitoring.svc.cluster.local: Try again"
logger=context ... status=502 ... time_ms=5014
```

同期 `/api/health` 返回 `200`，`/api/datasources` 可正常读取，说明 Grafana 自身与数据源注册正常，故障集中在代理查询的出站解析/连接环节。

## 事实（已确认）

- Grafana `3000` 监听正常，`/api/health` = `HTTP 200`，数据源列表含 `Prometheus`（`access: proxy`，`url: http://prometheus.monitoring.svc.cluster.local:9090`）。
- 四次失败请求均为 `time_ms≈5014`，错误统一为 `lookup prometheus.monitoring.svc.cluster.local: Try again`，属解析阶段超时（约 5s），未进入 TCP 连接。
- Grafana Pod 的 `/etc/resolv.conf` `nameserver 10.96.0.10`，与 `kube-system/kube-dns` ClusterIP 一致。
- `kube-dns` EndpointSlice 有两个后端且均 `Ready: true`：`10.244.1.2`（node3）、`10.244.2.2`（node2）。
- 从 Grafana 容器（node3）直查两个后端：`10.244.1.2` 正常返回 `10.98.238.217`，`10.244.2.2` 超时 → 差异出现在跨节点方向。
- node2 宿主机直查本机 CoreDNS（`dig @10.244.2.2 ...`）1ms 返回 `10.98.238.217` → 该 CoreDNS 进程与监听正常。
- node3 宿主机直查 `10.244.2.2` 超时。`ip -d link show flannel.1` 为 VXLAN（`local 10.0.0.4`、`dstport 8472`、MTU 1450）；`ip route get 10.244.2.2` 为 `via 10.244.2.0 dev flannel.1`。
- `node3` ping `10.244.2.2`：3 发 0 收，100% 丢包。
- 在 node2 抓包 `timeout 20 tcpdump -nni any 'udp port 53 and host 10.244.2.2'` → `0 packets captured`。
- 用户确认 S1–S3 云安全组未放行节点间 `8472/udp`。

## 假设与置信度

| 假设 | 置信度 | 结论 |
| --- | --- | --- |
| H1 CoreDNS 进程/配置故障 | 低 | 排除：node2 本机查询正常应答 |
| H2 `kube-dns` 无就绪后端 | 低 | 排除：两个后端 `Ready: true` |
| H3 服务名或命名空间写错 | 低 | 排除：node2 本机解析同一域名成功 |
| H4 S1–S3 安全组未放行 `8472/udp`，VXLAN 封装包被丢 | 高 | 已由放行后复测确认 |
| H5 Flannel 路由/FDB 配置错误 | 低 | 排除：`flannel.1` 与路由正确；放行后即恢复 |

- 缺失证据：node3 侧 `tcpdump -nni eth0 'udp port 8472'` 出包记录、`bridge fdb show dev flannel.1`、安全组规则原文均未回传；现有结论依据放行前后行为对比。

## 根因分析

S1–S3 的云安全组未放行节点间 `8472/udp`。Flannel VXLAN 将跨节点 Pod 流量封装为外层 UDP，`dstport=8472` 发往对端节点内网地址。安全组丢弃该入向 UDP，导致：

1. node3 上 CoreDNS 的封装包到不了 node2，更谈不上解封装，故 node2 抓不到内层包；
2. Grafana（node3）经 `kube-dns` ClusterIP 转发到 node2 的 CoreDNS 后端时，DNS 请求长时间无应答 → Go resolver 报 `Try again` → 代理等待约 5s 后返回 `502`。

同节点路径（node3 上的 Grafana → `10.244.1.2`）不经过 VXLAN，因此正常。这也解释了为何此前的健康检查、数据源列表都通过：它们不跨节点。

## 影响范围

- 放行前，S1–S3 之间**全部跨节点 Pod↔Pod 流量中断**，包括跨节点的 CoreDNS 负载分担、Service 后端跨节点访问。
- 直接影响 AIOPS-007 的 Grafana → Prometheus 代理查询；
- 节点 `Ready`、组件 `Running`、`kubeadm join`（仅需 `6443`）均不受影响，故此前未被暴露；
- node-exporter 抓取走主机内网 `9100`（非 overlay），不受本故障影响。

## 解决方案（交任务 Owner Agent2 记录与固化）

1. （已实施）在 S1–S3 云安全组内网地址之间双向放行 `8472/udp`。
2. 顺带核对主机侧 `firewall-cmd --query-port=8472/udp` 结果为 `yes`。
3. 长期固化：将 Flannel 所需端口（`8472/udp`）连同 `6443/tcp`、`10250/tcp` 一并写入集群网络放行基线，纳入节点新增/重装检查清单。

## 验证方式

- 放行后 node3：`ping -c 3 10.244.2.2` → 2 发 2 收、`ttl=63`、`0% packet loss`（rtt avg 0.337ms）。
- 放行后 node3：`dig @10.244.2.2 prometheus.monitoring.svc.cluster.local. A` → `status: NOERROR`，1ms 返回 `10.98.238.217`。
- 放行后 node1 经 Grafana 代理查询 `up` → `HTTP 200`、`status: success`，`result` 四条系列值均为 `1`：`instance=127.0.0.1:9090`（prometheus 自抓）与 `10.0.4.8:9100`、`10.0.0.4:9100`、`10.0.0.3:9100`（三台 node-exporter）。

## 长期预防

- 新增节点或重建集群时，CNI 端口须与 API/kubelet 端口一并纳入放行基线并实测跨节点 overlay 连通（`ping` 对端 Pod IP），不能以组件 `Running` 代替数据面验证。
- 建议在 AIOPS 验收中加入一条固定的跨节点 Pod 连通性检查（如三类目标各跨节点 `ping`/`curl`）。
- Grafana/Prometheus 等跨节点查询类验收，应包含一次真实跨节点代理查询，避免同节点特例掩盖问题。

## 关联

- 任务 [AIOPS-007](../../TASKS.md)
- 问题 [AIOPS-ISSUE-007](../../ISSUES.md)
- 交接 [2026-12-07-AIOPS-007](../../handoffs/2026-12-07-AIOPS-007.md)
- 修订 [项目环境](../../ENVIRONMENT.md) 中"VXLAN 正常"的未实测结论
