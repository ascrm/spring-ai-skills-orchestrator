package com.skills.orchestrator.web;

import com.skills.orchestrator.config.OrchestratorProperties;
import com.skills.orchestrator.engine.ExecutionMode;
import com.skills.orchestrator.engine.MetaToolDefinitions;
import com.skills.orchestrator.engine.OrchestratorService;
import com.skills.orchestrator.metrics.RunMetrics;
import com.skills.orchestrator.session.SessionContext;
import com.skills.orchestrator.session.SessionStore;
import com.skills.orchestrator.skill.SkillDefinition;
import com.skills.orchestrator.skill.SkillRegistry;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 编排器对外 API 控制器：提供 SSE 实时诊断流、Skill 目录查询/热重载与会话对比指标接口。
 */
@RestController
@RequestMapping("/api")
public class OrchestratorController {

    private final OrchestratorService orchestratorService;
    private final SkillRegistry skillRegistry;
    private final MetaToolDefinitions metaToolDefinitions;
    private final SessionStore sessionStore;
    private final OrchestratorProperties properties;

    public OrchestratorController(
            OrchestratorService orchestratorService,
            SkillRegistry skillRegistry,
            MetaToolDefinitions metaToolDefinitions,
            SessionStore sessionStore,
            OrchestratorProperties properties) {
        this.orchestratorService = orchestratorService;
        this.skillRegistry = skillRegistry;
        this.metaToolDefinitions = metaToolDefinitions;
        this.sessionStore = sessionStore;
        this.properties = properties;
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody ChatStreamRequest request) {
        if (request == null || request.message() == null || request.message().isBlank()) {
            throw new IllegalArgumentException("message 不能为空");
        }
        String sessionId = (request.sessionId() == null || request.sessionId().isBlank())
                ? "sess-" + UUID.randomUUID().toString().substring(0, 8)
                : request.sessionId().trim();
        ExecutionMode mode = request.mode() == null ? ExecutionMode.ORCHESTRATED : request.mode();

        SseEmitter emitter = new SseEmitter(300_000L);
        Thread.startVirtualThread(() ->
                orchestratorService.runStream(sessionId, request.message().trim(), mode, emitter));
        return emitter;
    }

    @GetMapping("/skills")
    public Map<String, Object> listSkills() {
        return buildSkillsResponse();
    }

    @PostMapping("/skills/reload")
    public Map<String, Object> reloadSkills() {
        int count = skillRegistry.reload();
        Map<String, Object> resp = buildSkillsResponse();
        resp.put("reloadedCount", count);
        return resp;
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<Map<String, Object>> getSession(@PathVariable String sessionId) {
        return sessionStore.find(sessionId)
                .map(ctx -> ResponseEntity.ok(buildSessionSnapshot(ctx)))
                .orElseGet(() -> ResponseEntity.ok(Map.of(
                        "sessionId", sessionId,
                        "activatedSkills", Set.of(),
                        "runHistory", List.<RunMetrics>of()
                )));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable String sessionId) {
        sessionStore.delete(sessionId);
        return ResponseEntity.noContent().build();
    }

    private Map<String, Object> buildSkillsResponse() {
        List<Map<String, Object>> skillViews = skillRegistry.getAllSkills().stream()
                .map(this::toSkillView)
                .toList();

        SkillRegistry.BaselineSummary baseline = skillRegistry.calculateBaselineSummary(
                metaToolDefinitions.getMetaToolSchemaTokens());

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("mainModel", properties.mainModel());
        response.put("subagentModel", properties.subagentModel());
        response.put("baseline", baseline);
        response.put("skills", skillViews);
        return response;
    }

    private Map<String, Object> toSkillView(SkillDefinition def) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("name", def.metadata().name());
        view.put("description", def.metadata().description());
        view.put("allowedTools", def.metadata().allowedTools());
        view.put("references", def.metadata().references());
        view.put("l1Tokens", def.metadata().l1Tokens());
        view.put("l2Tokens", def.metadata().l2Tokens());
        view.put("l3TotalTokens", def.metadata().l3TotalTokens());
        view.put("sourceType", def.metadata().sourceType());
        view.put("sopBody", def.sopBody());
        view.put("referenceContents", def.referenceContents());
        return view;
    }

    private Map<String, Object> buildSessionSnapshot(SessionContext ctx) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("sessionId", ctx.getSessionId());
        snapshot.put("activatedSkills", ctx.snapshotActivatedSkills());
        snapshot.put("runHistory", ctx.getRunHistory());
        return snapshot;
    }
}
