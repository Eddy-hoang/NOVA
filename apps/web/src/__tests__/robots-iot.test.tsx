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
});
