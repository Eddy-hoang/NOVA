import { apiRequest } from "@/lib/api";
import { generateUuid } from "@/lib/utils";
import type {
  AutomationRuleDto,
  AutomationRuleListResponse,
  AutomationRunDto,
  AutomationRunListResponse,
  CreateAutomationRequest,
  CreateReminderRequest,
  CreateRoomRequest,
  PomodoroSessionDto,
  PomodoroSessionListResponse,
  PomodoroStatsResponse,
  ReminderDto,
  ReminderListResponse,
  ReminderStatus,
  RoomDto,
  RoomListResponse,
  SceneDto,
  SceneExecutionResponse,
  SceneListResponse,
  SceneUpsertRequest,
  StartPomodoroRequest,
  StopPomodoroRequest,
  UpdateAutomationRequest,
  UpdateReminderRequest,
} from "./smartHubTypes";

export const roomsApi = {
  list: () => apiRequest<RoomListResponse>("/rooms"),
  create: (payload: CreateRoomRequest) =>
    apiRequest<RoomDto>("/rooms", { method: "POST", body: payload }),
  remove: (roomId: string) =>
    apiRequest<void>(`/rooms/${roomId}`, { method: "DELETE" }),
};

export const scenesApi = {
  list: () => apiRequest<SceneListResponse>("/scenes"),
  get: (sceneId: string) => apiRequest<SceneDto>(`/scenes/${sceneId}`),
  create: (payload: SceneUpsertRequest) =>
    apiRequest<SceneDto>("/scenes", { method: "POST", body: payload }),
  update: (sceneId: string, payload: SceneUpsertRequest) =>
    apiRequest<SceneDto>(`/scenes/${sceneId}`, {
      method: "PUT",
      body: payload,
    }),
  remove: (sceneId: string) =>
    apiRequest<void>(`/scenes/${sceneId}`, { method: "DELETE" }),
  execute: (sceneId: string, idempotencyKey = generateUuid()) =>
    apiRequest<SceneExecutionResponse>(`/scenes/${sceneId}/execute`, {
      method: "POST",
      idempotencyKey,
    }),
};

export const automationsApi = {
  list: () => apiRequest<AutomationRuleListResponse>("/automations"),
  get: (ruleId: string) =>
    apiRequest<AutomationRuleDto>(`/automations/${ruleId}`),
  create: (payload: CreateAutomationRequest) =>
    apiRequest<AutomationRuleDto>("/automations", {
      method: "POST",
      body: payload,
    }),
  update: (ruleId: string, payload: UpdateAutomationRequest) =>
    apiRequest<AutomationRuleDto>(`/automations/${ruleId}`, {
      method: "PATCH",
      body: payload,
    }),
  setEnabled: (ruleId: string, enabled: boolean) =>
    apiRequest<AutomationRuleDto>(`/automations/${ruleId}`, {
      method: "PATCH",
      body: { enabled },
    }),
  remove: (ruleId: string) =>
    apiRequest<void>(`/automations/${ruleId}`, { method: "DELETE" }),
  run: (ruleId: string, idempotencyKey = generateUuid()) =>
    apiRequest<AutomationRunDto>(`/automations/${ruleId}/run`, {
      method: "POST",
      idempotencyKey,
    }),
  listRuns: (ruleId: string) =>
    apiRequest<AutomationRunListResponse>(`/automations/${ruleId}/runs`),
};

export const remindersApi = {
  list: (status?: ReminderStatus) =>
    apiRequest<ReminderListResponse>(
      status ? `/reminders?status=${encodeURIComponent(status)}` : "/reminders"
    ),
  create: (payload: CreateReminderRequest) =>
    apiRequest<ReminderDto>("/reminders", { method: "POST", body: payload }),
  update: (reminderId: string, payload: UpdateReminderRequest) =>
    apiRequest<ReminderDto>(`/reminders/${reminderId}`, {
      method: "PATCH",
      body: payload,
    }),
  complete: (reminderId: string) =>
    apiRequest<ReminderDto>(`/reminders/${reminderId}`, {
      method: "PATCH",
      body: { status: "COMPLETED" } satisfies UpdateReminderRequest,
    }),
  cancel: (reminderId: string) =>
    apiRequest<ReminderDto>(`/reminders/${reminderId}`, {
      method: "PATCH",
      body: { status: "CANCELLED" } satisfies UpdateReminderRequest,
    }),
  remove: (reminderId: string) =>
    apiRequest<void>(`/reminders/${reminderId}`, { method: "DELETE" }),
  notifyRobot: (reminderId: string) =>
    apiRequest<{ notifiedRobots: number }>(`/reminders/${reminderId}/notify`, {
      method: "POST",
    }),
};

export const pomodoroApi = {
  listSessions: () =>
    apiRequest<PomodoroSessionListResponse>("/pomodoro/sessions"),
  start: (payload: StartPomodoroRequest) =>
    apiRequest<PomodoroSessionDto>("/pomodoro/sessions", {
      method: "POST",
      body: payload,
    }),
  pause: (sessionId: string) =>
    apiRequest<PomodoroSessionDto>(`/pomodoro/sessions/${sessionId}/pause`, {
      method: "POST",
    }),
  resume: (sessionId: string) =>
    apiRequest<PomodoroSessionDto>(`/pomodoro/sessions/${sessionId}/resume`, {
      method: "POST",
    }),
  stop: (sessionId: string, payload: StopPomodoroRequest = { completed: true }) =>
    apiRequest<PomodoroSessionDto>(`/pomodoro/sessions/${sessionId}/stop`, {
      method: "POST",
      body: payload,
    }),
  stats: () => apiRequest<PomodoroStatsResponse>("/pomodoro/stats"),
  syncRobot: (sessionId: string) =>
    apiRequest<{ syncedRobots: number }>(`/pomodoro/sessions/${sessionId}/sync-robot`, {
      method: "POST",
    }),
};

/**
 * Seconds of focus time already accrued for a session, synced with backend
 * semantics: `completedFocusSeconds` holds accumulated time up to the last
 * pause/resume, and a RUNNING session adds `now - startedAt` (resume resets
 * `startedAt` server-side).
 */
export function computePomodoroElapsedSeconds(
  session: Pick<
    PomodoroSessionDto,
    "status" | "startedAt" | "completedFocusSeconds"
  >,
  nowMs: number = Date.now()
): number {
  let elapsed = session.completedFocusSeconds;
  if (session.status === "RUNNING") {
    const started = new Date(session.startedAt).getTime();
    if (!Number.isNaN(started)) {
      elapsed += Math.max(0, Math.floor((nowMs - started) / 1000));
    }
  }
  return elapsed;
}

export function computePomodoroRemainingSeconds(
  session: Pick<
    PomodoroSessionDto,
    "status" | "startedAt" | "completedFocusSeconds" | "focusMinutes"
  >,
  nowMs: number = Date.now()
): number {
  return Math.max(
    0,
    session.focusMinutes * 60 - computePomodoroElapsedSeconds(session, nowMs)
  );
}

export function formatCountdown(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds));
  const mm = String(Math.floor(s / 60)).padStart(2, "0");
  const ss = String(s % 60).padStart(2, "0");
  return `${mm}:${ss}`;
}
