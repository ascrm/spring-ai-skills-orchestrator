import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Activity, BarChart3, BookOpen, AlertTriangle, CheckCircle2 } from 'lucide-react';
import {
  deleteSession,
  fetchSkills,
  reloadSkills,
  streamChat,
} from './api/orchestratorApi';
import { ChatPanel } from './components/ChatPanel';
import { ComparePanel } from './components/ComparePanel';
import { LeftSidebar } from './components/LeftSidebar';
import { SkillDetailDrawer } from './components/SkillDetailDrawer';
import { SkillsCatalogPanel } from './components/SkillsCatalogPanel';
import { TopBar } from './components/TopBar';
import { TracePanel } from './components/TracePanel';
import type {
  ChatMessage,
  ExecutionMode,
  PresetScenario,
  RunMetrics,
  SkillItem,
  SkillsResponse,
  SubagentTraceState,
  TraceEvent,
  TraceTimelineItem,
} from './types/api';

const PRESET_SCENARIOS: PresetScenario[] = [
  {
    id: 'multi-subagent',
    title: '场景1：504 雪崩多维并行诊断',
    tag: '并行 Subagent',
    tagTone: 'amber',
    description: '同时调度日志、异常源码、慢 SQL、JVM 线程与回滚评估，观察虚拟线程并行扇出与噪声隔离。',
    prompt:
      '14:20 支付回调接口大面积报 504，请排查 logs、异常堆栈、慢 SQL 与 JVM 线程连接池定位根因，并评估是否需要回滚及给出修复方案。',
  },
  {
    id: 'single-skill-l2-l3',
    title: '场景2：单 Skill 按需热激活',
    tag: 'L2 + L3 披露',
    tagTone: 'emerald',
    description: '只聚焦 payment_orders 慢查询与索引缺失，观察主控按需激活 slow-sql-analyzer 并读取 L3 规范。',
    prompt:
      '请只排查 payment_orders 表是否存在慢查询和索引缺失，并对照线上规范给出加索引建议。',
  },
  {
    id: 'multi-turn-fix',
    title: '场景3：多轮追问增量修复',
    tag: '多轮会话',
    tagTone: 'indigo',
    description: '在已有诊断结论基础上继续追问 Git 9f3a2c1 Diff 修复补丁，验证隔离后的干净对话继承。',
    prompt:
      '基于刚才定位的根因，请结合 Git Commit 9f3a2c1 的 Diff 给出安全的 Java 修复代码与发布前检查要点。',
  },
];

function generateSessionId(): string {
  return 'sess-' + Math.random().toString(36).substring(2, 10);
}

export function App() {
  const [sessionId, setSessionId] = useState<string>(() => generateSessionId());
  const [mode, setMode] = useState<ExecutionMode>('ORCHESTRATED');
  const [running, setRunning] = useState(false);
  const [reloadingSkills, setReloadingSkills] = useState(false);

  const [skillsData, setSkillsData] = useState<SkillsResponse | null>(null);
  const [activatedSkills, setActivatedSkills] = useState<string[]>([]);
  const [selectedSkill, setSelectedSkill] = useState<SkillItem | null>(null);

  const [input, setInput] = useState('');
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [traceItems, setTraceItems] = useState<TraceTimelineItem[]>([]);
  const [subagents, setSubagents] = useState<Record<string, SubagentTraceState>>({});
  const [runHistory, setRunHistory] = useState<RunMetrics[]>([]);
  const [latestMetrics, setLatestMetrics] = useState<RunMetrics | null>(null);
  const [liveInitKpi, setLiveInitKpi] = useState<{
    savings: number;
    actual: number;
    baseline: number;
  } | null>(null);

  const [rightTab, setRightTab] = useState<'trace' | 'compare' | 'skills'>('trace');
  const [banner, setBanner] = useState<{ tone: 'error' | 'info'; text: string } | null>(null);

  const abortRef = useRef<AbortController | null>(null);

  const loadSkillsData = useCallback(async (isReload = false) => {
    try {
      if (isReload) setReloadingSkills(true);
      const data = isReload ? await reloadSkills() : await fetchSkills();
      setSkillsData(data);
      if (isReload) {
        setBanner({
          tone: 'info',
          text: `已热重载 ${data.skills.length} 个 Skill 技能包。`,
        });
        window.setTimeout(() => setBanner(null), 2500);
      }
    } catch (err) {
      setBanner({
        tone: 'error',
        text: err instanceof Error ? err.message : '无法连接后端服务，请确认 Spring Boot 已启动在 8080 端口。',
      });
    } finally {
      setReloadingSkills(false);
    }
  }, []);

  useEffect(() => {
    void loadSkillsData(false);
  }, [loadSkillsData]);

  const handleTraceEvent = useCallback((evt: TraceEvent, assistantMsgId: string) => {
    const p = evt.payload ?? {};

    if (evt.agentType === 'SUBAGENT') {
      setSubagents((prev) => {
        const existing = prev[evt.agentId];
        if (!existing) {
          const created: SubagentTraceState = {
            subagentId: evt.agentId,
            skillName: String(p.skillName ?? evt.agentId),
            model: String(p.model ?? ''),
            taskGoal: String(p.taskGoal ?? evt.title),
            mountedTools: (p.mountedTools as string[] | undefined) ?? [],
            status: 'running',
            steps: [],
            summary: '',
            keyFindings: [],
            evidence: [],
            recommendation: '',
            rawTokensConsumed: 0,
            returnedTokens: 0,
            compressionPercent: 0,
            durationMs: 0,
          };
          setTraceItems((items) => [
            ...items,
            { kind: 'subagent', id: `sub-${evt.agentId}`, subagentId: evt.agentId },
          ]);
          return { ...prev, [evt.agentId]: created };
        }

        if (evt.type === 'SUBAGENT_COMPLETED') {
          const ok = p.success !== false;
          return {
            ...prev,
            [evt.agentId]: {
              ...existing,
              status: ok ? 'done' : 'error',
              summary: String(p.summary ?? ''),
              keyFindings: (p.keyFindings as string[] | undefined) ?? [],
              evidence: (p.evidence as string[] | undefined) ?? [],
              recommendation: String(p.recommendation ?? ''),
              rawTokensConsumed: Number(p.rawTokensConsumed ?? 0),
              returnedTokens: Number(p.returnedTokens ?? 0),
              compressionPercent: Number(p.compressionPercent ?? 0),
              durationMs: Number(p.durationMs ?? 0),
            },
          };
        }

        const nextStep = {
          id: evt.id,
          type: evt.type,
          title: evt.title,
          tokens: typeof p.resultTokens === 'number' ? p.resultTokens : undefined,
        };
        return {
          ...prev,
          [evt.agentId]: {
            ...existing,
            steps: [...existing.steps, nextStep],
          },
        };
      });

      setMessages((msgs) =>
        msgs.map((m) =>
          m.id === assistantMsgId
            ? { ...m, livePhase: `正在隔离沙箱中执行 ${String(p.skillName ?? 'Subagent')}...` }
            : m
        )
      );
      return;
    }

    if (evt.type === 'METRICS_UPDATED' && p.metrics) {
      const m = p.metrics as RunMetrics;
      setLatestMetrics(m);
      setRunHistory((prev) => [...prev, m]);
      if (m.activatedSkills?.length) {
        setActivatedSkills((prev) => Array.from(new Set([...prev, ...m.activatedSkills])));
      }
      return;
    }

    if (evt.type === 'SKILL_CATALOG_LOADED') {
      setLiveInitKpi({
        savings: Number(p.initialTokenSavingsPercent ?? 0),
        actual: Number(p.initialPromptTokens ?? 0),
        baseline: Number(p.naiveBaselineInitialTokens ?? 0),
      });
    }

    if (evt.type === 'SKILL_ACTIVATED' && typeof p.skillName === 'string') {
      const skillName = p.skillName;
      setActivatedSkills((prev) => (prev.includes(skillName) ? prev : [...prev, skillName]));
    }

    if (evt.type === 'FINAL_ANSWER') {
      const answer = String(p.answer ?? '');
      setMessages((msgs) =>
        msgs.map((m) =>
          m.id === assistantMsgId
            ? { ...m, content: answer, status: 'done', livePhase: undefined }
            : m
        )
      );
    } else if (evt.type === 'ERROR') {
      const errMsg = String(p.message ?? '编排运行失败');
      setMessages((msgs) =>
        msgs.map((m) =>
          m.id === assistantMsgId
            ? { ...m, content: errMsg, status: 'error', livePhase: undefined }
            : m
        )
      );
    } else if (evt.type === 'LLM_TURN_STARTED' || evt.type === 'PARALLEL_FANOUT') {
      setMessages((msgs) =>
        msgs.map((m) =>
          m.id === assistantMsgId ? { ...m, livePhase: evt.title } : m
        )
      );
    }

    if (evt.type !== 'METRICS_UPDATED' && evt.type !== 'FINAL_ANSWER') {
      setTraceItems((items) => [...items, { kind: 'main', id: evt.id, event: evt }]);
    }
  }, []);

  const runPrompt = useCallback(
    async (promptText: string) => {
      const trimmed = promptText.trim();
      if (!trimmed || running) return;

      const userMsgId = `u-${Date.now()}`;
      const assistantMsgId = `a-${Date.now() + 1}`;
      const currentMode = mode;

      setInput('');
      setBanner(null);
      setRightTab('trace');
      setTraceItems([]);
      setSubagents({});
      setLatestMetrics(null);
      setLiveInitKpi(null);

      setMessages((prev) => [
        ...prev,
        {
          id: userMsgId,
          role: 'user',
          content: trimmed,
          mode: currentMode,
          timestamp: Date.now(),
          status: 'done',
        },
        {
          id: assistantMsgId,
          role: 'assistant',
          content: '',
          mode: currentMode,
          timestamp: Date.now(),
          status: 'streaming',
          livePhase: '连接编排引擎并装配上下文...',
        },
      ]);

      const controller = new AbortController();
      abortRef.current = controller;
      setRunning(true);

      try {
        await streamChat(
          { sessionId, message: trimmed, mode: currentMode },
          (evt) => handleTraceEvent(evt, assistantMsgId),
          controller.signal
        );

        setMessages((msgs) =>
          msgs.map((m) =>
            m.id === assistantMsgId && m.status === 'streaming'
              ? { ...m, status: 'done', content: m.content || '流式会话已结束。' }
              : m
          )
        );
      } catch (err) {
        if (controller.signal.aborted) {
          setMessages((msgs) =>
            msgs.map((m) =>
              m.id === assistantMsgId
                ? { ...m, status: 'error', content: '已手动停止本次推理流。' }
                : m
            )
          );
        } else {
          const message = err instanceof Error ? err.message : '请求异常';
          setMessages((msgs) =>
            msgs.map((m) =>
              m.id === assistantMsgId ? { ...m, status: 'error', content: message } : m
            )
          );
        }
      } finally {
        setRunning(false);
        abortRef.current = null;
      }
    },
    [handleTraceEvent, mode, running, sessionId]
  );

  const handleStop = () => {
    abortRef.current?.abort();
  };

  const handleNewSession = async () => {
    if (running) return;
    try {
      await deleteSession(sessionId);
    } catch {
      // 忽略清理异常
    }
    setSessionId(generateSessionId());
    setMessages([]);
    setTraceItems([]);
    setSubagents({});
    setRunHistory([]);
    setLatestMetrics(null);
    setLiveInitKpi(null);
    setActivatedSkills([]);
    setBanner(null);
  };

  const allSkillNames = useMemo(
    () => (skillsData?.skills ?? []).map((s) => s.name),
    [skillsData]
  );

  const initSavingsDisplay = latestMetrics
    ? `${latestMetrics.initialTokenSavingsPercent}%`
    : liveInitKpi
    ? `${liveInitKpi.savings}%`
    : '--';

  const initDetailDisplay = latestMetrics
    ? `${latestMetrics.initialPromptTokens} vs 基线 ${latestMetrics.naiveBaselineInitialTokens}`
    : liveInitKpi
    ? `${liveInitKpi.actual} vs 基线 ${liveInitKpi.baseline}`
    : '对比全量注入基线';

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-[#F8F9FC]">
      <TopBar
        mode={mode}
        onModeChange={setMode}
        mainModel={skillsData?.mainModel ?? '-'}
        subagentModel={skillsData?.subagentModel ?? '-'}
        running={running}
        reloadingSkills={reloadingSkills}
        onReloadSkills={() => void loadSkillsData(true)}
        onNewSession={() => void handleNewSession()}
      />

      {banner ? (
        <div
          className={`flex items-center justify-between border-b px-5 py-2 text-xs ${
            banner.tone === 'error'
              ? 'border-rose-200 bg-rose-50 text-rose-800'
              : 'border-emerald-200 bg-emerald-50 text-emerald-800'
          }`}
        >
          <div className="flex items-center gap-2 font-medium">
            {banner.tone === 'error' ? (
              <AlertTriangle className="h-4 w-4 text-rose-600" />
            ) : (
              <CheckCircle2 className="h-4 w-4 text-emerald-600" />
            )}
            <span>{banner.text}</span>
          </div>
          <button
            type="button"
            onClick={() => setBanner(null)}
            className="text-xs underline opacity-75 hover:opacity-100 cursor-pointer"
          >
            关闭
          </button>
        </div>
      ) : null}

      <main className="grid min-h-0 flex-1 grid-cols-1 gap-3.5 p-3.5 lg:grid-cols-[270px_1.05fr_1fr]">
        <LeftSidebar
          sessionId={sessionId}
          baseline={skillsData?.baseline ?? null}
          activatedSkills={activatedSkills}
          allSkillNames={allSkillNames}
          scenarios={PRESET_SCENARIOS}
          running={running}
          onSelectScenario={(prompt) => setInput(prompt)}
        />

        <ChatPanel
          messages={messages}
          input={input}
          onInputChange={setInput}
          mode={mode}
          running={running}
          onSubmit={() => void runPrompt(input)}
          onStop={handleStop}
          onQuickStart={(p) => void runPrompt(p)}
          quickPrompt={PRESET_SCENARIOS[0].prompt}
        />

        <section className="flex min-h-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white">
          {/* 顶部 3 项实时遥测 KPI */}
          <div className="grid grid-cols-3 gap-2.5 border-b border-slate-200 bg-slate-50/70 p-3">
            <div className="rounded-lg border border-slate-200/90 bg-white px-3 py-2">
              <div className="text-[11px] font-medium text-slate-500">初始 Prompt 节省</div>
              <div className="mt-0.5 font-mono text-lg font-bold text-emerald-600 tabular-nums">
                {initSavingsDisplay}
              </div>
              <div className="truncate text-[10.5px] text-slate-500 tabular-nums">
                {initDetailDisplay}
              </div>
            </div>

            <div className="rounded-lg border border-slate-200/90 bg-white px-3 py-2">
              <div className="text-[11px] font-medium text-slate-500">Subagent 噪声隔离</div>
              <div className="mt-0.5 font-mono text-lg font-bold text-amber-600 tabular-nums">
                {latestMetrics && latestMetrics.subagentRawTokens > 0
                  ? `${latestMetrics.contextIsolationPercent}%`
                  : '--'}
              </div>
              <div className="truncate text-[10.5px] text-slate-500 tabular-nums">
                {latestMetrics && latestMetrics.subagentRawTokens > 0
                  ? `${latestMetrics.subagentRawTokens} → ${latestMetrics.subagentReturnedTokens} tok`
                  : '原始消耗 vs 返回主控'}
              </div>
            </div>

            <div className="rounded-lg border border-slate-200/90 bg-white px-3 py-2">
              <div className="text-[11px] font-medium text-slate-500">主控实耗 Tokens</div>
              <div className="mt-0.5 font-mono text-lg font-bold text-indigo-600 tabular-nums">
                {latestMetrics ? latestMetrics.mainTotalTokens : '--'}
              </div>
              <div className="truncate text-[10.5px] text-slate-500 tabular-nums">
                {latestMetrics
                  ? `${latestMetrics.totalLlmCalls} LLM / ${latestMetrics.totalToolCalls} Tool · ${(
                      latestMetrics.durationMs / 1000
                    ).toFixed(1)}s`
                  : 'LLM 0 次 / Tool 0 次'}
              </div>
            </div>
          </div>

          {/* 标签切换栏 */}
          <div className="flex items-center gap-1 border-b border-slate-200 px-3" role="tablist">
            <button
              type="button"
              onClick={() => setRightTab('trace')}
              className={`inline-flex items-center gap-1.5 border-b-2 px-3 py-2.5 text-xs font-semibold transition cursor-pointer ${
                rightTab === 'trace'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <Activity className="h-3.5 w-3.5" />
              执行轨迹
            </button>

            <button
              type="button"
              onClick={() => setRightTab('compare')}
              className={`inline-flex items-center gap-1.5 border-b-2 px-3 py-2.5 text-xs font-semibold transition cursor-pointer ${
                rightTab === 'compare'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <BarChart3 className="h-3.5 w-3.5" />
              A/B 对比
              {runHistory.length > 0 ? (
                <span className="rounded-full bg-slate-100 px-1.5 py-0.2 font-mono text-[10px] text-slate-600">
                  {runHistory.length}
                </span>
              ) : null}
            </button>

            <button
              type="button"
              onClick={() => setRightTab('skills')}
              className={`inline-flex items-center gap-1.5 border-b-2 px-3 py-2.5 text-xs font-semibold transition cursor-pointer ${
                rightTab === 'skills'
                  ? 'border-indigo-600 text-indigo-600'
                  : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <BookOpen className="h-3.5 w-3.5" />
              Skill 目录 ({allSkillNames.length})
            </button>
          </div>

          {/* 面板内容 */}
          <div className="min-h-0 flex-1 overflow-y-auto p-3.5">
            {rightTab === 'trace' ? (
              <TracePanel items={traceItems} subagents={subagents} />
            ) : rightTab === 'compare' ? (
              <ComparePanel runHistory={runHistory} />
            ) : (
              <SkillsCatalogPanel
                skills={skillsData?.skills ?? []}
                baseline={skillsData?.baseline ?? null}
                activatedSkills={activatedSkills}
                onSelectSkill={setSelectedSkill}
              />
            )}
          </div>
        </section>
      </main>

      <SkillDetailDrawer
        key={selectedSkill?.name ?? 'closed'}
        skill={selectedSkill}
        onClose={() => setSelectedSkill(null)}
      />
    </div>
  );
}

export default App;
