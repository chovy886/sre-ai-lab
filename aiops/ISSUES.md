# AIOps 智能运维平台 问题记录

| 编号 | 状态 | 问题 | 跟进人 | 关闭条件 |
| --- | --- | --- | --- | --- |
| AIOPS-ISSUE-001 | 已关闭 | S1–S3 同一 VPC且子网/路由允许互通，六个私网方向的 ICMP 与 TCP 22 均已验证可达；S4 独立且不接入 S1–S3 私网，地址重复因隔离而正常。用户明确确认云服务配置和安全策略均无问题，本项目按用户确认接受，不继续追查云侧规则细节；未独立审计具体云规则 | Agent2 | 2026-12-03 用户确认云服务配置与安全策略符合要求；环境基线及网络验证结果已归档 |
| AIOPS-ISSUE-002 | 开放 | S2 当前启用仓库没有匹配的 Kubernetes 组件包，现有 containerd 候选与原提案不符 | Agent2 | 在 `AIOPS-003` 中复核候选来源及初装和升级兼容性，记录用户确认的方案 |
| AIOPS-ISSUE-003 | 已关闭 | node3 的 `kubeadm join` 曾卡在 `[discovery]`：连 `https://10.0.4.8:6443` 持续超时，CRI 检查本身正常。根因为内网防火墙未放行 6443/tcp | Agent2 | 2026-12-04 用户开通防火墙后 join 成功 |
| AIOPS-ISSUE-004 | 已关闭 | CoreDNS Pod 曾因缺 `loopback` 插件无法建 sandbox：RPM 装到 `/usr/libexec/cni`，containerd 默认 `/opt/cni/bin` | Agent2 | 2026-12-04 复制插件到 `/opt/cni/bin` 后 CoreDNS Running |
| AIOPS-ISSUE-005 | 已关闭 | Prometheus（`monitoring`，node3）容器启动即 panic：`open /prometheus/queries.active: permission denied`。根因：官方镜像以非 root（65534）运行，hostPath `/var/lib/prometheus` 为 `root:root 0755`，进程无写权限 | Agent2 | 2026-12-07 把数据目录属主改为 `65534` 后容器恢复 Running；诊断见 [diagnostics/history/2026-12-07-AIOPS-006-prometheus-crashloop.md](diagnostics/history/2026-12-07-AIOPS-006-prometheus-crashloop.md) |
| AIOPS-ISSUE-006 | 已关闭 | S2（node2）`10.0.0.3:9100` 抓取 `context deadline exceeded`。node2 主机侧正常（`node_exporter` 监听、本机可读、无 firewalld），根因为云安全组未放行该实例内网 `9100/tcp` | Agent2 | 2026-12-07 云安全组补放行内网 `9100` 后四目标全 `up`；诊断见 [diagnostics/history/2026-12-07-AIOPS-006-s2-9100-securitygroup.md](diagnostics/history/2026-12-07-AIOPS-006-s2-9100-securitygroup.md) |
| AIOPS-ISSUE-007 | 已关闭 | Grafana（node3）经数据源代理查询 Prometheus 返回 `502`，日志为 `lookup prometheus.monitoring.svc.cluster.local: Try again`。逐跳排查确认 CoreDNS 进程、`kube-dns` 后端与 Grafana DNS 配置均正常，跨节点方向 `node3 → 10.244.2.2` 不通且 node2 抓包 0 包。根因为 S1–S3 云安全组未放行节点间 `8472/udp`，Flannel VXLAN 封装包被丢，导致全部跨节点 Pod 网络中断 | Agent2 | 2026-12-08 云安全组补放行 `8472/udp` 后，node3 ping `10.244.2.2` 0% 丢包、dig 正常；node1 经 Grafana 代理查询 `up` 返回 `HTTP 200` 且四系列均为 `1`；诊断见 [diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md](diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md) |

运行故障记录见 [diagnostics/history/](diagnostics/history/README.md)。新增问题记录现象、影响、脱敏证据、跟进动作和关闭证据。
