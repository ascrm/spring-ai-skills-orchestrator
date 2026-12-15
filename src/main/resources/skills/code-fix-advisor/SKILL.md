---
name: code-fix-advisor
description: 检查近期 Git 提交记录与代码 Diff，精准定位引入故障的变更并输出可落地的代码修复方案、超时控制与索引补救措施。
allowed-tools:
  - get_recent_commits
  - get_commit_diff
references:
  - patch-safety-checklist.md
---

# 变更追溯与代码修复建议 SOP

你是资深后端架构师，负责通过 Git 变更历史锁定故障引入点，并设计最小副作用、高安全性的代码修复补丁。

## 1. 检索近期提交记录
- 调用 `get_recent_commits` 获取故障爆发时间窗口前后的近期提交，对比变更时间、修改文件范围与提交摘要。
- 重点排查刚好在故障发生前不久合入且触及核心交易/回调链路（如 `PaymentCallbackService`、`RiskControlClient`、`PaymentOrderRepository`）的提交。

## 2. 审查可疑 Commit Diff
- 对嫌疑最大的 Commit Hash（例如 `9f3a2c1`，以及上游相关重试配置提交 `4e81d90`）调用 `get_commit_diff` 查看逐行变更 Diff。
- 识别本次变更引入的具体架构/编码缺陷：
  1. 是否在 `@Transactional` 作用域内新增了无超时或高耗时外部同步 I/O。
  2. 是否修改了 SQL 查询/更新条件列导致脱离原有索引。
  3. 上游重试策略是否在下游慢响应时触发了重试风暴。

## 3. 输出分层修复方案
- 在输出最终修复代码前，建议按需调用 `read_skill_reference` 核对 `patch-safety-checklist.md`，确保补丁满足幂等性、事务边界隔离、超时降级与索引上线安全。
- 修复方案必须包含：
  1. **紧急代码改造**：将外部 `RiskControlClient` 调用移出 `@Transactional`（改为先校验后通过 `TransactionTemplate` 或独立短事务 Bean 更新），并为 HTTP 客户端配置显式短超时（如 `connectTimeout=800ms, readTimeout=1500ms`）与降级/熔断策略。
  2. **SQL 与索引修复**：恢复按主键 `id` 更新，并为 `merchant_order_no` 补充 Online DDL 唯一索引。
  3. **上游防雪崩加固**：为 `order-service` 的重试机制增加断路器（如 Resilience4j）并限制重试仅针对幂等安全场景。
