# 2026-12-07 AIOPS-006 诊断：S2（node2）node-exporter 抓取超时（云安全组未放行 9100）

- 事件 ID：AIOPS-006 / 运行故障
- 时间窗：2026-12-07 08:35:54 UTC（16:35 +08，据 `lastScrape` 时间戳）
- 涉及组件：Prometheus（node3）静态目标 `10.0.0.3:9100`、node2(10.0.0.3)、云安全组
- 结论状态：根因已定位，处置已验证恢复

## 现象

Prometheus `/api/v1/targets` 中四个目标里 `10.0.0.3:9100`（S2/node2）持续 `down`；其余 `10.0.4.8:9100`（S1）、`10.0.0.4:9100`（S3）与自抓 `127.0.0.1:9090` 均 `up`。

## 事实（已确认）

- `lastError` 与时长（用户回传，节选）：

```text
"scrapeUrl":"http://10.0.0.3:9100/metrics","lastError":"Get \"http://10.0.0.3:9100/metrics\": context deadline exceeded","lastScrapeDuration":10.000609991,"health":"down"
```

- `context deadline exceeded` 且时长≈10s（= `scrape_timeout`）→ 连接被静默丢弃，而非拒绝。
- node3 主机 `curl -m5 http://10.0.0.3:9100/metrics` 空输出（超时）→ 另一个节点也连不上。
- node2 主机侧正常：`ss -lntp` 显示 `node_exporter` 监听 `*:9100`；本机 `curl 127.0.0.1:9100/metrics` 正常返回指标；`systemctl is-active firewalld` = `inactive`，`firewall-cmd` 未安装。

## 假设与置信度

| 假设 | 置信度 | 结论 |
| --- | --- | --- |
| H1 node2 云安全组未放行内网 `9100`（同网段 S2↔S3 仍受安全组约束） | 高 | 补放行后四目标恢复 `up`，确认 |
| H2 node2 上 node-exporter 未运行 | — | 排除（本机监听且本地可读） |
| H3 node2 主机防火墙拦截 | — | 排除（firewalld inactive、未安装 firewall-cmd） |
| H4 Flannel Pod→节点 路径缺陷 | — | 排除（node3→S1 跨节点 `9100` 正常） |

- 缺失证据：node2 云安全组放行前后规则原文、node1→node2:9100 结果、修复后 `targets` 四目标全 `up` 的原始输出未回传；结论依据用户确认。

## 根因分析

同网段的 node3→node2 流量仍受云安全组约束。S1、S3 已放行 `9100` 而 S2 缺失，导致从 node3（含 Prometheus Pod 覆盖网源）到 node2 的抓取请求被丢弃 → scrape 超时 → target `down`。该缺口与环境记录中长期未补的"三台 `9100` 放行渠道与一致性未回传"一致。

## 影响范围

- 仅 S2 主机指标缺失，AIOPS-006 未达标（验收要求三台 node-exporter 目标 `up`）。
- 集群与其它节点不受影响。

## 解决方案（交任务 Owner Agent2 记录）

- 在云控制台为 S2 实例入方向放行 TCP `9100`，来源限定 S1/S3 内网地址（或内网段），仅内网、不对公网开放。（已实施）
- node2 主机侧无需改动。

## 验证方式

- `targets` 四个全部 `up`；`up{job="node-exporter"}` 三个系列值为 `1`。（用户确认通过）

## 长期预防

- 将 `9100` 内网放行纳入三台统一初始化（Ansible/安全组模板），避免逐台漏配。
- 云安全组规则变更记入环境档案；同网段不等于免安全组。

## 关联

- 任务 [AIOPS-006](../../TASKS.md)
- 问题 [AIOPS-ISSUE-006](../../ISSUES.md)
- 环境 [ENVIRONMENT.md](../../ENVIRONMENT.md)
- 同期事件 [Prometheus 容器 CrashLoopBackOff](2026-12-07-AIOPS-006-prometheus-crashloop.md)
