# 常见网关与微服务错误码排查对照手册 (L3 Reference)

## 1. 网关 HTTP 504 (`UPSTREAM_TIMEOUT`)
- **本质**：反向代理/网关在配置的 `upstream_read_timeout`（本项目为 5000ms）内未收到上游服务完整响应。
- **典型诱因**：
  1. 上游服务线程池或数据库连接池耗尽，请求在队列中等待超时。
  2. 上游服务同步调用慢外部 HTTP 接口且未配置短超时。
  3. 上游发生长时间 Full GC Stop-The-World 停顿。

## 2. `HikariPool-1 - Connection is not available, request timed out after 3000ms`
- **本质**：业务线程向 HikariCP 申请数据库连接，等待超过 `connectionTimeout`（3000ms）仍无可用空闲连接。
- **常见误判**：很多人第一反应是“数据库挂了”或“连接数太小”，但盲目调大 `maximumPoolSize` 往往会压垮数据库。
- **正确定位顺序**：
  - 检查是否有**慢 SQL** 长期占用连接不释放。
  - 检查是否在 `@Transactional` 事务内部执行了**外部 RPC/HTTP 阻塞调用**，导致事务生命周期被外部延迟拉长。
  - 检查是否有手动借用连接未关闭导致的连接泄漏。

## 3. 重试风暴 (`Retry Storm`)
- 当 `order-service` 对 `payment-service` 配置了无熔断器的固定重试（如 `maxRetries=3`），下游响应一旦超过超时阈值，上游会瞬间将并发请求量放大至 `N * (1 + retries)` 倍，导致连接池雪崩无法自愈。
