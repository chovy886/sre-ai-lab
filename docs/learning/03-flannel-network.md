# 节点 Ready，为什么 Grafana 还会返回 502？

Grafana 在 S3 上用服务名查询 Prometheus。它先向集群 DNS 请求地址，DNS 请求可能到 S3 的 CoreDNS，也可能到 S2 的 CoreDNS。即使 Grafana 与 Prometheus 在同一节点，这次解析也可能跨节点。

Flannel 用 VXLAN 把跨节点 Pod 的数据包封装进节点间的 UDP 报文。本实验使用 `8472/udp`。当时同节点的 DNS 后端能应答，跨节点的后端超时，Grafana 记录了 `lookup ... Try again`。补齐内网安全组规则后，跨节点 DNS 恢复，Grafana 代理查询返回 200。[故障记录](../../aiops/diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md)

**复盘**　节点 Ready 表示节点报告自己具备运行 Pod 的条件。验证业务链路时，一次经过实际服务名的查询能同时覆盖解析、连接和服务响应。
