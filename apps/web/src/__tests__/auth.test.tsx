import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { AppRoutes } from "@/App";
import { ToastProvider } from "@/components/ui/Toaster";
import { AuthProvider } from "@/lib/auth";
import { ThemeProvider } from "@/lib/theme";

function jsonResponse(body: unknown, status = 200, contentType = "application/json") {
  return new Response(status === 204 ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": contentType },
  });
}

function renderAt(initialPath: string) {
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
              initialEntries={[initialPath]}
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

describe("Authentication & Protected Routes", () => {
  it("redirects unauthenticated visits to /app straight to /login", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      jsonResponse({ status: "UP", service: "nova-backend", timestamp: "2026-12-11T00:00:00Z" })
    );

    renderAt("/app");

    expect(
      await screen.findByRole("heading", { name: /sign in to nova studio/i })
    ).toBeInTheDocument();
  });

  it("validates registration inputs with Zod before calling backend", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch");
    const user = userEvent.setup();

    renderAt("/register");

    await user.type(screen.getByLabelText(/display name/i), "A");
    await user.type(screen.getByLabelText(/^email$/i), "bad-email");
    await user.type(screen.getByLabelText(/^password$/i), "short");
    await user.click(screen.getByRole("button", { name: /create workspace/i }));

    expect(
      await screen.findByText(/display name must be at least 2 characters/i)
    ).toBeInTheDocument();
    expect(
      screen.getByText(/please enter a valid email address/i)
    ).toBeInTheDocument();
    expect(
      screen.getByText(/password must be at least 10 characters/i)
    ).toBeInTheDocument();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it("displays RFC 9457 Problem Details on failed login", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValueOnce(
      jsonResponse(
        {
          type: "https://nova.aiot.local/problems/unauthorized",
          title: "Invalid Credentials",
          status: 401,
          detail: "Email or password is incorrect.",
          errorCode: "AUTH_INVALID_CREDENTIALS",
          requestId: "req-401-abc",
        },
        401,
        "application/problem+json"
      )
    );

    const user = userEvent.setup();
    renderAt("/login");

    await user.type(screen.getByLabelText(/^email$/i), "user@nova.local");
    await user.type(screen.getByLabelText(/^password$/i), "WrongPass123!");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("Invalid Credentials");
    expect(alert).toHaveTextContent("AUTH_INVALID_CREDENTIALS");
    expect(alert).toHaveTextContent("req-401-abc");
  });

  it("logs in, loads dashboard, and signs out revoking refresh token", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.endsWith("/auth/login")) {
        return jsonResponse({
          accessToken: "jwt-access-123",
          refreshToken: "refresh-token-xyz",
          tokenType: "Bearer",
          expiresInSeconds: 900,
        });
      }
      if (url.endsWith("/users/me")) {
        return jsonResponse({
          id: "00000000-0000-0000-0000-000000000001",
          tenantId: "00000000-0000-0000-0000-000000000010",
          email: "eddy@nova.local",
          displayName: "Eddy Hoang",
          roles: ["ROLE_USER"],
        });
      }
      if (url.endsWith("/robots")) {
        return jsonResponse({ items: [] });
      }
      if (url.includes("/devices")) {
        return jsonResponse({
          items: [],
          page: 0,
          size: 50,
          totalElements: 0,
          totalPages: 0,
        });
      }
      if (url.endsWith("/conversations")) {
        return jsonResponse({ items: [] });
      }
      if (url.endsWith("/auth/logout")) {
        return jsonResponse(null, 204);
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAt("/login");

    await user.type(screen.getByLabelText(/^email$/i), "eddy@nova.local");
    await user.type(screen.getByLabelText(/^password$/i), "SecurePass123!");
    await user.click(screen.getByRole("button", { name: /sign in/i }));

    expect(
      await screen.findByRole("heading", { name: /welcome back, eddy hoang/i })
    ).toBeInTheDocument();
    expect(window.sessionStorage.getItem("nova.studio.refreshToken")).toBe(
      "refresh-token-xyz"
    );

    const signOutButtons = screen.getAllByRole("button", { name: /sign out/i });
    await user.click(signOutButtons[0]);

    expect(
      await screen.findByRole("heading", { name: /sign in to nova studio/i })
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(window.sessionStorage.getItem("nova.studio.refreshToken")).toBeNull();
    });
    expect(
      fetchSpy.mock.calls.some(([url]) => String(url).endsWith("/auth/logout"))
    ).toBe(true);
  });

  it("registers a new workspace and redirects to /app", async () => {
    vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
      const url = typeof input === "string" ? input : input.toString();
      if (url.endsWith("/auth/register")) {
        return jsonResponse(
          {
            accessToken: "jwt-reg-1",
            refreshToken: "refresh-reg-1",
            tokenType: "Bearer",
            expiresInSeconds: 900,
          },
          201
        );
      }
      if (url.endsWith("/users/me")) {
        return jsonResponse({
          id: "00000000-0000-0000-0000-000000000002",
          tenantId: "00000000-0000-0000-0000-000000000020",
          email: "newuser@nova.local",
          displayName: "Minh Tran",
          roles: ["ROLE_USER"],
        });
      }
      if (url.endsWith("/robots")) return jsonResponse({ items: [] });
      if (url.includes("/devices")) {
        return jsonResponse({
          items: [],
          page: 0,
          size: 50,
          totalElements: 0,
          totalPages: 0,
        });
      }
      if (url.endsWith("/conversations")) return jsonResponse({ items: [] });
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAt("/register");

    await user.type(screen.getByLabelText(/display name/i), "Minh Tran");
    await user.type(screen.getByLabelText(/^email$/i), "newuser@nova.local");
    await user.type(screen.getByLabelText(/^password$/i), "StrongPass123!");
    await user.click(screen.getByRole("button", { name: /create workspace/i }));

    expect(
      await screen.findByRole("heading", { name: /welcome back, minh tran/i })
    ).toBeInTheDocument();
  });
});
