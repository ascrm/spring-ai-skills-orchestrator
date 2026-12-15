package com.skills.orchestrator.config;

import org.springframework.stereotype.Component;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明某个 Spring Bean 为指定 Skill 专属的工具集，供 SkillToolBinder 按名称热挂载。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Component
public @interface SkillToolset {

    /**
     * 所属 Skill 的唯一标识名称（需与 SKILL.md frontmatter 中的 name 一致）。
     */
    String value();
}
