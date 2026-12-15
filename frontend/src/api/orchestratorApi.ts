import type { ExecutionMode, SkillsResponse, TraceEvent } from '../types/api';

const API_BASE = '/api';

export async function fetchSkills(): Promise<SkillsResponse> {
  const resp = await fetch(`${API_BASE}/skills`);
  if (!resp.ok) {
    throw new Error(`加载 Skill 目录失败 (HTTP ${resp.status})`);
  }
  return resp.json() as Promise<SkillsResponse>;
}

export async function reloadSkills(): Promise<SkillsResponse> {
  const resp = await fetch(`${API_BASE}/skills/reload`, { method: 'POST' });
  if (!resp.ok) {
    throw new Error(`重载 Skill 目录失败 (HTTP ${resp.status})`);
  }
  return resp.json() as Promise<SkillsResponse>;
}

export async function deleteSession(sessionId: string): Promise<void> {
  const resp = await fetch(`${API_BASE}/sessions/${encodeURIComponent(sessionId)}`, {
    method: 'DELETE',
  });
  if (!resp.ok && resp.status !== 204) {
    throw new Error(`重置会话失败 (HTTP ${resp.status})`);
  }
}

export interface StreamChatParams {
  sessionId: string;
  message: string;
  mode: ExecutionMode;
}

export async function streamChat(
  params: StreamChatParams,
  onEvent: (event: TraceEvent) => void,
  signal: AbortSignal
): Promise<void> {
  const resp = await fetch(`${API_BASE}/chat/stream`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(params),
    signal,
  });

  if (!resp.ok || !resp.body) {
    const errText = await resp.text().catch(() => '');
    throw new Error(errText || `流式接口请求失败 (HTTP ${resp.status})`);
  }

  const reader = resp.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  while (true) {
    const { value, done } = await reader.read();
    if (done) {
      break;
    }
    buffer += decoder.decode(value, { stream: true });
    const frames = buffer.split(/\r?\n\r?\n/);
    buffer = frames.pop() ?? '';

    for (const frame of frames) {
      dispatchFrame(frame, onEvent);
    }
  }

  if (buffer.trim()) {
    dispatchFrame(buffer, onEvent);
  }
}

function dispatchFrame(frame: string, onEvent: (event: TraceEvent) => void): void {
  const lines = frame.split(/\r?\n/);
  const dataLines: string[] = [];
  for (const line of lines) {
    if (line.startsWith('data:')) {
      dataLines.push(line.slice(5).trimStart());
    }
  }
  if (dataLines.length === 0) {
    return;
  }
  try {
    const parsed = JSON.parse(dataLines.join('\n')) as TraceEvent;
    onEvent(parsed);
  } catch {
    // 忽略心跳或非 JSON 片段
  }
}
