import { apiRequest } from "@/lib/api";

export interface RagCitation {
  chunkId: string;
  documentId: string;
  title: string;
  chunkIndex: number;
  excerpt: string;
  score: number;
}

export interface KnowledgeDocumentDto {
  id: string;
  title: string;
  sourceType: string;
  contentSizeBytes: number;
  chunkCount: number;
  status: string;
  createdAt: string;
  updatedAt: string;
}

export interface KnowledgeQueryResponse {
  answer: string;
  grounded: boolean;
  citations: RagCitation[];
  provider: string;
  model: string;
  simulated: boolean;
}

export interface MemoryItemDto {
  id: string;
  category: string;
  content: string;
  consentGranted: boolean;
  consentedAt: string;
  createdAt: string;
  updatedAt: string;
}

export type VisionMode = "OCR" | "STUDY_ASSIST" | "DESCRIBE";

export interface VisionAnalysisDto {
  id: string;
  mode: VisionMode;
  prompt: string | null;
  mimeType: string;
  extractedText: string;
  summary: string;
  provider: string;
  model: string;
  simulated: boolean | null;
  latencyMs: number | null;
  createdAt: string;
}

export interface TutorMessageDto {
  role: string;
  content: string;
  timestamp: string;
}

export interface TutorSessionDto {
  id: string;
  topic: string;
  level: string;
  messages: TutorMessageDto[];
  createdAt: string;
  updatedAt: string;
}

export interface TutorAskResponse {
  session: TutorSessionDto;
  reply: string;
  keyConcepts: string[];
  followUpQuestions: string[];
  citations: RagCitation[];
  provider: string;
  model: string;
  simulated: boolean;
}

export interface QuizQuestionDto {
  index: number;
  question: string;
  options: string[];
}

export interface QuizDto {
  id: string;
  title: string;
  topic: string;
  difficulty: string;
  questions: QuizQuestionDto[];
  createdAt: string;
}

export interface QuizQuestionResultDto {
  index: number;
  question: string;
  selectedIndex: number;
  correctIndex: number;
  correct: boolean;
  explanation: string;
}

export interface QuizAttemptDto {
  id: string;
  quizId: string;
  score: number;
  totalQuestions: number;
  accuracyPct: number;
  results: QuizQuestionResultDto[];
  submittedAt: string;
}

export interface FlashcardDto {
  id: string;
  deckId: string;
  front: string;
  back: string;
  hint: string | null;
  reviewCount: number;
  easeFactor: number;
  intervalDays: number;
  nextReviewAt: string;
  lastReviewedAt: string | null;
  createdAt: string;
}

export interface FlashcardDeckDto {
  id: string;
  title: string;
  topic: string;
  cards: FlashcardDto[];
  createdAt: string;
  updatedAt: string;
}

export interface LearningAnalyticsDto {
  totalDocuments: number;
  totalIndexedChunks: number;
  totalMemoryItems: number;
  totalQuizzes: number;
  totalQuizAttempts: number;
  averageQuizScorePct: number;
  totalFlashcardDecks: number;
  totalFlashcards: number;
  totalFlashcardReviews: number;
  totalTutorSessions: number;
  totalPomodoroSessions: number;
  completedPomodoroSessions: number;
  totalFocusMinutes: number;
}

export const knowledgeApi = {
  listDocuments: () =>
    apiRequest<{ items: KnowledgeDocumentDto[] }>("/knowledge/documents"),
  createDocument: (payload: {
    title: string;
    content: string;
    sourceType?: string;
  }) =>
    apiRequest<KnowledgeDocumentDto>("/knowledge/documents", {
      method: "POST",
      body: payload,
    }),
  deleteDocument: (documentId: string) =>
    apiRequest<void>(`/knowledge/documents/${documentId}`, {
      method: "DELETE",
    }),
  query: (payload: { query: string; topK?: number; documentIds?: string[] }) =>
    apiRequest<KnowledgeQueryResponse>("/knowledge/query", {
      method: "POST",
      body: payload,
    }),
};

export const memoryApi = {
  list: () => apiRequest<{ items: MemoryItemDto[] }>("/memory"),
  create: (payload: {
    category: string;
    content: string;
    consentGranted: boolean;
  }) =>
    apiRequest<MemoryItemDto>("/memory", {
      method: "POST",
      body: payload,
    }),
  remove: (memoryId: string) =>
    apiRequest<void>(`/memory/${memoryId}`, { method: "DELETE" }),
};

export const visionApi = {
  history: () => apiRequest<{ items: VisionAnalysisDto[] }>("/vision/history"),
  analyze: (payload: {
    mode: VisionMode;
    prompt?: string;
    imageBase64: string;
    mimeType: string;
  }) =>
    apiRequest<VisionAnalysisDto>("/vision/analyze", {
      method: "POST",
      body: payload,
    }),
};

export const tutorApi = {
  listSessions: () =>
    apiRequest<{ items: TutorSessionDto[] }>("/learning/tutor/sessions"),
  ask: (payload: {
    sessionId?: string;
    topic: string;
    question: string;
    level?: "BEGINNER" | "INTERMEDIATE" | "ADVANCED";
    useRag?: boolean;
  }) =>
    apiRequest<TutorAskResponse>("/learning/tutor/ask", {
      method: "POST",
      body: payload,
    }),
};

export const quizzesApi = {
  list: () => apiRequest<{ items: QuizDto[] }>("/learning/quizzes"),
  generate: (payload: {
    topic: string;
    difficulty?: "EASY" | "MEDIUM" | "HARD";
    questionCount?: number;
    sourceText?: string;
    useRag?: boolean;
  }) =>
    apiRequest<QuizDto>("/learning/quizzes/generate", {
      method: "POST",
      body: payload,
    }),
  submit: (quizId: string, answers: number[]) =>
    apiRequest<QuizAttemptDto>(`/learning/quizzes/${quizId}/submit`, {
      method: "POST",
      body: { answers },
    }),
};

export const flashcardsApi = {
  listDecks: () =>
    apiRequest<{ items: FlashcardDeckDto[] }>("/learning/flashcards/decks"),
  generateDeck: (payload: {
    topic: string;
    cardCount?: number;
    sourceText?: string;
    useRag?: boolean;
  }) =>
    apiRequest<FlashcardDeckDto>("/learning/flashcards/decks/generate", {
      method: "POST",
      body: payload,
    }),
  reviewCard: (cardId: string, quality: number) =>
    apiRequest<FlashcardDto>(`/learning/flashcards/${cardId}/review`, {
      method: "POST",
      body: { quality },
    }),
  deleteDeck: (deckId: string) =>
    apiRequest<void>(`/learning/flashcards/decks/${deckId}`, {
      method: "DELETE",
    }),
};

export const learningAnalyticsApi = {
  get: () => apiRequest<LearningAnalyticsDto>("/learning/analytics"),
};
