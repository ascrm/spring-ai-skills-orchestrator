# Spring @Transactional 与连接池耗尽典型陷阱 (L3 Reference)

## 1. 事务边界过大（长事务反模式）
Spring 的 `JpaTransactionManager` / `DataSourceTransactionManager` 在进入 `@Transactional` 方法体之前（AOP 代理切面处）就会调用 `DataSource.getConnection()` 获取物理数据库连接并关闭自动提交（`autoCommit=false`），直到方法完全返回或抛出异常才归还连接。

**致命后果**：如果在 `@Transactional` 方法内部调用外部第三方 HTTP 接口（如风控、短信、实名认证）：
- 正常情况下外部接口耗时 50ms，连接池吞吐看似正常；
- 一旦外部接口抖动至 15 秒，每个请求将**死占一个数据库连接长达 15 秒**；
- 若 `maximumPoolSize = 20`，系统瞬间只能并发处理 `20 / 15 ≈ 1.3 req/s`，第 21 个并发请求将在等待 `connectionTimeout`（如 3000ms）后直接报错 `CannotCreateTransactionException`。

## 2. 正确拆分原则
- **网络 I/O 移出事务外**：先执行无事务的外部 HTTP 调用（并必须设置合理的 `connectTimeout` / `readTimeout` 与降级熔断），拿到结果后再通过编程式事务 `TransactionTemplate` 或独立的短事务方法执行 DB 写入。
- **注意 `@Transactional` 同类自调用失效**：若将本地方法拆分为私有或同 Bean 调用，Spring AOP 代理不会生效，需拆分至独立 Service 或使用 `TransactionTemplate`。
