# HikariCP 连接池调优与线程池阻塞排查指南 (L3 Reference)

## 1. 常见误区：为什么不能无脑把 maximumPoolSize 改大？
- 数据库连接池公式：`connections ≈ (core_count * 2) + effective_spindle_count`。对于 8~16 核 MySQL，应用单实例连接池通常设在 10~30 之间即可满足高吞吐。
- 如果连接平均持有时间因外部 HTTP 调用被拉长到 15 秒，即使把 `maximumPoolSize` 调大到 200，不仅吞吐仍只有 `200 / 15 = 13 req/s`，还会把数据库线程和 InnoDB 锁竞争彻底打死。
- **根本解法是把阻塞网络 I/O 移出事务，缩短连接持有时间到毫秒级**。

## 2. 建议补充的防御性配置
- `leakDetectionThreshold`: 建议在生产环境设置为 `2000`~`5000`（ms），一旦有连接被单次借用超过阈值立即打印告警堆栈，方便提前发现慢事务或长连接占用。
- `connectionTimeout`: 保持 `2000`~`3000` ms 以便快速失败（Fail-Fast），防止 Tomcat 工作线程全数无限挂起。
