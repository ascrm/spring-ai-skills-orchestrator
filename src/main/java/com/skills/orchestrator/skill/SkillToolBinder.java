package com.skills.orchestrator.skill;

import com.skills.orchestrator.config.SkillToolset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 扫描所有标注 @SkillToolset 的 Spring Bean，按 Skill 名称与 allowed-tools 声明完成最小权限工具绑定。
 */
@Component
public class SkillToolBinder {

    private static final Logger log = LoggerFactory.getLogger(SkillToolBinder.class);

    private final Map<String, Map<String, ToolCallback>> toolsBySkill = new LinkedHashMap<>();
    private final Map<String, ToolCallback> allDomainTools = new LinkedHashMap<>();

    public SkillToolBinder(ApplicationContext applicationContext) {
        Map<String, Object> beans = applicationContext.getBeansWithAnnotation(SkillToolset.class);
        for (Object bean : beans.values()) {
            SkillToolset annotation = AnnotationUtils.findAnnotation(bean.getClass(), SkillToolset.class);
            if (annotation == null) {
                continue;
            }
            String skillName = annotation.value();
            ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                    .toolObjects(bean)
                    .build()
                    .getToolCallbacks();

            Map<String, ToolCallback> skillMap = toolsBySkill.computeIfAbsent(skillName, k -> new LinkedHashMap<>());
            for (ToolCallback callback : callbacks) {
                String toolName = callback.getToolDefinition().name();
                skillMap.put(toolName, callback);
                allDomainTools.put(toolName, callback);
            }
            log.info("Bound {} tools to skill [{}]: {}", callbacks.length, skillName, skillMap.keySet());
        }
    }

    public List<ToolCallback> resolveToolsForSkill(String skillName, List<String> allowedTools) {
        Map<String, ToolCallback> declaredForSkill = toolsBySkill.getOrDefault(skillName, Collections.emptyMap());
        if (allowedTools == null || allowedTools.isEmpty()) {
            return List.copyOf(declaredForSkill.values());
        }
        List<ToolCallback> resolved = new ArrayList<>();
        for (String toolName : allowedTools) {
            ToolCallback callback = declaredForSkill.getOrDefault(toolName, allDomainTools.get(toolName));
            if (callback != null) {
                resolved.add(callback);
            } else {
                log.warn("Skill [{}] declares allowed-tool [{}], but no matching @Tool bean was found", skillName, toolName);
            }
        }
        return List.copyOf(resolved);
    }

    public List<ToolCallback> getAllDomainTools() {
        return List.copyOf(allDomainTools.values());
    }
}
