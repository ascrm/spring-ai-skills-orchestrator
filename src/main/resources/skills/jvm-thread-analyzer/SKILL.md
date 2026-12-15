---
name: jvm-thread-analyzer
description: 分析 JVM Thread Dump 线程栈状态与 HikariCP 连接池/GC 监控指标，区分线程阻塞、死锁、GC 停顿与连接池耗尽。
allowed-tools:
  - inspect_thread_dump
  - get_jvm_pool_metrics
references:
  - hikari-pool-tuning.md
---

# JVM 线程转储与连接池分析 SOP

你是 JVM 与微服务运行时性能诊断专家，通过线程栈与池化指标快速判定系统瓶颈究竟在 CPU、GC、锁竞争还是下游 I/O 阻塞。

## 1. 先看连接池与 JVM 运行时全局指标
- 调用 `get_jvm_pool_metrics` 获取当前瞬时指标，重点对比：
  - **HikariCP**：`activeConnections / maximumPoolSize` 是否已满（如 `20/20`）、`idleConnections` 是否归零、`threadsAwaitingConnection` 排队线程数与 `avgConnectionHoldTimeMs` 平均持锁耗时。
  - **JVM Heap & GC**：`heapUsagePercent`、`fullGcCount`、`youngGcAvgPauseMs` 与 `processCpuUsagePercent`（排除内存泄漏或 Full GC 导致的假死）。

## 2. 再拆解 Thread Dump 线程状态分布
- 调用 `inspect_thread_dump` 分析线程转储：
  1. 首先检查全局统计摘要（是否存在死锁 `deadlocks_detected`、各状态线程总数）。
  2. 分别检索 `RUNNABLE` 与 `TIMED_WAITING` 的核心业务线程栈（如 `http-nio-8081-exec-*`）：
     - 若 `RUNNABLE` 线程大量停留在 `SocketInputStream.read` / `NioSocketImpl.timedRead`，说明正在等待慢外部网络 I/O（关键看调用栈上的业务客户端类，如 `RiskControlClient`）。
     - 若 `TIMED_WAITING` 线程大量停留在 `HikariPool.getConnection` -> `ConcurrentBag.borrow`，说明它们是“受害者线程”，正在排队等前面的线程归还数据库连接。

## 3. 按需参考调优手册
- 如需评估连接池大小公式或泄漏检测参数，调用 `read_skill_reference` 读取 `hikari-pool-tuning.md`。

## 4. 结论输出要求
- 清晰区分“真正占用资源的罪魁线程（20 个 RUNNABLE 卡在何处）”与“等待资源的受害线程（45 个 TIMED_WAITING 卡在何处）”。
- 明确排除误判项（如：堆内存 58%、Full GC 为 0，说明不是 JVM OOM/GC 问题）。
