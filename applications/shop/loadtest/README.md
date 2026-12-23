# 商城 k6 模拟流量

脚本按[交易架构](../../../docs/COMMERCE_ARCHITECTURE.md)第 7 节提供两种模式：

| 文件 | 路径 | 默认强度 | 默认时长 | VU 上限 |
| --- | --- | --- | --- | --- |
| `browse.js` | 每次迭代只访问分类、商品列表或商品详情之一 | 1 次请求/秒 | 10 分钟 | 2 |
| `purchase.js` | 校验专用 SKU → 注册 → 地址 → 购物车 → 报价 → 下单 → 模拟支付 | 约 1 次 HTTP 请求/秒（正常路径 9 个请求，每 9 秒一笔） | 10 分钟 | 2 |

两个脚本都带：

- 唯一运行 ID（`runId`）和合成买家用户名；
- `X-Shop-Traffic-Source: simulator`，服务端只归一化为 `simulator` 或 `browser`；
- 单请求 5 秒超时，读请求最多重试 1 次，写请求不盲目重试；
- `http_req_failed` 与 `simulation_flow_failed` 两个阈值。运行满 1 分钟后任一错误率高于 5% 时，k6 通过 `abortOnFail` 停止；
- `constant-arrival-rate` 控制总节奏，`preAllocatedVUs` 与 `maxVUs` 均为 2；
- `Ctrl+C` 可立即人工中断；`gracefulStop` 为 30 秒。

k6 的阈值使用累积错误率加 1 分钟延迟判定，不是严格的一分钟滑动窗口。若要求严格的滑动窗口停机，应由后续独立观测控制器读取 `simulation_flow_failed`；脚本本身不访问数据库或运维控制面。

完整购买在支付 HTTP 200 后还会校验 `result=SUCCESS`、订单为 `PAID`、返回订单 ID 与下单一致、支付金额与报价相等且金额是安全整数。错误结果、错单和金额异常会使本次流程计入 `simulation_flow_failed`，不会仅凭 200 被判成成功。纯契约校验可用 `node --test applications/shop/loadtest/purchase-contract.test.mjs` 在本机执行。

## 运行环境

脚本只访问商城前端入口的 `/api`。在 S4 上，默认入口为 `http://127.0.0.1:8088`，不要为压测重新开放数据库、后端或管理端口。若从另一台受控主机运行，把 `BASE_URL` 换成已授权访问的商城入口；不要携带管理员或真实买家凭证。

本机安装 k6 后可运行：

```bash
k6 run applications/shop/loadtest/browse.js
```

在 S4 的 `applications/shop` 目录用官方 k6 容器运行：

```bash
docker run --rm --network host \
  -v "$PWD/loadtest:/scripts:ro" \
  -e BASE_URL=http://127.0.0.1:8088 \
  grafana/k6 run /scripts/browse.js
```

常用参数通过 `-e` 传入：

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `BASE_URL` | `http://127.0.0.1:8088` | 商城业务入口 |
| `DURATION` | `10m` | 计划运行时长；到期自动退出 |
| `RUN_ID` | 自动生成 | 最多保留 16 位字母数字，用于关联一次实验 |
| `SHOP_TRAFFIC_RATE_PER_SECOND` | `1` | 浏览模式为请求/秒；购买模式为目标平均请求/秒，当前最大 5 |
| `REQUEST_TIMEOUT_MS` | `5000` | 500～30000 毫秒 |
| `READ_RETRIES` | `1` | GET 重试次数，0～2 |
| `SHOP_BROWSE_PRODUCT_SLUG` | `nebula-studio-headphones` | 浏览模式调用的已上架商品 |

## 完整购买模式

购买脚本必须使用已上架的**专用商品和专用 SKU**，不能使用真实运营商品。建议在运营后台新建“模拟流量专用商品”，只保留一个启用规格，上架后为它补足库存。

默认每 9 秒完成一笔数量为 1 的购买，10 分钟正常路径约 66 笔、最多约 600 个 HTTP 请求。考虑失败与重试，请至少准备 100 个专用 SKU 库存；库存不足时脚本记录 `LOW_STOCK_STOP_AND_REPLENISH` 并触发流程错误阈值，不会自动补货或切换 SKU。

先从公开商品详情接口取得专用 SKU ID。以下响应不包含敏感信息：

```bash
curl -fsS http://127.0.0.1:8088/api/store/products/loadtest-dedicated
```

假设专用商品标识是 `loadtest-dedicated`，响应中第一个 `skus[].id` 为 `9001`：

```bash
k6 run applications/shop/loadtest/purchase.js \
  -e BASE_URL=http://127.0.0.1:8088 \
  -e SHOP_PRODUCT_SLUG=loadtest-dedicated \
  -e SHOP_SKU_ID=9001 \
  -e SHOP_QUANTITY=1 \
  -e DURATION=10m
```

在 S4 容器中给同一命令加上前面的 `docker run` 参数，并把脚本路径改为 `/scripts/purchase.js`。`SHOP_SIMULATION_PASSWORD` 可覆盖合成账号的演示密码；没有必要使用真实密码。日志只输出运行 ID、阶段、状态码和业务错误码，不输出响应正文、Cookie、CSRF 令牌或密码。

## 结果解释

- `http_req_failed`：k6 判定的失败 HTTP 请求比例；
- `simulation_flow_failed`：浏览请求或完整购买流程失败比例；
- `http_req_duration`：客户端观测的端到端耗时；
- 服务端比例和 P95 以 Prometheus 的 `http_server_requests_seconds_*` 为准；k6 结果与服务端指标的时间窗口不同；
- 修改参数前先保存 1 请求/秒、2 VU 的基线，再小步提高强度。

`simulation_flow_failed` 在 `browse.js` 与 `purchase.js` 中通过 `new Rate('simulation_flow_failed')` 定义，属于 k6 客户端自定义指标；`http_req_failed` 是 k6 内置指标。两者只出现在 k6 摘要并用于客户端阈值停机，不是 Java 后端指标，不会出现在 `9091/actuator/prometheus`。服务端只能看到后端实际接收的 `http_server_requests_seconds_*` 和 `shop_*` 等指标。

2026-12-22 使用 k6 `v2.4.0` 对临时 H2 后端完成短时冒烟：浏览 4 秒失败率 0；购买 7 秒完成 4 笔、36 个请求、失败率 0，库存与两个业务 Counter 各变化 4。该版本对带 `retries` 的 GET 可能返回空 `response.cookies`，因此 CSRF 请求显式关闭重试，并从 VU Cookie Jar 读取令牌；这一处理已包含在脚本中。10 分钟默认强度仍需在 S4 或 S2 接入后执行并保存基线。
