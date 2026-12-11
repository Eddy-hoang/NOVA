import { afterEach, describe, expect, it, vi } from "vitest";
import {
  automationsApi,
  computePomodoroElapsedSeconds,
  computePomodoroRemainingSeconds,
  formatCountdown,
  pomodoroApi,
  remindersApi,
  roomsApi,
  scenesApi,
} from "@/api/smartHubApi";

interface Call {
  url: string;
  method: string;
  body: unknown;
  headers: Headers;
}

function mockFetch(
  responder: (call: Call) => { status?: number; body?: unknown }
): Call[] {
  const calls: Call[] = [];
  vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
    const call: Call = {
      url: typeof input === "string" ? input : input.toString(),
      method: init?.method ?? "GET",
      body: init?.body ? JSON.parse(String(init.body)) : undefined,
      headers: new Headers(init?.headers),
    };
    calls.push(call);
    const { status = 200, body } = responder(call);
    if (status === 204) return new Response(null, { status });
    return new Response(JSON.stringify(body ?? {}), {
      status,
      headers: { "Content-Type": "application/json" },
    });
  });
  return calls;
}

afterEach(() => vi.restoreAllMocks());

describe("Phase 7 API clients (mocked fetch)", () => {
  it("rooms: list/create/delete hit /rooms", async () => {
    const calls = mockFetch((c) =>
      c.method === "DELETE"
        ? { status: 204 }
        : c.method === "POST"
          ? { status: 201, body: { id: "r1", name: "Study", createdAt: "x" } }
          : { body: { items: [] } }
    );
    await roomsApi.list();
    const room = await roomsApi.create({ name: "Study" });
    await roomsApi.remove("r1");
    expect(room.id).toBe("r1");
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      "GET /api/v1/rooms",
      "POST /api/v1/rooms",
      "DELETE /api/v1/rooms/r1",
    ]);
    expect(calls[1].body).toEqual({ name: "Study" });
  });

  it("scenes: execute sends POST with X-Idempotency-Key", async () => {
    const calls = mockFetch(() => ({
      body: {
        sceneId: "s1",
        sceneName: "Study",
        status: "PARTIAL_FAILURE",
        totalActions: 2,
        succeededCount: 1,
        failedCount: 1,
        summary: "1/2",
        results: [],
        executedAt: "x",
      },
    }));
    const res = await scenesApi.execute("s1");
    expect(res.status).toBe("PARTIAL_FAILURE");
    expect(calls[0].method).toBe("POST");
    expect(calls[0].url).toBe("/api/v1/scenes/s1/execute");
    expect(calls[0].headers.get("X-Idempotency-Key")).toBeTruthy();
    await scenesApi.update("s1", {
      name: "n",
      actions: [{ deviceId: "d", action: "TURN_ON" }],
    });
    expect(calls[1].method).toBe("PUT");
  });

  it("automations: PATCH enabled, run and runs endpoints", async () => {
    const calls = mockFetch(() => ({ body: { items: [] } }));
    await automationsApi.setEnabled("a1", false);
    await automationsApi.run("a1", "key-1");
    await automationsApi.listRuns("a1");
    expect(calls[0].method).toBe("PATCH");
    expect(calls[0].url).toBe("/api/v1/automations/a1");
    expect(calls[0].body).toEqual({ enabled: false });
    expect(calls[1].url).toBe("/api/v1/automations/a1/run");
    expect(calls[1].headers.get("X-Idempotency-Key")).toBe("key-1");
    expect(calls[2].url).toBe("/api/v1/automations/a1/runs");
  });

  it("reminders: status filter query and complete/cancel PATCH bodies", async () => {
    const calls = mockFetch(() => ({ body: { items: [] } }));
    await remindersApi.list();
    await remindersApi.list("PENDING");
    await remindersApi.complete("r1");
    await remindersApi.cancel("r1");
    expect(calls[0].url).toBe("/api/v1/reminders");
    expect(calls[1].url).toBe("/api/v1/reminders?status=PENDING");
    expect(calls[2].body).toEqual({ status: "COMPLETED" });
    expect(calls[3].body).toEqual({ status: "CANCELLED" });
  });

  it("pomodoro: lifecycle endpoints and stats", async () => {
    const calls = mockFetch(() => ({ body: {} }));
    await pomodoroApi.start({ topic: "x", focusMinutes: 25, breakMinutes: 5 });
    await pomodoroApi.pause("p1");
    await pomodoroApi.resume("p1");
    await pomodoroApi.stop("p1", { completed: false });
    await pomodoroApi.stats();
    expect(calls.map((c) => `${c.method} ${c.url}`)).toEqual([
      "POST /api/v1/pomodoro/sessions",
      "POST /api/v1/pomodoro/sessions/p1/pause",
      "POST /api/v1/pomodoro/sessions/p1/resume",
      "POST /api/v1/pomodoro/sessions/p1/stop",
      "GET /api/v1/pomodoro/stats",
    ]);
    expect(calls[3].body).toEqual({ completed: false });
  });

  it("pomodoro countdown math follows backend semantics", () => {
    const base = {
      startedAt: "2026-12-11T00:00:00Z",
      completedFocusSeconds: 60,
      focusMinutes: 25,
    };
    const startMs = Date.parse(base.startedAt);
    expect(
      computePomodoroElapsedSeconds({ ...base, status: "RUNNING" }, startMs + 30_000)
    ).toBe(90);
    expect(
      computePomodoroElapsedSeconds({ ...base, status: "PAUSED" }, startMs + 30_000)
    ).toBe(60);
    expect(
      computePomodoroRemainingSeconds({ ...base, status: "RUNNING" }, startMs + 30_000)
    ).toBe(25 * 60 - 90);
    expect(
      computePomodoroRemainingSeconds({ ...base, status: "RUNNING" }, startMs + 99_999_000)
    ).toBe(0);
    expect(formatCountdown(65)).toBe("01:05");
  });
});
