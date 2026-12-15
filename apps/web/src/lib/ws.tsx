import { useQueryClient } from "@tanstack/react-query";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useAuth } from "./auth";
import type { TenantRealtimeEvent } from "./types";

export type WsConnectionState =
  | "disconnected"
  | "connecting"
  | "connected"
  | "reconnecting";

export interface RealtimeState {
  status: WsConnectionState;
  events: TenantRealtimeEvent[];
  lastEvent: TenantRealtimeEvent | null;
  clearEvents: () => void;
}

const MAX_EVENTS = 50;
const INITIAL_RETRY_MS = 1000;
const MAX_RETRY_MS = 16000;

function buildClientWsUrl(token: string): string {
  const configured = import.meta.env.VITE_WS_BASE_URL as string | undefined;
  if (configured) {
    const clean = configured.replace(/\/$/, "");
    return `${clean}/ws/client?token=${encodeURIComponent(token)}`;
  }
  const proto = window.location.protocol === "https:" ? "wss:" : "ws:";
  return `${proto}//${window.location.host}/ws/client?token=${encodeURIComponent(token)}`;
}

export function useRealtimeEvents(
  accessToken: string | null,
  enabled = true
): RealtimeState {
  const queryClient = useQueryClient();
  const [status, setStatus] = useState<WsConnectionState>("disconnected");
  const [events, setEvents] = useState<TenantRealtimeEvent[]>([]);

  const retryDelayRef = useRef(INITIAL_RETRY_MS);
  const timerRef = useRef<number | null>(null);
  const wsRef = useRef<WebSocket | null>(null);

  const clearEvents = useCallback(() => {
    setEvents([]);
  }, []);

  useEffect(() => {
    if (!enabled || !accessToken || typeof WebSocket === "undefined") {
      setStatus("disconnected");
      return;
    }

    let cancelled = false;

    function connect(isReconnect: boolean) {
      if (cancelled || !accessToken) return;
      setStatus(isReconnect ? "reconnecting" : "connecting");

      let ws: WebSocket;
      try {
        ws = new WebSocket(buildClientWsUrl(accessToken));
      } catch {
        scheduleReconnect();
        return;
      }
      wsRef.current = ws;

      ws.onopen = () => {
        if (cancelled) {
          ws.close();
          return;
        }
        retryDelayRef.current = INITIAL_RETRY_MS;
        setStatus("connected");
      };

      ws.onmessage = (messageEvent) => {
        if (cancelled || typeof messageEvent.data !== "string") return;
        try {
          const parsed = JSON.parse(messageEvent.data) as TenantRealtimeEvent;
          if (!parsed || typeof parsed.eventType !== "string") return;

          setEvents((prev) => [parsed, ...prev].slice(0, MAX_EVENTS));

          if (parsed.eventType.startsWith("ROBOT_")) {
            void queryClient.invalidateQueries({ queryKey: ["robots"] });
            const robotId = parsed.payload?.robotId;
            if (typeof robotId === "string") {
              void queryClient.invalidateQueries({
                queryKey: ["robot-events", robotId],
              });
            }
          } else if (parsed.eventType.startsWith("DEVICE_")) {
            void queryClient.invalidateQueries({ queryKey: ["devices"] });
          } else if (parsed.eventType.startsWith("VISION_")) {
            void queryClient.invalidateQueries({ queryKey: ["vision-history"] });
          } else if (parsed.eventType.startsWith("FACE_")) {
            void queryClient.invalidateQueries({ queryKey: ["face-events"] });
          }
        } catch {
          // ignore malformed non-JSON frames
        }
      };

      ws.onerror = () => {
        // onclose handles reconnect backoff
      };

      ws.onclose = () => {
        if (cancelled) return;
        scheduleReconnect();
      };
    }

    function scheduleReconnect() {
      if (cancelled) return;
      setStatus("reconnecting");
      const delay = retryDelayRef.current;
      retryDelayRef.current = Math.min(delay * 2, MAX_RETRY_MS);
      timerRef.current = window.setTimeout(() => {
        connect(true);
      }, delay);
    }

    connect(false);

    return () => {
      cancelled = true;
      if (timerRef.current !== null) {
        window.clearTimeout(timerRef.current);
        timerRef.current = null;
      }
      if (wsRef.current) {
        wsRef.current.onopen = null;
        wsRef.current.onmessage = null;
        wsRef.current.onerror = null;
        wsRef.current.onclose = null;
        try {
          wsRef.current.close();
        } catch {
          // ignore close errors during teardown
        }
        wsRef.current = null;
      }
      setStatus("disconnected");
    };
  }, [accessToken, enabled, queryClient]);

  return useMemo(
    () => ({
      status,
      events,
      lastEvent: events[0] ?? null,
      clearEvents,
    }),
    [status, events, clearEvents]
  );
}

const RealtimeContext = createContext<RealtimeState | null>(null);

export function RealtimeProvider({ children }: { children: ReactNode }) {
  const { accessToken, isAuthenticated } = useAuth();
  const realtime = useRealtimeEvents(accessToken, isAuthenticated);

  return (
    <RealtimeContext.Provider value={realtime}>
      {children}
    </RealtimeContext.Provider>
  );
}

export function useRealtime(): RealtimeState {
  const ctx = useContext(RealtimeContext);
  if (!ctx) {
    throw new Error("useRealtime must be used within RealtimeProvider");
  }
  return ctx;
}
