# 为什么换好证书还返回 401？

Prometheus 想知道 S2 上每个容器用了多少内存。它先连接 S2 的 kubelet，访问 `https://<节点内网IP>:10250/metrics/cadvisor`。连接时，Prometheus 要确认对方确实是 S2，随后才会把自己的身份凭证发过去。

## 打开了哪个开关

三台节点原先就使用 HTTPS。TLS 是 HTTPS 中负责加密通信和校验对端身份的协议。本次改动让 kubelet 自动申请 Prometheus 能验证的服务端证书。

```yaml
serverTLSBootstrap: true
```

原证书有两处与访问方式不匹配。第一，证书由各节点自己的证书颁发机构（CA）签发，Prometheus 使用的是集群 CA。第二，证书中列出的可用名称和地址（SAN）只有主机名，Prometheus 连接时用的是内网 IP。新证书需要同时满足签发者可信和地址匹配两个条件。

## 为什么需要你审批

1. kubelet 生成证书签名请求（CSR），申请把节点身份和地址写进服务端证书。
2. 你在 S1 核对请求者和证书主体都属于正在操作的节点，签发器为 `kubernetes.io/kubelet-serving`，用途包含服务端认证，申请中的每个地址都属于该节点。这样可以防止给错误的地址签发受信任证书。
3. 人工批准后，集群签发证书，kubelet 开始使用它。Prometheus 就能用已有的集群 CA 校验证书及内网 IP。

本实验按 S2、S3、S1 的顺序处理。先在工作节点验证，再处理承载监控的 S3，最后处理单控制面 S1。更新 `kubelet-config` 模板是为了让后续加入或升级的节点继承设置。证书续期时仍需处理新的申请。

## 怎么读当时的结果

| 实际观察 | 当时能得出的结论 |
| --- | --- |
| 原证书用集群 CA 校验时出现 `self-signed certificate in certificate chain` | 签发链校验失败，检查签发机构。地址匹配还要看 SAN。 |
| 跳过校验的测试返回 401 | 服务有响应，节点身份仍待验证。 |
| 换证后，指定集群 CA、按 IP 严格校验，未携带凭证的请求返回 401 | TLS 校验已通过。kubelet 拒绝了未认证请求，符合这次测试的预期。 |
| Prometheus 携带凭证后目标 `up=1`，容器指标可查询 | 真实采集链路已经打通。 |

**复盘**　看到 401 时先问“这次请求按设计应该带身份凭证吗？”如果是 Prometheus 的正式采集请求，401 就需要排查身份认证。[身份与权限](11-rbac-serviceaccount.md) · [原始实验记录](../../aiops/handoffs/2026-12-14-AIOPS-010-kubelet-tls.md)
