package com.skills.orchestrator.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Subagent 隔离执行完毕后返回给主控的压缩结构化结论。
 */
public record SubagentResult(
        String subagentId,
        String skillName,
        String taskGoal,
        boolean success,
        String summary,
        List<String> keyFindings,
        List<String> evidence,
        String recommendation,
        int turnsUsed,
        int toolCallsCount,
        int rawTokensConsumed,
        int returnedTokens,
        double compressionPercent,
        long durationMs
) {
    /**
     * 仅序列化核心结构化结论注入主控上下文，屏蔽内部指标和原始日志噪声。
     */
    public String toMainContextJson(ObjectMapper objectMapper) {
        Map<String, Object> compact = new LinkedHashMap<>();
        compact.put("skill", skillName);
        compact.put("status", success ? "SUCCESS" : "FAILED");
        compact.put("summary", summary);
        if (keyFindings != null && !keyFindings.isEmpty()) {
            compact.put("keyFindings", keyFindings);
        }
        if (evidence != null && !evidence.isEmpty()) {
            compact.put("evidence", evidence);
        }
        if (recommendation != null && !recommendation.isBlank()) {
            compact.put("recommendation", recommendation);
        }
        try {
            return objectMapper.writeValueAsString(compact);
        } catch (JsonProcessingException ex) {
            return "{\"skill\":\"" + skillName + "\",\"summary\":\"" + summary + "\"}";
        }
    }
}
