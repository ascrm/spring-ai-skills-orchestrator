package com.skills.orchestrator.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skills.orchestrator.config.OrchestratorProperties;
import com.skills.orchestrator.metrics.RunMetrics;
import com.skills.orchestrator.metrics.TokenEstimator;
import com.skills.orchestrator.metrics.TraceEmitter;
import com.skills.orchestrator.session.SessionContext;
import com.skills.orchestrator.skill.SkillDefinition;
import com.skills.orchestrator.skill.SkillRegistry;
import com.skills.orchestrator.skill.SkillToolBinder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 主控 ReAct 编排循环引擎：
 * - 关闭 Spring AI 自动工具执行（internalToolExecutionEnabled=false），完全接管工具调用周期；
 * - 支持在循环内按需热激活 Skill（将 L2 SOP 注入对话并实时挂载专属 ToolCallback）；
 * - 支持同轮多个 delegate_subagent 调用通过 Java 21 虚拟线程并行扇出（Fan-out）并在隔离上下文中执行。
 */
@Component
public class AgentExecutionLoop {

    private static final Logger log = LoggerFactory.getLogger(AgentExecutionLoop.class);

    private final ChatModel chatModel;
    private final OrchestratorProperties properties;
    private final SkillRegistry skillRegistry;
    private final SkillToolBinder toolBinder;
    private final PromptAssembler promptAssembler;
    private final MetaToolDefinitions metaTools;
    private final SubagentExecutor subagentExecutor;
    private final TokenEstimator tokenEstimator;
    private final ObjectMapper objectMapper;

    public AgentExecutionLoop(
            ChatModel chatModel,
            OrchestratorProperties properties,
            SkillRegistry skillRegistry,
            SkillToolBinder toolBinder,
            PromptAssembler promptAssembler,
            MetaToolDefinitions metaTools,
            SubagentExecutor subagentExecutor,
            TokenEstimator tokenEstimator,
            ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.properties = properties;
        this.skillRegistry = skillRegistry;
        this.toolBinder = toolBinder;
        this.promptAssembler = promptAssembler;
        this.metaTools = metaTools;
        this.subagentExecutor = subagentExecutor;
        this.tokenEstimator = tokenEstimator;
        this.objectMapper = objectMapper;
    }

    public String execute(
            SessionContext session,
            String userQuery,
            ExecutionMode mode,
            TraceEmitter emitter,
            RunMetrics.Tracker metricsTracker) {

        Collection<SkillDefinition> allSkills = skillRegistry.getAllSkills();
        Set<String> previouslyActivated = session.snapshotActivatedSkills();

        String systemPrompt = (mode == ExecutionMode.NAIVE_BASELINE)
                ? promptAssembler.buildNaiveBaselinePrompt(allSkills)
                : promptAssembler.buildOrchestratedMainPrompt(allSkills, previouslyActivated);

        Map<String, ToolCallback> activeTools = initializeActiveTools(mode, previouslyActivated);

        SkillRegistry.BaselineSummary baseline = skillRegistry.calculateBaselineSummary(metaTools.getMetaToolSchemaTokens());
        int initialTokens = tokenEstimator.countTokens(systemPrompt)
                + tokenEstimator.countToolSchemaTokens(activeTools.values());
        metricsTracker.setInitialTokenComparison(initialTokens, baseline.naiveBaselineInitialTokens());

        emitter.emitMain("SKILL_CATALOG_LOADED",
                mode == ExecutionMode.ORCHESTRATED
                        ? "已加载 L1 轻量摘要目录与元工具"
                        : "已全量注入全部 L2 SOP 与领域工具（基线模式）",
                Map.of(
                        "mode", mode.name(),
                        "skillCount", allSkills.size(),
                        "initialToolCount", activeTools.size(),
                        "initialPromptTokens", initialTokens,
                        "naiveBaselineInitialTokens", baseline.naiveBaselineInitialTokens(),
                        "initialTokenSavingsPercent", mode == ExecutionMode.ORCHESTRATED
                                ? round1(Math.max(0.0, (baseline.naiveBaselineInitialTokens() - initialTokens) * 100.0
                                / Math.max(1, baseline.naiveBaselineInitialTokens())))
                                : 0.0
                ));

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt));
        messages.addAll(session.snapshotConversationHistory());
        UserMessage currentUserMsg = new UserMessage(userQuery);
        messages.add(currentUserMsg);

        String finalAnswer = null;

        for (int turn = 1; turn <= properties.maxMainTurns(); turn++) {
            emitter.emitMain("LLM_TURN_STARTED", "主控第 " + turn + " 轮思考", Map.of(
                    "turn", turn,
                    "activeToolCount", activeTools.size(),
                    "model", properties.mainModel()
            ));

            OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                    .model(properties.mainModel())
                    .temperature(properties.temperature())
                    .internalToolExecutionEnabled(false);

            if (!activeTools.isEmpty()) {
                optionsBuilder.toolCallbacks(new ArrayList<>(activeTools.values()));
            }

            ChatResponse response = chatModel.call(new Prompt(messages, optionsBuilder.build()));
            AssistantMessage assistant = response.getResult().getOutput();
            messages.add(assistant);

            int[] tokenPair = resolveUsageTokens(response, messages, activeTools, assistant);
            metricsTracker.recordMainLlmUsage(tokenPair[0], tokenPair[1]);

            emitter.emitMain("LLM_TURN_COMPLETED", "主控第 " + turn + " 轮响应完成", Map.of(
                    "turn", turn,
                    "promptTokens", tokenPair[0],
                    "completionTokens", tokenPair[1],
                    "hasToolCalls", assistant.hasToolCalls(),
                    "toolCallCount", assistant.hasToolCalls() ? assistant.getToolCalls().size() : 0
            ));

            if (!assistant.hasToolCalls()) {
                finalAnswer = assistant.getText();
                break;
            }

            List<AssistantMessage.ToolCall> toolCalls = assistant.getToolCalls();
            Map<String, SubagentResult> parallelSubagentResults = executeSubagentBatchIfAny(
                    toolCalls, mode, emitter, metricsTracker);

            List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
            for (AssistantMessage.ToolCall call : toolCalls) {
                String toolName = call.name();
                String arguments = call.arguments();
                String output;

                if (MetaToolDefinitions.TOOL_ACTIVATE_SKILL.equals(toolName) && mode == ExecutionMode.ORCHESTRATED) {
                    output = handleActivateSkill(arguments, session, activeTools, emitter, metricsTracker);
                } else if (MetaToolDefinitions.TOOL_READ_SKILL_REFERENCE.equals(toolName)) {
                    output = handleReadReference(arguments, emitter);
                } else if (MetaToolDefinitions.TOOL_DELEGATE_SUBAGENT.equals(toolName) && mode == ExecutionMode.ORCHESTRATED) {
                    SubagentResult subResult = parallelSubagentResults.get(call.id());
                    output = (subResult != null)
                            ? subResult.toMainContextJson(objectMapper)
                            : "{\"status\":\"FAILED\",\"summary\":\"Subagent execution missing\"}";
                } else {
                    output = handleDomainTool(toolName, arguments, activeTools, emitter, metricsTracker);
                }
                responses.add(new ToolResponseMessage.ToolResponse(call.id(), toolName, output));
            }
            messages.add(new ToolResponseMessage(responses));
        }

        if (finalAnswer == null || finalAnswer.isBlank()) {
            finalAnswer = forceFinalSynthesis(messages, metricsTracker);
        }

        session.appendTurn(currentUserMsg, new AssistantMessage(finalAnswer));

        emitter.emitMain("FINAL_ANSWER", "主控生成最终诊断报告", Map.of(
                "answer", finalAnswer
        ));
        return finalAnswer;
    }

    private Map<String, ToolCallback> initializeActiveTools(ExecutionMode mode, Set<String> previouslyActivated) {
        Map<String, ToolCallback> tools = new LinkedHashMap<>();
        if (mode == ExecutionMode.NAIVE_BASELINE) {
            for (ToolCallback domainTool : toolBinder.getAllDomainTools()) {
                tools.put(domainTool.getToolDefinition().name(), domainTool);
            }
            ToolCallback readRef = metaTools.getReadReferenceTool();
            if (readRef != null) {
                tools.put(readRef.getToolDefinition().name(), readRef);
            }
            return tools;
        }

        for (ToolCallback meta : metaTools.getAllMetaTools()) {
            tools.put(meta.getToolDefinition().name(), meta);
        }
        // 多轮对话中保留此前已激活 Skill 的热挂载工具，无需重复注入 L2 SOP
        for (String skillName : previouslyActivated) {
            skillRegistry.getSkill(skillName).ifPresent(skill -> {
                for (ToolCallback cb : skill.boundTools()) {
                    tools.put(cb.getToolDefinition().name(), cb);
                }
            });
        }
        return tools;
    }

    private Map<String, SubagentResult> executeSubagentBatchIfAny(
            List<AssistantMessage.ToolCall> toolCalls,
            ExecutionMode mode,
            TraceEmitter emitter,
            RunMetrics.Tracker metricsTracker) {
        if (mode != ExecutionMode.ORCHESTRATED) {
            return Map.of();
        }
        List<AssistantMessage.ToolCall> subagentCalls = toolCalls.stream()
                .filter(c -> MetaToolDefinitions.TOOL_DELEGATE_SUBAGENT.equals(c.name()))
                .toList();
        if (subagentCalls.isEmpty()) {
            return Map.of();
        }

        Map<String, SubagentResult> results = new LinkedHashMap<>();
        if (subagentCalls.size() == 1) {
            AssistantMessage.ToolCall single = subagentCalls.getFirst();
            SubagentResult res = runSingleSubagent(single.arguments(), emitter, metricsTracker);
            results.put(single.id(), res);
            return results;
        }

        emitter.emitMain("PARALLEL_FANOUT",
                "虚拟线程并行派生 " + subagentCalls.size() + " 个隔离 Subagent",
                Map.of("count", subagentCalls.size()));

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Map<String, Future<SubagentResult>> futures = new LinkedHashMap<>();
            for (AssistantMessage.ToolCall call : subagentCalls) {
                futures.put(call.id(), executor.submit(() -> runSingleSubagent(call.arguments(), emitter, metricsTracker)));
            }
            for (Map.Entry<String, Future<SubagentResult>> entry : futures.entrySet()) {
                try {
                    SubagentResult res = entry.getValue().get(properties.subagentTimeoutSeconds(), TimeUnit.SECONDS);
                    results.put(entry.getKey(), res);
                } catch (TimeoutException | InterruptedException | ExecutionException ex) {
                    log.warn("Parallel subagent execution error: {}", ex.getMessage());
                    results.put(entry.getKey(), new SubagentResult(
                            "sub-err", "unknown", "", false,
                            "并行 Subagent 执行超时或中断: " + ex.getMessage(),
                            List.of(), List.of(), "", 0, 0, 0, 0, 0.0, 0L));
                }
            }
        }
        return results;
    }

    private SubagentResult runSingleSubagent(
            String arguments,
            TraceEmitter emitter,
            RunMetrics.Tracker metricsTracker) {
        Map<String, Object> argMap = parseArgs(arguments);
        String skillName = String.valueOf(argMap.getOrDefault("skillName", ""));
        String taskGoal = String.valueOf(argMap.getOrDefault("taskGoal", ""));
        String contextHint = argMap.get("contextHint") == null ? "" : String.valueOf(argMap.get("contextHint"));

        SubagentResult result = subagentExecutor.execute(skillName, taskGoal, contextHint, emitter);
        metricsTracker.recordSubagentResult(
                result.skillName(),
                result.rawTokensConsumed(),
                result.returnedTokens(),
                result.turnsUsed(),
                result.toolCallsCount());
        return result;
    }

    private String handleActivateSkill(
            String arguments,
            SessionContext session,
            Map<String, ToolCallback> activeTools,
            TraceEmitter emitter,
            RunMetrics.Tracker metricsTracker) {
        Map<String, Object> argMap = parseArgs(arguments);
        String skillName = String.valueOf(argMap.getOrDefault("skillName", "")).trim();
        Optional<SkillDefinition> skillOpt = skillRegistry.getSkill(skillName);
        if (skillOpt.isEmpty()) {
            return "Skill [" + skillName + "] 不存在。";
        }
        SkillDefinition skill = skillOpt.get();
        List<String> newlyMounted = new ArrayList<>();
        for (ToolCallback cb : skill.boundTools()) {
            String tName = cb.getToolDefinition().name();
            if (!activeTools.containsKey(tName)) {
                newlyMounted.add(tName);
            }
            activeTools.put(tName, cb);
        }
        session.markSkillActivated(skill.name());
        metricsTracker.recordActivatedSkill(skill.name());
        metricsTracker.incrementToolCall();

        emitter.emitMain("SKILL_ACTIVATED", "热激活 Skill [" + skill.name() + "] (L2 SOP + 工具挂载)", Map.of(
                "skillName", skill.name(),
                "l2Tokens", skill.metadata().l2Tokens(),
                "mountedTools", skill.metadata().allowedTools(),
                "newlyMountedTools", newlyMounted,
                "references", skill.metadata().references()
        ));

        StringBuilder sb = new StringBuilder();
        sb.append("已激活 Skill [").append(skill.name()).append("]，其专属工具 ")
                .append(skill.metadata().allowedTools())
                .append(" 已热挂载，下一轮可直接调用。\n\n## L2 完整 SOP\n")
                .append(skill.sopBody());
        if (!skill.metadata().references().isEmpty()) {
            sb.append("\n\n## L3 参考文档\n可按需调用 read_skill_reference 读取: ")
                    .append(skill.metadata().references());
        }
        return sb.toString();
    }

    private String handleReadReference(String arguments, TraceEmitter emitter) {
        Map<String, Object> argMap = parseArgs(arguments);
        String skillName = String.valueOf(argMap.getOrDefault("skillName", "")).trim();
        String refFile = String.valueOf(argMap.getOrDefault("referenceFile", "")).trim();
        String content = skillRegistry.readReference(skillName, refFile)
                .orElse("未找到 Skill [" + skillName + "] 下的 L3 文档: " + refFile);

        emitter.emitMain("SKILL_REF_READ", "主控读取 L3 文档 " + refFile, Map.of(
                "skillName", skillName,
                "referenceFile", refFile,
                "tokens", tokenEstimator.countTokens(content)
        ));
        return content;
    }

    private String handleDomainTool(
            String toolName,
            String arguments,
            Map<String, ToolCallback> activeTools,
            TraceEmitter emitter,
            RunMetrics.Tracker metricsTracker) {
        ToolCallback callback = activeTools.get(toolName);
        if (callback == null) {
            return "工具 [" + toolName + "] 尚未激活，请先调用 activate_skill 挂载对应 Skill，或通过 delegate_subagent 委派排查。";
        }
        metricsTracker.incrementToolCall();
        emitter.emitMain("TOOL_CALLED", "主控直接调用工具 " + toolName, Map.of(
                "toolName", toolName,
                "arguments", truncate(arguments, 240)
        ));
        String result = callback.call(arguments);
        emitter.emitMain("TOOL_COMPLETED", toolName + " 执行完成", Map.of(
                "toolName", toolName,
                "resultTokens", tokenEstimator.countTokens(result),
                "preview", truncate(result, 240)
        ));
        return result;
    }

    private String forceFinalSynthesis(List<Message> messages, RunMetrics.Tracker metricsTracker) {
        messages.add(new UserMessage("已达到主控最大推理轮次，请立即汇总已有线索输出最终诊断结论与建议。"));
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(properties.mainModel())
                .temperature(properties.temperature())
                .internalToolExecutionEnabled(false)
                .build();
        ChatResponse response = chatModel.call(new Prompt(messages, options));
        AssistantMessage assistant = response.getResult().getOutput();
        int[] pair = resolveUsageTokens(response, messages, Map.of(), assistant);
        metricsTracker.recordMainLlmUsage(pair[0], pair[1]);
        return assistant.getText() == null ? "排查轮次已达上限，请结合右侧轨迹面板查看已采集证据。" : assistant.getText();
    }

    private int[] resolveUsageTokens(
            ChatResponse response,
            List<Message> messages,
            Map<String, ToolCallback> tools,
            AssistantMessage assistant) {
        Usage usage = response.getMetadata() != null ? response.getMetadata().getUsage() : null;
        if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
            int p = usage.getPromptTokens() != null ? usage.getPromptTokens() : 0;
            int c = usage.getCompletionTokens() != null ? usage.getCompletionTokens() : 0;
            return new int[]{p, c};
        }
        int promptEst = tokenEstimator.countToolSchemaTokens(tools.values());
        for (Message m : messages) {
            if (m.getText() != null) {
                promptEst += tokenEstimator.countTokens(m.getText());
            }
        }
        int outEst = tokenEstimator.countTokens(assistant.getText());
        return new int[]{promptEst, outEst};
    }

    private Map<String, Object> parseArgs(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String truncate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
