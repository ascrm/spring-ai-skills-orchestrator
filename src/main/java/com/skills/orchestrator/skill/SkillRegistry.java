package com.skills.orchestrator.skill;

import com.skills.orchestrator.config.OrchestratorProperties;
import com.skills.orchestrator.metrics.TokenEstimator;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Skill 注册中心：负责加载 classpath 与可选外部目录下的 Markdown 技能包，并计算 L1/L2/L3 与全量基线 Token 对比。
 */
@Component
public class SkillRegistry {

    private static final Logger log = LoggerFactory.getLogger(SkillRegistry.class);

    private final OrchestratorProperties properties;
    private final SkillParser skillParser;
    private final SkillToolBinder toolBinder;
    private final TokenEstimator tokenEstimator;
    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();

    private volatile Map<String, SkillDefinition> skills = Collections.emptyMap();

    public SkillRegistry(
            OrchestratorProperties properties,
            SkillParser skillParser,
            SkillToolBinder toolBinder,
            TokenEstimator tokenEstimator) {
        this.properties = properties;
        this.skillParser = skillParser;
        this.toolBinder = toolBinder;
        this.tokenEstimator = tokenEstimator;
    }

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized int reload() {
        Map<String, SkillDefinition> loaded = new LinkedHashMap<>();
        loadClasspathSkills(loaded);
        loadExternalSkills(loaded);
        this.skills = Collections.unmodifiableMap(loaded);
        log.info("Loaded {} skills into SkillRegistry: {}", skills.size(), skills.keySet());
        return skills.size();
    }

    public Collection<SkillDefinition> getAllSkills() {
        return skills.values();
    }

    public Optional<SkillDefinition> getSkill(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(skills.get(name.trim()));
    }

    public Optional<String> readReference(String skillName, String refFileName) {
        if (refFileName == null || refFileName.isBlank()
                || refFileName.contains("..") || refFileName.contains("/") || refFileName.contains("\\")) {
            return Optional.empty();
        }
        return getSkill(skillName).map(skill -> skill.referenceContents().get(refFileName.trim()));
    }

    public BaselineSummary calculateBaselineSummary(int metaToolSchemaTokens) {
        int totalL1SummaryTokens = 0;
        int totalL2SopTokens = 0;
        int totalL3RefTokens = 0;
        List<ToolCallback> allTools = toolBinder.getAllDomainTools();

        for (SkillDefinition skill : skills.values()) {
            totalL1SummaryTokens += skill.metadata().l1Tokens();
            totalL2SopTokens += skill.metadata().l2Tokens();
            totalL3RefTokens += skill.metadata().l3TotalTokens();
        }

        int allDomainToolsTokens = tokenEstimator.countToolSchemaTokens(allTools);
        int orchestratedInitialTokens = totalL1SummaryTokens + metaToolSchemaTokens;
        int naiveBaselineInitialTokens = totalL2SopTokens + allDomainToolsTokens;
        double savingsPercent = naiveBaselineInitialTokens == 0 ? 0.0
                : Math.max(0.0, (naiveBaselineInitialTokens - orchestratedInitialTokens) * 100.0 / naiveBaselineInitialTokens);

        return new BaselineSummary(
                skills.size(),
                allTools.size(),
                totalL1SummaryTokens,
                metaToolSchemaTokens,
                orchestratedInitialTokens,
                totalL2SopTokens,
                allDomainToolsTokens,
                naiveBaselineInitialTokens,
                totalL3RefTokens,
                round1(savingsPercent)
        );
    }

    private void loadClasspathSkills(Map<String, SkillDefinition> target) {
        try {
            Resource[] resources = resourceResolver.getResources("classpath*:skills/*/SKILL.md");
            for (Resource resource : resources) {
                String folderName = extractFolderName(resource.getURI().toString());
                String raw = resource.getContentAsString(StandardCharsets.UTF_8);
                Map<String, String> refs = loadClasspathReferences(folderName);
                SkillDefinition def = buildSkillDefinition(raw, folderName, refs, "classpath");
                target.put(def.name(), def);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load classpath skills", ex);
        }
    }

    private Map<String, String> loadClasspathReferences(String skillFolder) {
        Map<String, String> refs = new LinkedHashMap<>();
        try {
            Resource[] resources = resourceResolver.getResources("classpath*:skills/" + skillFolder + "/references/*.md");
            for (Resource res : resources) {
                String filename = res.getFilename();
                if (filename != null) {
                    refs.put(filename, res.getContentAsString(StandardCharsets.UTF_8));
                }
            }
        } catch (IOException ex) {
            log.warn("No references loaded for classpath skill folder [{}]: {}", skillFolder, ex.getMessage());
        }
        return Collections.unmodifiableMap(refs);
    }

    private void loadExternalSkills(Map<String, SkillDefinition> target) {
        String dirStr = properties.externalSkillsDir();
        if (dirStr == null || dirStr.isBlank()) {
            return;
        }
        Path root = Path.of(dirStr.trim());
        if (!Files.isDirectory(root)) {
            log.warn("Configured externalSkillsDir [{}] does not exist or is not a directory", root);
            return;
        }
        try (Stream<Path> dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory).forEach(skillDir -> {
                Path skillFile = skillDir.resolve("SKILL.md");
                if (!Files.isRegularFile(skillFile)) {
                    return;
                }
                try {
                    String folderName = skillDir.getFileName().toString();
                    String raw = Files.readString(skillFile, StandardCharsets.UTF_8);
                    Map<String, String> refs = loadExternalReferences(skillDir.resolve("references"));
                    SkillDefinition def = buildSkillDefinition(raw, folderName, refs, "external");
                    target.put(def.name(), def);
                } catch (IOException ex) {
                    log.warn("Failed to load external skill from {}: {}", skillDir, ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Failed to scan externalSkillsDir [{}]: {}", root, ex.getMessage());
        }
    }

    private Map<String, String> loadExternalReferences(Path refsDir) throws IOException {
        if (!Files.isDirectory(refsDir)) {
            return Collections.emptyMap();
        }
        Map<String, String> refs = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(refsDir)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".md")) {
                    refs.put(name, Files.readString(file, StandardCharsets.UTF_8));
                }
            }
        }
        return Collections.unmodifiableMap(refs);
    }

    private SkillDefinition buildSkillDefinition(
            String rawMarkdown,
            String fallbackName,
            Map<String, String> refs,
            String sourceType) {
        SkillParser.ParsedSkill parsed = skillParser.parse(rawMarkdown, fallbackName);
        List<ToolCallback> boundTools = toolBinder.resolveToolsForSkill(parsed.name(), parsed.allowedTools());

        String l1Line = "- **" + parsed.name() + "**: " + parsed.description();
        int l1Tokens = tokenEstimator.countTokens(l1Line);
        int l2Tokens = tokenEstimator.countTokens(parsed.sopBody());
        int l3Tokens = refs.values().stream().mapToInt(tokenEstimator::countTokens).sum();

        SkillMetadata metadata = new SkillMetadata(
                parsed.name(),
                parsed.description(),
                parsed.allowedTools(),
                parsed.references(),
                l1Tokens,
                l2Tokens,
                l3Tokens,
                sourceType
        );
        return new SkillDefinition(metadata, parsed.sopBody(), refs, boundTools);
    }

    private String extractFolderName(String uri) {
        int idx = uri.lastIndexOf("/SKILL.md");
        if (idx <= 0) {
            return "unknown-skill";
        }
        String prefix = uri.substring(0, idx);
        int slash = prefix.lastIndexOf('/');
        return slash >= 0 ? prefix.substring(slash + 1) : prefix;
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }

    public record BaselineSummary(
            int skillCount,
            int totalDomainTools,
            int l1SummaryTokens,
            int metaToolSchemaTokens,
            int orchestratedInitialTokens,
            int allL2SopTokens,
            int allDomainToolsTokens,
            int naiveBaselineInitialTokens,
            int allL3ReferenceTokens,
            double initialTokenSavingsPercent
    ) {
    }
}
