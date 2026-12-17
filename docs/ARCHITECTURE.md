# 候选架构

S1–S3 集群及基础采集已经验收。下文记录新增工作负载的候选布局。S4 首期优先用于集群外业务验证与手动运维。[当前交接](../HANDOFF.md)

三个工程项目共用一套 Java 电商系统。先在本机打通运营后台上架、数据库持久化和商城展示，再加入交易、库存、模拟支付、履约及售后，按用途接入缓存和消息。首版候选为一个按业务模块组织的 Java 后端和两个前端入口，部署位置以容量复核为准。[电商建设方案](COMMERCE_PLAN.md)

| 节点 | 推荐用途 | 取舍 |
| --- | --- | --- |
| S1 | 单 kubeadm 控制平面，保留资源给控制面与 etcd | 实验级单点，计划备份及恢复演练 |
| S2 | Kubernetes 工作节点，优先承载 Java 电商应用 | 从商品模块开始测量应用、数据库与中间件的容量 |
| S3 | 第二工作节点，承载轻量 AIOps 组件 | 节点数量和调度随基线容量复核 |
| S4 | 独立节点，轮换 Jenkins 构建与单节点 ELK 实验 | 公网隔离，不加入默认集群，两个重型负载错峰 |

S1–S3 通过内网运行控制面、节点及 CNI 互通。阶段二先验证 OS、内核、存储和网段，阶段三选定 kubeadm、兼容 CNI 和 CRI。Docker 用于练习和构建镜像，Kubernetes 优先评估 containerd。Pod、Service CIDR 按已确认网络规划。集群 API 与 kubelet 使用私网访问。

```mermaid
flowchart LR
    subgraph Internal[候选 Kubernetes 集群 · 内网]
        S1[S1 · 控制平面] --- S2[S2 · Java 电商候选节点]
        S1 --- S3[S3 · AIOps]
        S2 --- S3
    end
    S4[S4 · 独立实验节点] -. 公网链路待评审 .- Internal
```

## 数据与控制流

- **AIOps**。Prometheus 在 S3 侧从内网采集 Node Exporter、kube-state-metrics 和 kubelet/cAdvisor。Java 服务拟通过 Actuator 暴露 `/actuator/prometheus`，由 Prometheus 采集。Grafana 查询 Prometheus，告警交给 Alertmanager 路由。Python 分析关联趋势、事件和脱敏日志，建议经确认后验证处置结果。
- **CI/CD**。GitHub 提交触发 Jenkins，经质量门禁构建带提交标识的镜像并推送镜像仓库。优先由用户或受控内网执行单元拉取已验证版本，使用限定命名空间权限部署至 S2/S3，检查健康、指标与回滚。S4 可承担 Jenkins 与构建，必要时串行同机运行。Webhook 后续通过具备签名校验、TLS 和来源限制的入口接入。
- **ELK**。Filebeat 在 Linux 或集群侧收集系统、业务和容器日志，通过受控入口送 Logstash 解析与脱敏，写 Elasticsearch，再由 Kibana 查询。以请求 ID、服务、版本及时间戳关联多服务日志、发布记录和 Prometheus 指标。先小批量验证链路，再扩展索引与保留策略。
- **S4 跨公网采集**。默认先留空。需要统一采集时评估受限 TLS 通道，日志可由内网出站主动发送到 S4 的 Logstash 入口，S4 指标可在本机代理采集后经批准的 HTTPS 接收端上送。仅开放经评审的接收端口，限制安全组与主机防火墙来源，校验证书并使用 mTLS 或限定权限的身份，验证拒绝未授权访问。保留队列与重试预算。Elasticsearch、Prometheus、Grafana、集群 API 和 kubelet 不直接暴露公网。

## 容量与阶段切换

每台仅 4GB。先测系统余量，再设请求/限制、Prometheus 保留期与指标基数上限、日志摄入与保留上限、Jenkins 构建并发和磁盘配额。单节点 ELK 从合成样本、短保留、小堆和分时实验起步，依据实际 JVM、磁盘与查询开销决定是否扩容。三个项目集成演示使用最小业务与告警链路，按需顺序回放发布和日志证据。切换阶段前备份业务数据、配置和验收证据，并确认恢复方式后再重置实验环境。
