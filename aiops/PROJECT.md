# AIOps 智能运维平台

首个建设项目。以 Docker、Kubernetes 和 Java 电商系统为基础，使用 Node Exporter、Prometheus、Grafana、Alertmanager、kube-state-metrics、kubelet/cAdvisor 或适用采集方案和 Python AI 分析程序。[电商建设方案](../docs/COMMERCE_PLAN.md)

1. 主机层覆盖 CPU、内存、磁盘、网络、负载，并用 Grafana 展示。
2. 集群层覆盖 Node、Pod、Deployment、StatefulSet、容器 CPU/内存、资源使用率、重启与异常状态。
3. 业务层覆盖请求量、QPS、成功率、延迟、错误率和订单等核心指标。
4. 告警覆盖 Prometheus 规则、分级、路由、聚合、降噪和通知。
5. 智能分析覆盖异常检测、趋势、多指标关联、事件聚合、根因分析、AI 诊断和修复建议。获得授权后，在隔离实验中验证有界的自动化运维、故障注入和恢复。用户确认执行边界与停止条件。

以真实实验链路演示采集、告警、诊断、处置、恢复与效果验证。与 CI/CD 关联版本，与 ELK 关联日志证据。
