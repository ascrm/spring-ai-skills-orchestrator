package com.skills.orchestrator.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skills.orchestrator.config.OrchestratorProperties;
import com.skills.orchestrator.metrics.TokenEstimator;
import com.skills.orchestrator.metrics.TraceEmitter;
import com.skills.orchestrator.skill.SkillDefinition;
import com.skills.orchestrator.skill.SkillRegistry;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 隔离无状态 Subagent 执行器：
 * - 独立对话消息列表，不继承主控历史长对话；
 * - 仅挂载目标 Skill 的专属工具与 L3 读取工具，严禁包含 delegate_subagent（depth=1 防递归护栏）；
 * - 执行完毕后仅将压缩后的结构化 SubagentResult 返回主控。
 */
@Component
public class SubagentExecutor {

    private static final Logger log = LoggerFactory.getLogger(SubagentExecutor.class);

    private final ChatModel chatModel;
    private final OrchestratorProperties properties;
    private final SkillRegistry skillRegistry;
    private final PromptAssembler promptAssembler;
    private final MetaToolDefinitions metaTools;
    private final TokenEstimator tokenEstimator;
    private final ObjectMapper objectMapper;

    public SubagentExecutor(
            ChatModel chatModel,
            OrchestratorProperties properties,
            SkillRegistry skillRegistry,
            PromptAssembler promptAssembler,
            MetaToolDefinitions metaTools,
            TokenEstimator tokenEstimator,
            ObjectMapper objectMapper) {
        this.chatModel = chatModel;
        this.properties = properties;
        this.skillRegistry = skillRegistry;
        this.promptAssembler = promptAssembler;
        this.metaTools = metaTools;
        this.tokenEstimator = tokenEstimator;
        this.objectMapper = objectMapper;
    }

    public SubagentResult execute(String skillName, String taskGoal, String contextHint, TraceEmitter emitter) {
        long startMs = System.currentTimeMillis();
        String subagentId = "sub-" + UUID.randomUUID().toString().substring(0, 6);

        Optional<SkillDefinition> skillOpt = skillRegistry.getSkill(skillName);
        if (skillOpt.isEmpty()) {
            String msg = "Skill [" + skillName + "] 不存在，无法派生 Subagent。";
            emitter.emitSubagent(subagentId, "SUBAGENT_COMPLETED", "Subagent 失败: " + skillName, Map.of(
                    "skillName", skillName,
                    "success", false,
                    "summary", msg
            ));
            return new SubagentResult(subagentId, skillName, taskGoal, false, msg,
                    List.of(), List.of(), "", 0, 0, 0, 0, 0.0, 1L);
        }

        SkillDefinition skill = skillOpt.get();
        emitter.emitSubagent(subagentId, "SUBAGENT_SPAWNED", "派生隔离 Subagent [" + skill.name() + "]", Map.of(
                "skillName", skill.name(),
                "model", properties.subagentModel(),
                "taskGoal", taskGoal,
                "contextHint", contextHint == null ? "" : contextHint,
                "mountedTools", skill.metadata().allowedTools()
        ));

        Map<String, ToolCallback> isolatedTools = new LinkedHashMap<>();
        for (ToolCallback tool : skill.boundTools()) {
            isolatedTools.put(tool.getToolDefinition().name(), tool);
        }
        ToolCallback readRefTool = metaTools.getReadReferenceTool();
        if (readRefTool != null && !skill.metadata().references().isEmpty()) {
            isolatedTools.put(readRefTool.getToolDefinition().name(), readRefTool);
        }

        String systemPrompt = promptAssembler.buildSubagentPrompt(skill);
        String userText = "子任务目标: " + taskGoal
                + ((contextHint != null && !contextHint.isBlank()) ? "\n主控线索提示: " + contextHint : "");

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemPrompt));
        messages.add(new UserMessage(userText));

        int rawTokens = 0;
        int toolCallsCount = 0;
        int turnsUsed = 0;
        String finalContent = null;

        try {
            for (int turn = 1; turn <= properties.maxSubagentTurns(); turn++) {
                turnsUsed = turn;
                OpenAiChatOptions.Builder optionsBuilder = OpenAiChatOptions.builder()
                        .model(properties.subagentModel())
                        .temperature(properties.temperature())
                        .internalToolExecutionEnabled(false);

                if (!isolatedTools.isEmpty()) {
                    optionsBuilder.toolCallbacks(new ArrayList<>(isolatedTools.values()));
                }

                ChatResponse response = chatModel.call(new Prompt(messages, optionsBuilder.build()));
                AssistantMessage assistant = response.getResult().getOutput();
                messages.add(assistant);

                int turnTokens = resolveTurnTokens(response, messages, isolatedTools, assistant);
                rawTokens += turnTokens;

                emitter.emitSubagent(subagentId, "LLM_TURN_COMPLETED",
                        "Subagent [" + skill.name() + "] 第 " + turn + " 轮推理", Map.of(
                                "turn", turn,
                                "turnTokens", turnTokens,
                                "hasToolCalls", assistant.hasToolCalls()
                        ));

                if (!assistant.hasToolCalls()) {
                    finalContent = assistant.getText();
                    break;
                }

                List<ToolResponseMessage.ToolResponse> toolResponses = new ArrayList<>();
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    toolCallsCount++;
                    String toolName = call.name();
                    String args = call.arguments();
                    emitter.emitSubagent(subagentId, "TOOL_CALLED", "Subagent 调用 " + toolName, Map.of(
                            "toolName", toolName,
                            "arguments", truncate(args, 240)
                    ));

                    String resultText = executeSubagentTool(skill, isolatedTools, toolName, args, subagentId, emitter);
                    rawTokens += tokenEstimator.countTokens(resultText);

                    emitter.emitSubagent(subagentId, "TOOL_COMPLETED", toolName + " 返回结果", Map.of(
                            "toolName", toolName,
                            "resultLength", resultText.length(),
                            "resultTokens", tokenEstimator.countTokens(resultText),
                            "preview", truncate(resultText, 260)
                    ));

                    toolResponses.add(new ToolResponseMessage.ToolResponse(call.id(), toolName, resultText));
                }
                messages.add(new ToolResponseMessage(toolResponses));
            }

            if (finalContent == null || finalContent.isBlank()) {
                finalContent = forceStructuredSummary(messages, subagentId, skill.name());
                rawTokens += tokenEstimator.countTokens(finalContent);
            }
        } catch (Exception ex) {
            log.warn("Subagent [{}] failed: {}", subagentId, ex.getMessage(), ex);
            long durationMs = Math.max(1L, System.currentTimeMillis() - startMs);
            String errSummary = "Subagent 执行异常: " + ex.getMessage();
            emitter.emitSubagent(subagentId, "SUBAGENT_COMPLETED", "Subagent 异常结束: " + skill.name(), Map.of(
                    "skillName", skill.name(),
                    "success", false,
                    "summary", errSummary,
                    "durationMs", durationMs
            ));
            return new SubagentResult(subagentId, skill.name(), taskGoal, false, errSummary,
                    List.of(), List.of(), "请主控直接激活该 Skill 重试或人工核查。",
                    turnsUsed, toolCallsCount, rawTokens, tokenEstimator.countTokens(errSummary), 0.0, durationMs);
        }

        SubagentResult parsed = parseStructuredResult(
                subagentId, skill.name(), taskGoal, finalContent,
                turnsUsed, toolCallsCount, rawTokens, Math.max(1L, System.currentTimeMillis() - startMs));

        emitter.emitSubagent(subagentId, "SUBAGENT_COMPLETED",
                "Subagent [" + skill.name() + "] 完成并压缩结论", Map.of(
                        "skillName", skill.name(),
                        "success", parsed.success(),
                        "summary", parsed.summary(),
                        "keyFindings", parsed.keyFindings(),
                        "evidence", parsed.evidence(),
                        "recommendation", parsed.recommendation(),
                        "rawTokensConsumed", parsed.rawTokensConsumed(),
                        "returnedTokens", parsed.returnedTokens(),
                        "compressionPercent", parsed.compressionPercent(),
                        "durationMs", parsed.durationMs()
                ));

        return parsed;
    }

    private String executeSubagentTool(
            SkillDefinition skill,
            Map<String, ToolCallback> isolatedTools,
            String toolName,
            String arguments,
            String subagentId,
            TraceEmitter emitter) {
        if (MetaToolDefinitions.TOOL_READ_SKILL_REFERENCE.equals(toolName)) {
            Map<String, Object> argMap = parseArgs(arguments);
            String refFile = String.valueOf(argMap.getOrDefault("referenceFile", ""));
            String content = skillRegistry.readReference(skill.name(), refFile)
                    .orElse("未找到 L3 参考文档: " + refFile);
            emitter.emitSubagent(subagentId, "SKILL_REF_READ", "读取 L3 参考文档 " + refFile, Map.of(
                    "skillName", skill.name(),
                    "referenceFile", refFile,
                    "tokens", tokenEstimator.countTokens(content)
            ));
            return content;
        }
        ToolCallback callback = isolatedTools.get(toolName);
        if (callback == null) {
            return "拒绝调用未授权工具 [" + toolName + "]：当前 Subagent 仅限使用 " + skill.metadata().allowedTools();
        }
        return callback.call(arguments);
    }

    private String forceStructuredSummary(List<Message> messages, String subagentId, String skillName) {
        messages.add(new UserMessage("已达到子智能体最大工具调用轮次，请立即基于目前已掌握的证据输出最终 JSON 总结对象。"));
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(properties.subagentModel())
                .temperature(properties.temperature())
                .internalToolExecutionEnabled(false)
                .build();
        ChatResponse response = chatModel.call(new Prompt(messages, options));
        String text = response.getResult().getOutput().getText();
        log.debug("Subagent {} [{}] hit max turns, forced summary length={}", subagentId, skillName,
                text == null ? 0 : text.length());
        return text == null ? "" : text;
    }

    private SubagentResult parseStructuredResult(
            String subagentId,
            String skillName,
            String taskGoal,
            String rawText,
            int turnsUsed,
            int toolCallsCount,
            int rawTokens,
            long durationMs) {
        String summary = rawText == null ? "" : rawText.trim();
        List<String> keyFindings = List.of();
        List<String> evidence = List.of();
        String recommendation = "";

        String jsonCandidate = extractJsonObject(summary);
        if (jsonCandidate != null) {
            try {
                Map<String, Object> map = objectMapper.readValue(jsonCandidate, new TypeReference<>() {});
                if (map.get("summary") != null) {
                    summary = String.valueOf(map.get("summary"));
                }
                keyFindings = toStringList(map.get("keyFindings"));
                evidence = toStringList(map.get("evidence"));
                if (map.get("recommendation") != null) {
                    recommendation = String.valueOf(map.get("recommendation"));
                }
            } catch (Exception ignored) {
                // 模型未严格输出 JSON 时保留原始文本摘要，保证健壮性
            }
        }

        SubagentResult temp = new SubagentResult(
                subagentId, skillName, taskGoal, true, summary,
                keyFindings, evidence, recommendation,
                turnsUsed, toolCallsCount, rawTokens, 0, 0.0, durationMs);

        int returnedTokens = tokenEstimator.countTokens(temp.toMainContextJson(objectMapper));
        int effectiveRaw = Math.max(rawTokens, returnedTokens);
        double compression = effectiveRaw <= 0 ? 0.0
                : Math.round(Math.max(0.0, (effectiveRaw - returnedTokens) * 100.0 / effectiveRaw) * 10.0) / 10.0;

        return new SubagentResult(
                subagentId, skillName, taskGoal, true, summary,
                keyFindings, evidence, recommendation,
                turnsUsed, toolCallsCount, effectiveRaw, returnedTokens, compression, durationMs);
    }

    private int resolveTurnTokens(
            ChatResponse response,
            List<Message> messages,
            Map<String, ToolCallback> tools,
            AssistantMessage assistant) {
        Usage usage = response.getMetadata() != null ? response.getMetadata().getUsage() : null;
        if (usage != null && usage.getTotalTokens() != null && usage.getTotalTokens() > 0) {
            return usage.getTotalTokens();
        }
        int promptEst = tokenEstimator.countToolSchemaTokens(tools.values());
        for (Message m : messages) {
            if (m.getText() != null) {
                promptEst += tokenEstimator.countTokens(m.getText());
            }
        }
        int outEst = tokenEstimator.countTokens(assistant.getText());
        return promptEst + outEst;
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

    private String extractJsonObject(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String cleaned = text.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            int lastFence = cleaned.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                cleaned = cleaned.substring(firstNewline + 1, lastFence).trim();
            }
        }
        int start = cleaned.indexOf('{');
        int end = cleaned.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return cleaned.substring(start, end + 1);
        }
        return null;
    }

    private List<String> toStringList(Object value) {
        if (!(value instanceof Iterable<?> iterable)) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (Object item : iterable) {
            if (item != null) {
                String text = String.valueOf(item).trim();
                if (!text.isEmpty()) {
                    list.add(text);
                }
            }
        }
        return List.copyOf(list);
    }

    private String truncate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen) + "...";
    }
}
