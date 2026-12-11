import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  BarChart3,
  CheckCircle2,
  GraduationCap,
  Layers,
  ListChecks,
  Trash2,
} from "lucide-react";
import {
  flashcardsApi,
  learningAnalyticsApi,
  quizzesApi,
  tutorApi,
  type QuizAttemptDto,
  type QuizDto,
  type TutorAskResponse,
} from "@/api/learningApi";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { Input } from "@/components/ui/Input";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/Tabs";
import { useToast } from "@/components/ui/Toaster";

export function LearningHubPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [activeTab, setActiveTab] = useState("analytics");

  // Tutor state
  const [tutorTopic, setTutorTopic] = useState("ESP32-S3 FreeRTOS");
  const [tutorQuestion, setTutorQuestion] = useState("");
  const [tutorLevel, setTutorLevel] = useState<
    "BEGINNER" | "INTERMEDIATE" | "ADVANCED"
  >("INTERMEDIATE");
  const [tutorSessionId, setTutorSessionId] = useState<string | undefined>();
  const [tutorResp, setTutorResp] = useState<TutorAskResponse | null>(null);

  // Quiz state
  const [quizTopic, setQuizTopic] = useState("MQTT & IoT Security");
  const [quizDifficulty, setQuizDifficulty] = useState<
    "EASY" | "MEDIUM" | "HARD"
  >("MEDIUM");
  const [activeQuiz, setActiveQuiz] = useState<QuizDto | null>(null);
  const [selectedAnswers, setSelectedAnswers] = useState<
    Record<number, number>
  >({});
  const [attemptResult, setAttemptResult] = useState<QuizAttemptDto | null>(
    null
  );

  // Flashcards state
  const [deckTopic, setDeckTopic] = useState("Spring Boot Security");
  const [flippedCardIds, setFlippedCardIds] = useState<Record<string, boolean>>(
    {}
  );

  const analyticsQuery = useQuery({
    queryKey: ["learning-analytics"],
    queryFn: learningAnalyticsApi.get,
  });

  const quizzesQuery = useQuery({
    queryKey: ["learning-quizzes"],
    queryFn: quizzesApi.list,
  });

  const decksQuery = useQuery({
    queryKey: ["learning-decks"],
    queryFn: flashcardsApi.listDecks,
  });

  const tutorMutation = useMutation({
    mutationFn: tutorApi.ask,
    onSuccess: (res) => {
      setTutorResp(res);
      setTutorSessionId(res.session.id);
      setTutorQuestion("");
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
    },
  });

  const genQuizMutation = useMutation({
    mutationFn: quizzesApi.generate,
    onSuccess: (quiz) => {
      setActiveQuiz(quiz);
      setSelectedAnswers({});
      setAttemptResult(null);
      queryClient.invalidateQueries({ queryKey: ["learning-quizzes"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      pushToast({ title: `Quiz "${quiz.title}" ready`, tone: "success" });
    },
  });

  const submitQuizMutation = useMutation({
    mutationFn: ({ quizId, answers }: { quizId: string; answers: number[] }) =>
      quizzesApi.submit(quizId, answers),
    onSuccess: (attempt) => {
      setAttemptResult(attempt);
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      pushToast({
        title: `Score: ${attempt.score}/${attempt.totalQuestions} (${attempt.accuracyPct.toFixed(0)}%)`,
        tone: "success",
      });
    },
  });

  const genDeckMutation = useMutation({
    mutationFn: flashcardsApi.generateDeck,
    onSuccess: (deck) => {
      queryClient.invalidateQueries({ queryKey: ["learning-decks"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
      pushToast({ title: `Deck "${deck.title}" generated`, tone: "success" });
    },
  });

  const reviewCardMutation = useMutation({
    mutationFn: ({ cardId, quality }: { cardId: string; quality: number }) =>
      flashcardsApi.reviewCard(cardId, quality),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["learning-decks"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
    },
  });

  const deleteDeckMutation = useMutation({
    mutationFn: flashcardsApi.deleteDeck,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["learning-decks"] });
      queryClient.invalidateQueries({ queryKey: ["learning-analytics"] });
    },
  });

  function handleTutorSubmit(e: FormEvent) {
    e.preventDefault();
    if (!tutorTopic.trim() || !tutorQuestion.trim()) return;
    tutorMutation.mutate({
      sessionId: tutorSessionId,
      topic: tutorTopic.trim(),
      question: tutorQuestion.trim(),
      level: tutorLevel,
      useRag: true,
    });
  }

  function handleQuizSubmit() {
    if (!activeQuiz) return;
    const answers = activeQuiz.questions.map(
      (q) => selectedAnswers[q.index] ?? 0
    );
    submitQuizMutation.mutate({ quizId: activeQuiz.id, answers });
  }

  const stats = analyticsQuery.data;

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight">AI Learning Hub</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          AI Tutor with RAG grounding, server-graded quizzes, SM-2 flashcards,
          and live PostgreSQL learning analytics.
        </p>
      </div>

      <Tabs value={activeTab} onValueChange={setActiveTab} className="space-y-4">
        <TabsList>
          <TabsTrigger value="analytics" className="gap-2">
            <BarChart3 className="h-4 w-4" />
            Analytics
          </TabsTrigger>
          <TabsTrigger value="tutor" className="gap-2">
            <GraduationCap className="h-4 w-4" />
            AI Tutor
          </TabsTrigger>
          <TabsTrigger value="quizzes" className="gap-2">
            <ListChecks className="h-4 w-4" />
            Quizzes
          </TabsTrigger>
          <TabsTrigger value="flashcards" className="gap-2">
            <Layers className="h-4 w-4" />
            Flashcards
          </TabsTrigger>
        </TabsList>

        <TabsContent value="analytics">
          {analyticsQuery.error && <ProblemAlert error={analyticsQuery.error} />}
          <div
            className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4"
            data-testid="learning-analytics-grid"
          >
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Knowledge Base</CardDescription>
                <CardTitle className="text-2xl">
                  {stats?.totalDocuments ?? 0} docs
                </CardTitle>
              </CardHeader>
              <CardContent className="text-xs text-muted-foreground">
                {stats?.totalIndexedChunks ?? 0} indexed chunks ·{" "}
                {stats?.totalMemoryItems ?? 0} memories
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Quiz Performance</CardDescription>
                <CardTitle className="text-2xl">
                  {(stats?.averageQuizScorePct ?? 0).toFixed(1)}%
                </CardTitle>
              </CardHeader>
              <CardContent className="text-xs text-muted-foreground">
                {stats?.totalQuizzes ?? 0} quizzes ·{" "}
                {stats?.totalQuizAttempts ?? 0} attempts
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Flashcard Mastery</CardDescription>
                <CardTitle className="text-2xl">
                  {stats?.totalFlashcards ?? 0} cards
                </CardTitle>
              </CardHeader>
              <CardContent className="text-xs text-muted-foreground">
                {stats?.totalFlashcardDecks ?? 0} decks ·{" "}
                {stats?.totalFlashcardReviews ?? 0} reviews
              </CardContent>
            </Card>
            <Card>
              <CardHeader className="pb-2">
                <CardDescription>Focus &amp; Tutoring</CardDescription>
                <CardTitle className="text-2xl">
                  {(stats?.totalFocusMinutes ?? 0).toFixed(0)} min
                </CardTitle>
              </CardHeader>
              <CardContent className="text-xs text-muted-foreground">
                {stats?.completedPomodoroSessions ?? 0}/
                {stats?.totalPomodoroSessions ?? 0} Pomodoros ·{" "}
                {stats?.totalTutorSessions ?? 0} tutor sessions
              </CardContent>
            </Card>
          </div>
        </TabsContent>

        <TabsContent value="tutor" className="space-y-4">
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Ask NOVA AI Tutor</CardTitle>
            </CardHeader>
            <CardContent className="space-y-4">
              <form onSubmit={handleTutorSubmit} className="space-y-3">
                <div className="flex flex-col gap-3 sm:flex-row">
                  <Input
                    placeholder="Topic"
                    value={tutorTopic}
                    onChange={(e) => setTutorTopic(e.target.value)}
                    required
                  />
                  <select
                    aria-label="Tutor level"
                    value={tutorLevel}
                    onChange={(e) =>
                      setTutorLevel(
                        e.target.value as
                          | "BEGINNER"
                          | "INTERMEDIATE"
                          | "ADVANCED"
                      )
                    }
                    className="h-10 rounded-lg border border-input bg-background px-3 text-sm"
                  >
                    <option value="BEGINNER">Beginner</option>
                    <option value="INTERMEDIATE">Intermediate</option>
                    <option value="ADVANCED">Advanced</option>
                  </select>
                </div>
                <div className="flex gap-2">
                  <Input
                    placeholder="Ask a question..."
                    value={tutorQuestion}
                    onChange={(e) => setTutorQuestion(e.target.value)}
                    required
                  />
                  <Button type="submit" disabled={tutorMutation.isPending}>
                    {tutorMutation.isPending ? "Thinking..." : "Ask Tutor"}
                  </Button>
                </div>
              </form>
              {tutorMutation.error && (
                <ProblemAlert error={tutorMutation.error} />
              )}
              {tutorResp && (
                <div className="space-y-3 rounded-lg border border-border bg-muted/40 p-4">
                  <p className="text-sm whitespace-pre-wrap">
                    {tutorResp.reply}
                  </p>
                  {tutorResp.keyConcepts.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {tutorResp.keyConcepts.map((kc) => (
                        <Badge key={kc} variant="secondary">
                          {kc}
                        </Badge>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="quizzes" className="space-y-4">
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Generate Quiz</CardTitle>
            </CardHeader>
            <CardContent className="flex flex-wrap gap-2">
              <Input
                className="max-w-sm"
                placeholder="Quiz topic"
                value={quizTopic}
                onChange={(e) => setQuizTopic(e.target.value)}
              />
              <select
                aria-label="Quiz difficulty"
                value={quizDifficulty}
                onChange={(e) =>
                  setQuizDifficulty(
                    e.target.value as "EASY" | "MEDIUM" | "HARD"
                  )
                }
                className="h-10 rounded-lg border border-input bg-background px-3 text-sm"
              >
                <option value="EASY">Easy</option>
                <option value="MEDIUM">Medium</option>
                <option value="HARD">Hard</option>
              </select>
              <Button
                onClick={() =>
                  genQuizMutation.mutate({
                    topic: quizTopic.trim() || "General AIoT",
                    difficulty: quizDifficulty,
                    questionCount: 4,
                    useRag: true,
                  })
                }
                disabled={genQuizMutation.isPending}
              >
                {genQuizMutation.isPending ? "Generating..." : "Generate Quiz"}
              </Button>
            </CardContent>
          </Card>

          {activeQuiz && (
            <Card data-testid="active-quiz-card">
              <CardHeader>
                <CardTitle className="text-base">{activeQuiz.title}</CardTitle>
                <CardDescription>
                  {activeQuiz.topic} · {activeQuiz.difficulty}
                </CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                {activeQuiz.questions.map((q) => (
                  <div
                    key={q.index}
                    className="space-y-2 rounded-lg border border-border p-3"
                  >
                    <p className="text-sm font-medium">
                      {q.index + 1}. {q.question}
                    </p>
                    <div className="grid gap-1.5 sm:grid-cols-2">
                      {q.options.map((opt, optIdx) => (
                        <label
                          key={optIdx}
                          className="flex cursor-pointer items-center gap-2 rounded border border-border px-2.5 py-1.5 text-sm hover:bg-muted"
                        >
                          <input
                            type="radio"
                            name={`q-${q.index}`}
                            checked={(selectedAnswers[q.index] ?? -1) === optIdx}
                            onChange={() =>
                              setSelectedAnswers((prev) => ({
                                ...prev,
                                [q.index]: optIdx,
                              }))
                            }
                          />
                          <span>{opt}</span>
                        </label>
                      ))}
                    </div>
                  </div>
                ))}
                <Button
                  onClick={handleQuizSubmit}
                  disabled={submitQuizMutation.isPending}
                >
                  <CheckCircle2 className="h-4 w-4" />
                  Submit Answers
                </Button>
                {attemptResult && (
                  <div className="rounded-lg border border-primary/40 bg-primary/5 p-3 text-sm">
                    Result: <strong>{attemptResult.score}</strong> /{" "}
                    {attemptResult.totalQuestions} (
                    {attemptResult.accuracyPct.toFixed(0)}%)
                  </div>
                )}
              </CardContent>
            </Card>
          )}

          {quizzesQuery.data?.items.length ? (
            <Card>
              <CardHeader>
                <CardTitle className="text-base">Saved Quizzes</CardTitle>
              </CardHeader>
              <CardContent className="space-y-2">
                {quizzesQuery.data.items.map((q) => (
                  <div
                    key={q.id}
                    className="flex items-center justify-between rounded-lg border border-border p-3"
                  >
                    <div>
                      <p className="text-sm font-medium">{q.title}</p>
                      <p className="text-xs text-muted-foreground">
                        {q.questions.length} questions · {q.difficulty}
                      </p>
                    </div>
                    <Button
                      size="sm"
                      variant="outline"
                      onClick={() => {
                        setActiveQuiz(q);
                        setSelectedAnswers({});
                        setAttemptResult(null);
                      }}
                    >
                      Take Quiz
                    </Button>
                  </div>
                ))}
              </CardContent>
            </Card>
          ) : null}
        </TabsContent>

        <TabsContent value="flashcards" className="space-y-4">
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Generate Flashcard Deck</CardTitle>
            </CardHeader>
            <CardContent className="flex flex-wrap gap-2">
              <Input
                className="max-w-sm"
                placeholder="Deck topic"
                value={deckTopic}
                onChange={(e) => setDeckTopic(e.target.value)}
              />
              <Button
                onClick={() =>
                  genDeckMutation.mutate({
                    topic: deckTopic.trim() || "AIoT Concepts",
                    cardCount: 5,
                    useRag: true,
                  })
                }
                disabled={genDeckMutation.isPending}
              >
                {genDeckMutation.isPending ? "Generating..." : "Generate Deck"}
              </Button>
            </CardContent>
          </Card>

          {decksQuery.data?.items.map((deck) => (
            <Card key={deck.id}>
              <CardHeader className="flex flex-row items-center justify-between">
                <div>
                  <CardTitle className="text-base">{deck.title}</CardTitle>
                  <CardDescription>
                    {deck.cards.length} cards · {deck.topic}
                  </CardDescription>
                </div>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => deleteDeckMutation.mutate(deck.id)}
                >
                  <Trash2 className="h-4 w-4 text-destructive" />
                </Button>
              </CardHeader>
              <CardContent className="grid gap-3 md:grid-cols-2">
                {deck.cards.map((card) => {
                  const flipped = !!flippedCardIds[card.id];
                  return (
                    <div
                      key={card.id}
                      className="flex flex-col justify-between rounded-lg border border-border p-3"
                    >
                      <div>
                        <p className="text-xs font-semibold uppercase text-muted-foreground">
                          {flipped ? "Answer" : "Question"} · reviews:{" "}
                          {card.reviewCount}
                        </p>
                        <p className="mt-1 text-sm">
                          {flipped ? card.back : card.front}
                        </p>
                      </div>
                      <div className="mt-3 flex flex-wrap items-center gap-1.5">
                        <Button
                          size="sm"
                          variant="outline"
                          onClick={() =>
                            setFlippedCardIds((p) => ({
                              ...p,
                              [card.id]: !p[card.id],
                            }))
                          }
                        >
                          {flipped ? "Show Front" : "Flip"}
                        </Button>
                        {flipped && (
                          <>
                            <Button
                              size="sm"
                              variant="ghost"
                              onClick={() =>
                                reviewCardMutation.mutate({
                                  cardId: card.id,
                                  quality: 2,
                                })
                              }
                            >
                              Hard
                            </Button>
                            <Button
                              size="sm"
                              variant="secondary"
                              onClick={() =>
                                reviewCardMutation.mutate({
                                  cardId: card.id,
                                  quality: 4,
                                })
                              }
                            >
                              Good
                            </Button>
                            <Button
                              size="sm"
                              onClick={() =>
                                reviewCardMutation.mutate({
                                  cardId: card.id,
                                  quality: 5,
                                })
                              }
                            >
                              Easy
                            </Button>
                          </>
                        )}
                      </div>
                    </div>
                  );
                })}
              </CardContent>
            </Card>
          ))}
        </TabsContent>
      </Tabs>
    </div>
  );
}
