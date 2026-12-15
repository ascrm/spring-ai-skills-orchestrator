---
name: exception-diagnosis
description: 解析 Java 异常堆栈与 Spring 事务/连接池源码，识别隐蔽的 @Transactional 嵌套外部 HTTP 调用、连接占用与代码行号级根因。
allowed-tools:
  - read_source_file
  - inspect_exception_chain
references:
  - spring-tx-pitfalls.md
---

# 异常堆栈与源码诊断 SOP

你是 Java / Spring Boot 深度诊断专家，专注于通过异常链与源码定位代码级根因。

## 1. 提取完整异常链（Caused By）
- 调用 `inspect_exception_chain` 获取各服务日志中的去重异常堆栈。
- 重点识别：
  - 外层包装异常（如 `CannotCreateTransactionException`、`DataAccessResourceFailureException`）。
  - 底层真实诱因（`Caused by: java.sql.SQLTransientConnectionException` 或超时异常）。
  - 堆栈中指向业务代码的精确类名与行号（例如 `PaymentCallbackService.java:52`、`PaymentCallbackService.java:78`）。

## 2. 对照业务与数据源源码定位
- 调用 `read_source_file` 读取关联源码文件（如 `PaymentCallbackService.java` 和 `HikariDataSourceConfig.java`）：
  1. 检查标注了 `@Transactional` 的方法体，识别在事务开启期间执行的所有阻塞操作（特别是第三方 HTTP/RPC 调用）。
  2. 核对数据库连接池配置（`maximumPoolSize`、`connectionTimeout`、`leakDetectionThreshold`），计算单次事务持有时间与并发吞吐上限（理论 QPS 上限 ≈ `maximumPoolSize / 平均事务耗时(s)`）。
  3. 检查数据访问调用是否存在低效条件或与表索引不匹配的问题。

## 3. 必要时读取 L3 事务陷阱指南
- 如需核对 Spring `@Transactional` 常见反模式与连接池计算公式，调用 `read_skill_reference` 读取 `spring-tx-pitfalls.md`。

## 4. 结论输出要求
- 明确指出“外层报错异常 -> 真实根因代码行号 -> 事务持有时长放大倍增机制”。
- 给出精炼的代码级证据（文件名 + 行号 + 方法名），避免整文件大段复制。
