package com.skills.orchestrator.metrics;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单次执行的 Token 量化指标，记录渐进式披露初始节省率与 Subagent 上下文隔离压缩率。
 */
public record RunMetrics(
        String runId,
        String mode,
        String userQuery,
        long timestamp,
        long durationMs,
        int initialPromptTokens,
        int naiveBaselineInitialTokens,
        double initialTokenSavingsPercent,
        int mainPromptTokens,
        int mainCompletionTokens,
        int mainTotalTokens,
        int subagentRawTokens,
        int subagentReturnedTokens,
        double contextIsolationPercent,
        List<String> activatedSkills,
        int delegatedSubagents,
        int totalLlmCalls,
        int totalToolCalls
) {
    public static class Tracker {
        private final String runId;
        private final String mode;
        private final String userQuery;
        private final long startTimeMs = System.currentTimeMillis();

        private volatile int initialPromptTokens;
        private volatile int naiveBaselineInitialTokens;

        private final AtomicInteger mainPromptTokens = new AtomicInteger();
        private final AtomicInteger mainCompletionTokens = new AtomicInteger();
        private final AtomicInteger subagentRawTokens = new AtomicInteger();
        private final AtomicInteger subagentReturnedTokens = new AtomicInteger();
        private final AtomicInteger delegatedSubagents = new AtomicInteger();
        private final AtomicInteger totalLlmCalls = new AtomicInteger();
        private final AtomicInteger totalToolCalls = new AtomicInteger();
        private final Set<String> activatedSkills = new LinkedHashSet<>();

        public Tracker(String runId, String mode, String userQuery) {
            this.runId = runId;
            this.mode = mode;
            this.userQuery = userQuery;
        }

        public void setInitialTokenComparison(int initialPromptTokens, int naiveBaselineInitialTokens) {
            this.initialPromptTokens = initialPromptTokens;
            this.naiveBaselineInitialTokens = naiveBaselineInitialTokens;
        }

        public void recordMainLlmUsage(int promptTokens, int completionTokens) {
            mainPromptTokens.addAndGet(promptTokens);
            mainCompletionTokens.addAndGet(completionTokens);
            totalLlmCalls.incrementAndGet();
        }

        public void recordSubagentResult(String skillName, int rawTokens, int returnedTokens, int llmTurns, int toolCalls) {
            subagentRawTokens.addAndGet(rawTokens);
            subagentReturnedTokens.addAndGet(returnedTokens);
            delegatedSubagents.incrementAndGet();
            totalLlmCalls.addAndGet(llmTurns);
            totalToolCalls.addAndGet(toolCalls);
            synchronized (activatedSkills) {
                activatedSkills.add(skillName);
            }
        }

        public synchronized void recordActivatedSkill(String skillName) {
            activatedSkills.add(skillName);
        }

        public void incrementToolCall() {
            totalToolCalls.incrementAndGet();
        }

        public RunMetrics build() {
            long duration = Math.max(1L, System.currentTimeMillis() - startTimeMs);
            int mainPrompt = mainPromptTokens.get();
            int mainCompletion = mainCompletionTokens.get();
            int mainTotal = mainPrompt + mainCompletion;
            int rawSub = subagentRawTokens.get();
            int retSub = subagentReturnedTokens.get();

            double initSavings = naiveBaselineInitialTokens <= 0 ? 0.0
                    : Math.max(0.0, (naiveBaselineInitialTokens - initialPromptTokens) * 100.0 / naiveBaselineInitialTokens);
            double isolationRatio = rawSub <= 0 ? 0.0
                    : Math.max(0.0, (rawSub - retSub) * 100.0 / rawSub);

            List<String> skillsCopy;
            synchronized (activatedSkills) {
                skillsCopy = new ArrayList<>(activatedSkills);
            }

            return new RunMetrics(
                    runId,
                    mode,
                    userQuery,
                    startTimeMs,
                    duration,
                    initialPromptTokens,
                    naiveBaselineInitialTokens,
                    round1(initSavings),
                    mainPrompt,
                    mainCompletion,
                    mainTotal,
                    rawSub,
                    retSub,
                    round1(isolationRatio),
                    List.copyOf(skillsCopy),
                    delegatedSubagents.get(),
                    totalLlmCalls.get(),
                    totalToolCalls.get()
            );
        }

        private double round1(double value) {
            return Math.round(value * 10.0) / 10.0;
        }
    }
}
