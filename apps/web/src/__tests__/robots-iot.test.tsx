import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AppRoutes } from "@/App";
import { ToastProvider } from "@/components/ui/Toaster";
import { AuthProvider } from "@/lib/auth";
import { ThemeProvider } from "@/lib/theme";

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function renderAuthenticated(path: string) {
  window.sessionStorage.setItem("nova.studio.refreshToken", "valid-refresh");
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });
  return render(
    <ThemeProvider>
      <QueryClientProvider client={queryClient}>
        <ToastProvider>
          <AuthProvider>
            <MemoryRouter
              initialEntries={[path]}
              future={{
                v7_startTransition: true,
                v7_relativeSplatPath: true,
              }}
            >
              <AppRoutes />
            </MemoryRouter>
          </AuthProvider>
        </ToastProvider>
      </QueryClientProvider>
    </ThemeProvider>
  );
}

describe("Robots & IoT Control Flows", () => {
  it("generates robot pairing code modal and updates robot volume/brightness", async () => {
    const patchBodies: unknown[] = [];

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "valid-refresh-2",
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
      if (url.endsWith("/robots") && method === "GET") {
        return jsonResponse({
          items: [
            {
              id: "r-001",
              name: "NOVA Desk S3",
              hardwareUid: "nova-esp32s3-30eda0294c5c",
              firmwareVersion: "0.4.0",
              status: "ONLINE",
              emotionState: "IDLE",
              volume: 60,
              brightness: 75,
              lastSeenAt: "2026-12-11T00:10:00Z",
            },
          ],
        });
      }
      if (url.endsWith("/robots/r-001/events")) {
        return jsonResponse({
          items: [
            {
              id: "ev-1",
              eventType: "ROBOT_CONNECTED",
              payload: '{"status":"ONLINE"}',
              createdAt: "2026-12-11T00:09:00Z",
            },
          ],
        });
      }
      if (url.endsWith("/robots/pairing-tokens") && method === "POST") {
        return jsonResponse(
          {
            pairingCode: "NV94K2AB",
            expiresAt: "2026-12-11T00:25:00Z",
          },
          201
        );
      }
      if (url.endsWith("/robots/r-001/settings") && method === "PATCH") {
        const parsed = JSON.parse(String(init?.body ?? "{}"));
        patchBodies.push(parsed);
        return jsonResponse({
          id: "r-001",
          name: "NOVA Desk S3",
          hardwareUid: "nova-esp32s3-30eda0294c5c",
          firmwareVersion: "0.4.0",
          status: "ONLINE",
          emotionState: "IDLE",
          volume: parsed.volume,
          brightness: parsed.brightness,
          lastSeenAt: "2026-12-11T00:12:00Z",
        });
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/robots");

    expect(await screen.findByText("nova-esp32s3-30eda0294c5c")).toBeInTheDocument();
    expect(screen.getByText("ROBOT_CONNECTED")).toBeInTheDocument();

    // Generate pairing code modal
    await user.click(
      screen.getByRole("button", { name: /generate pairing code/i })
    );
    expect(await screen.findByTestId("pairing-code-value")).toHaveTextContent(
      "NV94K2AB"
    );
    await user.click(screen.getByRole("button", { name: /^done$/i }));

    // Adjust volume & brightness sliders and save
    const volumeSlider = screen.getByLabelText(/speaker volume/i);
    const brightnessSlider = screen.getByLabelText(/display brightness/i);
    fireEvent.change(volumeSlider, { target: { value: "85" } });
    fireEvent.change(brightnessSlider, { target: { value: "40" } });

    expect(screen.getByTestId("robot-volume-value")).toHaveTextContent("85%");
    expect(screen.getByTestId("robot-brightness-value")).toHaveTextContent("40%");

    await user.click(
      screen.getByRole("button", { name: /save robot settings/i })
    );

    await waitFor(() => {
      expect(patchBodies).toEqual([{ volume: 85, brightness: 40 }]);
    });
  });

  it("dispatches IoT ON/OFF command with X-Idempotency-Key and honestly renders PENDING_ACK until ACK poll confirms", async () => {
    const commandHeaders: Array<string | null> = [];
    const commandActions: string[] = [];

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "valid-refresh-2",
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
      if (url.includes("/devices?") && method === "GET") {
        return jsonResponse({
          items: [
            {
              id: "dev-100",
              deviceCode: "lamp-study-01",
              name: "Study Lamp",
              deviceType: "LIGHT",
              connectivityStatus: "ONLINE",
              currentState: { power: "OFF", brightness: 50 },
            },
          ],
          page: 0,
          size: 50,
          totalElements: 1,
          totalPages: 1,
        });
      }
      if (url.endsWith("/devices/dev-100/telemetry") && method === "GET") {
        return jsonResponse([
          { recordedAt: "2026-12-13T10:01:00Z", rssiDbm: -54, metrics: { temperatureC: 27.2 } },
          { recordedAt: "2026-12-13T10:00:00Z", rssiDbm: -60, metrics: { temperatureC: 25 } },
        ]);
      }
      if (url.endsWith("/devices/dev-100/commands") && method === "POST") {
        const headers = new Headers(init?.headers);
        commandHeaders.push(headers.get("X-Idempotency-Key"));
        const body = JSON.parse(String(init?.body ?? "{}"));
        commandActions.push(body.action);
        return jsonResponse(
          {
            commandId: "cmd-999",
            deviceId: "dev-100",
            status: "PENDING_ACK",
            dispatchedAt: "2026-12-11T00:15:00Z",
          },
          202
        );
      }
      if (
        url.endsWith("/devices/dev-100/commands/cmd-999") &&
        method === "GET"
      ) {
        return jsonResponse({
          commandId: "cmd-999",
          deviceId: "dev-100",
          status: "ACKNOWLEDGED",
          dispatchedAt: "2026-12-11T00:15:00Z",
        });
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/iot");

    expect(await screen.findByText("Study Lamp")).toBeInTheDocument();
    expect(screen.getByText(/lamp-study-01/i)).toBeInTheDocument();

    // Send TURN_ON -> backend returns 202 PENDING_ACK
    await user.click(screen.getByRole("button", { name: /turn on/i }));

    expect(
      await screen.findByText(/PENDING_ACK \(Awaiting Device\)/i)
    ).toBeInTheDocument();
    expect(commandActions).toEqual(["TURN_ON"]);
    expect(commandHeaders[0]).toBeTruthy();

    // Poll ACK status -> transitions honestly to ACKNOWLEDGED
    await user.click(screen.getByRole("button", { name: /check ack/i }));

    expect(await screen.findByText(/^ACKNOWLEDGED$/)).toBeInTheDocument();

    expect(globalThis.fetch).not.toHaveBeenCalledWith(expect.stringContaining("/telemetry"), expect.anything());
    await user.click(screen.getByText("Telemetry history"));
    expect(await screen.findByText(/temperatureC.*2 readings.*Latest 27\.2/)).toBeInTheDocument();
    await user.selectOptions(screen.getByRole("combobox", { name: "Metric" }), "rssiDbm");
    expect(screen.getByText(/rssiDbm.*2 readings.*Latest -54/)).toBeInTheDocument();
  });

  it("registers a new IoT device via the modal form", async () => {
    const createdPayloads: unknown[] = [];

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "valid-refresh-2",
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
      if (url.includes("/devices?") && method === "GET") {
        return jsonResponse({
          items: createdPayloads.length
            ? [
                {
                  id: "dev-200",
                  deviceCode: "fan-desk-01",
                  name: "Desk Fan",
                  deviceType: "FAN",
                  connectivityStatus: "OFFLINE",
                  currentState: {},
                },
              ]
            : [],
          page: 0,
          size: 50,
          totalElements: createdPayloads.length,
          totalPages: createdPayloads.length ? 1 : 0,
        });
      }
      if (url.endsWith("/devices") && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        createdPayloads.push(body);
        return jsonResponse(
          {
            id: "dev-200",
            deviceCode: body.deviceCode,
            name: body.name,
            deviceType: body.deviceType,
            connectivityStatus: "OFFLINE",
            currentState: {},
          },
          201
        );
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/iot");

    await user.click(
      await screen.findByRole("button", { name: /register device/i })
    );
    await user.type(screen.getByLabelText(/device code/i), "fan-desk-01");
    await user.type(screen.getByLabelText(/display name/i), "Desk Fan");
    await user.selectOptions(screen.getByLabelText(/device type/i), "FAN");
    await user.click(
      screen.getAllByRole("button", { name: /register device/i }).at(-1)!
    );

    await waitFor(() => {
      expect(createdPayloads).toEqual([
        {
          deviceCode: "fan-desk-01",
          name: "Desk Fan",
          deviceType: "FAN",
        },
      ]);
    });
    expect(await screen.findByText("Desk Fan")).toBeInTheDocument();
  });

  it("supports brightness/speed commands, edit, delete, filters, MQTT modal, and persisted command history", async () => {
    const dispatched: Array<{ deviceId: string; action: string; parameters?: unknown }> = [];
    const patchBodies: Array<{ deviceId: string; body: unknown }> = [];
    const deletedIds: string[] = [];

    let devicesState = [
      {
        id: "dev-light",
        deviceCode: "lamp-01",
        name: "Desk Lamp",
        deviceType: "LIGHT",
        roomName: "Study Room",
        connectivityStatus: "ONLINE",
        currentState: { power: "ON", brightness: 60 },
        lastSeenAt: "2026-12-14T08:00:00Z",
      },
      {
        id: "dev-fan",
        deviceCode: "fan-01",
        name: "Cooling Fan",
        deviceType: "FAN",
        roomName: "Bedroom",
        connectivityStatus: "ONLINE",
        currentState: { power: "ON", speed: 1 },
        lastSeenAt: "2026-12-14T08:01:00Z",
      },
    ];

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "valid-refresh-2",
          tokenType: "Bearer",
          expiresInSeconds: 900,
        });
      }
      if (url.endsWith("/users/me")) {
        return jsonResponse({
          id: "u1",
          tenantId: "tenant-123",
          email: "eddy@nova.local",
          displayName: "Eddy",
          roles: ["ROLE_USER"],
        });
      }
      if (url.endsWith("/rooms") && method === "GET") {
        return jsonResponse({
          items: [
            { id: "r1", name: "Study Room", createdAt: "2026-12-14T00:00:00Z" },
            { id: "r2", name: "Bedroom", createdAt: "2026-12-14T00:00:00Z" },
          ],
        });
      }
      if (url.includes("/devices?") && method === "GET") {
        return jsonResponse({
          items: devicesState,
          page: 0,
          size: 50,
          totalElements: devicesState.length,
          totalPages: 1,
        });
      }
      if (url.endsWith("/devices/dev-light/commands") && method === "GET") {
        return jsonResponse({
          items: [
            {
              commandId: "cmd-hist-1",
              deviceId: "dev-light",
              action: "TURN_ON",
              parameters: {},
              status: "ACKNOWLEDGED",
              dispatchedAt: "2026-12-14T07:50:00Z",
              acknowledgedAt: "2026-12-14T07:50:01Z",
            },
          ],
        });
      }
      if (url.endsWith("/devices/dev-fan/commands") && method === "GET") {
        return jsonResponse({ items: [] });
      }
      if (url.includes("/commands") && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        const deviceId = url.includes("dev-light") ? "dev-light" : "dev-fan";
        dispatched.push({ deviceId, action: body.action, parameters: body.parameters });
        return jsonResponse(
          {
            commandId: `cmd-${dispatched.length}`,
            deviceId,
            status: "PENDING_ACK",
            dispatchedAt: "2026-12-14T08:05:00Z",
          },
          202
        );
      }
      if (url.endsWith("/devices/dev-light") && method === "PATCH") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        patchBodies.push({ deviceId: "dev-light", body });
        devicesState = devicesState.map((d) =>
          d.id === "dev-light" ? { ...d, name: body.name, roomName: body.roomName } : d
        );
        return jsonResponse(devicesState[0]);
      }
      if (url.endsWith("/devices/dev-fan") && method === "DELETE") {
        deletedIds.push("dev-fan");
        devicesState = devicesState.filter((d) => d.id !== "dev-fan");
        return new Response(null, { status: 204 });
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/iot");

    expect(await screen.findByText("Desk Lamp")).toBeInTheDocument();
    expect(screen.getByText("Cooling Fan")).toBeInTheDocument();
    // Persisted command history loaded automatically
    expect(await screen.findByText("ACKNOWLEDGED")).toBeInTheDocument();

    // Adjust LIGHT brightness and click Apply
    const slider = screen.getByLabelText("Brightness for Desk Lamp");
    fireEvent.change(slider, { target: { value: "85" } });
    await user.click(screen.getByRole("button", { name: /^apply$/i }));

    // Set FAN speed to 3
    await user.click(screen.getByRole("button", { name: /^speed 3$/i }));

    await waitFor(() => {
      expect(dispatched).toEqual([
        { deviceId: "dev-light", action: "SET_BRIGHTNESS", parameters: { brightness: 85 } },
        { deviceId: "dev-fan", action: "SET_SPEED", parameters: { speed: 3 } },
      ]);
    });

    // Open MQTT modal
    await user.click(screen.getByRole("button", { name: "MQTT info for Desk Lamp" }));
    expect(await screen.findByText(/nova\/tenant-123\/iot\/lamp-01\/command/)).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /^close$/i }));

    // Edit Desk Lamp -> Reading Lamp
    await user.click(screen.getByRole("button", { name: "Edit Desk Lamp" }));
    const editName = screen.getByLabelText("Device name");
    await user.clear(editName);
    await user.type(editName, "Reading Lamp");
    await user.click(screen.getByRole("button", { name: /save changes/i }));
    await waitFor(() => {
      expect(patchBodies).toEqual([
        { deviceId: "dev-light", body: { name: "Reading Lamp", roomName: "Study Room" } },
      ]);
    });

    // Delete Cooling Fan
    await user.click(screen.getByRole("button", { name: "Delete Cooling Fan" }));
    await user.click(screen.getByRole("button", { name: /confirm delete/i }));
    await waitFor(() => {
      expect(deletedIds).toEqual(["dev-fan"]);
    });
  });

  it("filters fleet and events, renames a robot, and unpairs/deletes a robot", async () => {
    const renameBodies: Array<{ robotId: string; name: string }> = [];
    const deletedRobotIds: string[] = [];

    let robotsState = [
      {
        id: "r-001",
        name: "NOVA Physical Robot",
        hardwareUid: "nova-esp32s3-30eda0294c5c",
        firmwareVersion: "0.1.0",
        status: "ONLINE",
        emotionState: "IDLE",
        volume: 60,
        brightness: 75,
        lastSeenAt: "2026-12-14T10:39:00Z",
      },
      {
        id: "r-002",
        name: "NOVA Desk Robot Sim",
        hardwareUid: "nova-sim-001",
        firmwareVersion: "sim-2.0.0",
        status: "OFFLINE",
        emotionState: "IDLE",
        volume: 65,
        brightness: 80,
        lastSeenAt: "2026-12-13T13:33:00Z",
      },
    ];

    const eventsByRobot: Record<string, Array<{ id: string; eventType: string; payload: string; createdAt: string }>> = {
      "r-001": [
        {
          id: "ev-1",
          eventType: "ROBOT_CONNECTED",
          payload: '{"status":"ONLINE"}',
          createdAt: "2026-12-14T10:39:04Z",
        },
        {
          id: "ev-2",
          eventType: "SETTINGS_UPDATED",
          payload: '{"volume":60,"brightness":75}',
          createdAt: "2026-12-14T10:39:10Z",
        },
      ],
      "r-002": [
        {
          id: "ev-3",
          eventType: "ROBOT_DISCONNECTED",
          payload: '{"reason":"heartbeat_timeout","status":"OFFLINE"}',
          createdAt: "2026-12-13T14:00:00Z",
        },
      ],
    };

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "valid-refresh-2",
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
      if (url.endsWith("/robots") && method === "GET") {
        return jsonResponse({ items: robotsState });
      }
      if (url.endsWith("/robots/r-001/events")) {
        return jsonResponse({ items: eventsByRobot["r-001"] });
      }
      if (url.endsWith("/robots/r-002/events")) {
        return jsonResponse({ items: eventsByRobot["r-002"] });
      }
      if (url.endsWith("/robots/r-001") && method === "PATCH") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        renameBodies.push({ robotId: "r-001", name: body.name });
        robotsState = robotsState.map((r) =>
          r.id === "r-001" ? { ...r, name: body.name } : r
        );
        return jsonResponse(robotsState[0]);
      }
      if (url.endsWith("/robots/r-002") && method === "DELETE") {
        deletedRobotIds.push("r-002");
        robotsState = robotsState.filter((r) => r.id !== "r-002");
        return new Response(null, { status: 204 });
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/robots");

    // Fleet counts & initial robots
    expect(await screen.findByText("nova-esp32s3-30eda0294c5c")).toBeInTheDocument();
    expect(screen.getByTestId("fleet-total-count")).toHaveTextContent("2");
    expect(screen.getByTestId("fleet-online-count")).toHaveTextContent("1");
    expect(screen.getByTestId("fleet-offline-count")).toHaveTextContent("1");

    // Event log filter: Settings shows SETTINGS_UPDATED and hides ROBOT_CONNECTED
    expect(await screen.findByText("ROBOT_CONNECTED")).toBeInTheDocument();
    expect(screen.getByText("SETTINGS_UPDATED")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /^settings$/i }));
    expect(screen.queryByText("ROBOT_CONNECTED")).not.toBeInTheDocument();
    expect(screen.getByText("SETTINGS_UPDATED")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /^all$/i }));

    // Rename selected online robot
    await user.click(screen.getByRole("button", { name: /rename robot/i }));
    const renameInput = screen.getByLabelText(/^robot name$/i);
    await user.clear(renameInput);
    await user.type(renameInput, "NOVA Study Bot");
    await user.click(screen.getByRole("button", { name: /save name/i }));

    await waitFor(() => {
      expect(renameBodies).toEqual([{ robotId: "r-001", name: "NOVA Study Bot" }]);
    });
    expect(await screen.findAllByText("NOVA Study Bot")).not.toHaveLength(0);

    // Filter fleet by Offline and delete simulator robot
    await user.click(screen.getByRole("button", { name: /offline \(1\)/i }));
    expect(await screen.findByText("nova-sim-001")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /delete robot/i }));
    await user.click(screen.getByRole("button", { name: /confirm delete/i }));

    await waitFor(() => {
      expect(deletedRobotIds).toEqual(["r-002"]);
    });
    expect(screen.getByTestId("fleet-total-count")).toHaveTextContent("1");
  });
});
