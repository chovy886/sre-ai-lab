# 2026-12-18 AIOPS-SHOP-002：S4 Docker Compose 验收环境（Java 电商商品模块）

- Owner：Agent2（S4 云上实施指导）。Agent1 已完成应用侧适配与交接。
- 状态：`REVIEW`。2026-12-21 用户确认已完成 S4 验收且应用能够正常启动；待确认临时公网入口已关闭、前端恢复回环绑定、容器保留或回滚及 S4 基线信息后结案。
- 目标：在空闲且独立的 S4 上用 Docker Compose 运行 `mysql:8.4 + backend + frontend`，用浏览器验收 `AIOPS-SHOP-001`（后台登录→创建并上架商品规格→商城展示→重启后数据保留），同时验证 Dockerfile、Compose 与 Nginx 配置。不触碰 S1–S3 Kubernetes 集群；临时只对访问者公网 IP `/32` 放行前端 TCP `8088`，不开放其他业务端口。
- 目标机器与身份：S4（OpenCloudOS 9.6，独立，不接入 S1–S3 私网）；root 终端（通过 SSH 做服务器运维）。应用部署目录 `/opt/sre-ai-lab`。
- 写集：S4 的 Docker 安装与配置、`/opt/sre-ai-lab`、`applications/shop/`（Agent1 已改）、任务/项目/全局状态与交接。真实 IP、SSH 目标和轩辕镜像 ID 一律用占位符，只在你的本机/服务器上替换，不回传、不入库。

## 前置条件（必须先满足）

1. 首轮应用交付与 2026-12-21 新增的 V3 演示目录、27 张图片、图文商城及前端绑定参数均已按用户授权提交推送。S4 部署前从仓库拉取 `main`，确认工作区干净且代码包含 `applications/shop/backend/src/main/resources/db/migration/V3__enrich_demo_catalog.sql`、`applications/shop/frontend/public/images/products/` 和 `applications/shop/compose.yaml` 的 `SHOP_HTTP_BIND_ADDRESS` 参数。不要手工拷贝代码到 S4，避免与仓库漂移。
2. S4 上具备拉取私有仓库的 git 凭据（SSH Key 或 HTTPS 令牌），由你在 S4 本地保管，不写入仓库。
3. 你能够访问 S4 所属云的实例安全组控制台，并知道当前访问者电脑的公网出口 IP；云安全组规则以 `<YOUR_PUBLIC_IP>/32` 占位，真实 IP 只在控制台填写、不回传。浏览器直连不需要 SSH 隧道。

## 原理

Docker 引擎运行容器，Compose v2 按 `applications/shop/compose.yaml` 创建三个服务与一个内部网络：`mysql`（数据放在命名卷 `shop-mysql-data`）、`backend`（Spring Boot，启动时 Flyway 自动建表并写入种子分类）、`frontend`（Nginx 托管商城 `index.html` 和运营 `admin.html`，并把 `/api`、`/actuator` 反代到 `backend:8080`）。

Compose 的 MySQL `3306` 与后端 `8080` 始终只绑定 S4 的 `127.0.0.1`；前端入口绑定由 `SHOP_HTTP_BIND_ADDRESS` 控制，默认仍为 `127.0.0.1`。本次临时验收在 S4 的本地 `.env` 显式设为 `0.0.0.0`，并在云安全组只允许访问者公网 IP `/32` 入站访问 TCP `8088`，浏览器直接访问 `http://<S4_PUBLIC_IP>:8088/`，不使用 SSH 隧道。该入口是明文 HTTP，仅用于合成数据和一次性测试口令，不用于正式环境。容器内存上限已内置：mysql `768m`、backend `768m`、frontend `128m`；容器日志单文件 `10m`、保留 3 个，适配 S4 的 3.6 GiB 内存与 60 GiB 磁盘。

构建镜像时：Docker Hub 基础镜像走宿主机 Docker 镜像加速（轩辕专属域名，`<XUANYUAN_ID>` 只在 S4 本地替换）；后端 Maven 依赖默认走 `https://maven.aliyun.com/repository/public`，前端 npm 默认走 `https://registry.npmmirror.com`，都可在 `.env` 用 `SHOP_MAVEN_MIRROR_URL`、`SHOP_NPM_REGISTRY` 覆盖。

## 操作步骤

### 0. 操作前只读检查（S4，root）

```bash
set -euo pipefail
echo '--- os ---'; grep -E '^(NAME|VERSION)=' /etc/os-release; uname -r
echo '--- mem ---'; free -m
echo '--- disk ---'; df -h / /var/lib 2>/dev/null || df -h /
echo '--- addr/route ---'; ip -4 -o addr show scope global; ip -4 route
echo '--- docker ---'; command -v docker || true; docker version 2>/dev/null || true; docker compose version 2>/dev/null || true
echo '--- ports ---'; ss -lntup | grep -E ':(3306|8080|8088)\b' || echo 'ports 3306/8080/8088 free'
echo '--- firewall ---'; systemctl is-active firewalld 2>/dev/null || true; firewall-cmd --list-all 2>/dev/null || true
echo '--- repos ---'; dnf repolist --enabled
echo '--- packages ---'; dnf list --available docker-ce docker-ce-cli containerd.io docker-compose-plugin docker-buildx-plugin podman podman-compose 2>/dev/null || true
```

停止条件（命中任一项先回传，不要继续安装）：

- `free -m` 的 `available` 少于约 `1500` MiB，或 `/` 可用少于 `15` GiB；
- `3306/8080/8088` 已有进程监听；
- 系统不是 OpenCloudOS 9.x；
- `ip -4 route` 中出现与 Docker 默认地址池 `172.17.0.0/16`～`172.31.0.0/16` 重叠的网段（需改为自定义 `default-address-pools`）；
- 已存在旧版 Docker 且来源不明（先报告 `docker version` 与包名，不覆盖）。

### 1. 安装 Docker Engine 与 Compose v2（S4，root）

先看第 0 步 `dnf list` 结果：若系统现有仓库直接提供 `docker-ce`、`docker-ce-cli`、`containerd.io`、`docker-compose-plugin`，可直接安装。否则按下述方式加入阿里云 Docker CE 仓库（对应 RHEL/CentOS 9 兼容包）：

```bash
set -euo pipefail
dnf install -y dnf-plugins-core
curl -fsSL https://mirrors.aliyun.com/docker-ce/linux/centos/docker-ce.repo -o /etc/yum.repos.d/docker-ce.repo
# Docker 官方仓库按 RHEL/CentOS 9 布局；统一改用阿里云镜像与固定主版本 9
sed -i -e 's/\$releasever/9/g' -e 's|https://download.docker.com|https://mirrors.aliyun.com/docker-ce|g' /etc/yum.repos.d/docker-ce.repo
grep -E '^(baseurl|gpgkey)=' /etc/yum.repos.d/docker-ce.repo | head -5
dnf makecache
dnf install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

若 `dnf makecache` 报 404 或签名错误：停止并回传报错行（勿用 `--nogpgcheck` 绕过校验）。

配置 Docker 守护进程（镜像加速 + 日志轮转）。把 `<XUANYUAN_ID>` 替换为你本地保管的轩辕专属前缀（不含 `https://` 与后缀）：

```bash
install -d -m 755 /etc/docker
if [ -f /etc/docker/daemon.json ]; then cp -a /etc/docker/daemon.json "/etc/docker/daemon.json.bak.$(date +%Y%m%d%H%M%S)"; fi
cat > /etc/docker/daemon.json <<'EOF'
{
  "registry-mirrors": ["https://<XUANYUAN_ID>.xuanyuan.run"],
  "log-driver": "json-file",
  "log-opts": { "max-size": "10m", "max-file": "3" }
}
EOF
chmod 644 /etc/docker/daemon.json
systemctl enable --now docker
systemctl status docker --no-pager --lines=5
docker version
docker compose version
docker info | grep -A3 -i 'Registry Mirrors'
```

成功标准：`docker version` 同时显示 Client 与 Server；`docker compose version` 为 v2.x；`Registry Mirrors` 含你的轩辕域名；`systemctl is-active docker` 为 `active`。

若 `docker info` 未显示镜像加速或拉取超时：先回传 `docker pull hello-world` 的错误摘要（脱敏），不要反复重试或改用未评审的公网镜像站。若是镜像拉取问题，Agent1 可按需把构建/运行镜像改为显式镜像域名引用后重新提交。

### 2. 在 S4 获取代码并准备 `.env`（S4，root）

```bash
set -euo pipefail
install -d -m 755 /opt
if [ -d /opt/sre-ai-lab/.git ]; then
  cd /opt/sre-ai-lab
  git pull --ff-only
else
  git clone <REPO_URL> /opt/sre-ai-lab
  cd /opt/sre-ai-lab
fi
git branch --show-current && git log --oneline -1
git status --short --branch
cd applications/shop
test -f compose.yaml && test -f backend/Dockerfile && test -f frontend/Dockerfile
if [ ! -f .env ]; then
  cp .env.example .env
  chmod 600 .env
fi
```

首次部署时编辑 `/opt/sre-ai-lab/applications/shop/.env`，把三个示例口令替换为本地生成的强口令（`SHOP_ADMIN_PASSWORD` 至少 8 个字符）；已有 `.env` 时保留原文件并只核对或补充配置。仅为本次临时验收增加前端绑定：

```bash
openssl rand -hex 16   # 需要三个：SHOP_DB_PASSWORD、SHOP_DB_ROOT_PASSWORD、SHOP_ADMIN_PASSWORD
vi .env
```

在 `.env` 中确认以下两项（若不设置 `SHOP_HTTP_BIND_ADDRESS`，Compose 默认只绑定 `127.0.0.1`，安全组放行后仍无法直连）：

```dotenv
SHOP_HTTP_BIND_ADDRESS=0.0.0.0
SHOP_HTTP_PORT=8088
```

`.env` 已被 git 忽略，不要提交、不要回传口令内容。可用 `grep -E '^SHOP_HTTP_(BIND_ADDRESS|PORT)=' .env` 只核对非敏感项。`SHOP_DB_NAME`/`SHOP_DB_USER` 可保持默认 `shop`；`SHOP_MYSQL_PORT`/`SHOP_BACKEND_PORT`/`SHOP_HTTP_PORT` 若第 0 步显示端口被占用再改。不要修改 MySQL 与后端的 `127.0.0.1` 绑定，也不要执行 `git add .env`。

### 3. 顺序构建并启动（S4，root）

为降低 3.6 GiB 内存峰值，两个镜像顺序构建：

```bash
set -euo pipefail
cd /opt/sre-ai-lab/applications/shop
docker compose config --quiet && echo 'compose config ok'
docker compose build backend
docker compose build frontend
docker compose up -d
docker compose ps
```

首次构建需拉取基础镜像并从国内源下载 Maven/npm 依赖，预计数分钟。失败时回传 `docker compose build <服务名>` 的最后 20 行错误（脱敏），不要盲目重跑多遍。

预期：`mysql` 为 `healthy`，`backend` 与 `frontend` 为 `Up`；`docker compose logs --tail=80 backend` 出现 `Successfully applied 3 migrations` 与 `Started ShopApplication`。

### 4. S4 本机服务端自检（S4，root）

```bash
cd /opt/sre-ai-lab/applications/shop
set -euo pipefail
echo '--- ps ---'; docker compose ps
echo '--- health ---'; curl -fsS http://127.0.0.1:8080/actuator/health; echo
echo '--- categories ---'; curl -fsS http://127.0.0.1:8088/api/store/categories; echo
echo '--- products (首次应为 27 个) ---'; curl -fsS http://127.0.0.1:8088/api/store/products; echo
echo '--- listen ---'; ss -lntp | grep -E ':(3306|8080|8088)\b'
echo '--- mem ---'; free -m; docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}'
```

预期：健康返回 `UP`；分类返回 8 个种子分类（数码影音、家居生活、服饰配件、美妆个护、食品饮料、运动户外、母婴玩具、图书文创）；商品列表为 27 个带本地图片和描述的已上架演示商品，59 个启用规格，首项为「星云 Studio 头戴式降噪耳机」；`3306`、`8080` 仅监听 `127.0.0.1`，`8088` 按本次 `.env` 配置监听 `0.0.0.0`。若 `8088` 仍只显示 `127.0.0.1`，先执行 `docker compose config --quiet && docker compose up -d --force-recreate --no-deps frontend`，不要先扩大安全组来源。

### 5. 云安全组放行与浏览器直连验收

在 S4 所属云的实例安全组控制台，找到并确认该安全组已关联 S4，然后添加入方向规则：

| 字段 | 规则值 |
| --- | --- |
| 方向 | 入方向 |
| 策略/动作 | 允许 |
| 协议 | TCP |
| 端口/端口范围 | `8088` |
| 来源 | `<YOUR_PUBLIC_IP>/32`（访问者电脑当前公网出口 IP） |
| 描述 | S4 Java 电商临时验收，验收后删除 |

只添加这一条本次验收规则。来源不要填 S4 的公网 IP，也不要为了方便填 `0.0.0.0/0`；换网络或换设备时，为实际出口增加独立 `/32`。云安全组放行是必需的边界；`3306`、`8080`、`5173` 不创建入站规则。云安全组是有状态的，已允许的入站连接由云侧自动允许返回流量，无需新增出站规则。

如第 0 步显示 S4 的 `firewalld` 正在运行，还须在主机侧按同一来源放行。把占位符替换为实际访问者 IP：

```bash
firewall-cmd --permanent --add-rich-rule='rule family="ipv4" source address="<YOUR_PUBLIC_IP>/32" port protocol="tcp" port="8088" accept'
firewall-cmd --reload
firewall-cmd --list-rich-rules | grep -c 'port="8088"'
```

若使用其他主机防火墙而非 `firewalld`，停止并回传工具名称与只读状态，不直接关闭防火墙或开放大范围来源。

在**你的 Windows 本机**验证云侧链路（不是从 S4 自己访问自己）：

```powershell
Test-NetConnection <S4_PUBLIC_IP> -Port 8088
```

`TcpTestSucceeded` 应为 `True`。随后直接在浏览器访问，不使用 SSH 隧道：

- 运营后台：`http://<S4_PUBLIC_IP>:8088/admin.html`，用 `.env` 中的 `SHOP_ADMIN_USERNAME` / `SHOP_ADMIN_PASSWORD` 登录。
- 商城前台：`http://<S4_PUBLIC_IP>:8088/`。

该链路是公网明文 HTTP，登录口令与会话不会加密。只录入合成测试数据、使用一次性强口令，不录入任何真实账号或业务信息；不要把带地址栏的完整截图、真实公网 IP、口令或 Cookie 回传。验收后立即执行“回滚”中的网络与绑定恢复步骤。

按以下顺序验收并记录观察：

1. 登录后新建商品：名称「极光手机 X1」、标识 `aurora-x1`、分类「数码影音」、规格名称「曜石黑 / 256GB」、SKU 编码 `AURORA-X1-256`、价格 `3999.00` → 点击「创建商品」，列表出现「草稿」。
2. 此时打开商城刷新：不应看到该商品（草稿不可见）。
3. 回到后台点击该商品「上架」，状态变为「已上架」；刷新商城：出现商品卡片（价格 ¥3,999.00、1 个规格），点击「查看规格」弹层显示「曜石黑 / 256GB」与价格。
4. 在 S4 执行重启后刷新商城，商品与规格仍在（数据卷保留）：

```bash
cd /opt/sre-ai-lab/applications/shop
docker compose restart backend
```

5. 可选完整重启（不要加 `-v`，否则会删除数据卷）：

```bash
cd /opt/sre-ai-lab/applications/shop
docker compose down
docker compose up -d
```

再次刷新商城确认商品仍在；也可在后台「下架」后确认商城不再展示、后台仍可见，再重新上架。

## 集中验收（回传这些即可）

请用一句话概述成功或失败，并回传以下脱敏摘要（不要包含口令、真实 IP、镜像 ID）：

- S4 第 0 步关键值：`free -m` 的 available、`/` 可用空间、OS 版本；
- Docker 与 Compose 版本（`docker version` 前两行、`docker compose version`）、`Registry Mirrors` 是否显示；
- `docker compose ps` 三服务状态；
- backend 日志中 `Successfully applied 3 migrations`、`Started ShopApplication` 是否出现；
- `/actuator/health` 的 `status`、分类数量（8）、初始商品数量（27）与规格数量（59）、商品图片是否加载、`ss -lntp` 中 `3306/8080` 是否仅 `127.0.0.1` 且 `8088` 为 `0.0.0.0`；
- 云安全组是否只新增 TCP `8088` 且来源为你的 `/32`；`3306/8080/5173` 未开放；若启用了 `firewalld`，其规则是否同样仅限该来源；
- 浏览器：直连 `http://<S4_PUBLIC_IP>:8088/` 与 `/admin.html`（不使用 SSH 隧道），能否登录、创建草稿/上架/商城展示（价格 3999.00）/查看规格（曜石黑 / 256GB）是否通过；
- `docker compose restart backend`（以及可选 down/up）刷新后商品是否仍在。

全部通过后：将 `AIOPS-SHOP-001` 与 `AIOPS-SHOP-002` 置为 `DONE`，按本次实测把 S4 当前基线（OS、内存、磁盘、Docker 版本、镜像加速方式）补记到 `aiops/ENVIRONMENT.md` 与 `docs/ENVIRONMENT_OVERVIEW.md`（不含真实 IP 与镜像 ID），并说明 S4 上的验收环境是保留还是回滚。

## 回滚

先关闭网络入口（推荐在保留容器前完成）：

1. 在云安全组删除本次新增的 TCP `8088` 入站规则，并核对 `3306/8080/5173` 从未新增规则。
2. 如使用 `firewalld`，删除本次新增的 TCP 8088 富规则（替换占位符，只删除你自己添加的规则）：

```bash
firewall-cmd --permanent --remove-rich-rule='rule family="ipv4" source address="<YOUR_PUBLIC_IP>/32" port protocol="tcp" port="8088" accept'
firewall-cmd --reload
firewall-cmd --list-rich-rules | grep -c 'port="8088"' || true
```

3. 如需保留 S4 验收环境供本机自检，把 `/opt/sre-ai-lab/applications/shop/.env` 的 `SHOP_HTTP_BIND_ADDRESS` 改为 `127.0.0.1` 并仅重建前端：

```bash
cd /opt/sre-ai-lab/applications/shop
docker compose up -d --force-recreate --no-deps frontend
ss -lntp | grep ':8088\b'
```

监听应恢复为 `127.0.0.1:8088`。随后从本机确认 `Test-NetConnection <S4_PUBLIC_IP> -Port 8088` 失败；不要用从 S4 本机访问 `127.0.0.1` 成功来代替公网关闭验证。

停止并删除验收容器（保留 MySQL 数据卷，商品与迁移记录仍在）：

```bash
cd /opt/sre-ai-lab/applications/shop
docker compose down
```

如需清空本次验收数据（删除命名卷 `shop-mysql-data`，不可恢复）：

```bash
cd /opt/sre-ai-lab/applications/shop
docker compose down -v
```

如需移除 Docker 安装（S4 上没有 Kubernetes，不影响 S1–S3）：

```bash
systemctl disable --now docker docker.socket 2>/dev/null || true
cp -a /etc/docker/daemon.json "/root/daemon.json.bak.$(date +%Y%m%d%H%M%S)" 2>/dev/null || true
dnf remove -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
rm -f /etc/docker/daemon.json
```

`/var/lib/docker` 与 `/var/lib/containerd` 可能保留镜像和容器数据，仅在确认不再需要且你明确同意后再手工清理。回滚后复验：`docker version` 不可用或 daemon 停止、`3306/8080/8088` 无监听、S1–S3 集群 `kubectl get nodes` 不受影响（无需在 S4 操作集群）。

## 备注

- 本次验收不改变 S1–S3 集群与监控；S4 仍保持独立，仅用于单机 Compose 验收，不作为长期部署形态。长期部署后续走 Kubernetes + CI/CD + 镜像仓库（见 [电商建设方案](../../docs/COMMERCE_PLAN.md) 与 [架构](../../docs/ARCHITECTURE.md)）。
- S4 的验收环境使用合成数据与本地生成的演示口令；`.env` 权限 600，不入库、不回传。公网直连入口为明文 HTTP，仅为本次临时验收开放；正式环境使用域名、HTTPS/TLS、真实认证与反向代理。
