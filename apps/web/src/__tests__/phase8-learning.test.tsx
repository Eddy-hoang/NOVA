import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  flashcardsApi,
  knowledgeApi,
  learningAnalyticsApi,
  memoryApi,
  quizzesApi,
} from "@/api/learningApi";
import { ToastProvider } from "@/components/ui/Toaster";
import { KnowledgePage } from "@/pages/KnowledgePage";
import { LearningHubPage } from "@/pages/LearningHubPage";

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function renderWithProviders(ui: React.ReactElement) {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={qc}>
      <ToastProvider>{ui}</ToastProvider>
    </QueryClientProvider>
  );
}

describe("Phase 8 Learning, Knowledge, Memory & Vision APIs and UI", () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("queries RAG knowledge endpoint and returns grounded citations", async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse({
        answer: "GPIO1 is INMP441 WS.",
        grounded: true,
        citations: [
          {
            chunkId: "c1",
            documentId: "d1",
            title: "ESP32 Notes",
            chunkIndex: 0,
            excerpt: "INMP441 WS uses GPIO1",
            score: 0.94,
          },
        ],
        provider: "mock",
        model: "mock-rag",
        simulated: true,
      })
    );

    const res = await knowledgeApi.query({ query: "Which pin is INMP441 WS?" });
    expect(res.grounded).toBe(true);
    expect(res.citations).toHaveLength(1);
    expect(res.citations[0].title).toBe("ESP32 Notes");
  });

  it("posts memory with explicit consentGranted flag", async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse(
        {
          id: "m1",
          category: "PREFERENCE",
          content: "Use Vietnamese explanations",
          consentGranted: true,
          consentedAt: "2026-12-11T00:00:00Z",
          createdAt: "2026-12-11T00:00:00Z",
          updatedAt: "2026-12-11T00:00:00Z",
        },
        201
      )
    );

    const item = await memoryApi.create({
      category: "PREFERENCE",
      content: "Use Vietnamese explanations",
      consentGranted: true,
    });
    expect(item.consentGranted).toBe(true);
  });

  it("submits quiz answers and fetches flashcards & analytics", async () => {
    fetchMock
      .mockResolvedValueOnce(
        jsonResponse({
          id: "att-1",
          quizId: "q-1",
          score: 2,
          totalQuestions: 2,
          accuracyPct: 100,
          results: [],
          submittedAt: "2026-12-11T00:00:00Z",
        })
      )
      .mockResolvedValueOnce(jsonResponse({ items: [] }))
      .mockResolvedValueOnce(
        jsonResponse({
          totalDocuments: 3,
          totalIndexedChunks: 12,
          totalMemoryItems: 2,
          totalQuizzes: 1,
          totalQuizAttempts: 1,
          averageQuizScorePct: 100,
          totalFlashcardDecks: 1,
          totalFlashcards: 5,
          totalFlashcardReviews: 4,
          totalTutorSessions: 2,
          totalPomodoroSessions: 3,
          completedPomodoroSessions: 2,
          totalFocusMinutes: 50,
        })
      );

    const attempt = await quizzesApi.submit("q-1", [0, 1]);
    expect(attempt.accuracyPct).toBe(100);
    const decks = await flashcardsApi.listDecks();
    expect(decks.items).toEqual([]);
    const stats = await learningAnalyticsApi.get();
    expect(stats.totalIndexedChunks).toBe(12);
  });

  it("renders KnowledgePage documents and grounded RAG citation results", async () => {
    fetchMock.mockImplementation((input) => {
      const url = String(input);
      if (url.endsWith("/knowledge/documents")) {
        return Promise.resolve(
          jsonResponse({
            items: [
              {
                id: "doc-1",
                title: "NOVA Hardware Guide",
                sourceType: "TEXT",
                contentSizeBytes: 512,
                chunkCount: 2,
                status: "INDEXED",
                createdAt: "2026-12-11T00:00:00Z",
                updatedAt: "2026-12-11T00:00:00Z",
              },
            ],
          })
        );
      }
      if (url.endsWith("/memory")) {
        return Promise.resolve(jsonResponse({ items: [] }));
      }
      if (url.endsWith("/vision/history")) {
        return Promise.resolve(jsonResponse({ items: [] }));
      }
      if (url.endsWith("/knowledge/query")) {
        return Promise.resolve(
          jsonResponse({
            answer: "NOVA uses ESP32-S3-WROOM-1.",
            grounded: true,
            citations: [
              {
                chunkId: "ch-1",
                documentId: "doc-1",
                title: "NOVA Hardware Guide",
                chunkIndex: 0,
                excerpt: "ESP32-S3-WROOM-1-N16R8-CAM",
                score: 0.91,
              },
            ],
            provider: "mock",
            model: "mock-rag",
            simulated: true,
          })
        );
      }
      return Promise.resolve(jsonResponse({ items: [] }));
    });

    renderWithProviders(<KnowledgePage />);
    expect(await screen.findByText("NOVA Hardware Guide")).toBeInTheDocument();

    const user = userEvent.setup();
    await user.type(
      screen.getByPlaceholderText(/Ask a question about your uploaded notes/i),
      "What MCU does NOVA use?"
    );
    await user.click(screen.getByRole("button", { name: /^Ask$/i }));

    await waitFor(() => {
      expect(screen.getByTestId("rag-answer-panel")).toHaveTextContent(
        "NOVA uses ESP32-S3-WROOM-1."
      );
      expect(screen.getByTestId("rag-answer-panel")).toHaveTextContent(
        "Citations (1)"
      );
    });
  });

  it("renders LearningHubPage real database analytics cards", async () => {
    fetchMock.mockImplementation((input) => {
      const url = String(input);
      if (url.endsWith("/learning/analytics")) {
        return Promise.resolve(
          jsonResponse({
            totalDocuments: 4,
            totalIndexedChunks: 18,
            totalMemoryItems: 3,
            totalQuizzes: 2,
            totalQuizAttempts: 3,
            averageQuizScorePct: 87.5,
            totalFlashcardDecks: 2,
            totalFlashcards: 10,
            totalFlashcardReviews: 7,
            totalTutorSessions: 3,
            totalPomodoroSessions: 5,
            completedPomodoroSessions: 4,
            totalFocusMinutes: 100,
          })
        );
      }
      return Promise.resolve(jsonResponse({ items: [] }));
    });

    renderWithProviders(<LearningHubPage />);
    const grid = await screen.findByTestId("learning-analytics-grid");
    await waitFor(() => {
      expect(grid).toHaveTextContent("4 docs");
      expect(grid).toHaveTextContent("87.5%");
      expect(grid).toHaveTextContent("10 cards");
      expect(grid).toHaveTextContent("100 min");
    });
  });
});
