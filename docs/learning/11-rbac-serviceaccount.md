# Prometheus 能读指标，还能做什么？

上一步由 Prometheus 验证 kubelet 的证书。接下来方向反过来，kubelet 需要确认谁来读指标，以及这个身份可以做哪些事。

| 组件或配置 | 这次实验中的作用 |
| --- | --- |
| ServiceAccount（服务账号） | 给 Prometheus Pod 分配专用身份 `monitoring/prometheus`。 |
| Token（身份凭证） | Kubernetes 把短期凭证挂载给 Pod。Prometheus 发请求时携带它，kubelet 通过 API Server 核验身份。 |
| ClusterRole（集群角色） | 写明允许哪类动作。本次新增的规则只有 `get nodes/metrics`，即读取节点指标。 |
| ClusterRoleBinding（集群角色绑定） | 指定谁获得上面这份权限。 |

RBAC 是基于角色的访问控制。本实验的 kubelet 会向 API Server 查询授权结果。直接访问的 `/metrics` 和 `/metrics/cadvisor` 都对应 `nodes/metrics` 这项权限。`nodes/proxy` 允许更广泛的代理访问，实验中的直接采集只需要指标权限。

**怎么读验收结果**　当时专用身份检查显示，读取指标为 `yes`，节点代理和服务代理均为 `no`。随后两个抓取任务各有三条 `up=1`，容器指标能够查询。这几项分别验证了授权范围和实际采集效果。

**复盘**　若正式采集返回 401，先核对服务账号和凭证是否被正确使用。若返回 403，优先核对该身份被授予的动作和资源。只需反馈错误类别和相关身份名，凭证内容留在集群内。[授权与采集记录](../../aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)
