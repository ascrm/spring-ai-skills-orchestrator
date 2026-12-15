package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 慢 SQL 与索引诊断技能专属工具集 (slow-sql-analyzer)。
 */
@SkillToolset("slow-sql-analyzer")
public class SlowSqlAnalyzerTools {

    private final IncidentFixtureLoader fixtureLoader;

    public SlowSqlAnalyzerTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "query_slow_sql_logs", description = "检索 MySQL 慢查询日志，支持按表名或关键词过滤，返回 Query_time、Lock_time、Rows_examined 及 SQL 语句。")
    public String querySlowSqlLogs(
            @ToolParam(description = "可选表名或 SQL 关键词过滤（如 payment_orders、UPDATE），可为空", required = false) String keyword) {
        String text = fixtureLoader.readText("sql/slow-query.log");
        if (keyword == null || keyword.isBlank()) {
            return text;
        }
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        String[] entries = text.split("\n\n");
        List<String> matched = new ArrayList<>();
        for (String entry : entries) {
            if (entry.toLowerCase(Locale.ROOT).contains(kw)) {
                matched.add(entry);
            }
        }
        return matched.isEmpty() ? "未找到包含 '" + keyword + "' 的慢查询记录。" : String.join("\n\n", matched);
    }

    @Tool(name = "get_table_schema_and_explain", description = "获取指定数据表的建表 DDL、现有索引列表以及故障 SQL 的 EXPLAIN 执行计划。")
    public String getTableSchemaAndExplain(
            @ToolParam(description = "表名，例如 payment_orders") String tableName) {
        if (tableName == null || !tableName.trim().equalsIgnoreCase("payment_orders")) {
            return "当前仅收录核心表 payment_orders 的 DDL 与执行计划。";
        }
        return fixtureLoader.readText("sql/explain-plans.json");
    }
}
