# 商城离线镜像构建与导入（AIOPS-SHOP-007-I）

本目录提供两段手动离线交付脚本：

- S4：`build-shop.sh` 从已推送提交构建前后端镜像，导出一个归档和一个发布清单。
- S2：`import-shop.sh` 校验归档、清单和预期 SHA-256，再导入 containerd 的 `k8s.io` 命名空间。

脚本不建立 SSH、不传输文件、不调用 Docker Compose、不删除旧镜像、不修改 Kubernetes 对象，也不启动或回滚商城。用户电脑上的受控 SFTP 中转仍按[离线交付交接](../../../aiops/handoffs/shop-offline.md)执行。

当前证据是本机 Git Bash 下的模拟运行时回归，未在真实 Docker 29 或 S2 containerd 上执行。首个真实运行结果由 Agent2 按 007-A 现场记录。

## 发布清单格式

`build-shop.sh` 生成 `shop-<短提交>-r<序号>-<平台>.manifest`，内容为逐行 `key=value`。导入脚本按白名单解析，不使用 `source` 或 `eval`。

```text
format=shop-offline-release-v1
commit=<40 位完整提交>
short_commit=<12 位短提交>
sequence=<正整数序号>
tag=<短提交>-r<序号>
platform=linux/amd64
archive_name=shop-<短提交>-r<序号>-linux-amd64.tar
archive_sha256=<归档 SHA-256>
backend_ref=localhost/sre-shop/backend:<短提交>-r<序号>
backend_image_id=sha256:<后端镜像配置摘要>
frontend_ref=localhost/sre-shop/frontend:<短提交>-r<序号>
frontend_image_id=sha256:<前端镜像配置摘要>
built_at_utc=<UTC 时间>
```

`backend_image_id` 与 `frontend_image_id` 是镜像配置摘要。containerd `ctr -n k8s.io images ls` 的 `DIGEST` 列是镜像目标内容摘要，可能是 manifest 或其 index 的摘要。导入脚本会分别输出：

- `*_image_id`：与清单和归档内配置内容核对的配置摘要。
- `*_content_digest`：containerd 导入后显示并保存的目标内容摘要。

这两个值用途不同，不能互换。若归档是 OCI index，脚本按清单中的 `platform` 选出对应 manifest，再读取其配置摘要。

## S4：构建与导出

前提：

- 从仓库检出执行，目标提交已存在于本地 remote-tracking ref。脚本不联网；远端引用陈旧时先执行 `git fetch`。
- Docker daemon 可用，Docker 版本以 S4 现网盘点为准。
- Python 3 可用，用于读取导出归档中的镜像配置和平台元数据。
- 目标平台的架构与构建主机一致。当前 S2、S4 记录均为 `x86_64`，使用 `linux/amd64`。
- 输出目录位于仓库外，且归档与清单文件尚不存在。
- 同一标签的后端或前端镜像尚不存在。序号由操作者显式指定，脚本不自动递增或复用。

```bash
cd /path/to/sre-ai-lab
git fetch origin
bash applications/shop/scripts/build-shop.sh \
  --commit <已推送的完整提交> \
  --sequence 1 \
  --platform linux/amd64 \
  --output-dir /var/tmp/sre-shop-release
```

脚本通过 `git archive` 只导出指定提交中的 `applications/shop/backend` 与 `applications/shop/frontend`，随后串行构建后端、前端。它不读取工作区里的 `.env`、Compose 数据卷或其他未提交文件。主机上的当前工作区改动不会进入构建。

Docker 构建后，脚本先核对两条引用的平台，再执行 `docker save`。清单中的 `backend_image_id` 与 `frontend_image_id` 从导出归档的两条 `Config` 内容计算 SHA-256 并核对，不从 `docker image inspect .Id` 直接复制。Docker 29 使用 containerd image store 时，`.Id` 可能是 manifest 或 index 的内容摘要，与配置摘要不同。若两者不同，脚本会在 stderr 打印提示，但清单始终记录归档内可复核的配置摘要。

构建完成后，在一台可信的 S4 终端单独取得归档校验值，并保留清单：

```bash
sha256sum /var/tmp/sre-shop-release/shop-<短提交>-r1-linux-amd64.tar
cat /var/tmp/sre-shop-release/shop-<短提交>-r1-linux-amd64.manifest
```

脱敏输出示例，所有摘要均为占位符：

```text
build_result=SUCCESS
commit=<40-hex-commit>
platform=linux/amd64
tag=<12-hex>-r1
archive_name=shop-<12-hex>-r1-linux-amd64.tar
archive_sha256=<64-hex-archive-sha256>
backend_ref=localhost/sre-shop/backend:<12-hex>-r1
backend_image_id=sha256:<64-hex-config-digest>
frontend_ref=localhost/sre-shop/frontend:<12-hex>-r1
frontend_image_id=sha256:<64-hex-config-digest>
archive_path=/var/tmp/sre-shop-release/shop-<12-hex>-r1-linux-amd64.tar
manifest_path=/var/tmp/sre-shop-release/shop-<12-hex>-r1-linux-amd64.manifest
```

失败处理：

- 构建或导出失败时脚本不生成成功清单，也不删除既有镜像或数据。
- 若后端标签已创建而前端构建失败，已创建的后端标签会保留。下一次发布使用更大的新序号，禁止覆盖或复用。
- 标签、输出文件、提交、平台或架构检查失败时不调用 `docker build`。
- 2026-12-23 首次真实构建 `6d83fc0abec2-r1` 暴露了旧脚本直接把 Docker `.Id` 写入清单的问题。S2 在 `archive preflight` 阶段拒绝了配置摘要不一致的清单，未调用 `ctr images import`。修复后必须使用新序号重新构建，不能复用或手改 `r1`。

## 用户电脑：中转

继续使用现有已授权 SFTP 和管理通道，把归档、同一版本的清单与导入脚本送到 S2。归档 SHA-256 从 S4 可信终端单独抄录，并经受控通道交给 S2 操作者，不把清单中的同一行当作独立信任来源。不要开放新的公网端口，不携带 `.env`、数据库目录或凭证。

## S2：校验与导入

前提：

- 以有 containerd 访问权限的身份运行；脚本内部不调用 `sudo`。
- `ctr`、`sha256sum`、`awk`、`df`、`stat` 与 Python 3 可用。Python 3 只读取归档 JSON 元数据与 containerd 内容，不执行其中的内容。
- containerd 数据根默认 `/var/lib/containerd`，非默认部署通过 `--containerd-root` 指定。
- 归档所在文件系统可读，containerd 根目录至少有 `归档大小 × 2 + 512 MiB` 的可用空间。该余量覆盖内容存储和解包快照的首轮保守估计，现场仍须复核实际占用。

```bash
sudo bash import-shop.sh \
  --archive /path/to/shop-<短提交>-r1-linux-amd64.tar \
  --manifest /path/to/shop-<短提交>-r1-linux-amd64.manifest \
  --checksum <从 S4 可信终端取得的归档 SHA-256> \
  --containerd-root /var/lib/containerd
```

导入前依次完成：

1. 归档、清单与 containerd 根目录存在且可读，`ctr` 能访问 `k8s.io`。
2. 清单白名单字段、完整提交与短提交、顺序号、标签、两条预期引用和配置摘要格式有效。
3. 归档 SHA-256 与 S4 预期值一致，并与清单一致。
4. 归档只包含预期两条引用，且两条镜像的配置摘要、平台与清单一致。旧式 Docker 归档与 OCI layout 均会逐项核对。
5. containerd 根目录余量足够。
6. `k8s.io` 中目标标签尚不存在。

全部通过后才执行：

```bash
ctr -n k8s.io images import <archive>
```

导入后脚本重新读取 containerd 中的两条引用，解析平台对应 manifest 的配置摘要并与清单逐条比较，然后输出脱敏摘要：

```text
import_result=IMPORTED_VERIFIED
commit=<40-hex-commit>
platform=linux/amd64
tag=<12-hex>-r1
archive_name=shop-<12-hex>-r1-linux-amd64.tar
archive_sha256=<64-hex-archive-sha256>
backend_ref=localhost/sre-shop/backend:<12-hex>-r1
backend_image_id=sha256:<64-hex-config-digest>
backend_content_digest=sha256:<64-hex-containerd-target-digest>
frontend_ref=localhost/sre-shop/frontend:<12-hex>-r1
frontend_image_id=sha256:<64-hex-config-digest>
frontend_content_digest=sha256:<64-hex-containerd-target-digest>
note=content digest is the containerd image target digest; image ID is the config digest; no cleanup or cluster operation was performed
```

失败处理：

- 任一导入前检查失败时退出非零，不调用 `ctr images import`。
- `ctr images import` 失败时不输出成功摘要，不删除已有内容。
- 导入后引用缺失、平台不符或配置摘要不一致时退出非零。已导入内容保留供排查，但不得用于部署或更新 007-K 清单。
- 脚本不会自动清理失败标签、旧镜像或卷，也不会调用 `kubectl`、`systemctl` 或修改 CNI。

## 回归测试

```bash
bash applications/shop/scripts/tests/test-offline-images.sh
```

测试用 `tests/fake_docker.py` 与 `tests/fake_ctr.py` 模拟 CLI，不访问真实 Docker、containerd 或 Kubernetes。覆盖：

- Bash 语法。
- 成功构建、清单字段、归档 SHA-256、前后端顺序构建、未打包 `.env`。
- 标签复用与输出目录位于仓库内时拒绝构建。
- 提交不在 remote-tracking ref 时拒绝构建。
- 旧式 Docker 归档和 OCI layout 均可完成导入后配置摘要核对。
- 成功导入后记录并区分配置摘要与 containerd 内容摘要。
- 模拟 Docker 29 的 `.Id` 与配置摘要不相等，确认构建清单采用归档配置摘要而非运行时 ID。
- 校验值错误、平台不符、配置摘要误填内容摘要、归档缺失、空间不足、标签冲突。
- `ctr images import` 失败时不输出成功结果。
- 所有失败路径均检查没有越过导入边界；导入后的错误不冒充成功。

本机执行环境为 Windows 11 上的 Git Bash `4.4.23` 与 Python `3.14.10`，使用模拟工具完成 13 组回归。S4 Docker `29.10.2` 与 S2 containerd 的真实验证另见[007-I 交接](../../../aiops/handoffs/shop-007i.md)：修复版 `r2` 已输出 `build_result=SUCCESS` 与 `import_result=IMPORTED_VERIFIED`，归档校验值、配置摘要和内容 digest 均已核对。

## 现场回传与 007-K

Agent2 现场执行后按[任务表](../../../aiops/TASKS.md)回传脱敏结果：

- 完整提交、平台、序号与标签。
- 归档 SHA-256 是否与 S4 可信终端一致。
- 两条完整引用、各自配置摘要与 containerd 内容摘要。
- 导入前后可用空间、耗时摘要及异常类型，不含凭证或原始敏感日志。

现场 `r2` 的真实完整本地引用、配置摘要和目标内容摘要已经回传，Agent1 已将前后端镜像引用与 `SHOP_APP_VERSION` 同步到 `007-K`。MySQL、`mysqld-exporter` 和 Blackbox 不套用这两个应用镜像的交付清单，仍需分别确认来源与固定 digest。
