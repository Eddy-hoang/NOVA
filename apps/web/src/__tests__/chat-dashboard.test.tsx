import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AppRoutes } from "@/App";
import { NovaFace } from "@/components/NovaFace";
import { ToastProvider } from "@/components/ui/Toaster";
import { AuthProvider } from "@/lib/auth";
import { ThemeProvider } from "@/lib/theme";
import { ALL_ROBOT_EMOTIONS } from "@/lib/types";
import { encodeWav16kMono, uint8ArrayToBase64 } from "@/lib/wavRecorder";

function jsonResponse(
  body: unknown,
  status = 200,
  contentType = "application/json"
) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": contentType },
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

describe("Dashboard, AI Chat Tool Badges, RFC 9457 & WAV Recorder", () => {
  it("renders real backend counts and honest upcoming Phase 7/8/9 cards on Dashboard", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "refresh-2",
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
      if (url.endsWith("/robots")) {
        return jsonResponse({
          items: [
            {
              id: "r1",
              name: "NOVA One",
              hardwareUid: "uid-1",
              firmwareVersion: "0.4.0",
              status: "ONLINE",
              emotionState: "HAPPY",
              volume: 70,
              brightness: 80,
              lastSeenAt: "2026-12-11T00:10:00Z",
            },
            {
              id: "r2",
              name: "NOVA Two",
              hardwareUid: "uid-2",
              firmwareVersion: "0.4.0",
              status: "OFFLINE",
              emotionState: "SLEEPING",
              volume: 50,
              brightness: 60,
              lastSeenAt: "2026-12-10T22:00:00Z",
            },
          ],
        });
      }
      if (url.includes("/devices")) {
        return jsonResponse({
          items: [
            {
              id: "d1",
              deviceCode: "lamp-01",
              name: "Desk Lamp",
              deviceType: "LIGHT",
              connectivityStatus: "ONLINE",
              currentState: { power: "ON" },
            },
          ],
          page: 0,
          size: 50,
          totalElements: 1,
          totalPages: 1,
        });
      }
      if (url.endsWith("/conversations")) {
        return jsonResponse({
          items: [
            {
              id: "c1",
              title: "Evening Study Check",
              createdAt: "2026-12-11T00:05:00Z",
              updatedAt: "2026-12-11T00:08:00Z",
            },
          ],
        });
      }
      return jsonResponse({}, 404);
    });

    renderAuthenticated("/app");

    expect(await screen.findByTestId("stat-robots-total")).toHaveTextContent(
      "2"
    );
    expect(screen.getByText(/1 online · 1 offline/i)).toBeInTheDocument();
    expect(screen.getByTestId("stat-devices-total")).toHaveTextContent("1");
    expect(screen.getByTestId("stat-conversations-total")).toHaveTextContent(
      "1"
    );
    expect(screen.getByText("Evening Study Check")).toBeInTheDocument();
    expect(screen.getByText(/Phase 7 · Upcoming/i)).toBeInTheDocument();
    expect(screen.getByText(/Phase 8 · Upcoming/i)).toBeInTheDocument();
    expect(screen.getByText(/Phase 9 · Upcoming/i)).toBeInTheDocument();
  });

  it("handles multi-turn chat, displays distinct tool execution badges, and shows RFC 9457 errors", async () => {
    const messagesStore = [
      {
        id: "m0",
        role: "assistant",
        content: "Xin chào! Tôi có thể giúp gì cho bạn?",
        createdAt: "2026-12-11T00:01:00Z",
      },
    ];
    let sendCount = 0;

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "refresh-2",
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
      if (url.endsWith("/conversations") && method === "GET") {
        return jsonResponse({
          items: [
            {
              id: "conv-1",
              title: "Smart Desk",
              createdAt: "2026-12-11T00:00:00Z",
              updatedAt: "2026-12-11T00:01:00Z",
            },
          ],
        });
      }
      if (url.endsWith("/conversations/conv-1/messages") && method === "GET") {
        return jsonResponse({ items: [...messagesStore] });
      }
      if (url.endsWith("/conversations/conv-1/messages") && method === "POST") {
        sendCount += 1;
        const headers = new Headers(init?.headers);
        expect(headers.get("X-Idempotency-Key")).toBeTruthy();

        if (sendCount === 1) {
          const body = JSON.parse(String(init?.body ?? "{}"));
          messagesStore.push({
            id: "m1-user",
            role: "user",
            content: body.content,
            createdAt: "2026-12-11T00:02:00Z",
          });
          messagesStore.push({
            id: "m1-assistant",
            role: "assistant",
            content:
              "Đã gửi lệnh bật đèn bàn và từ chối thiết bị ngoài phạm vi.",
            createdAt: "2026-12-11T00:02:01Z",
          });
          return jsonResponse({
            messageId: "m1-assistant",
            conversationId: "conv-1",
            assistantReply:
              "Đã gửi lệnh bật đèn bàn và từ chối thiết bị ngoài phạm vi.",
            executedTools: [
              {
                toolName: "iot.set_power",
                outcome: "TIMEOUT",
                detail: "Command status: PENDING_ACK",
              },
              {
                toolName: "iot.delete_all",
                outcome: "DENIED",
                detail: "Tool is not in Java backend allowlist.",
              },
            ],
            provider: "mock",
            simulated: true,
            createdAt: "2026-12-11T00:02:01Z",
          });
        }

        // Second send fails with RFC 9457 Problem Details
        return jsonResponse(
          {
            type: "https://nova.aiot.local/problems/service-unavailable",
            title: "AI Engine Unavailable",
            status: 503,
            detail: "Python FastAPI orchestrator timed out.",
            errorCode: "AI_ENGINE_UNREACHABLE",
            requestId: "req-ai-503",
          },
          503,
          "application/problem+json"
        );
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/chat");

    expect(
      await screen.findByText(/Xin chào! Tôi có thể giúp gì cho bạn/i)
    ).toBeInTheDocument();

    const input = screen.getByLabelText(/chat message input/i);
    await user.type(input, "Bật đèn bàn giúp mình");
    await user.click(screen.getByRole("button", { name: /^send$/i }));

    expect(
      await screen.findByTestId("executed-tools-list")
    ).toBeInTheDocument();
    expect(screen.getByText("TIMEOUT (UNCONFIRMED)")).toBeInTheDocument();
    expect(screen.getByText("DENIED")).toBeInTheDocument();
    expect(screen.getByText("Simulated")).toBeInTheDocument();

    // Trigger RFC 9457 error on second turn
    await user.type(input, "Thử lại khi AI lỗi");
    await user.click(screen.getByRole("button", { name: /^send$/i }));

    await waitFor(() => {
      const alert = screen.getByRole("alert");
      expect(alert).toHaveTextContent("AI Engine Unavailable");
      expect(alert).toHaveTextContent("AI_ENGINE_UNREACHABLE");
      expect(alert).toHaveTextContent("req-ai-503");
    });
  });

  it("encodes a valid 44-byte RIFF/WAVE 16kHz mono 16-bit PCM header", () => {
    // 0.1s of 48 kHz sine wave -> should downsample to 1600 samples @ 16 kHz = 3200 PCM bytes + 44 header
    const sourceRate = 48000;
    const sourceLen = 4800;
    const pcm = new Float32Array(sourceLen);
    for (let i = 0; i < sourceLen; i++) {
      pcm[i] = Math.sin((2 * Math.PI * 440 * i) / sourceRate) * 0.5;
    }

    const wav = encodeWav16kMono(pcm, sourceRate);
    expect(wav.byteLength).toBe(44 + 1600 * 2);

    const view = new DataView(wav.buffer, wav.byteOffset, wav.byteLength);
    const ascii = (offset: number, len: number) =>
      String.fromCharCode(...wav.slice(offset, offset + len));

    expect(ascii(0, 4)).toBe("RIFF");
    expect(view.getUint32(4, true)).toBe(36 + 3200);
    expect(ascii(8, 4)).toBe("WAVE");
    expect(ascii(12, 4)).toBe("fmt ");
    expect(view.getUint32(16, true)).toBe(16); // PCM subchunk size
    expect(view.getUint16(20, true)).toBe(1); // PCM format
    expect(view.getUint16(22, true)).toBe(1); // mono
    expect(view.getUint32(24, true)).toBe(16000); // 16 kHz
    expect(view.getUint32(28, true)).toBe(32000); // byteRate
    expect(view.getUint16(32, true)).toBe(2); // blockAlign
    expect(view.getUint16(34, true)).toBe(16); // bitsPerSample
    expect(ascii(36, 4)).toBe("data");
    expect(view.getUint32(40, true)).toBe(3200);

    const b64 = uint8ArrayToBase64(wav);
    expect(b64.startsWith("UklGR")).toBe(true); // Base64 for "RIFF"
  });

  it("renders all 9 NOVA robot expressions with privacy indicators", () => {
    for (const emotion of ALL_ROBOT_EMOTIONS) {
      const { unmount } = render(
        <NovaFace emotion={emotion} micActive camActive />
      );
      const svg = screen.getByRole("img", {
        name: new RegExp(`NOVA robot expression: ${emotion}`, "i"),
      });
      expect(svg).toHaveAttribute("data-emotion", emotion);
      expect(screen.getByText("MIC")).toBeInTheDocument();
      expect(screen.getByText("CAM")).toBeInTheDocument();
      unmount();
    }
  });

  it("provides scrollable chat and session containers, session search, quick prompt chips, and deletes a conversation", async () => {
    const sentPrompts: string[] = [];
    const deletedConversationIds: string[] = [];
    let conversationsStore = [
      {
        id: "conv-1",
        title: "NOVA Physical Robot",
        createdAt: "2026-12-14T10:00:00Z",
        updatedAt: "2026-12-14T10:01:00Z",
      },
      {
        id: "conv-2",
        title: "Pomodoro Focus",
        createdAt: "2026-12-14T09:00:00Z",
        updatedAt: "2026-12-14T09:10:00Z",
      },
    ];
    const messagesStore = [
      {
        id: "m0",
        role: "assistant",
        content: "Xin chào! Bạn cần giúp gì?",
        createdAt: "2026-12-14T10:00:00Z",
      },
    ];

    vi.spyOn(globalThis, "fetch").mockImplementation(async (input, init) => {
      const url = typeof input === "string" ? input : input.toString();
      const method = init?.method ?? "GET";

      if (url.endsWith("/auth/refresh")) {
        return jsonResponse({
          accessToken: "jwt-access",
          refreshToken: "refresh-2",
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
      if (url.endsWith("/conversations") && method === "GET") {
        return jsonResponse({ items: conversationsStore });
      }
      if (url.endsWith("/conversations/conv-2") && method === "DELETE") {
        deletedConversationIds.push("conv-2");
        conversationsStore = conversationsStore.filter((c) => c.id !== "conv-2");
        return new Response(null, { status: 204 });
      }
      if (url.endsWith("/conversations/conv-1/messages") && method === "GET") {
        return jsonResponse({ items: [...messagesStore] });
      }
      if (url.endsWith("/conversations/conv-1/messages") && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        sentPrompts.push(body.content);
        messagesStore.push({
          id: "m1-user",
          role: "user",
          content: body.content,
          createdAt: "2026-12-14T10:02:00Z",
        });
        messagesStore.push({
          id: "m1-assistant",
          role: "assistant",
          content: "Đã bắt đầu phiên Pomodoro 25 phút.",
          createdAt: "2026-12-14T10:02:01Z",
        });
        return jsonResponse({
          messageId: "m1-assistant",
          conversationId: "conv-1",
          assistantReply: "Đã bắt đầu phiên Pomodoro 25 phút.",
          executedTools: [],
          provider: "gemini",
          simulated: false,
          createdAt: "2026-12-14T10:02:01Z",
        });
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/chat");

    const chatScroll = await screen.findByTestId("chat-messages-scroll");
    expect(chatScroll.className).toContain("overflow-y-auto");
    const sessionsScroll = screen.getByTestId("conversations-scroll");
    expect(sessionsScroll.className).toContain("overflow-y-auto");

    // Search sessions filters out non-matching session in sidebar list
    const searchInput = await screen.findByLabelText("Search conversations");
    await user.type(searchInput, "Pomodoro");
    expect(within(sessionsScroll).getByText("Pomodoro Focus")).toBeInTheDocument();
    expect(
      within(sessionsScroll).queryByText("NOVA Physical Robot")
    ).not.toBeInTheDocument();

    // Quick prompt chip sends message directly
    await user.click(
      screen.getByRole("button", { name: "Bắt đầu Pomodoro 25 phút" })
    );
    await waitFor(() => {
      expect(sentPrompts).toEqual(["Bắt đầu Pomodoro 25 phút"]);
    });

    // Delete "Pomodoro Focus" conversation
    await user.click(
      screen.getByRole("button", { name: "Delete conversation Pomodoro Focus" })
    );
    await user.click(screen.getByRole("button", { name: /confirm delete/i }));
    await waitFor(() => {
      expect(deletedConversationIds).toEqual(["conv-2"]);
    });
    await waitFor(() => {
      expect(
        within(sessionsScroll).queryByText("Pomodoro Focus")
      ).not.toBeInTheDocument();
    });
  });
});
