package com.skills.orchestrator.session;

import com.skills.orchestrator.metrics.RunMetrics;
import org.springframework.ai.chat.messages.Message;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 内存态多轮会话上下文：仅保留用户提问、主控最终答复与已激活 Skill 标记，不存放 Subagent 原始噪声过程。
 */
public class SessionContext {

    private final String sessionId;
    private final long createdAt;
    private final List<Message> conversationHistory = new ArrayList<>();
    private final Set<String> activatedSkills = new LinkedHashSet<>();
    private final List<RunMetrics> runHistory = new ArrayList<>();

    public SessionContext(String sessionId) {
        this.sessionId = sessionId;
        this.createdAt = System.currentTimeMillis();
    }

    public String getSessionId() {
        return sessionId;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public synchronized List<Message> snapshotConversationHistory() {
        return new ArrayList<>(conversationHistory);
    }

    public synchronized void appendTurn(Message userMessage, Message assistantMessage) {
        conversationHistory.add(userMessage);
        conversationHistory.add(assistantMessage);
        // 限制历史轮次防止长对话无限膨胀
        int maxMessages = 16;
        if (conversationHistory.size() > maxMessages) {
            conversationHistory.subList(0, conversationHistory.size() - maxMessages).clear();
        }
    }

    public synchronized Set<String> snapshotActivatedSkills() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(activatedSkills));
    }

    public synchronized void markSkillActivated(String skillName) {
        activatedSkills.add(skillName);
    }

    public synchronized void recordRun(RunMetrics metrics) {
        runHistory.add(metrics);
    }

    public synchronized List<RunMetrics> getRunHistory() {
        return List.copyOf(runHistory);
    }
}
