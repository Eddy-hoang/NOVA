import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router-dom";
import {
  ArrowRight,
  Bot,
  Cpu,
  GraduationCap,
  Lock,
  Moon,
  ShieldCheck,
  Sparkles,
  Sun,
  Waves,
} from "lucide-react";
import { NovaFace } from "@/components/NovaFace";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/Card";
import { healthApi } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { useTheme } from "@/lib/theme";
import { ALL_ROBOT_EMOTIONS, type RobotEmotion } from "@/lib/types";

export function LandingPage() {
  const { isAuthenticated } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const [previewEmotion, setPreviewEmotion] = useState<RobotEmotion>("IDLE");

  const healthQuery = useQuery({
    queryKey: ["public-health"],
    queryFn: () => healthApi.getHealth(),
    retry: false,
    staleTime: 30_000,
  });

  return (
    <div className="min-h-screen bg-background text-foreground">
      {/* Top Navbar */}
      <header className="sticky top-0 z-30 border-b border-border/80 bg-background/85 backdrop-blur">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <Link to="/" className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary text-primary-foreground">
              <Sparkles className="h-4 w-4" />
            </div>
            <span className="text-base font-semibold tracking-tight">
              NOVA AIoT
            </span>
          </Link>

          <div className="flex items-center gap-2">
            <Button
              variant="ghost"
              size="icon"
              onClick={toggleTheme}
              aria-label="Toggle color theme"
            >
              {theme === "dark" ? (
                <Sun className="h-4 w-4" />
              ) : (
                <Moon className="h-4 w-4" />
              )}
            </Button>
            {isAuthenticated ? (
              <Link to="/app">
                <Button size="sm">
                  Open Studio
                  <ArrowRight className="h-4 w-4" />
                </Button>
              </Link>
            ) : (
              <>
                <Link to="/login">
                  <Button variant="ghost" size="sm">
                    Sign in
                  </Button>
                </Link>
                <Link to="/register">
                  <Button size="sm">Create workspace</Button>
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      {/* Hero Section */}
      <section className="mx-auto max-w-6xl px-4 pb-16 pt-14 sm:px-6 lg:pt-20">
        <div className="grid items-center gap-12 lg:grid-cols-12">
          <div className="space-y-6 lg:col-span-7">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="info">Option B Hybrid Architecture</Badge>
              {healthQuery.data ? (
                <Badge variant="success">
                  Backend {healthQuery.data.status} ({healthQuery.data.service})
                </Badge>
              ) : healthQuery.isError ? (
                <Badge variant="secondary">Backend offline / local mode</Badge>
              ) : null}
            </div>

            <h1 className="text-4xl font-semibold tracking-tight text-foreground sm:text-5xl lg:leading-[1.12]">
              An expressive desktop AI companion and trustworthy AIoT hub.
            </h1>

            <p className="max-w-xl text-base leading-relaxed text-muted-foreground sm:text-lg">
              NOVA connects an ESP32-S3 physical robot, MQTT smart-home nodes,
              and a Python FastAPI AI engine behind a strictly audited Java
              Spring Boot business core.
            </p>

            <div className="flex flex-wrap items-center gap-3 pt-1">
              <Link to={isAuthenticated ? "/app" : "/register"}>
                <Button size="lg">
                  {isAuthenticated ? "Launch NOVA Studio" : "Get started free"}
                  <ArrowRight className="h-4 w-4" />
                </Button>
              </Link>
              <Link to="/login">
                <Button variant="outline" size="lg">
                  Sign in to workspace
                </Button>
              </Link>
            </div>
          </div>

          <div className="lg:col-span-5">
            <Card className="overflow-hidden border-border/90 bg-card/95">
              <CardContent className="flex flex-col items-center gap-5 p-6">
                <NovaFace
                  emotion={previewEmotion}
                  size={200}
                  micActive={previewEmotion === "LISTENING"}
                />
                <div className="w-full space-y-2.5">
                  <p className="text-center text-xs font-medium uppercase tracking-wider text-muted-foreground">
                    Interactive 9-Emotion Firmware Face Preview
                  </p>
                  <div className="flex flex-wrap justify-center gap-1.5">
                    {ALL_ROBOT_EMOTIONS.map((em) => (
                      <button
                        key={em}
                        type="button"
                        onClick={() => setPreviewEmotion(em)}
                        className={`rounded-md border px-2 py-1 font-mono text-[11px] transition-colors ${
                          previewEmotion === em
                            ? "border-primary bg-primary/15 text-primary font-semibold"
                            : "border-border bg-background text-muted-foreground hover:text-foreground"
                        }`}
                      >
                        {em}
                      </button>
                    ))}
                  </div>
                </div>
              </CardContent>
            </Card>
          </div>
        </div>
      </section>

      {/* Core Pillars */}
      <section className="border-t border-border bg-muted/35 py-16">
        <div className="mx-auto max-w-6xl px-4 sm:px-6">
          <div className="mb-10 max-w-2xl space-y-2">
            <p className="text-xs font-semibold uppercase tracking-wider text-primary">
              Three Integrated Pillars
            </p>
            <h2 className="text-2xl font-semibold tracking-tight sm:text-3xl">
              Built for natural conversation, focused study, and real hardware.
            </h2>
          </div>

          <div className="grid gap-5 md:grid-cols-3">
            <Card>
              <CardHeader>
                <div className="mb-2 flex h-10 w-10 items-center justify-center rounded-lg bg-sky-500/12 text-sky-600 dark:text-sky-400">
                  <Bot className="h-5 w-5" />
                </div>
                <CardTitle>AI Desktop Companion</CardTitle>
              </CardHeader>
              <CardContent className="text-sm leading-relaxed text-muted-foreground">
                Push-to-Talk 16 kHz voice pipeline (Whisper STT, Gemini/Local
                LLM, Piper TTS) paired with an expressive 9-state ESP32-S3
                robot display and realtime WebSocket control.
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <div className="mb-2 flex h-10 w-10 items-center justify-center rounded-lg bg-indigo-500/12 text-indigo-600 dark:text-indigo-400">
                  <Cpu className="h-5 w-5" />
                </div>
                <CardTitle>AIoT Smart Hub</CardTitle>
              </CardHeader>
              <CardContent className="text-sm leading-relaxed text-muted-foreground">
                Idempotent MQTT QoS 1 command dispatch with explicit ACK
                tracking, LWT offline detection, and live state updates pushed
                over tenant-isolated WebSockets.
              </CardContent>
            </Card>

            <Card>
              <CardHeader>
                <div className="mb-2 flex h-10 w-10 items-center justify-center rounded-lg bg-emerald-500/12 text-emerald-600 dark:text-emerald-400">
                  <GraduationCap className="h-5 w-5" />
                </div>
                <CardTitle>AI Learning Assistant</CardTitle>
              </CardHeader>
              <CardContent className="text-sm leading-relaxed text-muted-foreground">
                Multi-turn study conversations available today, with pgvector
                RAG notes, Pomodoro focus sessions, and scheduled reminders
                scheduled cleanly in Phase 8.
              </CardContent>
            </Card>
          </div>
        </div>
      </section>

      {/* Architecture & Privacy */}
      <section className="mx-auto max-w-6xl px-4 py-16 sm:px-6">
        <div className="grid gap-6 lg:grid-cols-2">
          <Card>
            <CardHeader>
              <div className="mb-2 flex items-center gap-2 text-primary">
                <Waves className="h-4 w-4" />
                <span className="text-xs font-semibold uppercase tracking-wider">
                  Option B Service Boundary
                </span>
              </div>
              <CardTitle>Clean separation between Business &amp; AI</CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 text-sm text-muted-foreground">
              <p>
                <strong className="text-foreground">
                  Java 21 + Spring Boot (core schema):
                </strong>{" "}
                Owns JWT authentication, tenant isolation, robot provisioning,
                MQTT command dispatch, audit logs, and WebSocket push.
              </p>
              <p>
                <strong className="text-foreground">
                  Python FastAPI AI Engine (ai schema):
                </strong>{" "}
                Handles STT, LLM reasoning, TTS synthesis, and future pgvector
                RAG. It never publishes MQTT commands directly.
              </p>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <div className="mb-2 flex items-center gap-2 text-emerald-600 dark:text-emerald-400">
                <ShieldCheck className="h-4 w-4" />
                <span className="text-xs font-semibold uppercase tracking-wider">
                  Security &amp; Honesty Guardrails
                </span>
              </div>
              <CardTitle>5-Step AI Tool Execution Guardrails</CardTitle>
            </CardHeader>
            <CardContent className="space-y-3 text-sm text-muted-foreground">
              <p className="flex items-start gap-2">
                <Lock className="mt-0.5 h-4 w-4 shrink-0 text-primary" />
                <span>
                  Every AI-proposed tool call is verified by Java for identity,
                  tenant ownership, allowlist, parameter bounds, rate limits,
                  and audit logging before reaching any device.
                </span>
              </p>
              <p>
                Pending or timed-out IoT commands are surfaced transparently as{" "}
                <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs text-foreground">
                  PENDING_ACK
                </code>{" "}
                /{" "}
                <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-xs text-foreground">
                  TIMEOUT
                </code>{" "}
                — never falsely marked as succeeded.
              </p>
            </CardContent>
          </Card>
        </div>
      </section>

      <footer className="border-t border-border py-8 text-center text-xs text-muted-foreground">
        NOVA Studio Web Application · React + Vite + TypeScript · Option B
        Architecture
      </footer>
    </div>
  );
}
