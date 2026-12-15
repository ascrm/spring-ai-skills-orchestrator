package com.skills.orchestrator.tools;

import com.skills.orchestrator.config.SkillToolset;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * JVM 线程转储与连接池分析技能专属工具集 (jvm-thread-analyzer)。
 */
@SkillToolset("jvm-thread-analyzer")
public class JvmThreadAnalyzerTools {

    private final IncidentFixtureLoader fixtureLoader;

    public JvmThreadAnalyzerTools(IncidentFixtureLoader fixtureLoader) {
        this.fixtureLoader = fixtureLoader;
    }

    @Tool(name = "inspect_thread_dump", description = "检查 payment-service 的 JVM Thread Dump，可按线程状态（RUNNABLE、TIMED_WAITING）或栈帧关键词（如 RiskControlClient、HikariPool）过滤。")
    public String inspectThreadDump(
            @ToolParam(description = "可选线程状态或栈帧关键词过滤，为空时返回全部关键线程摘要", required = false) String filter) {
        String dump = fixtureLoader.readText("jvm/thread-dump.txt");
        if (filter == null || filter.isBlank()) {
            return dump;
        }
        String kw = filter.trim().toLowerCase(Locale.ROOT);
        String[] blocks = dump.split("\n\n");
        List<String> matched = new ArrayList<>();
        for (String block : blocks) {
            if (block.toLowerCase(Locale.ROOT).contains(kw) || block.startsWith("SUMMARY_COUNTS:")) {
                matched.add(block);
            }
        }
        return matched.isEmpty() ? "未找到匹配 '" + filter + "' 的线程栈。" : String.join("\n\n", matched);
    }

    @Tool(name = "get_jvm_pool_metrics", description = "获取 HikariCP 连接池实时水位（活跃数、空闲数、等待线程、平均持锁耗时）及 JVM 堆内存与 GC 指标。")
    public String getJvmPoolMetrics() {
        return fixtureLoader.readText("jvm/pool-metrics.json");
    }
}
