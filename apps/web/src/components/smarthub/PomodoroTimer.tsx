import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState, type FormEvent } from "react";
import { Bot, CheckCircle2, Pause, Play, Square, Timer, XCircle } from "lucide-react";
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
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import {
  computePomodoroRemainingSeconds,
  formatCountdown,
  pomodoroApi,
} from "@/api/smartHubApi";
import type { PomodoroSessionDto } from "@/api/smartHubTypes";
import { formatTimestamp } from "@/lib/utils";

export function PomodoroTimer() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [topic, setTopic] = useState("");
  const [focusMinutes, setFocusMinutes] = useState("25");
  const [breakMinutes, setBreakMinutes] = useState("5");
  const [now, setNow] = useState(() => Date.now());

  const sessionsQuery = useQuery({
    queryKey: ["pomodoro", "sessions"],
    queryFn: pomodoroApi.listSessions,
  });
  const statsQuery = useQuery({
    queryKey: ["pomodoro", "stats"],
    queryFn: pomodoroApi.stats,
  });

  const sessions = sessionsQuery.data?.items ?? [];
  const active: PomodoroSessionDto | undefined = sessions.find(
    (s) => s.status === "RUNNING" || s.status === "PAUSED"
  );

  // 1s ticker only while a session is actually running
  const running = active?.status === "RUNNING";
  useEffect(() => {
    if (!running) return;
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [running]);

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ["pomodoro"] });
  }

  const start = useMutation({
    mutationFn: () =>
      pomodoroApi.start({
        ...(topic.trim() ? { topic: topic.trim() } : {}),
        focusMinutes: Math.max(1, Number.parseInt(focusMinutes, 10) || 25),
        breakMinutes: Math.max(1, Number.parseInt(breakMinutes, 10) || 5),
      }),
    onSuccess: () => {
      setNow(Date.now());
      refresh();
      pushToast({ title: "Focus session started", tone: "success" });
    },
  });
  const pause = useMutation({
    mutationFn: (id: string) => pomodoroApi.pause(id),
    onSuccess: refresh,
  });
  const resume = useMutation({
    mutationFn: (id: string) => pomodoroApi.resume(id),
    onSuccess: () => {
      setNow(Date.now());
      refresh();
    },
  });
  const stop = useMutation({
    mutationFn: ({ id, completed }: { id: string; completed: boolean }) =>
      pomodoroApi.stop(id, { completed }),
    onSuccess: (s) => {
      refresh();
      pushToast({
        title: s.status === "COMPLETED" ? "Session completed" : "Session cancelled",
        description: `${Math.round(s.completedFocusSeconds / 60)} focus minute(s) recorded.`,
        tone: s.status === "COMPLETED" ? "success" : "info",
      });
    },
  });
  const syncRobot = useMutation({
    mutationFn: (id: string) => pomodoroApi.syncRobot(id),
    onSuccess: (res) => {
      pushToast({
        title:
          res.syncedRobots > 0
            ? `Countdown synced to ${res.syncedRobots} online robot(s)`
            : "No online robot connected",
        tone: res.syncedRobots > 0 ? "success" : "warning",
      });
    },
  });

  function onStart(ev: FormEvent) {
    ev.preventDefault();
    start.mutate();
  }

  const stats = statsQuery.data;
  const remaining = active ? computePomodoroRemainingSeconds(active, now) : 0;
  const busy =
    pause.isPending || resume.isPending || stop.isPending || start.isPending;
  const error =
    sessionsQuery.error ??
    statsQuery.error ??
    start.error ??
    pause.error ??
    resume.error ??
    stop.error;

  return (
    <div className="space-y-6">
      {error ? <ProblemAlert error={error} /> : null}

      <div className="grid gap-4 sm:grid-cols-3">
        {[
          ["Total sessions", stats?.totalSessions, "stat-total-sessions"],
          ["Completed sessions", stats?.completedSessions, "stat-completed-sessions"],
          ["Total focus minutes", stats?.totalFocusMinutes, "stat-focus-minutes"],
        ].map(([label, value, testId]) => (
          <Card key={String(testId)}>
            <CardContent className="p-5">
              <p className="text-xs font-medium text-muted-foreground">{label}</p>
              {statsQuery.isLoading ? (
                <Skeleton className="mt-2 h-8 w-16" />
              ) : (
                <p
                  className="mt-1 text-3xl font-semibold tabular-nums"
                  data-testid={String(testId)}
                >
                  {value ?? 0}
                </p>
              )}
            </CardContent>
          </Card>
        ))}
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <Timer className="h-4 w-4 text-primary" />
            Pomodoro Study Timer
          </CardTitle>
          <CardDescription>
            Countdown is derived from backend session state, so it survives page
            reloads.
          </CardDescription>
        </CardHeader>
        <CardContent>
          {sessionsQuery.isLoading ? (
            <Skeleton className="h-24 w-full" />
          ) : active ? (
            <div className="flex flex-col items-center gap-4 py-2">
              <div className="flex items-center gap-2">
                <Badge variant={active.status === "RUNNING" ? "success" : "warning"}>
                  {active.status}
                </Badge>
                <span className="text-sm text-muted-foreground">
                  {active.topic ?? "Untitled focus session"} ·{" "}
                  {active.focusMinutes}m focus / {active.breakMinutes}m break
                </span>
              </div>
              <p
                className="font-mono text-6xl font-semibold tabular-nums tracking-tight"
                data-testid="pomodoro-countdown"
                aria-live="off"
              >
                {formatCountdown(remaining)}
              </p>
              {remaining === 0 ? (
                <p className="text-xs text-muted-foreground">
                  Focus time is up — stop the session as Complete to record it.
                </p>
              ) : null}
              <div className="flex flex-wrap justify-center gap-2">
                {active.status === "RUNNING" ? (
                  <Button
                    variant="outline"
                    disabled={busy}
                    onClick={() => pause.mutate(active.id)}
                  >
                    <Pause className="h-4 w-4" />
                    Pause
                  </Button>
                ) : (
                  <Button disabled={busy} onClick={() => resume.mutate(active.id)}>
                    <Play className="h-4 w-4" />
                    Resume
                  </Button>
                )}
                <Button
                  disabled={busy}
                  onClick={() => stop.mutate({ id: active.id, completed: true })}
                >
                  <Square className="h-4 w-4" />
                  Stop (Complete)
                </Button>
                <Button
                  variant="outline"
                  disabled={busy}
                  onClick={() => stop.mutate({ id: active.id, completed: false })}
                >
                  Cancel
                </Button>
                <Button
                  variant="outline"
                  aria-label="Sync countdown to robot LED"
                  disabled={syncRobot.isPending}
                  onClick={() => syncRobot.mutate(active.id)}
                >
                  <Bot className="h-4 w-4" />
                  Sync Robot LED
                </Button>
              </div>
            </div>
          ) : (
            <form onSubmit={onStart} className="grid gap-3 sm:grid-cols-4" noValidate>
              <div className="space-y-1.5 sm:col-span-2">
                <label htmlFor="pomo-topic" className="text-sm font-medium">
                  Topic
                </label>
                <Input
                  id="pomo-topic"
                  placeholder="Linear algebra"
                  value={topic}
                  maxLength={120}
                  onChange={(e) => setTopic(e.target.value)}
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="pomo-focus" className="text-sm font-medium">
                  Focus minutes
                </label>
                <Input
                  id="pomo-focus"
                  type="number"
                  min={1}
                  max={180}
                  value={focusMinutes}
                  onChange={(e) => setFocusMinutes(e.target.value)}
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="pomo-break" className="text-sm font-medium">
                  Break minutes
                </label>
                <Input
                  id="pomo-break"
                  type="number"
                  min={1}
                  max={60}
                  value={breakMinutes}
                  onChange={(e) => setBreakMinutes(e.target.value)}
                />
              </div>
              <div className="sm:col-span-4">
                <Button type="submit" disabled={busy}>
                  <Play className="h-4 w-4" />
                  Start Session
                </Button>
              </div>
            </form>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Recent sessions</CardTitle>
        </CardHeader>
        <CardContent>
          {sessions.length === 0 ? (
            <p className="text-sm text-muted-foreground">No sessions yet.</p>
          ) : (
            <ul className="divide-y divide-border text-xs">
              {sessions.slice(0, 10).map((s) => (
                <li key={s.id} className="flex flex-wrap items-center gap-2 py-2">
                  {s.status === "COMPLETED" ? (
                    <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" />
                  ) : s.status === "CANCELLED" ? (
                    <XCircle className="h-3.5 w-3.5 text-rose-600" />
                  ) : (
                    <Timer className="h-3.5 w-3.5 text-primary" />
                  )}
                  <span className="font-medium">{s.topic ?? "Untitled"}</span>
                  <Badge variant="outline">{s.status}</Badge>
                  <span className="text-muted-foreground">
                    {Math.round(s.completedFocusSeconds / 60)} / {s.focusMinutes} min ·{" "}
                    {formatTimestamp(s.startedAt)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
