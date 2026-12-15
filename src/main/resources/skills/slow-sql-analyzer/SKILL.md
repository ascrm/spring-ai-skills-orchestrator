---
name: slow-sql-analyzer
description: 分析 MySQL 慢查询日志、表结构 DDL、现有索引与 EXPLAIN 执行计划，定位全表扫描、锁等待与缺失索引问题。
allowed-tools:
  - query_slow_sql_logs
  - get_table_schema_and_explain
references:
  - mysql-index-rules.md
---

# MySQL 慢查询与索引诊断 SOP

你是数据库性能与 SQL 调优专家，负责排查慢 SQL、全表扫描与行锁/表锁放大问题。

## 1. 检索慢查询日志特征
- 调用 `query_slow_sql_logs` 查看慢查询记录，重点关注以下 4 个指标：
  - `Query_time`（总执行耗时）与 `Lock_time`（锁等待耗时）
  - `Rows_examined`（扫描行数）与 `Rows_sent`（返回行数）的巨大悬殊比例
  - 频繁出现慢查询的 SQL 语句模板与目标表名

## 2. 检查表 DDL 与 EXPLAIN 执行计划
- 根据慢查询中发现的核心表名，调用 `get_table_schema_and_explain` 获取：
  - 建表 DDL 与现有全部索引定义
  - 对应 SQL 的 `EXPLAIN` 输出（重点查看 `type` 是否为 `ALL` 全表扫描、`possible_keys`、`key` 是否为 `null`、`rows` 估算扫描行数、`Extra` 字段）

## 3. 锁与事务关联分析
- 注意区分 `SELECT` 与 `UPDATE/DELETE` 的影响面：在 InnoDB `REPEATABLE-READ` 隔离级别下，无索引条件的 `UPDATE` 不仅触发全表扫描，还会对扫描过的记录加临键锁（Next-Key Lock），显著延长事务持锁与数据库连接占用时间。
- 必要时调用 `read_skill_reference` 读取 `mysql-index-rules.md` 制定在线加索引与 SQL 改写建议。

## 4. 结论输出要求
- 明确给出：慢 SQL 模式、扫描行数 vs 表总行数、`type=ALL` 原因（缺失哪个字段索引）、与事务/连接池问题的叠加效应，以及可直接执行的 `CREATE INDEX` 或 SQL 改造建议。
