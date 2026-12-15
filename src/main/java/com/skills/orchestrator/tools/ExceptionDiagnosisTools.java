package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 异常堆栈与源码诊断技能专属工具集 (exception-diagnosis)。
 */
@SkillToolset("exception-diagnosis")
public class ExceptionDiagnosisTools {

    private final IncidentFixtureLoader fixtureLoader;

    public ExceptionDiagnosisTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "read_source_file", description = "读取指定业务源码或配置类文件，返回带行号的源码内容。支持 PaymentCallbackService.java 和 HikariDataSourceConfig.java。")
    public String readSourceFile(
            @ToolParam(description = "文件名: PaymentCallbackService.java 或 HikariDataSourceConfig.java") String fileName,
            @ToolParam(description = "起始行号（可选，默认 1）", required = false) Integer startLine,
            @ToolParam(description = "结束行号（可选，默认读到末尾）", required = false) Integer endLine) {
        String normalized = fileName == null ? "" : fileName.trim();
        if (!normalized.equals("PaymentCallbackService.java") && !normalized.equals("HikariDataSourceConfig.java")) {
            return "未找到源码文件: " + fileName + "。可用文件: PaymentCallbackService.java, HikariDataSourceConfig.java";
        }
        List<String> lines = fixtureLoader.readLines("source/" + normalized);
        int start = (startLine == null || startLine < 1) ? 1 : startLine;
        int end = (endLine == null || endLine > lines.size()) ? lines.size() : endLine;
        if (start > end) {
            return "无效行号范围: " + start + "-" + end;
        }
        StringBuilder sb = new StringBuilder("源码文件 " + normalized + " (L" + start + "-L" + end + "):\n");
        for (int i = start; i <= end; i++) {
            sb.append(String.format("%3d | %s%n", i, lines.get(i - 1)));
        }
        return sb.toString();
    }

    @Tool(name = "inspect_exception_chain", description = "提取 payment-service 和 order-service 日志中去重后的完整 Java 异常链（含 Caused by 与业务代码行号）。")
    public String inspectExceptionChain(
            @ToolParam(description = "可选服务过滤: payment-service、order-service 或 all", required = false) String service) {
        List<String> files = "order-service".equalsIgnoreCase(service)
                ? List.of("logs/order-service.log")
                : "payment-service".equalsIgnoreCase(service)
                ? List.of("logs/payment-service.log")
                : List.of("logs/payment-service.log", "logs/order-service.log");

        Set<String> distinctBlocks = new LinkedHashSet<>();
        for (String file : files) {
            List<String> lines = fixtureLoader.readLines(file);
            StringBuilder currentBlock = null;
            for (String line : lines) {
                boolean isLogHeader = line.matches("^\\d{4}-\\d{2}-\\d{2} .*");
                if (isLogHeader) {
                    if (currentBlock != null && !currentBlock.isEmpty()) {
                        distinctBlocks.add(normalizeTraceBlock(currentBlock.toString()));
                        currentBlock = null;
                    }
                    if (line.contains(" ERROR ")) {
                        currentBlock = new StringBuilder();
                    }
                } else if (currentBlock != null) {
                    currentBlock.append(line).append("\n");
                }
            }
            if (currentBlock != null && !currentBlock.isEmpty()) {
                distinctBlocks.add(normalizeTraceBlock(currentBlock.toString()));
            }
        }
        if (distinctBlocks.isEmpty()) {
            return "未提取到异常堆栈。";
        }
        StringBuilder out = new StringBuilder("去重后的核心异常链 (" + distinctBlocks.size() + " 类):\n");
        int idx = 1;
        for (String block : distinctBlocks) {
            out.append("--- 异常模式 #").append(idx++).append(" ---\n").append(block).append("\n");
        }
        return out.toString();
    }

    private String normalizeTraceBlock(String raw) {
        return raw.replaceAll("waiting=\\d+", "waiting=<N>").trim();
    }
}
