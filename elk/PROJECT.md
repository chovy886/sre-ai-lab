# ELK 日志分析平台

使用 Filebeat、Logstash、Elasticsearch、Kibana 收集 Linux 系统日志、Java 电商应用日志及 Kubernetes 容器日志，完成解析、脱敏、结构化、索引、生命周期管理、检索和聚合。[电商建设方案](../docs/COMMERCE_PLAN.md)

演示从业务产生日志到 Kibana 检索及错误趋势统计。通过服务、请求 ID、发布版本和时间戳做多服务关联及 Prometheus 指标对照。向 AI 诊断提供脱敏样本，验证异常分析与故障定位能力。
