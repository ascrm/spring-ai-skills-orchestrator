package com.skills.orchestrator.skill;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 解析包含 YAML Frontmatter 的标准化 SKILL.md 文件。
 */
@Component
public class SkillParser {

    public ParsedSkill parse(String rawMarkdown, String fallbackName) {
        if (rawMarkdown == null || rawMarkdown.isBlank()) {
            throw new IllegalArgumentException("SKILL.md content cannot be empty for " + fallbackName);
        }

        String normalized = rawMarkdown.replace("\r\n", "\n");
        if (!normalized.startsWith("---\n")) {
            throw new IllegalArgumentException("SKILL.md must start with YAML frontmatter '---' for " + fallbackName);
        }

        int endIdx = normalized.indexOf("\n---\n", 4);
        if (endIdx < 0) {
            throw new IllegalArgumentException("SKILL.md missing closing YAML frontmatter '---' for " + fallbackName);
        }

        String yamlPart = normalized.substring(4, endIdx);
        String bodyPart = normalized.substring(endIdx + 5).trim();

        Yaml yaml = new Yaml();
        Object loaded = yaml.load(yamlPart);
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Invalid YAML frontmatter structure for " + fallbackName);
        }

        String name = asString(map.get("name"), fallbackName);
        String description = asString(map.get("description"), "");
        List<String> allowedTools = asStringList(map.get("allowed-tools"));
        List<String> references = asStringList(map.get("references"));

        return new ParsedSkill(name, description, allowedTools, references, bodyPart);
    }

    private String asString(Object value, String defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? defaultValue : text;
    }

    private List<String> asStringList(Object value) {
        if (!(value instanceof Iterable<?> iterable)) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (Object item : iterable) {
            if (item != null) {
                String str = String.valueOf(item).trim();
                if (!str.isEmpty()) {
                    result.add(str);
                }
            }
        }
        return List.copyOf(result);
    }

    public record ParsedSkill(
            String name,
            String description,
            List<String> allowedTools,
            List<String> references,
            String sopBody
    ) {
    }
}
