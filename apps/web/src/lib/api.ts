import {
  type AuthTokensResponse,
  type ConversationDto,
  type ConversationListResponse,
  type ConversationMessageListResponse,
  type CreateConversationRequest,
  type CreateIotDeviceRequest,
  type DeviceCommandHistoryResponse,
  type DeviceCommandRequest,
  type DeviceCommandResponse,
  type DeviceEventListResponse,
  type HealthResponse,
  type IotDeviceDto,
  type IotDevicePageResponse,
  type LoginRequest,
  type MessageTurnResponse,
  type PairingTokenResponse,
  type ProblemDetail,
  type RefreshTokenRequest,
  type RegisterRequest,
  type RobotDto,
  type RobotListResponse,
  type SendMessageRequest,
  type UpdateIotDeviceRequest,
  type UpdateRobotRequest,
  type UpdateRobotSettingsRequest,
  type UserProfileResponse,
  type VoiceTurnRequest,
  type VoiceTurnResponse,
} from "./types";
import { generateUuid } from "./utils";

const API_BASE =
  (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, "") ??
  "/api/v1";

export class ApiError extends Error {
  readonly status: number;
  readonly problem: ProblemDetail;
  readonly errorCode?: string;
  readonly requestId?: string;

  constructor(status: number, problem: ProblemDetail) {
    const message =
      problem.detail ||
      problem.title ||
      `Request failed with status ${status}`;
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.problem = problem;
    this.errorCode = problem.errorCode;
    this.requestId = problem.requestId;
  }
}

export interface TokenBridge {
  getAccessToken: () => string | null;
  getRefreshToken: () => string | null;
  onTokensRefreshed: (tokens: AuthTokensResponse) => void;
  onAuthFailure: () => void;
}

let tokenBridge: TokenBridge | null = null;
let inflightRefresh: Promise<AuthTokensResponse | null> | null = null;

export function configureApiTokenBridge(bridge: TokenBridge | null): void {
  tokenBridge = bridge;
}

async function parseProblem(response: Response): Promise<ProblemDetail> {
  const contentType = response.headers.get("content-type") ?? "";
  if (
    contentType.includes("application/problem+json") ||
    contentType.includes("application/json")
  ) {
    try {
      const data = (await response.json()) as ProblemDetail;
      return {
        status: data.status ?? response.status,
        title: data.title ?? response.statusText,
        detail: data.detail,
        type: data.type,
        instance: data.instance,
        requestId: data.requestId,
        timestamp: data.timestamp,
        errorCode: data.errorCode,
        errors: Array.isArray(data.errors) ? data.errors : undefined,
      };
    } catch {
      // fall through to generic problem
    }
  }
  const fallbackText = await response.text().catch(() => "");
  return {
    status: response.status,
    title: response.statusText || "HTTP Error",
    detail: fallbackText || `Request failed with status ${response.status}`,
  };
}

async function attemptTokenRefresh(): Promise<AuthTokensResponse | null> {
  if (!tokenBridge) return null;
  const refreshToken = tokenBridge.getRefreshToken();
  if (!refreshToken) return null;

  if (!inflightRefresh) {
    inflightRefresh = (async () => {
      try {
        const res = await fetch(`${API_BASE}/auth/refresh`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ refreshToken } satisfies RefreshTokenRequest),
        });
        if (!res.ok) {
          tokenBridge?.onAuthFailure();
          return null;
        }
        const tokens = (await res.json()) as AuthTokensResponse;
        tokenBridge?.onTokensRefreshed(tokens);
        return tokens;
      } catch {
        tokenBridge?.onAuthFailure();
        return null;
      } finally {
        inflightRefresh = null;
      }
    })();
  }

  return inflightRefresh;
}

interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  body?: unknown;
  auth?: boolean;
  idempotencyKey?: string;
  headers?: Record<string, string>;
  signal?: AbortSignal;
  _retried?: boolean;
}

export async function apiRequest<T>(
  path: string,
  options: RequestOptions = {}
): Promise<T> {
  const {
    method = "GET",
    body,
    auth = true,
    idempotencyKey,
    headers = {},
    signal,
    _retried = false,
  } = options;

  const requestHeaders: Record<string, string> = {
    Accept: "application/json, application/problem+json",
    ...headers,
  };

  if (body !== undefined) {
    requestHeaders["Content-Type"] = "application/json";
  }
  if (idempotencyKey) {
    requestHeaders["X-Idempotency-Key"] = idempotencyKey;
  }
  if (auth && tokenBridge) {
    const token = tokenBridge.getAccessToken();
    if (token) {
      requestHeaders["Authorization"] = `Bearer ${token}`;
    }
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method,
      headers: requestHeaders,
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal,
    });
  } catch (err) {
    throw new ApiError(0, {
      status: 0,
      title: "Network Error",
      detail:
        err instanceof Error
          ? err.message
          : "Unable to reach NOVA backend server.",
      errorCode: "NETWORK_UNREACHABLE",
    });
  }

  if (response.status === 401 && auth && !_retried && !path.startsWith("/auth/")) {
    const refreshed = await attemptTokenRefresh();
    if (refreshed?.accessToken) {
      return apiRequest<T>(path, { ...options, _retried: true });
    }
  }

  if (!response.ok) {
    const problem = await parseProblem(response);
    throw new ApiError(response.status, problem);
  }

  if (response.status === 204) {
    return undefined as T;
  }

  return (await response.json()) as T;
}

export async function fetchAuthorizedBlobUrl(
  pathOrUrl: string,
  signal?: AbortSignal,
  _retried = false
): Promise<string> {
  const normalizedPath = pathOrUrl.startsWith("/api/v1")
    ? pathOrUrl.slice("/api/v1".length)
    : pathOrUrl;
  const headers: Record<string, string> = {};
  const token = tokenBridge?.getAccessToken();
  if (token) {
    headers["Authorization"] = `Bearer ${token}`;
  }

  const response = await fetch(`${API_BASE}${normalizedPath}`, {
    method: "GET",
    headers,
    signal,
  });

  if (response.status === 401 && !_retried) {
    const refreshed = await attemptTokenRefresh();
    if (refreshed?.accessToken) {
      return fetchAuthorizedBlobUrl(pathOrUrl, signal, true);
    }
  }

  if (!response.ok) {
    throw new Error(`Image fetch failed (${response.status})`);
  }
  const blob = await response.blob();
  return URL.createObjectURL(blob);
}

export const healthApi = {
  getHealth: () => apiRequest<HealthResponse>("/health", { auth: false }),
};

export const authApi = {
  register: (payload: RegisterRequest) =>
    apiRequest<AuthTokensResponse>("/auth/register", {
      method: "POST",
      body: payload,
      auth: false,
    }),

  login: (payload: LoginRequest) =>
    apiRequest<AuthTokensResponse>("/auth/login", {
      method: "POST",
      body: payload,
      auth: false,
    }),

  refresh: (payload: RefreshTokenRequest) =>
    apiRequest<AuthTokensResponse>("/auth/refresh", {
      method: "POST",
      body: payload,
      auth: false,
    }),

  logout: (payload: RefreshTokenRequest) =>
    apiRequest<void>("/auth/logout", {
      method: "POST",
      body: payload,
      auth: true,
    }),
};

export const usersApi = {
  me: () => apiRequest<UserProfileResponse>("/users/me"),
};

export const robotsApi = {
  list: () => apiRequest<RobotListResponse>("/robots"),

  get: (robotId: string) => apiRequest<RobotDto>(`/robots/${robotId}`),

  createPairingToken: () =>
    apiRequest<PairingTokenResponse>("/robots/pairing-tokens", {
      method: "POST",
    }),

  update: (robotId: string, payload: UpdateRobotRequest) =>
    apiRequest<RobotDto>(`/robots/${robotId}`, {
      method: "PATCH",
      body: payload,
    }),

  remove: (robotId: string) =>
    apiRequest<void>(`/robots/${robotId}`, {
      method: "DELETE",
    }),

  updateSettings: (robotId: string, payload: UpdateRobotSettingsRequest) =>
    apiRequest<RobotDto>(`/robots/${robotId}/settings`, {
      method: "PATCH",
      body: payload,
    }),

  getEvents: (robotId: string) =>
    apiRequest<DeviceEventListResponse>(`/robots/${robotId}/events`),
};

export const devicesApi = {
  list: (page = 0, size = 20) =>
    apiRequest<IotDevicePageResponse>(`/devices?page=${page}&size=${size}`),

  create: (payload: CreateIotDeviceRequest) =>
    apiRequest<IotDeviceDto>("/devices", {
      method: "POST",
      body: payload,
    }),

  get: (deviceId: string) => apiRequest<IotDeviceDto>(`/devices/${deviceId}`),

  update: (deviceId: string, payload: UpdateIotDeviceRequest) =>
    apiRequest<IotDeviceDto>(`/devices/${deviceId}`, {
      method: "PATCH",
      body: payload,
    }),

  remove: (deviceId: string) =>
    apiRequest<void>(`/devices/${deviceId}`, {
      method: "DELETE",
    }),

  listCommands: (deviceId: string) =>
    apiRequest<DeviceCommandHistoryResponse>(`/devices/${deviceId}/commands`),

  telemetry: (deviceId: string) =>
    apiRequest<{ recordedAt: string; rssiDbm: number | null; metrics: Record<string, unknown> }[]>(
      `/devices/${deviceId}/telemetry`
    ),

  sendCommand: (
    deviceId: string,
    payload: DeviceCommandRequest,
    idempotencyKey = generateUuid()
  ) =>
    apiRequest<DeviceCommandResponse>(`/devices/${deviceId}/commands`, {
      method: "POST",
      body: payload,
      idempotencyKey,
    }),

  getCommandStatus: (deviceId: string, commandId: string) =>
    apiRequest<DeviceCommandResponse>(
      `/devices/${deviceId}/commands/${commandId}`
    ),
};

export const conversationsApi = {
  list: () => apiRequest<ConversationListResponse>("/conversations"),

  create: (payload: CreateConversationRequest = {}) =>
    apiRequest<ConversationDto>("/conversations", {
      method: "POST",
      body: payload,
    }),

  remove: (conversationId: string) =>
    apiRequest<void>(`/conversations/${conversationId}`, {
      method: "DELETE",
    }),

  listMessages: (conversationId: string) =>
    apiRequest<ConversationMessageListResponse>(
      `/conversations/${conversationId}/messages`
    ),

  sendMessage: (
    conversationId: string,
    payload: SendMessageRequest,
    idempotencyKey = generateUuid()
  ) =>
    apiRequest<MessageTurnResponse>(
      `/conversations/${conversationId}/messages`,
      {
        method: "POST",
        body: payload,
        idempotencyKey,
      }
    ),

  voiceTurn: (
    conversationId: string,
    payload: VoiceTurnRequest,
    idempotencyKey = generateUuid()
  ) =>
    apiRequest<VoiceTurnResponse>(
      `/conversations/${conversationId}/voice-turn`,
      {
        method: "POST",
        body: payload,
        idempotencyKey,
      }
    ),
};
