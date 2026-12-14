export interface ProblemFieldError {
  field: string;
  message: string;
}

/** RFC 9457 Problem Details payload returned by GlobalExceptionHandler. */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  requestId?: string;
  timestamp?: string;
  errorCode?: string;
  errors?: ProblemFieldError[];
}

export interface HealthResponse {
  status: "UP" | "DEGRADED" | "DOWN";
  service: string;
  timestamp: string;
}

export interface RegisterRequest {
  email: string;
  password: string;
  displayName: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RefreshTokenRequest {
  refreshToken: string;
}

export interface AuthTokensResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: "Bearer";
  expiresInSeconds: number;
}

export interface UserProfileResponse {
  id: string;
  tenantId: string;
  email: string;
  displayName: string;
  roles: string[];
}

export type RobotEmotion =
  | "IDLE"
  | "LISTENING"
  | "THINKING"
  | "SPEAKING"
  | "HAPPY"
  | "SAD"
  | "SURPRISED"
  | "SLEEPING"
  | "ERROR";

export const ALL_ROBOT_EMOTIONS: readonly RobotEmotion[] = [
  "IDLE",
  "LISTENING",
  "THINKING",
  "SPEAKING",
  "HAPPY",
  "SAD",
  "SURPRISED",
  "SLEEPING",
  "ERROR",
] as const;

export type RobotStatus =
  | "ONLINE"
  | "OFFLINE"
  | "IDLE"
  | "LISTENING"
  | "THINKING"
  | "SPEAKING"
  | "ERROR";

export interface RobotDto {
  id: string;
  name: string;
  hardwareUid: string;
  firmwareVersion?: string | null;
  status: RobotStatus | string;
  emotionState: RobotEmotion | string;
  volume: number;
  brightness: number;
  lastSeenAt?: string | null;
}

export interface RobotListResponse {
  items: RobotDto[];
}

export interface PairingTokenResponse {
  pairingCode: string;
  expiresAt: string;
}

export interface UpdateRobotRequest {
  name: string;
}

export interface UpdateRobotSettingsRequest {
  volume?: number;
  brightness?: number;
}

export interface DeviceEventDto {
  id: string;
  eventType: string;
  payload: string;
  createdAt: string;
}

export interface DeviceEventListResponse {
  items: DeviceEventDto[];
}

export type IotDeviceType = "LIGHT" | "FAN" | "PLUG" | "SENSOR";
export type ConnectivityStatus = "ONLINE" | "OFFLINE";

export interface IotDeviceDto {
  id: string;
  deviceCode: string;
  name: string;
  deviceType: IotDeviceType;
  roomName?: string | null;
  connectivityStatus: ConnectivityStatus;
  currentState: Record<string, unknown>;
  lastSeenAt?: string | null;
}

export interface UpdateIotDeviceRequest {
  name?: string;
  roomName?: string | null;
}

export interface IotDevicePageResponse {
  items: IotDeviceDto[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CreateIotDeviceRequest {
  deviceCode: string;
  name: string;
  deviceType: IotDeviceType;
  roomName?: string;
}

export type DeviceCommandAction =
  | "TURN_ON"
  | "TURN_OFF"
  | "SET_BRIGHTNESS"
  | "SET_SPEED"
  | "SYNC_STATE";

export interface DeviceCommandRequest {
  action: DeviceCommandAction;
  parameters?: Record<string, unknown>;
}

export type DeviceCommandStatus =
  | "PENDING_ACK"
  | "ACKNOWLEDGED"
  | "TIMEOUT"
  | "FAILED";

export interface DeviceCommandResponse {
  commandId: string;
  deviceId: string;
  status: DeviceCommandStatus;
  dispatchedAt: string;
}

export interface DeviceCommandHistoryItem {
  commandId: string;
  deviceId: string;
  action: DeviceCommandAction | string;
  parameters: Record<string, unknown>;
  status: DeviceCommandStatus;
  dispatchedAt: string;
  acknowledgedAt?: string | null;
}

export interface DeviceCommandHistoryResponse {
  items: DeviceCommandHistoryItem[];
}

export interface CreateConversationRequest {
  title?: string;
}

export interface ConversationDto {
  id: string;
  title: string;
  createdAt: string;
  updatedAt?: string;
}

export interface ConversationListResponse {
  items: ConversationDto[];
}

export interface ConversationMessageDto {
  id: string;
  role: "user" | "assistant" | string;
  content: string;
  createdAt: string;
}

export interface ConversationMessageListResponse {
  items: ConversationMessageDto[];
}

export interface SendMessageRequest {
  content: string;
}

export type ToolOutcomeValue =
  | "SUCCESS"
  | "ACKNOWLEDGED"
  | "PENDING"
  | "PENDING_ACK"
  | "DENIED"
  | "FAILED"
  | "TIMEOUT"
  | string;

export interface ExecutedToolOutcome {
  toolName: string;
  outcome: ToolOutcomeValue;
  detail?: string | null;
}

export interface MessageTurnResponse {
  messageId: string;
  conversationId: string;
  assistantReply: string;
  executedTools: ExecutedToolOutcome[];
  provider?: string | null;
  simulated?: boolean;
  createdAt: string;
}

export interface VoiceTurnRequest {
  audioBase64: string;
  format: "WAV" | "PCM_S16LE";
  sampleRateHz: 16000;
  channels?: 1;
  languageHint?: string;
  mockTranscriptHint?: string;
}

export interface VoiceTurnResponse {
  messageId: string;
  conversationId: string;
  transcript: string;
  assistantReply: string;
  executedTools: ExecutedToolOutcome[];
  audioBase64: string;
  audioFormat: "WAV" | "PCM_S16LE";
  sampleRateHz: number;
  channels: number;
  durationMs: number;
  provider?: string | null;
  simulated?: boolean;
  createdAt: string;
}

/** Envelope emitted by ClientWebSocketHandler on /ws/client. */
export interface TenantRealtimeEvent {
  version: string;
  eventId: string;
  eventType: string;
  tenantId: string;
  occurredAt: string;
  payload: Record<string, unknown>;
}
