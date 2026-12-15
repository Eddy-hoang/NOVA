import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AppRoutes } from "@/App";
import { ToastProvider } from "@/components/ui/Toaster";
import { AuthProvider } from "@/lib/auth";
import { ThemeProvider } from "@/lib/theme";

function jsonResponse(body: unknown, status = 200) {
  if (status === 204) return new Response(null, { status });
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

type Handler = (
  url: string,
  method: string,
  body: any
) => Response | undefined;

function mockApi(handler: Handler) {
  vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
    const url = typeof input === "string" ? input : input.toString();
    const method = init?.method ?? "GET";
    const body = init?.body ? JSON.parse(String(init.body)) : undefined;
    if (url.endsWith("/auth/refresh")) {
      return jsonResponse({
        accessToken: "jwt",
        refreshToken: "r2",
        tokenType: "Bearer",
        expiresInSeconds: 900,
      });
    }
    if (url.endsWith("/users/me")) {
      return jsonResponse({
        id: "u1",
        tenantId: "t1",
        email: "eddy@nova.local",
        displayName: "Eddy",
        roles: ["ROLE_USER"],
      });
    }
    return handler(url, method, body) ?? jsonResponse({}, 404);
  });
}

function renderAt(path: string) {
  window.sessionStorage.setItem("nova.studio.refreshToken", "valid-refresh");
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <ThemeProvider>
      <QueryClientProvider client={queryClient}>
        <ToastProvider>
          <AuthProvider>
            <MemoryRouter
              initialEntries={[path]}
              future={{ v7_startTransition: true, v7_relativeSplatPath: true }}
            >
              <AppRoutes />
            </MemoryRouter>
          </AuthProvider>
        </ToastProvider>
      </QueryClientProvider>
    </ThemeProvider>
  );
}

const DEVICES = {
  items: [
    {
      id: "dev-1",
      deviceCode: "lamp-01",
      name: "Study Lamp",
      deviceType: "LIGHT",
      connectivityStatus: "ONLINE",
      currentState: {},
    },
  ],
  page: 0,
  size: 50,
  totalElements: 1,
  totalPages: 1,
};

describe("Smart Home Hub UI", () => {
  it("creates and deletes rooms, sends a device command", async () => {
    let rooms = [{ id: "r1", name: "Bedroom", createdAt: "2026-12-11T00:00:00Z" }];
    const created: unknown[] = [];
    const deleted: string[] = [];
    const commands: unknown[] = [];
    mockApi((url, method, body) => {
      if (url.endsWith("/rooms") && method === "GET") return jsonResponse({ items: rooms });
      if (url.endsWith("/rooms") && method === "POST") {
        created.push(body);
        const r = { id: "r2", name: body.name, createdAt: "2026-12-11T00:01:00Z" };
        rooms = [...rooms, r];
        return jsonResponse(r, 201);
      }
      if (url.endsWith("/rooms/r1") && method === "DELETE") {
        deleted.push("r1");
        rooms = rooms.filter((r) => r.id !== "r1");
        return jsonResponse(null, 204);
      }
      if (url.includes("/devices?")) return jsonResponse(DEVICES);
      if (url.endsWith("/devices/dev-1/commands") && method === "POST") {
        commands.push(body);
        return jsonResponse(
          { commandId: "c1", deviceId: "dev-1", status: "PENDING_ACK", dispatchedAt: "x" },
          202
        );
      }
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/smart-home");

    expect(
      await screen.findByRole("heading", { name: "Bedroom" }),
    ).toBeInTheDocument();
    await user.type(screen.getByLabelText("Room name"), "Kitchen");
    await user.click(screen.getByRole("button", { name: /add room/i }));
    await waitFor(() => expect(created).toEqual([{ name: "Kitchen" }]));
    expect(
      await screen.findByRole("heading", { name: "Kitchen" }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /delete room bedroom/i }));
    await waitFor(() => expect(deleted).toEqual(["r1"]));
    await waitFor(() => expect(screen.queryByText("Bedroom")).not.toBeInTheDocument());

    await user.click(await screen.findByRole("button", { name: /turn on study lamp/i }));
    await waitFor(() => expect(commands).toEqual([{ action: "TURN_ON" }]));
  });

  it("executes a scene and renders PARTIAL_FAILURE with per-action DISPATCHED/FAILED", async () => {
    mockApi((url, method) => {
      if (url.endsWith("/scenes") && method === "GET")
        return jsonResponse({
          items: [
            {
              id: "s1",
              name: "Study mode",
              description: null,
              actions: [
                { deviceId: "dev-1", action: "TURN_ON" },
                { deviceId: "dev-ghost", action: "TURN_OFF" },
              ],
              createdAt: "2026-12-11T00:00:00Z",
              updatedAt: "2026-12-11T00:00:00Z",
            },
          ],
        });
      if (url.includes("/devices?")) return jsonResponse(DEVICES);
      if (url.endsWith("/scenes/s1/execute") && method === "POST")
        return jsonResponse({
          sceneId: "s1",
          sceneName: "Study mode",
          status: "PARTIAL_FAILURE",
          totalActions: 2,
          succeededCount: 1,
          failedCount: 1,
          summary: "1 of 2 actions dispatched",
          results: [
            { deviceId: "dev-1", action: "TURN_ON", status: "DISPATCHED", commandId: "c1", errorCode: null, detail: null },
            { deviceId: "dev-ghost", action: "TURN_OFF", status: "FAILED", commandId: null, errorCode: "DEVICE_NOT_FOUND", detail: "Device not found" },
          ],
          executedAt: "2026-12-11T00:02:00Z",
        });
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/smart-home");
    await user.click(await screen.findByRole("tab", { name: /scenes/i }));
    await user.click(await screen.findByRole("button", { name: /execute scene study mode/i }));

    const panel = await screen.findByTestId("scene-result-s1");
    expect(within(panel).getByText("PARTIAL_FAILURE")).toBeInTheDocument();
    expect(within(panel).getByText("DISPATCHED")).toBeInTheDocument();
    expect(within(panel).getByText("FAILED")).toBeInTheDocument();
    expect(within(panel).getByText("DEVICE_NOT_FOUND")).toBeInTheDocument();
  });

  it("toggles an automation, runs it and shows SKIPPED_COOLDOWN history", async () => {
    const patches: unknown[] = [];
    let enabled = true;
    const rule = () => ({
      id: "a1",
      name: "Evening lights",
      triggerType: "MANUAL",
      triggerConfig: null,
      condition: null,
      action: { type: "IOT_COMMAND", deviceId: "dev-1", action: "TURN_ON" },
      enabled,
      cooldownSeconds: 60,
      lastTriggeredAt: null,
      createdAt: "2026-12-11T00:00:00Z",
      updatedAt: "2026-12-11T00:00:00Z",
    });
    mockApi((url, method, body) => {
      if (url.endsWith("/automations") && method === "GET") return jsonResponse({ items: [rule()] });
      if (url.endsWith("/scenes")) return jsonResponse({ items: [] });
      if (url.includes("/devices?")) return jsonResponse(DEVICES);
      if (url.endsWith("/automations/a1") && method === "PATCH") {
        patches.push(body);
        enabled = body.enabled;
        return jsonResponse(rule());
      }
      if (url.endsWith("/automations/a1/run") && method === "POST")
        return jsonResponse({ id: "run1", ruleId: "a1", status: "SKIPPED_COOLDOWN", summary: "Cooldown active", executedAt: "2026-12-11T00:03:00Z" });
      if (url.endsWith("/automations/a1/runs"))
        return jsonResponse({
          items: [{ id: "run1", ruleId: "a1", status: "SKIPPED_COOLDOWN", summary: "Cooldown active", executedAt: "2026-12-11T00:03:00Z" }],
        });
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/automations");
    await user.click(await screen.findByRole("tab", { name: /automations/i }));
    expect(await screen.findByText("Evening lights")).toBeInTheDocument();
    expect(screen.getByText("ENABLED")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /disable evening lights/i }));
    await waitFor(() => expect(patches).toEqual([{ enabled: false }]));
    expect(await screen.findByText("DISABLED")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /run evening lights now/i }));
    const runs = await screen.findByTestId("runs-a1");
    expect(await within(runs).findByText("SKIPPED_COOLDOWN")).toBeInTheDocument();
  });

  it("assigns a device to a room, edits a scene, and edits an automation rule", async () => {
    const devicePatches: unknown[] = [];
    const sceneUpdates: unknown[] = [];
    const rulePatches: unknown[] = [];
    let currentRoomName: string | null = "Study";
    let sceneName = "Study mode";
    let ruleName = "Evening lights";

    mockApi((url, method, body) => {
      if (url.endsWith("/rooms") && method === "GET") {
        return jsonResponse({
          items: [{ id: "r1", name: "Bedroom", createdAt: "2026-12-11T00:00:00Z" }],
        });
      }
      if (url.includes("/devices?") && method === "GET") {
        return jsonResponse({
          ...DEVICES,
          items: [{ ...DEVICES.items[0], roomName: currentRoomName }],
        });
      }
      if (url.endsWith("/devices/dev-1") && method === "PATCH") {
        devicePatches.push(body);
        currentRoomName = body.roomName ?? null;
        return jsonResponse({ ...DEVICES.items[0], roomName: currentRoomName });
      }
      if (url.endsWith("/scenes") && method === "GET") {
        return jsonResponse({
          items: [
            {
              id: "s1",
              name: sceneName,
              description: "Focus",
              actions: [{ deviceId: "dev-1", action: "TURN_ON" }],
              createdAt: "2026-12-11T00:00:00Z",
              updatedAt: "2026-12-11T00:00:00Z",
            },
          ],
        });
      }
      if (url.endsWith("/scenes/s1") && method === "PUT") {
        sceneUpdates.push(body);
        sceneName = body.name;
        return jsonResponse({
          id: "s1",
          name: sceneName,
          description: body.description ?? null,
          actions: body.actions,
          createdAt: "2026-12-11T00:00:00Z",
          updatedAt: "2026-12-11T00:01:00Z",
        });
      }
      if (url.endsWith("/automations") && method === "GET") {
        return jsonResponse({
          items: [
            {
              id: "a1",
              name: ruleName,
              triggerType: "MANUAL",
              triggerConfig: null,
              condition: null,
              action: { type: "IOT_COMMAND", deviceId: "dev-1", action: "TURN_ON" },
              enabled: true,
              cooldownSeconds: 60,
              lastTriggeredAt: null,
              createdAt: "2026-12-11T00:00:00Z",
              updatedAt: "2026-12-11T00:00:00Z",
            },
          ],
        });
      }
      if (url.endsWith("/automations/a1") && method === "PATCH") {
        rulePatches.push(body);
        if (body.name) ruleName = body.name;
        return jsonResponse({
          id: "a1",
          name: ruleName,
          triggerType: "MANUAL",
          triggerConfig: null,
          condition: null,
          action: { type: "IOT_COMMAND", deviceId: "dev-1", action: "TURN_ON" },
          enabled: true,
          cooldownSeconds: 60,
          lastTriggeredAt: null,
          createdAt: "2026-12-11T00:00:00Z",
          updatedAt: "2026-12-11T00:01:00Z",
        });
      }
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/smart-home");

    const roomSelect = await screen.findByLabelText(/assign room for study lamp/i);
    await user.selectOptions(roomSelect, "Bedroom");
    await waitFor(() =>
      expect(devicePatches).toEqual([{ name: "Study Lamp", roomName: "Bedroom" }]),
    );

    await user.click(await screen.findByRole("tab", { name: /scenes/i }));
    await user.click(await screen.findByRole("button", { name: /edit scene study mode/i }));
    const sceneInput = screen.getByLabelText("Scene name");
    await user.clear(sceneInput);
    await user.type(sceneInput, "Deep Focus");
    await user.click(screen.getByRole("button", { name: /save scene/i }));
    await waitFor(() => expect(sceneUpdates).toHaveLength(1));
    expect(await screen.findByText("Deep Focus")).toBeInTheDocument();

    await user.click(await screen.findByRole("tab", { name: /automations/i }));
    await user.click(await screen.findByRole("button", { name: /edit rule evening lights/i }));
    const ruleInput = screen.getByLabelText("Rule name");
    await user.clear(ruleInput);
    await user.type(ruleInput, "Night lights");
    await user.click(screen.getByRole("button", { name: /save rule/i }));
    await waitFor(() => expect(rulePatches).toHaveLength(1));
    expect(await screen.findByText("Night lights")).toBeInTheDocument();
  });
});

describe("Reminders UI", () => {
  it("filters by status, creates a reminder with dueAt+timezone and completes one", async () => {
    const urls: string[] = [];
    const created: any[] = [];
    const patched: unknown[] = [];
    mockApi((url, method, body) => {
      if (url.includes("/reminders") && method === "GET") {
        urls.push(url);
        return jsonResponse({
          items: [
            { id: "m1", title: "Submit homework", dueAt: "2026-12-12T01:00:00Z", timezone: "Asia/Ho_Chi_Minh", recurrenceRule: null, status: "PENDING", completedAt: null, createdAt: "2026-12-11T00:00:00Z" },
          ],
        });
      }
      if (url.endsWith("/reminders") && method === "POST") {
        created.push(body);
        return jsonResponse({ id: "m2", ...body, recurrenceRule: null, status: "PENDING", completedAt: null, createdAt: "x" }, 201);
      }
      if (url.endsWith("/reminders/m1") && method === "PATCH") {
        patched.push(body);
        return jsonResponse({ id: "m1", title: "Submit homework", dueAt: "2026-12-12T01:00:00Z", timezone: "Asia/Ho_Chi_Minh", recurrenceRule: null, status: "COMPLETED", completedAt: "x", createdAt: "x" });
      }
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/reminders");
    expect(await screen.findByText("Submit homework")).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText("Status filter"), "PENDING");
    await waitFor(() =>
      expect(urls.some((u) => u.endsWith("/reminders?status=PENDING"))).toBe(true)
    );

    await user.type(screen.getByLabelText("Title"), "Call mom");
    await user.type(screen.getByLabelText("Due at"), "2026-12-20T09:30");
    const tz = screen.getByLabelText("Timezone");
    await user.clear(tz);
    await user.type(tz, "Asia/Ho_Chi_Minh");
    await user.click(screen.getByRole("button", { name: /add reminder/i }));
    await waitFor(() => expect(created).toHaveLength(1));
    expect(created[0].title).toBe("Call mom");
    expect(created[0].timezone).toBe("Asia/Ho_Chi_Minh");
    expect(created[0].dueAt).toMatch(/^2026-12-20T\d{2}:30:00\.000Z$/);

    await user.click(screen.getByRole("button", { name: /complete submit homework/i }));
    await waitFor(() => expect(patched).toEqual([{ status: "COMPLETED" }]));
  });
});

describe("Pomodoro Study Timer UI", () => {
  it("shows real stats, starts a session and live countdown, then pause/stop", async () => {
    let sessions: any[] = [];
    const bodies: unknown[] = [];
    const startedAt = new Date(Date.now() - 65_000).toISOString();
    const session = (status: string, extra: object = {}) => ({
      id: "p1",
      topic: "Algebra",
      focusMinutes: 25,
      breakMinutes: 5,
      status,
      startedAt,
      pausedAt: null,
      endedAt: null,
      completedFocusSeconds: 0,
      createdAt: startedAt,
      ...extra,
    });
    mockApi((url, method, body) => {
      if (url.endsWith("/pomodoro/stats"))
        return jsonResponse({ totalSessions: 7, completedSessions: 5, cancelledSessions: 1, activeSessions: 0, totalFocusSeconds: 7500, totalFocusMinutes: 125 });
      if (url.endsWith("/pomodoro/sessions") && method === "GET") return jsonResponse({ items: sessions });
      if (url.endsWith("/pomodoro/sessions") && method === "POST") {
        bodies.push(body);
        sessions = [session("RUNNING")];
        return jsonResponse(sessions[0], 201);
      }
      if (url.endsWith("/pomodoro/sessions/p1/pause")) {
        sessions = [session("PAUSED", { completedFocusSeconds: 65, pausedAt: "2026-12-11T00:01:00Z" })];
        return jsonResponse(sessions[0]);
      }
      if (url.endsWith("/pomodoro/sessions/p1/stop")) {
        bodies.push(body);
        sessions = [session("COMPLETED", { completedFocusSeconds: 65, endedAt: "x" })];
        return jsonResponse(sessions[0]);
      }
      return undefined;
    });

    const user = userEvent.setup();
    renderAt("/app/study");

    expect(await screen.findByTestId("stat-total-sessions")).toHaveTextContent("7");
    expect(screen.getByTestId("stat-completed-sessions")).toHaveTextContent("5");
    expect(screen.getByTestId("stat-focus-minutes")).toHaveTextContent("125");

    await user.type(screen.getByLabelText("Topic"), "Algebra");
    await user.click(screen.getByRole("button", { name: /start session/i }));

    const countdown = await screen.findByTestId("pomodoro-countdown");
    // started ~65s ago of a 25:00 session -> ~23:55 remaining
    expect(countdown.textContent).toMatch(/^23:5\d$/);
    expect(bodies[0]).toEqual({ topic: "Algebra", focusMinutes: 25, breakMinutes: 5 });

    await user.click(screen.getByRole("button", { name: /^pause$/i }));
    expect(await screen.findByRole("button", { name: /^resume$/i })).toBeInTheDocument();
    expect(screen.getByTestId("pomodoro-countdown").textContent).toBe("23:55");

    await user.click(screen.getByRole("button", { name: /stop \(complete\)/i }));
    await waitFor(() => expect(bodies[1]).toEqual({ completed: true }));
  });
});
