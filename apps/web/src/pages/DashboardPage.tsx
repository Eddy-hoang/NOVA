import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  Activity,
  ArrowRight,
  Bot,
  Cpu,
  MessageSquare,
  Radio,
  Sparkles,
  Trash2,
} from "lucide-react";
import { NovaFace } from "@/components/NovaFace";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/Card";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Skeleton } from "@/components/ui/Skeleton";
import { conversationsApi, devicesApi, robotsApi } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import { formatRelativeTime, formatTimestamp } from "@/lib/utils";
import { useRealtime } from "@/lib/ws";

const UPCOMING_ROADMAP = [
  {
    phase: "Phase 7",
    title: "AIoT Smart Hub Automation",
    description:
      "Trigger-action automation rules, historical telemetry charts, and threshold alerts.",
  },
  {
    phase: "Phase 8",
    title: "Advanced AI & Learning Suite",
    description:
      "pgvector RAG knowledge base, long-term memory, vision analysis, Pomodoro timer, and reminders.",
  },
  {
    phase: "Phase 9",
    title: "3D Digital Twin & OTA Fleet",
    description:
      "Interactive Three.js robot digital twin, Blender 5.2 assets, and signed firmware OTA rollouts.",
  },
] as const;

export function DashboardPage() {
  const { user } = useAuth();
  const { status: wsStatus, events, clearEvents } = useRealtime();

  const robotsQuery = useQuery({
    queryKey: ["robots"],
    queryFn: () => robotsApi.list(),
  });

  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  const conversationsQuery = useQuery({
    queryKey: ["conversations"],
    queryFn: () => conversationsApi.list(),
  });

  const robots = robotsQuery.data?.items ?? [];
  const onlineRobots = robots.filter(
    (r) => r.status.toUpperCase() !== "OFFLINE"
  ).length;
  const offlineRobots = robots.length - onlineRobots;

  const devices = devicesQuery.data?.items ?? [];
  const totalDevices = devicesQuery.data?.totalElements ?? devices.length;
  const onlineDevices = devices.filter(
    (d) => d.connectivityStatus === "ONLINE"
  ).length;

  const conversations = conversationsQuery.data?.items ?? [];
  const primaryRobot = robots[0] ?? null;

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">
            Welcome back, {user?.displayName ?? "Operator"}
          </h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Live state from your tenant workspace. No simulated placeholders.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Link to="/app/chat">
            <Button size="sm">
              <MessageSquare className="h-4 w-4" />
              Open AI Chat
            </Button>
          </Link>
          <Link to="/app/robots">
            <Button variant="outline" size="sm">
              <Bot className="h-4 w-4" />
              Pair Robot
            </Button>
          </Link>
        </div>
      </div>

      {/* Surface real query errors if any */}
      {(robotsQuery.error || devicesQuery.error || conversationsQuery.error) && (
        <ProblemAlert
          error={
            robotsQuery.error ?? devicesQuery.error ?? conversationsQuery.error
          }
        />
      )}

      {/* Summary KPI Grid */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-2">
            <CardTitle className="text-sm font-medium text-muted-foreground">
              Registered Robots
            </CardTitle>
            <Bot className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent>
            {robotsQuery.isLoading ? (
              <Skeleton className="h-8 w-20" />
            ) : (
              <>
                <p
                  className="text-2xl font-semibold tabular-nums"
                  data-testid="stat-robots-total"
                >
                  {robots.length}
                </p>
                <p className="mt-1 text-xs text-muted-foreground tabular-nums">
                  {onlineRobots} online · {offlineRobots} offline
                </p>
              </>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-2">
            <CardTitle className="text-sm font-medium text-muted-foreground">
              IoT Devices
            </CardTitle>
            <Cpu className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent>
            {devicesQuery.isLoading ? (
              <Skeleton className="h-8 w-20" />
            ) : (
              <>
                <p
                  className="text-2xl font-semibold tabular-nums"
                  data-testid="stat-devices-total"
                >
                  {totalDevices}
                </p>
                <p className="mt-1 text-xs text-muted-foreground tabular-nums">
                  {onlineDevices} online ·{" "}
                  {Math.max(0, devices.length - onlineDevices)} offline
                </p>
              </>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-2">
            <CardTitle className="text-sm font-medium text-muted-foreground">
              Conversations
            </CardTitle>
            <MessageSquare className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent>
            {conversationsQuery.isLoading ? (
              <Skeleton className="h-8 w-20" />
            ) : (
              <>
                <p
                  className="text-2xl font-semibold tabular-nums"
                  data-testid="stat-conversations-total"
                >
                  {conversations.length}
                </p>
                <p className="mt-1 text-xs text-muted-foreground">
                  Text &amp; Phase A Push-to-Talk
                </p>
              </>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardHeader className="flex flex-row items-center justify-between pb-2">
            <CardTitle className="text-sm font-medium text-muted-foreground">
              Realtime Stream
            </CardTitle>
            <Radio className="h-4 w-4 text-muted-foreground" />
          </CardHeader>
          <CardContent>
            <p className="text-2xl font-semibold capitalize">{wsStatus}</p>
            <p className="mt-1 text-xs text-muted-foreground tabular-nums">
              {events.length} session event{events.length === 1 ? "" : "s"}{" "}
              received
            </p>
          </CardContent>
        </Card>
      </div>

      {/* Main Content Grid */}
      <div className="grid gap-6 lg:grid-cols-12">
        {/* Primary Robot & Recent Conversations */}
        <div className="space-y-6 lg:col-span-7">
          <Card>
            <CardHeader className="flex flex-row items-center justify-between">
              <div>
                <CardTitle>Robot Fleet Status</CardTitle>
                <CardDescription>
                  Hardware state synchronized from Java backend
                </CardDescription>
              </div>
              <Link to="/app/robots">
                <Button variant="ghost" size="sm">
                  Manage
                  <ArrowRight className="h-3.5 w-3.5" />
                </Button>
              </Link>
            </CardHeader>
            <CardContent>
              {robotsQuery.isLoading ? (
                <div className="space-y-3">
                  <Skeleton className="h-20 w-full" />
                </div>
              ) : primaryRobot ? (
                <div className="flex flex-col items-start gap-5 sm:flex-row sm:items-center">
                  <NovaFace emotion={primaryRobot.emotionState} size={104} />
                  <div className="min-w-0 flex-1 space-y-2">
                    <div className="flex flex-wrap items-center gap-2">
                      <h4 className="font-semibold text-foreground">
                        {primaryRobot.name}
                      </h4>
                      <Badge
                        variant={
                          primaryRobot.status === "OFFLINE"
                            ? "secondary"
                            : "success"
                        }
                      >
                        {primaryRobot.status}
                      </Badge>
                      <Badge variant="info">{primaryRobot.emotionState}</Badge>
                    </div>
                    <p className="font-mono text-xs text-muted-foreground">
                      UID: {primaryRobot.hardwareUid}
                      {primaryRobot.firmwareVersion
                        ? ` · FW ${primaryRobot.firmwareVersion}`
                        : ""}
                    </p>
                    <p className="text-xs text-muted-foreground tabular-nums">
                      Volume {primaryRobot.volume}% · Brightness{" "}
                      {primaryRobot.brightness}% · Last seen{" "}
                      {formatRelativeTime(primaryRobot.lastSeenAt)}
                    </p>
                  </div>
                </div>
              ) : (
                <div className="rounded-xl border border-dashed border-border p-6 text-center">
                  <p className="text-sm font-medium text-foreground">
                    No robots paired yet
                  </p>
                  <p className="mt-1 text-xs text-muted-foreground">
                    Generate a one-time pairing token to bind an ESP32-S3 robot
                    or the Python robot simulator.
                  </p>
                  <Link to="/app/robots" className="mt-3 inline-block">
                    <Button size="sm" variant="outline">
                      Go to Robot Pairing
                    </Button>
                  </Link>
                </div>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardHeader className="flex flex-row items-center justify-between">
              <div>
                <CardTitle>Recent Conversations</CardTitle>
                <CardDescription>
                  Persisted turns in PostgreSQL core schema
                </CardDescription>
              </div>
              <Link to="/app/chat">
                <Button variant="ghost" size="sm">
                  View all
                  <ArrowRight className="h-3.5 w-3.5" />
                </Button>
              </Link>
            </CardHeader>
            <CardContent>
              {conversationsQuery.isLoading ? (
                <div className="space-y-2">
                  <Skeleton className="h-12 w-full" />
                  <Skeleton className="h-12 w-full" />
                </div>
              ) : conversations.length === 0 ? (
                <p className="text-sm text-muted-foreground">
                  No conversations yet. Start a text or Push-to-Talk voice
                  session in AI Chat.
                </p>
              ) : (
                <ul className="divide-y divide-border">
                  {conversations.slice(0, 5).map((conv) => (
                    <li
                      key={conv.id}
                      className="flex items-center justify-between gap-4 py-3 first:pt-0 last:pb-0"
                    >
                      <div className="min-w-0">
                        <p className="truncate text-sm font-medium text-foreground">
                          {conv.title}
                        </p>
                        <p className="text-xs text-muted-foreground">
                          Updated{" "}
                          {formatRelativeTime(conv.updatedAt ?? conv.createdAt)}
                        </p>
                      </div>
                      <Link to={`/app/chat?id=${conv.id}`}>
                        <Button variant="outline" size="sm">
                          Open
                        </Button>
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </div>

        {/* Live WebSocket Feed */}
        <div className="lg:col-span-5">
          <Card className="h-full">
            <CardHeader className="flex flex-row items-center justify-between">
              <div>
                <CardTitle className="flex items-center gap-2">
                  <Activity className="h-4 w-4 text-primary" />
                  Live Workspace Events
                </CardTitle>
                <CardDescription>
                  Tenant-isolated stream from /ws/client
                </CardDescription>
              </div>
              {events.length > 0 && (
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={clearEvents}
                  aria-label="Clear live events"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </Button>
              )}
            </CardHeader>
            <CardContent>
              {events.length === 0 ? (
                <div className="rounded-xl border border-dashed border-border p-6 text-center text-xs text-muted-foreground">
                  Waiting for realtime robot or IoT device events over{" "}
                  <code className="font-mono">/ws/client</code>.
                </div>
              ) : (
                <ul className="max-h-96 space-y-2.5 overflow-y-auto pr-1">
                  {events.map((ev) => (
                    <li
                      key={ev.eventId}
                      className="rounded-lg border border-border bg-muted/40 p-3 text-xs"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <Badge variant="info" className="font-mono text-[10px]">
                          {ev.eventType}
                        </Badge>
                        <span className="text-[11px] text-muted-foreground tabular-nums">
                          {formatTimestamp(ev.occurredAt)}
                        </span>
                      </div>
                      <pre className="mt-2 overflow-x-auto font-mono text-[11px] text-muted-foreground">
                        {JSON.stringify(ev.payload)}
                      </pre>
                    </li>
                  ))}
                </ul>
              )}
            </CardContent>
          </Card>
        </div>
      </div>

      {/* Honest Upcoming Roadmap Section */}
      <div className="space-y-3 pt-2">
        <div className="flex items-center gap-2">
          <Sparkles className="h-4 w-4 text-muted-foreground" />
          <h2 className="text-sm font-semibold uppercase tracking-wider text-muted-foreground">
            Upcoming Platform Modules (Not Yet Implemented)
          </h2>
        </div>
        <div className="grid gap-4 md:grid-cols-3">
          {UPCOMING_ROADMAP.map((item) => (
            <Card key={item.phase} className="border-dashed bg-muted/20">
              <CardHeader className="pb-2">
                <div className="flex items-center justify-between">
                  <CardTitle className="text-sm">{item.title}</CardTitle>
                  <Badge variant="outline">{item.phase} · Upcoming</Badge>
                </div>
              </CardHeader>
              <CardContent className="text-xs leading-relaxed text-muted-foreground">
                {item.description}
              </CardContent>
            </Card>
          ))}
        </div>
      </div>
    </div>
  );
}
