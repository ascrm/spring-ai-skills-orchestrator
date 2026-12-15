package com.skills.orchestrator.engine;

import com.skills.orchestrator.metrics.TokenEstimator;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 定义主控 Agent 启动时挂载的 3 个元工具 Schema（activate_skill、read_skill_reference、delegate_subagent）。
 * 实际调度逻辑由 AgentExecutionLoop 在 internalToolExecutionEnabled=false 模式下拦截执行。
 */
@Component
public class MetaToolDefinitions {

    public static final String TOOL_ACTIVATE_SKILL = "activate_skill";
    public static final String TOOL_READ_SKILL_REFERENCE = "read_skill_reference";
    public static final String TOOL_DELEGATE_SUBAGENT = "delegate_subagent";

    private final Map<String, ToolCallback> metaToolsByName = new LinkedHashMap<>();
    private final int metaToolSchemaTokens;

    public MetaToolDefinitions(TokenEstimator tokenEstimator) {
        ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                .toolObjects(new MetaToolSchemaHolder())
                .build()
                .getToolCallbacks();
        for (ToolCallback callback : callbacks) {
            metaToolsByName.put(callback.getToolDefinition().name(), callback);
        }
        this.metaToolSchemaTokens = tokenEstimator.countToolSchemaTokens(metaToolsByName.values());
    }

    public List<ToolCallback> getAllMetaTools() {
        return List.copyOf(metaToolsByName.values());
    }

    public ToolCallback getReadReferenceTool() {
        return metaToolsByName.get(TOOL_READ_SKILL_REFERENCE);
    }

    public boolean isMetaTool(String toolName) {
        return metaToolsByName.containsKey(toolName);
    }

    public int getMetaToolSchemaTokens() {
        return metaToolSchemaTokens;
    }

    private static class MetaToolSchemaHolder {

        @Tool(name = TOOL_ACTIVATE_SKILL, description = "激活指定 Skill 的完整 L2 SOP 并将该 Skill 专属工具热挂载到当前主控上下文（适用于轻量、单步直接排查或追问）。")
        public String activateSkill(
                @ToolParam(description = "目标 Skill 名称，例如 code-fix-advisor、rollback-assessor") String skillName) {
            return "";
        }

        @Tool(name = TOOL_READ_SKILL_REFERENCE, description = "按需读取指定 Skill 下的 L3 参考文档或安全检查清单（如 error-code-playbook.md、patch-safety-checklist.md）。")
        public String readSkillReference(
                @ToolParam(description = "Skill 名称") String skillName,
                @ToolParam(description = "references 目录下的文件名，例如 patch-safety-checklist.md") String referenceFile) {
            return "";
        }

        @Tool(name = TOOL_DELEGATE_SUBAGENT, description = "派生一个上下文完全隔离的无状态 Subagent 独立执行指定 Skill 子任务（适用于查大量日志、慢 SQL、线程转储、异常链等高噪声任务）。同一轮可同时发起多个 delegate_subagent 实现并行排查，子 Agent 仅返回压缩后的结构化结论。")
        public String delegateSubagent(
                @ToolParam(description = "要指派给 Subagent 的 Skill 名称") String skillName,
                @ToolParam(description = "子任务具体目标描述，需清晰说明需要查证的问题与期望输出要点") String taskGoal,
                @ToolParam(description = "主控已知的关联线索或上下文提示（如报错时间段、traceId、表名、疑似类名），可为空", required = false) String contextHint) {
            return "";
        }
    }
}
