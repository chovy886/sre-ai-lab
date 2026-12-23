# 007-I 商城离线镜像构建与导入脚本交接

> 2026-12-23：Agent1 完成开发与本地模拟回归，状态转 `REVIEW`。脚本和说明在本轮工作区，未提交、未推送；S4/S2 现场执行必须在用户选定并推送包含本交付的提交后开始。真实 Docker、containerd 和 Kubernetes 未在本机运行。

## 任务与状态

| 字段 | 内容 |
| --- | --- |
| 任务 | `AIOPS-SHOP-007-I`，见[任务表](../TASKS.md) |
| Owner | Agent1 |
| 基线 | `main` 提交 `a8a5e5a` 加本轮未提交工作区；保留其他 Agent 修改 |
| 状态 | `REVIEW`，脚本与本地模拟测试已交付；真实运行时、现场导入与耗时待 Agent2 按 007-A 验证 |
| 写集 | `applications/shop/scripts/`、`applications/shop/README.md`、本交接和对应台账行 |
| 范围 | 只构建、导出、搬运前校验和向 containerd 导入镜像；不部署、不清理旧镜像或卷、不改集群 |

## 交付内容

- [build-shop.sh](../../applications/shop/scripts/build-shop.sh)：在 S4 从用户指定的已推送提交通过 `git archive` 导出干净后端与前端目录，串行执行 Docker 构建。固定使用 `localhost/sre-shop/backend:<短提交>-r<序号>` 与 `localhost/sre-shop/frontend:<短提交>-r<序号>`，序号由操作者显式指定，任一标签已存在即停止。构建后核对两端镜像 ID、平台，再执行一次 `docker save`，生成一个归档和同版本 `shop-offline-release-v1` 清单。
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
- `backend_image_id` / `frontend_image_id`：镜像配置内容摘要。构建端从 Docker 读取，导入前从归档配置内容计算，导入后从 containerd 内容存储的平台对应 manifest 解析配置摘要。
- `backend_content_digest` / `frontend_content_digest`：containerd `images ls` 显示的目标 digest，可能是 image manifest 或其 index 的摘要。导入脚本只记录和回传，不把它当作镜像配置 ID。

归档支持旧式 Docker archive 的 `manifest.json` 和 OCI image layout 的 `index.json`。OCI index 按清单平台选出唯一 manifest，再核对配置 blob。若 S4 Docker 29 的实际导出格式、名称 annotation 或 containerd 显示格式与模拟不一致，现场停止并回传脱敏输出，由 Agent1 修订脚本，不手工绕过校验。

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
| 成功构建、清单字段、归档 SHA-256、前后端串行、未打包 `.env` | 通过 |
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

这些结果证明脚本分支、JSON/tar 解析、清单校验和失败边界在合成输入下按预期工作。它们不证明真实 Docker `29.10.2` 能成功构建、Docker 导出样式完全一致、S2 containerd 能解包、专用账号权限足够、实际磁盘增量与耗时符合预算，也不证明镜像可被 Kubernetes 运行。

## Agent2 现场步骤

前置：用户提交并推送本工作流后，S4 `git fetch` 并检出该提交；将同一版本脚本和说明送到 S2 受控执行位置。以下命令中的占位值由现场实际值替换，不在仓库记录敏感输出。

### S4 构建

```bash
git fetch origin
bash applications/shop/scripts/build-shop.sh \
  --commit <已推送的完整提交> \
  --sequence 1 \
  --platform linux/amd64 \
  --output-dir /var/tmp/sre-shop-release
sha256sum /var/tmp/sre-shop-release/shop-<短提交>-r1-linux-amd64.tar
```

检查：构建按后端、前端顺序完成；两条引用未被复用；归档与清单存在；`platform` 与节点一致；记录构建前后 Docker 数据占用和主机可用内存。失败时保留现有运行负载、卷和旧镜像，不回传凭证。

### 用户电脑中转

用现有已授权 SFTP 将归档、同版本清单和导入脚本送到 S2；把 S4 可信终端取得的归档 SHA-256 经现有获准通道交给 S2 操作者。不新增公网端口，不传 `.env`、数据库目录、私钥或令牌。

### S2 导入

```bash
sudo bash import-shop.sh \
  --archive /path/to/shop-<短提交>-r1-linux-amd64.tar \
  --manifest /path/to/shop-<短提交>-r1-linux-amd64.manifest \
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

## 未完成与下一步

1. 用户提交并推送当前工作区；未推送时 S4 无法从仓库取得脚本、行为修订或文档，不能用未提交文件声称正式构建基线。
2. Agent2 按 007-A 在真实 S4 与 S2 执行，并登记脱敏证据。真实运行时未通过前，007-I 保持 `REVIEW`，不能标 `DONE`。
3. 收到真实的完整引用、配置摘要与内容摘要后，Agent1 更新 007-K 前后端镜像引用、标签和 `SHOP_APP_VERSION`，重新渲染清单与 schema 检查。
4. MySQL、`mysqld-exporter` 与 Blackbox 来源和固定 digest 独立处理。Harbor 仍归后续 CI/CD，正式域名与独立备份继续暂缓。

本轮不暂存、不提交、不推送，其他 Agent 的并行修改继续保留。
