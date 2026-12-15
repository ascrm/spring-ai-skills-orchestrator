# MySQL 索引设计与在线加索引规范 (L3 Reference)

## 1. 识别致命执行计划信号
- `type = ALL` 且 `key = NULL`：触发全表扫描，百万行级别的表在并发更新下会直接导致 I/O 飙升与 InnoDB 锁竞争。
- `UPDATE ... WHERE unindexed_col = ?`：在 RR 隔离级别下，InnoDB 会对聚簇索引扫描到的记录加锁（即便部分记录不满足条件，在锁定读释放前也会产生严重锁阻塞）。

## 2. 索引优化建议
- 对于高基数业务单号（如 `merchant_order_no`），优先建立唯一索引或普通二级索引：
  `ALTER TABLE payment_orders ADD UNIQUE INDEX uk_merchant_order_no (merchant_order_no), ALGORITHM=INPLACE, LOCK=NONE;`
- 如果业务层已查询出主键 `id`，更新语句应尽量直接采用 `WHERE id = ?` 走聚簇索引精确点查，避免按非索引业务键更新。

## 3. 大表加索引上线注意事项
- 百万级以上大表加索引必须确认使用 Online DDL（`ALGORITHM=INPLACE, LOCK=NONE`）或在低峰期/使用 gh-ost/pt-osc 工具执行，防止长时间元数据锁（MDL）阻塞线上读写。
