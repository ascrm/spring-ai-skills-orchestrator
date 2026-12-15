package com.skills.orchestrator.skill;

import java.util.List;

/**
 * Skill 轻量级元数据（L1 摘要层），主控 Agent 启动时仅加载此结构以节省初始 Token。
 */
public record SkillMetadata(
        String name,
        String description,
        List<String> allowedTools,
        List<String> references,
        int l1Tokens,
        int l2Tokens,
        int l3TotalTokens,
        String sourceType
) {
}
