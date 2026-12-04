# AIOps 智能运维平台 架构决定

## 初始提案 001

- 状态为拟议，待环境数据与评审确认。
- 建议。优先走 S1–S3 内网采集，先主机再集群和业务。S4 远端指标暂不接入。
- 影响。先完成基础盘点。未经评审不跨公网开放监控端口。
- 复核依据为 [候选架构](../docs/ARCHITECTURE.md)和 [reviews/](reviews/README.md) 中的后续评审证据。

后续决定记录日期、背景、备选方案、采用理由、影响、状态与复核条件。

## 2026-12-03：长期学习实验与首个验收场景

用户已统一到 OpenCloudOS 9，避免为短期统一而把 S3 换回 CentOS Stream 9。学习重点是部署、调度、升级、排障及监控，业务复杂度不是验收目标。

用户确认需要调度到 S3，因此首期按 S1 单控制面、S2/S3 双 worker 设计，不采用“S3 只做集群外监控”的备选。S3 监控须给测试 Pod 留余量；S4 保持独立，拟用 NGINX 作入口、Ansible 按需人工运行。首个验收目标已认可：从 S4 请求同一 URL，观察 S2 的测试 Pod 被替代、新 Pod 在 S3 就绪，用事件和指标解释实际中断。以上是设计与目标，不是部署结果。

版本是候选而非锁定：拟从 Kubernetes 1.36.7 向 1.37.x 做升级实验，优先核验 containerd 2.3.x 和 Flannel VXLAN。以 S2 的包来源及实施日的支持矩阵为准；若无匹配包，停在选型，不自行添加源。单控制面的备份恢复、S4 的公网 HTTPS 业务端点与运维身份隔离均为后续放行条件。

## 2026-12-04：境外源不可达，统一改用国内镜像

- 现象：`pkgs.k8s.io` 可访问，但 `registry.k8s.io` 拉镜像 `TLS handshake timeout`，GitHub release 下载 `curl (56)` 失败；境外源在本环境不稳定或不可达。
- 决定：镜像、清单、软件包统一走国内源。Kubernetes 组件镜像用 `registry.aliyuncs.com/google_containers`；容器运行时用 `AppStream` 的 `containerd`；`docker.io` 镜像经 containerd 镜像加速器拉取；GitHub 上的清单/二进制经国内代理获取。
- 影响：引入第三方镜像与代理依赖，可用性随其变化。每个来源记入[项目环境](ENVIRONMENT.md)，失效时便于替换；不因换源而跳过签名或校验。

## 2026-12-04：改用轩辕镜像（xuanyuan.run）专属域名

- 用户提供轩辕镜像的个人专属加速域名，按目标仓库分别映射。已知映射（前缀 `<XUANYUAN_ID>`）：Docker Hub `<XUANYUAN_ID>.xuanyuan.run`（无后缀）、`-ghcr`、`-quay`、`-elastic`、`-k8s`、`-nvcr`、`-gitlab`。
- 决定：containerd 按目标 registry 配置镜像加速，覆盖 `docker.io`、`registry.k8s.io`、`ghcr.io`、`quay.io`、`docker.elastic.co`、`nvcr.io`、`registry.gitlab.com`。
- 安全：专属域名前缀视同凭证，仓库内只保留占位符 `<XUANYUAN_ID>`，真实值只存在于服务器配置与用户本机。
