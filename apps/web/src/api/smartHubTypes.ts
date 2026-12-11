/**
 * Phase 7 DTO types — mirror the real Spring Boot `/api/v1` Smart Hub,
 * Reminders and Pomodoro endpoints (see packages/api-contracts/public-api.v1.yaml).
 */
import type { DeviceCommandAction } from "@/lib/types";

export type SceneActionType = DeviceCommandAction;

export interface RoomDto {
  id: string;
  name: string;
  createdAt: string;
}
export interface RoomListResponse {
  items: RoomDto[];
}
export interface CreateRoomRequest {
  name: string;
}

export interface SceneActionItem {
  deviceId: string;
  action: SceneActionType;
  parameters?: Record<string, unknown>;
}
export interface SceneDto {
  id: string;
  name: string;
  description: string | null;
  actions: SceneActionItem[];
  createdAt: string;
  updatedAt: string;
}
export interface SceneListResponse {
  items: SceneDto[];
}
export interface SceneUpsertRequest {
  name: string;
  description?: string;
  actions: SceneActionItem[];
}

export type SceneExecutionStatus = "SUCCESS" | "PARTIAL_FAILURE" | "FAILED";
export type SceneActionResultStatus = "DISPATCHED" | "FAILED";
export interface SceneActionResult {
  deviceId: string;
  action: string;
  status: SceneActionResultStatus;
  commandId: string | null;
  errorCode: string | null;
  detail: string | null;
}
export interface SceneExecutionResponse {
  sceneId: string;
  sceneName: string;
  status: SceneExecutionStatus;
  totalActions: number;
  succeededCount: number;
  failedCount: number;
  summary: string;
  results: SceneActionResult[];
  executedAt: string;
}

export type AutomationTriggerType =
  | "MANUAL"
  | "SCHEDULE"
  | "TELEMETRY_THRESHOLD"
  | "DEVICE_STATE";

export type AutomationAction =
  | {
      type: "IOT_COMMAND";
      deviceId: string;
      action: DeviceCommandAction;
      parameters?: Record<string, unknown>;
    }
  | { type: "EXECUTE_SCENE"; sceneId: string }
  | { type: "TRIGGER_AUTOMATION"; ruleId: string };

export interface AutomationRuleDto {
  id: string;
  name: string;
  triggerType: AutomationTriggerType;
  triggerConfig: Record<string, unknown> | null;
  condition: Record<string, unknown> | null;
  action: AutomationAction;
  enabled: boolean;
  cooldownSeconds: number;
  lastTriggeredAt: string | null;
  createdAt: string;
  updatedAt: string;
}
export interface AutomationRuleListResponse {
  items: AutomationRuleDto[];
}
export interface CreateAutomationRequest {
  name: string;
  triggerType: AutomationTriggerType;
  triggerConfig?: Record<string, unknown>;
  condition?: Record<string, unknown>;
  action: AutomationAction;
  enabled?: boolean;
  cooldownSeconds?: number;
}
export type UpdateAutomationRequest = Partial<CreateAutomationRequest>;

export type AutomationRunStatus =
  | "SUCCESS"
  | "FAILED"
  | "PARTIAL_FAILURE"
  | "SKIPPED_COOLDOWN"
  | "SKIPPED_DISABLED"
  | "BLOCKED_LOOP"
  | (string & {});
export interface AutomationRunDto {
  id: string;
  ruleId: string;
  status: AutomationRunStatus;
  summary: string | null;
  executedAt: string;
}
export interface AutomationRunListResponse {
  items: AutomationRunDto[];
}

export type ReminderStatus = "PENDING" | "COMPLETED" | "CANCELLED";
export interface ReminderDto {
  id: string;
  title: string;
  dueAt: string;
  timezone: string;
  recurrenceRule: string | null;
  status: ReminderStatus;
  completedAt: string | null;
  createdAt: string;
}
export interface ReminderListResponse {
  items: ReminderDto[];
}
export interface CreateReminderRequest {
  title: string;
  dueAt: string;
  timezone?: string;
  recurrenceRule?: string;
}
export interface UpdateReminderRequest {
  title?: string;
  dueAt?: string;
  timezone?: string;
  recurrenceRule?: string;
  status?: ReminderStatus;
}

export type PomodoroStatus = "RUNNING" | "PAUSED" | "COMPLETED" | "CANCELLED";
export interface PomodoroSessionDto {
  id: string;
  topic: string | null;
  focusMinutes: number;
  breakMinutes: number;
  status: PomodoroStatus;
  startedAt: string;
  pausedAt: string | null;
  endedAt: string | null;
  completedFocusSeconds: number;
  createdAt: string;
}
export interface PomodoroSessionListResponse {
  items: PomodoroSessionDto[];
}
export interface StartPomodoroRequest {
  topic?: string;
  focusMinutes?: number;
  breakMinutes?: number;
}
export interface StopPomodoroRequest {
  completed?: boolean;
}
export interface PomodoroStatsResponse {
  totalSessions: number;
  completedSessions: number;
  cancelledSessions: number;
  activeSessions: number;
  totalFocusSeconds: number;
  totalFocusMinutes: number;
}
