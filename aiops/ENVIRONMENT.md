# AIOps 智能运维平台 环境

当前以[全局环境的统一镜像后基线](../docs/ENVIRONMENT_OVERVIEW.md)为准。S1–S3 为 OpenCloudOS 9.6，同一 VPC，节点标识唯一，用户确认重装后私网 ICMP 与 TCP/22 六向通过。云侧配置和安全策略按用户确认接受，不重审细节。S4 独立，S3/S4 私网地址重复正常。S4 的公网业务入口和管理链路尚未实测，不假定可以访问集群私网。

尚未部署。目标组件版本、数据盘、端口、资源预算及验证证据待补充。真实凭证仅在本机安全保存，Agent 默认无 SSH 权限，实施由用户手动执行。

## S2 软件源预检（2026-12-04）

- `rpm -q` 确认 `containerd`、`containerd.io`、`runc`、`kubeadm`、`kubelet`、`kubectl` 均无已安装的同名 RPM。
- 已启用 `AppStream`、`BaseOS`、`EPOL`、`extras`。`AppStream` 提供 `containerd.x86_64` 版本 `1.7.29-1.oc9`、`1.7.29-2.oc9`、`1.7.29-3.oc9`，以及 `runc.x86_64` 版本 `1.3.3-3.oc9`、`1.3.3-4.oc9`。
- 分包补查确认 `containerd.io`、`kubeadm`、`kubelet`、`kubectl` 在当前启用仓库均返回 `No matching Packages to list`。可见的 `containerd` 候选均为 1.7.x，未满足原提案中优先核验的 2.3.x。尚无版本锁定或软件源变更。
- S2 对候选 Kubernetes 1.36 RPM 仓库的 `repomd.xml` 发起 HTTPS GET，用户回传最终状态 `HTTP 200`。仅记录元数据端点可达，不代表已核验候选包或签名。

## 节点基础软件安装进度（2026-12-04）

- S1：`kubeadm`、`kubelet`、`kubectl` `1.36.7-150500.1.1`、`runc 1.3.3-4.oc9`、`containernetworking-plugins 1.3.0-9.oc9` 已安装。改从 `AppStream` 安装 `containerd 1.7.29`，用户回传无报错，containerd 与 kubelet 已启用。
- S2：Kubernetes RPM 与 containerd 已安装，服务已启用。
- S3：Kubernetes RPM 与 containerd 已安装，服务已启用。

## containerd 安装方式变更（2026-12-04）

- GitHub 静态包下载在 S1 连续失败（`curl (56)`），推断为跨境网络不稳定，非版本问题。
- 改为使用已启用的 `AppStream` 仓库安装 `containerd 1.7.29-*.oc9`，避免依赖 GitHub。偏离原 `2.3.x` 候选，属于为推进安装的临时取舍，版本在集群稳定后再评估升级。

## S1 初始化首次尝试（2026-12-04）

- 内网 IP 探测结果 `10.0.4.8`，`--node-ip` 与 `--apiserver-advertise-address` 指向内网，符合预期。
- `kubeadm init` 报错：从 `registry.k8s.io` 拉取 `kube-apiserver:v1.36.7` 时 `TLS handshake timeout`，境外镜像仓库不可达，与 GitHub 下载失败的成因一致。
- 另有两处非致命告警：containerd 1.7.29 未实现 CRI `RuntimeConfig` 方法（1.36 回退到 kubelet cgroup 配置，1.37 将移除该回退）；containerd 默认 pause 镜像 `3.8` 与 kubeadm 期望的 `3.10.2` 不一致。
- 处理：改用国内镜像仓库 `registry.aliyuncs.com/google_containers` 预拉镜像，并把 containerd 的 `sandbox_image` 指向同一镜像源的 `pause:3.10.2`。
- 结果：`kubeadm init` 成功，S1 控制平面已建立，`kubectl get nodes` 可访问（预期 `NotReady`，待装 CNI）。

## 集群初始化进度（2026-12-04）

- S1：控制平面就绪，`--apiserver-advertise-address` 与 `--node-ip` 均为内网 `10.0.4.8`。
- S1 与 worker 之间的节点通信走内网；S4 不参与集群。
- 下一步：S1 安装 Flannel，S2/S3 设置 `--node-ip` 后以 `kubeadm join` 加入。

## 国内源约定（2026-12-04）

- Kubernetes 组件镜像：`registry.aliyuncs.com/google_containers`（S1 初始化时使用）。
- 容器运行时：`AppStream` 的 `containerd 1.7.29`。
- 轩辕镜像专属域名（2026-12-04 起）：真实前缀记作占位符 `<XUANYUAN_ID>`，按 registry 映射。
  - `docker.io` → `<XUANYUAN_ID>.xuanyuan.run`
  - `registry.k8s.io` → `<XUANYUAN_ID>-k8s.xuanyuan.run`
  - `ghcr.io` → `<XUANYUAN_ID>-ghcr.xuanyuan.run`
  - `quay.io` → `<XUANYUAN_ID>-quay.xuanyuan.run`
  - `docker.elastic.co` → `<XUANYUAN_ID>-elastic.xuanyuan.run`
  - `nvcr.io` → `<XUANYUAN_ID>-nvcr.xuanyuan.run`
  - `registry.gitlab.com` → `<XUANYUAN_ID>-gitlab.xuanyuan.run`
- 真实前缀只写入服务器配置，不入库。GitHub 上的清单/文件仍经国内代理下载，或在用户提供对应代理域名后替换。
- 接入方式：采用 containerd 推荐的 `config_path` + `hosts.toml`（`/etc/containerd/certs.d/<registry>/hosts.toml`）。早期尝试的 `[plugins...registry.mirrors]` 旧写法在 1.7 已废弃，且未生效——containerd 回退直连 `registry-1.docker.io` 并超时，已弃用。
- 验证方式补充：`ctr images pull` 默认不读取 CRI 的 registry 配置，直连上游仓库，不能用来验证镜像加速。需加 `--hosts-dir /etc/containerd/certs.d`，或改由 kubelet 实际拉取（例如 Flannel DaemonSet）来验证。
- 整改（2026-12-04）：kubelet/CRI 无需改动，已通过 `config_path` 生效。命令行侧：为 `ctr` 加 `--hosts-dir` 别名，并安装 CRI 感知的 `crictl` 作为日常拉镜像与排障工具。长期可通过升级 containerd 2.x 让 `ctr` 默认读取 hosts 目录。

## 集群互联待放行端口（2026-12-04）

- 现象：node3 无法连 `10.0.4.8:6443`，join 停在 discovery 阶段。此前只验证过私网 ICMP 与 TCP 22，未验证 6443。
- 需在云安全组或主机防火墙放行 S1–S3 内网互访：`6443/tcp`（API Server）、`10250/tcp`（kubelet）、`8472/udp`（Flannel VXLAN），后续按需加 `2379-2380`、`10257/10259`、NodePort 段。仅限内网，不对公网开放。
- 2026-12-04 用户开通防火墙后，S2、S3 成功 join。

## CNI 插件路径（2026-12-04）

- Flannel DaemonSet 在 node1/node2/node3 均 Running。**此处当时的"VXLAN 正常"仅依据组件 Running，未实测跨节点数据面**；2026-12-08 复测发现 S1–S3 安全组未放行 `8472/udp`，跨节点 Pod 网络实际不通，补放行后恢复，见[诊断](diagnostics/history/2026-12-08-AIOPS-007-grafana-502-crossnode-vxlan.md)。
- CoreDNS 因缺少 `loopback` 插件无法建 sandbox：RPM 的 `containernetworking-plugins` 位于 `/usr/libexec/cni`，而 containerd 默认 `bin_dir = /opt/cni/bin`。
- 处理：把基础插件放入 `/opt/cni/bin`，与 Flannel initContainer 写入的位置一致。

## 集群就绪（2026-12-04）

- node1(10.0.4.8, control-plane)、node2(10.0.0.3)、node3(10.0.0.4) 均 `Ready`，Kubernetes v1.36.7，containerd 1.7.29-3.oc9。
- kube-system 与 kube-flannel 下组件均 Running，CoreDNS 分布在 node2/node3。
- 主机层监控尚未开始（AIOPS-005 暂缓）。

## 主机层监控部署（2026-12-06，已按用户确认结案）

- 用户在 S1 执行 `kubectl apply` 部署 `monitoring` 命名空间的 node-exporter DaemonSet（hostNetwork/hostPID，tolerations 覆盖控制面污点）与 headless Service，镜像 `quay.io/prometheus/node-exporter:v1.8.2`，按目标 registry 经轩辕 `-quay` 加速。
- 三台放行内网 `9100/tcp`；2026-12-07 查明放行渠道为云安全组（主机 `firewalld` 未启用、未安装 `firewall-cmd`），S2 曾漏配并已补齐，原"放行渠道与一致性未回传"缺口关闭，见下方"监控采集部署与运行故障"。
- 用户 2026-12-06 确认执行与验证通过（三台 node-exporter 就绪、`9100` 返回主机指标）。结案依据为用户确认，脱敏原始输出未归档；需要补档时按[监控交接](handoffs/2026-12-04-AIOPS-005.md)的证据清单采集。

## 监控采集部署与运行故障（2026-12-07）

- Prometheus：`monitoring/prometheus` 单副本 Deployment 落在 node3（`nodeSelector`），`hostPath /var/lib/prometheus` 挂到容器 `/prometheus`，ConfigMap 静态抓取三台 `9100` 与自身 `9090`。用户执行阶段 B 并确认四个抓取目标 `up`、`up{job="node-exporter"}` 三系列为 `1`；脱敏原始输出未归档。形态见[决策记录](DECISIONS.md)，方案见[采集交接](handoffs/2026-12-07-AIOPS-006.md)。
- 运行故障 1（已处置）：Prometheus 容器启动即 panic，`open /prometheus/queries.active: permission denied`。根因：官方镜像以非 root（UID 65534）运行，`hostPath` 数据目录为 `root:root 0755`。处置：`/var/lib/prometheus` 属主改为 `65534:65534`。见[诊断](diagnostics/history/2026-12-07-AIOPS-006-prometheus-crashloop.md)。
- 运行故障 2（已处置）：S2（node2）`10.0.0.3:9100` 抓取 `context deadline exceeded`（时长≈`scrape_timeout`，被静默丢弃而非拒绝）。node2 主机侧正常（`node_exporter` 监听 `*:9100`、本机可读、`firewalld` inactive）；根因为云安全组未放行 S2 内网 `9100/tcp`。处置：云安全组补放行（仅内网）后四目标全 `up`。见[诊断](diagnostics/history/2026-12-07-AIOPS-006-s2-9100-securitygroup.md)。
- 约定：监控组件容器数据目录须对镜像运行用户可写（Prometheus/Grafana 均为非 root）；重装或换节点须重建属主或由初始化脚本保证。
