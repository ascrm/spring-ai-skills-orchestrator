export type ExecutionMode = 'ORCHESTRATED' | 'NAIVE_BASELINE';

export interface BaselineSummary {
  skillCount: number;
  totalDomainTools: number;
  l1SummaryTokens: number;
  metaToolSchemaTokens: number;
  orchestratedInitialTokens: number;
  allL2SopTokens: number;
  allDomainToolsTokens: number;
  naiveBaselineInitialTokens: number;
  allL3ReferenceTokens: number;
  initialTokenSavingsPercent: number;
}

export interface SkillItem {
  name: string;
  description: string;
  allowedTools: string[];
  references: string[];
  l1Tokens: number;
  l2Tokens: number;
  l3TotalTokens: number;
  sourceType: string;
  sopBody: string;
  referenceContents: Record<string, string>;
}

export interface SkillsResponse {
  mainModel: string;
  subagentModel: string;
  baseline: BaselineSummary;
  skills: SkillItem[];
  reloadedCount?: number;
}

export interface RunMetrics {
  runId: string;
  mode: ExecutionMode;
  userQuery: string;
  timestamp: number;
  durationMs: number;
  initialPromptTokens: number;
  naiveBaselineInitialTokens: number;
  initialTokenSavingsPercent: number;
  mainPromptTokens: number;
  mainCompletionTokens: number;
  mainTotalTokens: number;
  subagentRawTokens: number;
  subagentReturnedTokens: number;
  contextIsolationPercent: number;
  activatedSkills: string[];
  delegatedSubagents: number;
  totalLlmCalls: number;
  totalToolCalls: number;
}

export interface TraceEvent {
  id: string;
  timestamp: number;
  runId: string;
  agentType: 'MAIN' | 'SUBAGENT';
  agentId: string;
  type: string;
  title: string;
  payload: Record<string, unknown>;
}

export interface ChatMessage {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  mode: ExecutionMode;
  timestamp: number;
  status: 'streaming' | 'done' | 'error';
  livePhase?: string;
}

export interface SubagentStep {
  id: string;
  type: string;
  title: string;
  detail?: string;
  tokens?: number;
}

export interface SubagentTraceState {
  subagentId: string;
  skillName: string;
  model: string;
  taskGoal: string;
  mountedTools: string[];
  status: 'running' | 'done' | 'error';
  steps: SubagentStep[];
  summary: string;
  keyFindings: string[];
  evidence: string[];
  recommendation: string;
  rawTokensConsumed: number;
  returnedTokens: number;
  compressionPercent: number;
  durationMs: number;
}

export type TraceTimelineItem =
  | {
      kind: 'main';
      id: string;
      event: TraceEvent;
    }
  | {
      kind: 'subagent';
      id: string;
      subagentId: string;
    };

export interface PresetScenario {
  id: string;
  title: string;
  tag: string;
  tagTone: 'amber' | 'emerald' | 'indigo';
  description: string;
  prompt: string;
}
