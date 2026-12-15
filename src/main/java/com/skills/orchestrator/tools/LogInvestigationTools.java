package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 日志排查技能专属工具集 (log-investigation)。
 */
@SkillToolset("log-investigation")
public class LogInvestigationTools {

    private static final Map<String, String> SERVICE_LOG_FILES = Map.of(
            "gateway", "logs/gateway.log",
            "payment-service", "logs/payment-service.log",
            "order-service", "logs/order-service.log"
    );

    private static final int MAX_MATCH_LINES = 60;

    private final IncidentFixtureLoader fixtureLoader;

    public LogInvestigationTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "search_logs", description = "按服务名、关键词、日志级别或 traceId 检索微服务日志，返回带行号的匹配日志行（最多返回 60 行）。")
    public String searchLogs(
            @ToolParam(description = "目标服务名: gateway、payment-service、order-service 或 all") String service,
            @ToolParam(description = "搜索关键词（如 504、HikariPool、RiskControlClient、tr-pay-9081，可为空）", required = false) String keyword,
            @ToolParam(description = "日志级别过滤（如 ERROR、WARN、INFO，可为空）", required = false) String level) {
        List<String> targetServices = resolveServices(service);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        String lvl = level == null ? "" : level.trim().toUpperCase(Locale.ROOT);

        List<String> matches = new ArrayList<>();
        for (String svc : targetServices) {
            List<String> lines = fixtureLoader.readLines(SERVICE_LOG_FILES.get(svc));
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                boolean levelOk = lvl.isEmpty() || line.contains(" " + lvl + " ") || line.contains(" " + lvl);
                boolean kwOk = kw.isEmpty() || line.toLowerCase(Locale.ROOT).contains(kw);
                if (levelOk && kwOk) {
                    matches.add("[" + svc + ":" + (i + 1) + "] " + line);
                    if (matches.size() >= MAX_MATCH_LINES) {
                        matches.add("... (已达到单次返回上限 " + MAX_MATCH_LINES + " 行，请缩小关键词或使用 get_log_context 精查)");
                        return String.join("\n", matches);
                    }
                }
            }
        }
        return matches.isEmpty() ? "未找到匹配的日志记录。" : String.join("\n", matches);
    }

    @Tool(name = "get_log_context", description = "获取指定服务日志在某一行号前后的上下文窗口，用于查看完整异常堆栈或请求前后事件。")
    public String getLogContext(
            @ToolParam(description = "服务名: gateway、payment-service 或 order-service") String service,
            @ToolParam(description = "目标行号（从 1 开始）") int lineNumber,
            @ToolParam(description = "前后扩展行数，默认 10", required = false) Integer windowLines) {
        String file = SERVICE_LOG_FILES.get(service == null ? "" : service.trim());
        if (file == null) {
            return "未知服务名: " + service + "，可选值: gateway, payment-service, order-service";
        }
        List<String> lines = fixtureLoader.readLines(file);
        int window = (windowLines == null || windowLines <= 0) ? 10 : Math.min(windowLines, 30);
        int start = Math.max(1, lineNumber - window);
        int end = Math.min(lines.size(), lineNumber + window);

        StringBuilder sb = new StringBuilder();
        sb.append("文件 ").append(service).append(" 第 ").append(start).append("-").append(end).append(" 行:\n");
        for (int i = start; i <= end; i++) {
            String marker = (i == lineNumber) ? " >> " : "    ";
            sb.append(i).append(marker).append(lines.get(i - 1)).append("\n");
        }
        return sb.toString();
    }

    @Tool(name = "count_error_patterns", description = "统计各微服务日志中的 INFO/WARN/ERROR 数量与高频异常模式分布。")
    public String countErrorPatterns(
            @ToolParam(description = "服务名: gateway、payment-service、order-service 或 all") String service) {
        List<String> targetServices = resolveServices(service);
        StringBuilder sb = new StringBuilder("日志错误模式聚合统计:\n");
        for (String svc : targetServices) {
            List<String> lines = fixtureLoader.readLines(SERVICE_LOG_FILES.get(svc));
            int errors = 0;
            int warns = 0;
            Map<String, Integer> patterns = new LinkedHashMap<>();
            for (String line : lines) {
                if (line.contains(" ERROR ")) {
                    errors++;
                } else if (line.contains(" WARN ")) {
                    warns++;
                }
                countIfPresent(line, "status=504", "HTTP 504 UPSTREAM_TIMEOUT", patterns);
                countIfPresent(line, "HikariPool-1 - Connection is not available", "HikariPool 连接获取超时", patterns);
                countIfPresent(line, "External risk-control-api degraded", "风控外部接口慢响应(>12s)", patterns);
                countIfPresent(line, "retrying attempt", "订单服务下游重试", patterns);
                countIfPresent(line, "Slow DB update", "慢数据库更新", patterns);
            }
            sb.append("- ").append(svc).append(": totalLines=").append(lines.size())
                    .append(", ERROR=").append(errors).append(", WARN=").append(warns).append("\n");
            patterns.forEach((k, v) -> sb.append("    * ").append(k).append(": ").append(v).append(" 次\n"));
        }
        return sb.toString();
    }

    private List<String> resolveServices(String service) {
        if (service == null || service.isBlank() || "all".equalsIgnoreCase(service.trim())) {
            return List.of("gateway", "payment-service", "order-service");
        }
        String key = service.trim().toLowerCase(Locale.ROOT);
        if (SERVICE_LOG_FILES.containsKey(key)) {
            return List.of(key);
        }
        return List.of("gateway", "payment-service", "order-service");
    }

    private void countIfPresent(String line, String token, String label, Map<String, Integer> map) {
        if (line.contains(token)) {
            map.merge(label, 1, Integer::sum);
        }
    }
}
