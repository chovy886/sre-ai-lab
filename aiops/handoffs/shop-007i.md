# 007-I 商城离线镜像构建与导入脚本交接

> 2026-12-23：状态为 `DONE`。首次真实构建 `6d83fc0abec2-r1` 在 S2 预检发现清单误用了 Docker 29 的 manifest/index 内容摘要，导入在调用 `ctr images import` 前被正确阻止。Agent1 改为从导出归档的实际配置 blob 计算并核对 `*_image_id`，修复随后提交推送。Agent2 与用户使用新序号 `r2` 完成真实构建、传输和 S2 导入，结果为 `IMPORTED_VERIFIED`，两条引用、配置摘要和 containerd 内容 digest 均已核对。

## 任务与状态

| 字段 | 内容 |
| --- | --- |
| 任务 | `AIOPS-SHOP-007-I`，见[任务表](../TASKS.md) |
| Owner | Agent1 |
| 基线 | 应用提交 `6d83fc0abec2422ed1fc199ca3a66acacebcb705`、脚本修复提交 `0d2b0aab206303c8a2fbcabeaac0e6e2a5a15fb9` |
| 状态 | `DONE`，r1 被预检拒绝且未导入；修复版 `r2` 已完成真实构建、传输与 S2 导入，配置摘要和内容 digest 核对通过 |
| 写集 | `applications/shop/scripts/`、`applications/shop/README.md`、本交接和对应台账行 |
| 范围 | 只构建、导出、搬运前校验和向 containerd 导入镜像；不部署、不清理旧镜像或卷、不改集群 |

## 交付内容

- [build-shop.sh](../../applications/shop/scripts/build-shop.sh)：在 S4 从用户指定的已推送提交通过 `git archive` 导出干净后端与前端目录，串行执行 Docker 构建。固定使用 `localhost/sre-shop/backend:<短提交>-r<序号>` 与 `localhost/sre-shop/frontend:<短提交>-r<序号>`，序号由操作者显式指定，任一标签已存在即停止。构建后执行一次 `docker save`，从导出的 `manifest.json` 或 OCI layout 读取两条镜像的 `Config` blob，计算 SHA-256 并核对平台，再把配置摘要写入 `shop-offline-release-v1` 清单。
- [import-shop.sh](../../applications/shop/scripts/import-shop.sh)：在 S2 解析白名单清单，核对完整提交、短提交、序号、标签、两条引用、配置摘要、归档文件名、归档 SHA-256、目标平台、空间和标签冲突。只有全部通过才执行 `ctr -n k8s.io images import`。导入后从 containerd 重新读取两条引用，解析平台对应 image manifest 的配置摘要并与清单比较，分别输出镜像配置 ID 与 containerd 显示的内容 digest。
- [scripts/README.md](../../applications/shop/scripts/README.md)：按 S4、用户电脑、S2 分组的命令、发布清单字段、脱敏摘要示例、失败保护和现场回传项。
- [test-offline-images.sh](../../applications/shop/scripts/tests/test-offline-images.sh)：模拟运行时回归入口；`fake_docker.py` 与 `fake_ctr.py` 仅用于本地测试，不是现场工具。

## 发布清单与摘要语义

清单使用逐行 `key=value`，导入端不使用 `source` 或 `eval`。必填字段为：

```text
format
commit
short_commit
sequence
tag
platform
archive_name
archive_sha256
backend_ref
backend_image_id
frontend_ref
frontend_image_id
built_at_utc
```

三组摘要分别核对，不能互换：

- `archive_sha256`：整个 tar 归档的 SHA-256。由 S4 可信终端单独抄录，经受控通道交给 S2，导入脚本同时与归档实际值和清单值比较。
- `backend_image_id` / `frontend_image_id`：镜像配置内容摘要。构建端从导出归档的配置 blob 计算，导入前从归档配置内容独立复核，导入后从 containerd 内容存储的平台对应 manifest 解析配置摘要并与清单比较。
- `backend_content_digest` / `frontend_content_digest`：containerd `images ls` 显示的目标 digest，可能是 image manifest 或其 index 的摘要。导入脚本只记录和回传，不把它当作镜像配置 ID。

归档支持旧式 Docker archive 的 `manifest.json` 和 OCI image layout 的 `index.json`。OCI index 按清单平台选出唯一 manifest，再核对配置 blob。Docker 29 使用 containerd image store 时，`docker image inspect .Id` 可能是 manifest/index 内容摘要，不能直接当作配置摘要写入清单；修复后的构建脚本只把 `.Id` 用作诊断提示，清单值始终来自导出归档配置 blob。

## 2026-12-23 首次现场构建与预检结果

- S4 从 `6d83fc0abec2422ed1fc199ca3a66acacebcb705` 真实构建 `6d83fc0abec2-r1`，归档 `shop-6d83fc0abec2-r1-linux-amd64.tar` 为 `181371392` 字节，S4 `sha256sum` 与清单 `archive_sha256` 均为 `c72125d2afe795106603288a201ebcd3ebf6de8f404279e6b6218f3589256c11`。归档同时包含 `manifest.json`、`index.json` 与 `oci-layout`。
- 构建端旧脚本把 `docker image inspect .Id` 写入清单：后端 `sha256:b5e232423bf2ec10b757e0ad3d10ce8649db528f2b71baa586c22139b3961e43`，前端 `sha256:62ab536dac68d09b4431f59f5e477bc6987bc15f7d90b85eaaf62b213ccc6203`。
- 归档 `manifest.json` 中两条引用的实际配置 blob 为后端 `abfb822f01c5d8b5dcbf14dd52b88c297a080b53980c978b519eea0dda18143a`、前端 `f0e7a26c33c91eff1281ab7edc01b89f1f606144e32dfe3b1f5dd2efa9dfac5c`。S2 导入脚本在 `archive preflight` 阶段先发现后端不一致并退出，未调用 `ctr images import`，`k8s.io` 中未产生 `r1` 引用。详见[现场记录](shop-s2.md)与 [AIOPS-ISSUE-014](../ISSUES.md)。
- 修订：`build-shop.sh` 不再把 Docker `.Id` 当作配置 ID，改为在 `docker save` 后解析归档内的 `Config` blob，计算 SHA-256、核对两条预期引用与平台，并检验两个配置摘要不同；若 Docker `.Id` 与归档配置摘要不同，只在 stderr 提示。
- `r1` 的归档、镜像、标签和清单保留供取证，不手工修改、不绕过导入校验，也不用于更新 007-K。修复后的下一次发布使用新序号 `r2`。

## 2026-12-23 r2 真实现场结果

- S4 使用修复提交 `0d2b0aab2063` 的构建脚本，对应用提交 `6d83fc0abec2422ed1fc199ca3a66acacebcb705` 重新构建，输出 `build_result=SUCCESS`。归档 `shop-0d2b0aab2063-r2-linux-amd64.tar` 的 SHA-256 为 `7289eefd19d69d02f4025c93ddab490eb8fbaf5f25a14b07a95b4ffbb37e2e26`，S4 独立校验与清单一致。
- 后端引用 `localhost/sre-shop/backend:0d2b0aab2063-r2`，配置摘要 `sha256:abfb822f01c5d8b5dcbf14dd52b88c297a080b53980c978b519eea0dda18143a`；前端引用 `localhost/sre-shop/frontend:0d2b0aab2063-r2`，配置摘要 `sha256:f0e7a26c33c91eff1281ab7edc01b89f1f606144e32dfe3b1f5dd2efa9dfac5c`。这与 `r1` 归档内的实际配置 blob 一致，证明 `r2` 清单取的是配置摘要。
- S2 对中转后的归档独立计算 SHA-256，结果与 S4 可信值和清单一致。用户执行真实导入后输出 `import_result=IMPORTED_VERIFIED`，耗时约 `9.279` 秒。后端内容 digest 为 `sha256:e49f4233ccf20be81097ca717f92d587e7f3a53f1070657361e03467adfb929f`，前端为 `sha256:a20bbb5a282969c35fca6cb50f7142f183f54d79e4019ea7229491c09878fb63`，均与 S4 Docker 诊断值一致；导入后配置摘要仍与清单一致。
- 导入后 S2 根盘可用 `57949515776` 字节，约 `53.97 GiB`；相对中转前已用空间增加 `1011953664` 字节，约 `965.07 MiB`。该差值包含保留的 `r1`、`r2` 归档和解包内容，不能全部算作镜像解包占用。导入没有删除旧镜像、修改 Kubernetes 或启动业务。详细脱敏现场记录见 [shop-s2.md](shop-s2.md)。

## 本地验证

执行环境：Windows 11、Git Bash `4.4.23`、Python `3.14.10`。Docker、containerd、Kubernetes 均为模拟工具，没有连接真实守护进程。

执行命令：

```bash
bash applications/shop/scripts/tests/test-offline-images.sh
```

最终结果：**13 组全部通过**。

| 回归组 | 结果 |
| --- | --- |
| 两个脚本 Bash 语法 | 通过 |
| 成功构建、清单字段、归档 SHA-256、前后端串行、未打包 `.env`、Docker `.Id` 不与配置摘要混用 | 通过 |
| 标签复用与输出目录在仓库内时拒绝构建 | 通过 |
| 提交不在 remote-tracking ref 时拒绝构建 | 通过 |
| 旧式 Docker archive 导入成功，配置摘要与内容 digest 分开记录 | 通过 |
| 导入后标签冲突在 `ctr images import` 前停止 | 通过 |
| 归档校验值错误在导入前停止 | 通过 |
| 平台不符在导入前停止 | 通过 |
| 把内容 digest 填入配置 ID 字段时在导入前拒绝 | 通过 |
| 归档路径缺失在导入前停止 | 通过 |
| containerd 空间不足在导入前停止 | 通过 |
| `ctr images import` 失败不输出成功结果 | 通过 |
| OCI layout 构建与导入成功 | 通过 |

模拟 Docker 刻意让 `.Id` 与配置 blob 摘要不同，确认构建清单采用归档配置摘要而非运行时 ID。13 组回归证明本次修订、脚本分支、JSON/tar 解析、清单校验和失败边界在合成输入下按预期工作。`r2` 真实现场结果另行证明构建、传输与 S2 containerd 导入成功。

## Agent2 现场步骤（已完成，保留作审计记录）

前置：用户提交并推送本轮修复后，S4 `git fetch` 并取得包含修复的脚本；将同一版本修复后的导入脚本送到 S2 受控执行位置。以下命令复用已推送的应用提交 `6d83fc0abec2422ed1fc199ca3a66acacebcb705`，使用新序号 `2`，不触碰 `r1` 产物。

### S4 构建

```bash
git fetch origin
bash applications/shop/scripts/build-shop.sh \
  --commit 6d83fc0abec2422ed1fc199ca3a66acacebcb705 \
  --sequence 2 \
  --platform linux/amd64 \
  --output-dir /var/tmp/sre-shop-release
sha256sum /var/tmp/sre-shop-release/shop-6d83fc0abec2-r2-linux-amd64.tar
```

检查：构建按后端、前端顺序完成；两条引用未被复用；归档与清单存在；`platform` 与节点一致；记录构建前后 Docker 数据占用和主机可用内存。失败时保留现有运行负载、卷和旧镜像，不回传凭证。

### 用户电脑中转

用现有已授权 SFTP 将归档、同版本清单和导入脚本送到 S2；把 S4 可信终端取得的归档 SHA-256 经现有获准通道交给 S2 操作者。不新增公网端口，不传 `.env`、数据库目录、私钥或令牌。

### S2 导入

```bash
sudo bash import-shop.sh \
  --archive /path/to/shop-6d83fc0abec2-r2-linux-amd64.tar \
  --manifest /path/to/shop-6d83fc0abec2-r2-linux-amd64.manifest \
  --checksum <S4 可信终端取得的归档 SHA-256> \
  --containerd-root /var/lib/containerd
```

检查：脚本只在全部预检通过后调用一次导入；输出 `IMPORTED_VERIFIED`；两条引用、配置 ID 与 containerd 内容 digest 分别记录；不改 Kubernetes、不清理旧镜像或卷。若失败，不进入 007-B/C，保留当前节点状态并回传失败阶段与脱敏摘要。

回传字段：

- 完整提交、平台、序号与标签。
- 归档 SHA-256 是否与 S4 可信值一致。
- 两条完整引用、各自 `image_id` 与 `content_digest`。
- 导入前后可用空间、耗时摘要和异常类型。
- 原始日志若含主机名、路径、凭据或内部地址，先脱敏。

## 后续

1. `AIOPS-SHOP-007-I` 与 `AIOPS-ISSUE-014` 已依据 `r2` 真实构建、传输校验、导入和摘要核对证据关闭。
2. Agent1 已将上述真实引用、标签和 `SHOP_APP_VERSION` 写入 `007-K`，并重新执行静态验证；部署仍须等待 MySQL、`mysqld-exporter` 与 Blackbox 的可信来源和固定 digest，以及网络隔离和 Prometheus 生命周期控制等独立条件。
3. Harbor 仍归后续 CI/CD，正式域名与独立备份继续暂缓。`r1` 只保留为失败取证，不用于部署。

本轮不暂存、不提交、不推送，其他 Agent 的并行修改继续保留。
