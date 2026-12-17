# 面板上的线从哪里来？

浏览器打开 Grafana 面板时，Grafana 按面板的查询表达式和时间范围去 Prometheus 取数据。Prometheus 返回按时间排列的样本，Grafana 用图例、单位和坐标轴把它们画出来。

在 Explore 选择 Prometheus 数据源，查询 `node_load1{job="node-exporter"}`。每条曲线对应一台主机的 1 分钟平均负载。图例用 `{{instance}}` 区分主机。负载表示对系统执行资源的需求，包含等待某些 I/O 的任务，单位选普通数值。

**面板空白时**　用相同数据源和时间范围把原查询放到 Explore。若已有样本，优先看面板变量、转换和显示选项。若查询也失败，先看 Grafana 报错指向数据源连接还是查询表达式。

**复盘**　“主机概览”由配置文件提供，面板通过固定的数据源标识 `prometheus` 找到数据源。自己练习用独立仪表盘，手工内容保存在 S3 的 Grafana 数据库里。[面板配置](../../aiops/handoffs/2026-12-08-AIOPS-008.md) · [手工练习](../../aiops/handoffs/2026-12-10-AIOPS-009.md)
