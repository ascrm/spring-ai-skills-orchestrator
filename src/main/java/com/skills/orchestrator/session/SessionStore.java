package com.skills.orchestrator.session;

import com.skills.orchestrator.config.OrchestratorProperties;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 有界内存会话存储，支持多轮追问上下文保持与超限淘汰。
 */
@Component
public class SessionStore {

    private final OrchestratorProperties properties;
    private final Map<String, SessionContext> sessions = new ConcurrentHashMap<>();

    public SessionStore(OrchestratorProperties properties) {
        this.properties = properties;
    }

    public SessionContext getOrCreate(String sessionId) {
        String id = (sessionId == null || sessionId.isBlank())
                ? "sess-" + UUID.randomUUID().toString().substring(0, 8)
                : sessionId.trim();

        SessionContext existing = sessions.get(id);
        if (existing != null) {
            return existing;
        }

        evictOldestIfNeeded();
        return sessions.computeIfAbsent(id, SessionContext::new);
    }

    public Optional<SessionContext> find(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(sessions.get(sessionId.trim()));
    }

    public void delete(String sessionId) {
        if (sessionId != null) {
            sessions.remove(sessionId.trim());
        }
    }

    private void evictOldestIfNeeded() {
        if (sessions.size() < properties.maxSessions()) {
            return;
        }
        sessions.values().stream()
                .min(Comparator.comparingLong(SessionContext::getCreatedAt))
                .ifPresent(oldest -> sessions.remove(oldest.getSessionId()));
    }
}
