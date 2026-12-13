import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { otaApi } from "@/api/otaApi";
import { ToastProvider } from "@/components/ui/Toaster";
import { RealtimeProvider } from "@/lib/ws";
import { AuthProvider } from "@/lib/auth";
import { DigitalTwinPage } from "@/pages/DigitalTwinPage";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

describe("Phase 9 Digital Twin & Safe OTA UI", () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("lists staged OTA releases", async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse({
        items: [
          {
            id: "rel-1",
            version: "0.2.0",
            channel: "STABLE",
            sha256: "a".repeat(64),
            binarySizeBytes: 987696,
            downloadUrl: "https://ota.nova.local/0.2.0.bin",
            releaseNotes: "Test",
            rollbackAllowed: true,
            status: "STAGED",
            createdAt: "2026-12-11T00:00:00Z",
            updatedAt: "2026-12-11T00:00:00Z",
          },
        ],
      })
    );

    const list = await otaApi.listReleases();
    expect(list.items).toHaveLength(1);
    expect(list.items[0].version).toBe("0.2.0");
  });

  it("renders DigitalTwinPage with expression switcher and OTA manifest list", async () => {
    fetchMock.mockImplementation((input) => {
      const url = String(input);
      if (url.endsWith("/robots")) {
        return Promise.resolve(
          jsonResponse({
            items: [
              {
                id: "r1",
                name: "NOVA Desk 01",
                status: "ONLINE",
                emotionState: "EXECUTING",
              },
            ],
          })
        );
      }
      if (url.endsWith("/ota/releases")) {
        return Promise.resolve(
          jsonResponse({
            items: [
              {
                id: "rel-1",
                version: "0.2.0",
                channel: "STABLE",
                sha256: "38eb5693dfb8b1422984ba616c8d9ee3097c18d313e5db4129f23386c8011867",
                binarySizeBytes: 987696,
                downloadUrl: "https://ota.nova.local/0.2.0.bin",
                releaseNotes: "Pre-flash manifest",
                rollbackAllowed: true,
                status: "STAGED",
                createdAt: "2026-12-11T00:00:00Z",
                updatedAt: "2026-12-11T00:00:00Z",
              },
            ],
          })
        );
      }
      return Promise.resolve(jsonResponse({ items: [] }));
    });

    const qc = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    render(
      <QueryClientProvider client={qc}>
        <ToastProvider>
          <AuthProvider>
            <RealtimeProvider>
              <DigitalTwinPage />
            </RealtimeProvider>
          </AuthProvider>
        </ToastProvider>
      </QueryClientProvider>
    );

    expect(await screen.findByTestId("digital-twin-viewport")).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByTestId("ota-release-list")).toHaveTextContent("v0.2.0");
    });

    expect(await screen.findByText("HAPPY", { selector: "strong" })).toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(screen.getByRole("button", { name: "THINKING" }));
    expect(screen.getByText("THINKING", { selector: "strong" })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /Sync with Robot State/ }));
    expect(screen.getByText("HAPPY", { selector: "strong" })).toBeInTheDocument();
    qc.setQueryData(["robots"], {
      items: [{ id: "r1", name: "NOVA Desk 01", status: "OFFLINE", emotionState: "EXECUTING" }],
    });
    expect(await screen.findByText("SAD", { selector: "strong" })).toBeInTheDocument();
  });
});
