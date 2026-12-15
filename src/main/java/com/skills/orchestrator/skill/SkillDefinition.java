package com.skills.orchestrator.skill;

import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;

/**
 * 完整的 Skill 定义对象，包含 L1 元数据、L2 SOP 正文、L3 参考文档映射及已绑定的 Spring AI ToolCallback。
 */
public record SkillDefinition(
        SkillMetadata metadata,
        String sopBody,
        Map<String, String> referenceContents,
        List<ToolCallback> boundTools
) {
    public String name() {
        return metadata.name();
    }

    public String toL1SummaryLine() {
        return "- **" + metadata.name() + "**: " + metadata.description();
    }
}
