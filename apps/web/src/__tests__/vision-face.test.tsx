import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { beforeAll, describe, expect, it, vi } from "vitest";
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

describe("Computer Vision Gallery & Face Detection/Recognition Monitor", () => {
  beforeAll(() => {
    if (!URL.createObjectURL) {
      URL.createObjectURL = () => "blob:mock-object-url";
    } else {
      vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:mock-object-url");
    }
    if (!URL.revokeObjectURL) {
      URL.revokeObjectURL = () => {};
    }
  });

  it("renders saved gallery images, deletes a capture, enrolls a consented face, and runs face scan", async () => {
    const deletedCaptures: string[] = [];
    const enrolledBodies: unknown[] = [];
    const scanBodies: unknown[] = [];

    let galleryItems = [
      {
        id: "vis-1",
        mode: "describe",
        prompt: "Mô tả trước mặt",
        mimeType: "image/jpeg",
        extractedText: "Bàn học và đèn",
        summary: "Ảnh chụp từ robot thấy bàn học có đèn LED.",
        provider: "gemini",
        model: "gemini-3.5-flash-lite",
        simulated: false,
        latencyMs: 320,
        source: "ROBOT_CAMERA",
        robotId: "r-001",
        hasImage: true,
        imageUrl: "/api/v1/vision/vis-1/image",
        createdAt: "2026-12-14T14:00:00Z",
      },
    ];

    let faceProfiles: Array<{
      id: string;
      name: string;
      roleTag: string | null;
      consentGranted: boolean;
      mimeType: string;
      imageUrl: string;
      createdAt: string;
    }> = [];

    let faceEvents: Array<{
      id: string;
      robotId: string | null;
      source: string;
      faceCount: number;
      recognizedNames: string[];
      detections: Array<{
        x: number;
        y: number;
        w: number;
        h: number;
        score: number;
        matchedProfileId: string | null;
        matchedName: string | null;
        confidence: number | null;
        expression: string | null;
      }>;
      summary: string | null;
      hasImage: boolean;
      imageUrl: string | null;
      provider: string | null;
      createdAt: string;
    }> = [];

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
      if (url.endsWith("/vision/history") && method === "GET") {
        return jsonResponse({ items: galleryItems });
      }
      if (url.endsWith("/image") && method === "GET") {
        const headers = new Headers(init?.headers);
        expect(headers.get("Authorization")).toBe("Bearer jwt-access");
        return new Response(new Uint8Array([137, 80, 78, 71]), {
          status: 200,
          headers: { "Content-Type": "image/png" },
        });
      }
      if (url.endsWith("/vision/vis-1") && method === "DELETE") {
        deletedCaptures.push("vis-1");
        galleryItems = [];
        return new Response(null, { status: 204 });
      }
      if (url.endsWith("/vision/faces") && method === "GET") {
        return jsonResponse({ items: faceProfiles });
      }
      if (url.endsWith("/vision/faces") && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        enrolledBodies.push(body);
        const created = {
          id: "fp-1",
          name: body.name,
          roleTag: body.roleTag ?? null,
          consentGranted: Boolean(body.consentGranted),
          mimeType: body.mimeType,
          imageUrl: "/api/v1/vision/faces/fp-1/image",
          createdAt: "2026-12-14T14:05:00Z",
        };
        faceProfiles = [created];
        return jsonResponse(created, 201);
      }
      if (url.endsWith("/vision/face-monitor/events") && method === "GET") {
        return jsonResponse({ items: faceEvents });
      }
      if (url.endsWith("/vision/face-monitor/scan") && method === "POST") {
        const body = JSON.parse(String(init?.body ?? "{}"));
        scanBodies.push(body);
        const event = {
          id: "fe-1",
          robotId: null,
          source: body.source ?? "WEB_UPLOAD",
          faceCount: 1,
          recognizedNames: ["Hoang"],
          detections: [
            {
              x: 0.25,
              y: 0.2,
              w: 0.4,
              h: 0.5,
              score: 0.96,
              matchedProfileId: "fp-1",
              matchedName: "Hoang",
              confidence: 0.94,
              expression: "HAPPY",
            },
          ],
          summary: "Phát hiện 1 khuôn mặt: nhận diện Hoang (94%).",
          hasImage: true,
          imageUrl: "/api/v1/vision/face-monitor/events/fe-1/image",
          provider: "mock",
          createdAt: "2026-12-14T14:06:00Z",
        };
        faceEvents = [event];
        return jsonResponse(event);
      }
      return jsonResponse({}, 404);
    });

    const user = userEvent.setup();
    renderAuthenticated("/app/vision");

    // 1. Saved Gallery shows robot capture and deletes it
    expect(
      await screen.findByText(/Ảnh chụp từ robot thấy bàn học có đèn LED/i)
    ).toBeInTheDocument();
    expect(screen.getByText("ROBOT_CAMERA")).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: "Delete capture vis-1" }));
    await waitFor(() => {
      expect(deletedCaptures).toEqual(["vis-1"]);
    });

    // 2. Switch to Face Detection & Recognition tab
    await user.click(
      screen.getByRole("tab", { name: /Face Detection & Recognition/i })
    );

    const enrollBtn = screen.getByRole("button", { name: /Enroll Face Profile/i });
    expect(enrollBtn).toBeDisabled();

    await user.type(screen.getByLabelText("Face profile name"), "Hoang");
    await user.type(screen.getByLabelText("Face profile role"), "Owner");

    const sampleFile = new File(["pngbytes"], "portrait.png", {
      type: "image/png",
    });
    const enrollUpload = screen.getByLabelText("Upload portrait for face enrollment");
    fireEvent.change(enrollUpload, { target: { files: [sampleFile] } });

    await user.click(screen.getByLabelText("Confirm biometric face consent"));
    await waitFor(() => {
      expect(enrollBtn).toBeEnabled();
    });
    await user.click(enrollBtn);

    await waitFor(() => {
      expect(enrolledBodies).toHaveLength(1);
    });
    expect(await screen.findByText("Hoang")).toBeInTheDocument();

    // 3. Upload snapshot & run Face Scan -> displays bounding box overlay & recognized badge
    const scanUpload = screen.getByLabelText("Upload snapshot for face scan");
    fireEvent.change(scanUpload, { target: { files: [sampleFile] } });

    const scanBtn = screen.getByRole("button", { name: /Scan Now/i });
    await waitFor(() => {
      expect(scanBtn).toBeEnabled();
    });
    await user.click(scanBtn);

    await waitFor(() => {
      expect(scanBodies).toHaveLength(1);
    });
    expect(
      await screen.findByLabelText("Face detection bounding boxes")
    ).toBeInTheDocument();
    expect(
      await screen.findAllByText(/Phát hiện 1 khuôn mặt: nhận diện Hoang/i)
    ).toHaveLength(2);
  });
});
