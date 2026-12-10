import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router-dom";
import {
  AlertTriangle,
  CheckCircle2,
  Clock,
  MessageSquarePlus,
  Mic,
  Send,
  ShieldAlert,
  Square,
  Volume2,
  XCircle,
} from "lucide-react";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { Card } from "@/components/ui/Card";
import { Input } from "@/components/ui/Input";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import { conversationsApi } from "@/lib/api";
import type { ExecutedToolOutcome } from "@/lib/types";
import { formatRelativeTime, formatTimestamp, generateUuid } from "@/lib/utils";
import {
  createWavRecorder,
  type WavRecorderController,
} from "@/lib/wavRecorder";

interface TurnMetadata {
  executedTools: ExecutedToolOutcome[];
  provider?: string | null;
  simulated?: boolean;
  audioDataUrl?: string;
  transcript?: string;
  durationMs?: number;
}

function getToolOutcomeVisual(outcome: string): {
  label: string;
  variant: "success" | "warning" | "destructive";
  icon: typeof CheckCircle2;
} {
  const upper = outcome.toUpperCase();
  if (upper === "ACKNOWLEDGED" || upper === "SUCCESS") {
    return { label: upper, variant: "success", icon: CheckCircle2 };
  }
  if (upper === "PENDING" || upper === "PENDING_ACK" || upper === "TIMEOUT") {
    return {
      label: upper === "TIMEOUT" ? "TIMEOUT (UNCONFIRMED)" : upper,
      variant: "warning",
      icon: Clock,
    };
  }
  if (upper === "DENIED") {
    return { label: "DENIED", variant: "destructive", icon: ShieldAlert };
  }
  if (upper === "FAILED") {
    return { label: "FAILED", variant: "destructive", icon: XCircle };
  }
  return { label: upper, variant: "warning", icon: AlertTriangle };
}

export function ChatPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [searchParams, setSearchParams] = useSearchParams();

  const [selectedId, setSelectedId] = useState<string | null>(
    searchParams.get("id")
  );
  const [newTitle, setNewTitle] = useState("");
  const [draftText, setDraftText] = useState("");
  const [languageHint, setLanguageHint] = useState<"vi" | "en">("vi");
  const [turnMetaByMessageId, setTurnMetaByMessageId] = useState<
    Record<string, TurnMetadata>
  >({});

  const [isRecording, setIsRecording] = useState(false);
  const [recorderError, setRecorderError] = useState<string | null>(null);
  const recorderRef = useRef<WavRecorderController | null>(null);

  const conversationsQuery = useQuery({
    queryKey: ["conversations"],
    queryFn: () => conversationsApi.list(),
  });

  const conversations = conversationsQuery.data?.items ?? [];
  const activeConversation =
    conversations.find((c) => c.id === selectedId) ?? conversations[0] ?? null;

  useEffect(() => {
    if (activeConversation && activeConversation.id !== selectedId) {
      setSelectedId(activeConversation.id);
    }
  }, [activeConversation, selectedId]);

  const messagesQuery = useQuery({
    queryKey: ["conversation-messages", activeConversation?.id],
    queryFn: () => conversationsApi.listMessages(activeConversation!.id),
    enabled: Boolean(activeConversation?.id),
  });

  const createConversationMutation = useMutation({
    mutationFn: (title?: string) =>
      conversationsApi.create(title?.trim() ? { title: title.trim() } : {}),
    onSuccess: (created) => {
      void queryClient.invalidateQueries({ queryKey: ["conversations"] });
      setSelectedId(created.id);
      setSearchParams({ id: created.id });
      setNewTitle("");
      pushToast({
        title: "Conversation created",
        description: created.title,
        tone: "success",
      });
    },
  });

  const sendTextMutation = useMutation({
    mutationFn: ({
      conversationId,
      content,
    }: {
      conversationId: string;
      content: string;
    }) =>
      conversationsApi.sendMessage(conversationId, { content }, generateUuid()),
    onSuccess: (res) => {
      setTurnMetaByMessageId((prev) => ({
        ...prev,
        [res.messageId]: {
          executedTools: res.executedTools ?? [],
          provider: res.provider,
          simulated: res.simulated,
        },
      }));
      setDraftText("");
      void queryClient.invalidateQueries({
        queryKey: ["conversation-messages", res.conversationId],
      });
      void queryClient.invalidateQueries({ queryKey: ["conversations"] });
      if ((res.executedTools ?? []).length > 0) {
        void queryClient.invalidateQueries({ queryKey: ["devices"] });
        void queryClient.invalidateQueries({ queryKey: ["robots"] });
      }
    },
  });

  const voiceTurnMutation = useMutation({
    mutationFn: ({
      conversationId,
      audioBase64,
    }: {
      conversationId: string;
      audioBase64: string;
    }) =>
      conversationsApi.voiceTurn(
        conversationId,
        {
          audioBase64,
          format: "WAV",
          sampleRateHz: 16000,
          channels: 1,
          languageHint,
        },
        generateUuid()
      ),
    onSuccess: (res) => {
      const audioDataUrl = res.audioBase64
        ? `data:audio/wav;base64,${res.audioBase64}`
        : undefined;
      setTurnMetaByMessageId((prev) => ({
        ...prev,
        [res.messageId]: {
          executedTools: res.executedTools ?? [],
          provider: res.provider,
          simulated: res.simulated,
          audioDataUrl,
          transcript: res.transcript,
          durationMs: res.durationMs,
        },
      }));
      void queryClient.invalidateQueries({
        queryKey: ["conversation-messages", res.conversationId],
      });
      void queryClient.invalidateQueries({ queryKey: ["conversations"] });
      if ((res.executedTools ?? []).length > 0) {
        void queryClient.invalidateQueries({ queryKey: ["devices"] });
        void queryClient.invalidateQueries({ queryKey: ["robots"] });
      }
    },
  });

  useEffect(() => {
    return () => {
      recorderRef.current?.cancel();
    };
  }, []);

  async function handleSendText(e: React.FormEvent) {
    e.preventDefault();
    const content = draftText.trim();
    if (!content) return;

    let convId = activeConversation?.id;
    if (!convId) {
      const created = await createConversationMutation.mutateAsync(
        content.slice(0, 48)
      );
      convId = created.id;
    }
    sendTextMutation.mutate({ conversationId: convId, content });
  }

  async function handleToggleRecording() {
    setRecorderError(null);
    if (isRecording) {
      setIsRecording(false);
      const recorder = recorderRef.current;
      recorderRef.current = null;
      if (!recorder) return;

      try {
        const result = await recorder.stop();
        let convId = activeConversation?.id;
        if (!convId) {
          const created =
            await createConversationMutation.mutateAsync("Voice Session");
          convId = created.id;
        }
        voiceTurnMutation.mutate({
          conversationId: convId,
          audioBase64: result.audioBase64,
        });
      } catch (err) {
        setRecorderError(
          err instanceof Error ? err.message : "Failed to encode WAV audio."
        );
      }
      return;
    }

    const recorder = createWavRecorder();
    recorderRef.current = recorder;
    try {
      await recorder.start();
      setIsRecording(true);
    } catch (err) {
      recorderRef.current = null;
      setRecorderError(
        err instanceof Error
          ? err.message
          : "Microphone access was denied or unavailable."
      );
    }
  }

  const messages = messagesQuery.data?.items ?? [];
  const activeError =
    conversationsQuery.error ??
    messagesQuery.error ??
    createConversationMutation.error ??
    sendTextMutation.error ??
    voiceTurnMutation.error;

  return (
    <div className="space-y-5">
      <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">
            AI Chat &amp; Push-to-Talk Voice
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Multi-turn text and Phase A 16 kHz WAV voice turns routed through
            Java&apos;s 5-step tool execution guardrail.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <label
            htmlFor="voice-lang-select"
            className="text-xs font-medium text-muted-foreground"
          >
            Voice language:
          </label>
          <select
            id="voice-lang-select"
            value={languageHint}
            onChange={(e) => setLanguageHint(e.target.value as "vi" | "en")}
            className="h-8 rounded-md border border-input bg-card px-2.5 text-xs text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <option value="vi">Vietnamese (vi)</option>
            <option value="en">English (en)</option>
          </select>
        </div>
      </div>

      {activeError && <ProblemAlert error={activeError} />}
      {recorderError && (
        <div
          role="alert"
          className="rounded-xl border border-amber-500/35 bg-amber-500/10 p-3 text-xs text-amber-900 dark:text-amber-200"
        >
          {recorderError}
        </div>
      )}

      <div className="grid gap-5 lg:grid-cols-12">
        {/* Conversations Sidebar */}
        <Card className="flex flex-col p-4 lg:col-span-4">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              createConversationMutation.mutate(newTitle);
            }}
            className="mb-4 flex gap-2"
          >
            <Input
              value={newTitle}
              onChange={(e) => setNewTitle(e.target.value)}
              placeholder="New session title..."
              aria-label="New conversation title"
              className="h-9 text-xs"
            />
            <Button
              type="submit"
              size="sm"
              disabled={createConversationMutation.isPending}
              aria-label="Create conversation"
            >
              <MessageSquarePlus className="h-4 w-4" />
            </Button>
          </form>

          <div className="flex-1 space-y-1.5 overflow-y-auto">
            {conversationsQuery.isLoading ? (
              <>
                <Skeleton className="h-12 w-full" />
                <Skeleton className="h-12 w-full" />
              </>
            ) : conversations.length === 0 ? (
              <p className="py-6 text-center text-xs text-muted-foreground">
                No conversations yet. Create one or send a message.
              </p>
            ) : (
              conversations.map((conv) => {
                const active = activeConversation?.id === conv.id;
                return (
                  <button
                    key={conv.id}
                    type="button"
                    onClick={() => {
                      setSelectedId(conv.id);
                      setSearchParams({ id: conv.id });
                    }}
                    className={`w-full rounded-lg border px-3 py-2.5 text-left transition-colors ${
                      active
                        ? "border-primary bg-primary/10 text-foreground"
                        : "border-transparent hover:bg-muted/70 text-muted-foreground"
                    }`}
                  >
                    <p className="truncate text-sm font-medium text-foreground">
                      {conv.title}
                    </p>
                    <p className="mt-0.5 text-[11px] text-muted-foreground">
                      {formatRelativeTime(conv.updatedAt ?? conv.createdAt)}
                    </p>
                  </button>
                );
              })
            )}
          </div>
        </Card>

        {/* Chat Transcript & Composer */}
        <Card className="flex min-h-[540px] flex-col lg:col-span-8">
          <div className="flex items-center justify-between border-b border-border px-5 py-3.5">
            <div>
              <h2 className="text-sm font-semibold text-foreground">
                {activeConversation?.title ?? "Start a Conversation"}
              </h2>
              <p className="text-xs text-muted-foreground">
                {activeConversation
                  ? `Session ${activeConversation.id.slice(0, 8)}…`
                  : "A new session will be created automatically."}
              </p>
            </div>
            {isRecording && (
              <Badge variant="destructive">Recording 16 kHz WAV…</Badge>
            )}
          </div>

          <div className="flex-1 space-y-4 overflow-y-auto p-5">
            {messagesQuery.isLoading ? (
              <div className="space-y-3">
                <Skeleton className="h-16 w-2/3" />
                <Skeleton className="ml-auto h-14 w-1/2" />
              </div>
            ) : messages.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center py-12 text-center text-sm text-muted-foreground">
                <p className="font-medium text-foreground">
                  Ask NOVA to chat or control an owned device
                </p>
                <p className="mt-1 max-w-md text-xs">
                  Try typing a question or click Push-to-Talk to send a 16 kHz
                  mono WAV turn. Tool executions display their real backend ACK
                  outcome.
                </p>
              </div>
            ) : (
              messages.map((msg) => {
                const isUser = msg.role.toLowerCase() === "user";
                const meta = turnMetaByMessageId[msg.id];
                return (
                  <div
                    key={msg.id}
                    className={`flex flex-col ${
                      isUser ? "items-end" : "items-start"
                    }`}
                  >
                    <div
                      className={`max-w-[85%] rounded-2xl px-4 py-3 text-sm leading-relaxed ${
                        isUser
                          ? "bg-primary text-primary-foreground"
                          : "border border-border bg-muted/45 text-foreground"
                      }`}
                    >
                      <p className="whitespace-pre-wrap">{msg.content}</p>

                      {meta?.audioDataUrl && (
                        <div className="mt-3 flex items-center gap-2 rounded-lg border border-border bg-card p-2">
                          <Volume2 className="h-4 w-4 shrink-0 text-primary" />
                          <audio
                            controls
                            src={meta.audioDataUrl}
                            className="h-8 w-full max-w-xs"
                            aria-label="Assistant TTS reply audio"
                          />
                        </div>
                      )}

                      {meta?.executedTools && meta.executedTools.length > 0 && (
                        <div
                          className="mt-3 space-y-2 border-t border-border/70 pt-2.5"
                          data-testid="executed-tools-list"
                        >
                          <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                            Tool Execution Outcomes (Java Guardrail)
                          </p>
                          {meta.executedTools.map((tool, idx) => {
                            const visual = getToolOutcomeVisual(tool.outcome);
                            const Icon = visual.icon;
                            return (
                              <div
                                key={`${tool.toolName}-${idx}`}
                                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-border bg-card px-2.5 py-1.5 text-xs"
                              >
                                <div className="flex items-center gap-2">
                                  <code className="font-mono font-medium text-foreground">
                                    {tool.toolName}
                                  </code>
                                  {tool.detail && (
                                    <span className="text-muted-foreground">
                                      — {tool.detail}
                                    </span>
                                  )}
                                </div>
                                <Badge variant={visual.variant}>
                                  <Icon className="h-3 w-3" />
                                  {visual.label}
                                </Badge>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>

                    <div className="mt-1 flex items-center gap-2 px-1 text-[11px] text-muted-foreground">
                      <span>{formatTimestamp(msg.createdAt)}</span>
                      {meta?.provider && (
                        <span className="font-mono">· {meta.provider}</span>
                      )}
                      {meta?.simulated && (
                        <Badge variant="outline" className="px-1.5 py-0 text-[10px]">
                          Simulated
                        </Badge>
                      )}
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <form
            onSubmit={handleSendText}
            className="flex items-center gap-2 border-t border-border p-4"
          >
            <Button
              type="button"
              variant={isRecording ? "destructive" : "outline"}
              size="icon"
              onClick={() => void handleToggleRecording()}
              disabled={voiceTurnMutation.isPending}
              aria-label={
                isRecording ? "Stop voice recording" : "Start Push-to-Talk voice"
              }
              title={
                isRecording
                  ? "Stop recording and send WAV"
                  : "Push-to-Talk (16 kHz mono WAV)"
              }
            >
              {isRecording ? (
                <Square className="h-4 w-4" />
              ) : (
                <Mic className="h-4 w-4" />
              )}
            </Button>

            <Input
              value={draftText}
              onChange={(e) => setDraftText(e.target.value)}
              placeholder="Message NOVA or ask to control a device..."
              aria-label="Chat message input"
              disabled={
                sendTextMutation.isPending || voiceTurnMutation.isPending
              }
            />

            <Button
              type="submit"
              disabled={
                !draftText.trim() ||
                sendTextMutation.isPending ||
                voiceTurnMutation.isPending
              }
            >
              <Send className="h-4 w-4" />
              {sendTextMutation.isPending ? "Sending..." : "Send"}
            </Button>
          </form>
        </Card>
      </div>
    </div>
  );
}
