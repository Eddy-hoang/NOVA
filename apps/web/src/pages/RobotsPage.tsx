import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import {
  Bot,
  Check,
  Copy,
  KeyRound,
  RefreshCw,
  Sliders,
  SunMedium,
  Volume2,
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
import { Dialog } from "@/components/ui/Dialog";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import { robotsApi } from "@/lib/api";
import {
  ALL_ROBOT_EMOTIONS,
  type PairingTokenResponse,
  type RobotEmotion,
} from "@/lib/types";
import { formatRelativeTime, formatTimestamp } from "@/lib/utils";

export function RobotsPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();

  const [selectedRobotId, setSelectedRobotId] = useState<string | null>(null);
  const [pairingDialogOpen, setPairingDialogOpen] = useState(false);
  const [pairingToken, setPairingToken] = useState<PairingTokenResponse | null>(
    null
  );
  const [copiedCode, setCopiedCode] = useState(false);

  const [volumeDraft, setVolumeDraft] = useState<number>(65);
  const [brightnessDraft, setBrightnessDraft] = useState<number>(80);
  const [previewEmotion, setPreviewEmotion] = useState<RobotEmotion | null>(
    null
  );

  const robotsQuery = useQuery({
    queryKey: ["robots"],
    queryFn: () => robotsApi.list(),
  });

  const robots = robotsQuery.data?.items ?? [];
  const selectedRobot =
    robots.find((r) => r.id === selectedRobotId) ?? robots[0] ?? null;

  useEffect(() => {
    if (selectedRobot) {
      setSelectedRobotId(selectedRobot.id);
      setVolumeDraft(selectedRobot.volume);
      setBrightnessDraft(selectedRobot.brightness);
      setPreviewEmotion(null);
    }
  }, [selectedRobot?.id, selectedRobot?.volume, selectedRobot?.brightness]);

  const eventsQuery = useQuery({
    queryKey: ["robot-events", selectedRobot?.id],
    queryFn: () => robotsApi.getEvents(selectedRobot!.id),
    enabled: Boolean(selectedRobot?.id),
  });

  const pairingMutation = useMutation({
    mutationFn: () => robotsApi.createPairingToken(),
    onSuccess: (data) => {
      setPairingToken(data);
      setPairingDialogOpen(true);
      setCopiedCode(false);
      pushToast({
        title: "Pairing code generated",
        description: `Code ${data.pairingCode} is valid for 10 minutes.`,
        tone: "success",
      });
    },
  });

  const settingsMutation = useMutation({
    mutationFn: ({
      robotId,
      volume,
      brightness,
    }: {
      robotId: string;
      volume: number;
      brightness: number;
    }) => robotsApi.updateSettings(robotId, { volume, brightness }),
    onSuccess: (updated) => {
      void queryClient.invalidateQueries({ queryKey: ["robots"] });
      void queryClient.invalidateQueries({
        queryKey: ["robot-events", updated.id],
      });
      pushToast({
        title: "Robot settings updated",
        description: `${updated.name}: Volume ${updated.volume}%, Brightness ${updated.brightness}%.`,
        tone: "success",
      });
    },
  });

  async function copyPairingCode() {
    if (!pairingToken) return;
    try {
      await navigator.clipboard.writeText(pairingToken.pairingCode);
      setCopiedCode(true);
      window.setTimeout(() => setCopiedCode(false), 2000);
    } catch {
      // ignore clipboard restrictions
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Robots</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Pair ESP32-S3 or simulated NOVA robots, adjust volume &amp; display
            brightness, and inspect device event logs.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => void robotsQuery.refetch()}
          >
            <RefreshCw className="h-4 w-4" />
            Refresh
          </Button>
          <Button
            size="sm"
            onClick={() => pairingMutation.mutate()}
            disabled={pairingMutation.isPending}
          >
            <KeyRound className="h-4 w-4" />
            {pairingMutation.isPending
              ? "Generating..."
              : "Generate Pairing Code"}
          </Button>
        </div>
      </div>

      {(robotsQuery.error ||
        pairingMutation.error ||
        settingsMutation.error) && (
        <ProblemAlert
          error={
            robotsQuery.error ??
            pairingMutation.error ??
            settingsMutation.error
          }
        />
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Robot List */}
        <div className="space-y-3 lg:col-span-4">
          <h2 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
            Registered Fleet ({robots.length})
          </h2>

          {robotsQuery.isLoading ? (
            <div className="space-y-3">
              <Skeleton className="h-24 w-full" />
              <Skeleton className="h-24 w-full" />
            </div>
          ) : robots.length === 0 ? (
            <Card className="border-dashed">
              <CardContent className="p-6 text-center text-sm text-muted-foreground">
                No robots provisioned in this tenant yet. Click{" "}
                <strong className="text-foreground">
                  Generate Pairing Code
                </strong>{" "}
                to bind your first robot.
              </CardContent>
            </Card>
          ) : (
            <div className="space-y-2.5">
              {robots.map((robot) => {
                const isSelected = selectedRobot?.id === robot.id;
                return (
                  <button
                    key={robot.id}
                    type="button"
                    onClick={() => setSelectedRobotId(robot.id)}
                    className={`w-full rounded-xl border p-4 text-left transition-colors ${
                      isSelected
                        ? "border-primary bg-primary/5"
                        : "border-border bg-card hover:bg-muted/40"
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex items-center gap-2.5">
                        <Bot className="h-4 w-4 shrink-0 text-primary" />
                        <span className="font-semibold text-sm text-foreground">
                          {robot.name}
                        </span>
                      </div>
                      <Badge
                        variant={
                          robot.status === "OFFLINE" ? "secondary" : "success"
                        }
                      >
                        {robot.status}
                      </Badge>
                    </div>
                    <p className="mt-2 font-mono text-xs text-muted-foreground">
                      {robot.hardwareUid}
                    </p>
                    <div className="mt-2 flex items-center justify-between text-xs text-muted-foreground tabular-nums">
                      <span>Emotion: {robot.emotionState}</span>
                      <span>{formatRelativeTime(robot.lastSeenAt)}</span>
                    </div>
                  </button>
                );
              })}
            </div>
          )}
        </div>

        {/* Selected Robot Detail, Settings & Events */}
        <div className="space-y-6 lg:col-span-8">
          {selectedRobot ? (
            <>
              <Card>
                <CardHeader>
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div>
                      <CardTitle>{selectedRobot.name}</CardTitle>
                      <CardDescription className="font-mono text-xs">
                        {selectedRobot.hardwareUid}
                        {selectedRobot.firmwareVersion
                          ? ` · Firmware ${selectedRobot.firmwareVersion}`
                          : ""}
                      </CardDescription>
                    </div>
                    <div className="flex items-center gap-2">
                      <Badge
                        variant={
                          selectedRobot.status === "OFFLINE"
                            ? "secondary"
                            : "success"
                        }
                      >
                        {selectedRobot.status}
                      </Badge>
                      <Badge variant="info">
                        Live: {selectedRobot.emotionState}
                      </Badge>
                    </div>
                  </div>
                </CardHeader>

                <CardContent className="grid gap-6 md:grid-cols-2">
                  {/* Face Preview */}
                  <div className="flex flex-col items-center gap-4 rounded-xl border border-border bg-muted/25 p-4">
                    <NovaFace
                      emotion={previewEmotion ?? selectedRobot.emotionState}
                      size={168}
                      micActive={
                        (previewEmotion ?? selectedRobot.emotionState) ===
                        "LISTENING"
                      }
                    />
                    <div className="w-full space-y-2">
                      <div className="flex items-center justify-between text-xs">
                        <span className="font-medium text-muted-foreground">
                          Local Expression Preview
                        </span>
                        {previewEmotion && (
                          <button
                            type="button"
                            onClick={() => setPreviewEmotion(null)}
                            className="text-primary hover:underline"
                          >
                            Reset to live
                          </button>
                        )}
                      </div>
                      <div className="flex flex-wrap gap-1">
                        {ALL_ROBOT_EMOTIONS.map((em) => {
                          const active =
                            (previewEmotion ?? selectedRobot.emotionState) ===
                            em;
                          return (
                            <button
                              key={em}
                              type="button"
                              onClick={() => setPreviewEmotion(em)}
                              className={`rounded border px-2 py-0.5 font-mono text-[10px] ${
                                active
                                  ? "border-primary bg-primary/15 text-primary font-semibold"
                                  : "border-border bg-background text-muted-foreground hover:text-foreground"
                              }`}
                            >
                              {em}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  </div>

                  {/* Settings Controls */}
                  <div className="flex flex-col justify-between space-y-5">
                    <div className="space-y-4">
                      <div className="flex items-center gap-2 text-sm font-semibold">
                        <Sliders className="h-4 w-4 text-primary" />
                        Hardware Controls
                      </div>

                      <div className="space-y-2">
                        <div className="flex items-center justify-between text-sm">
                          <label
                            htmlFor="robot-volume-slider"
                            className="flex items-center gap-1.5 font-medium"
                          >
                            <Volume2 className="h-4 w-4 text-muted-foreground" />
                            Speaker Volume
                          </label>
                          <span
                            className="font-mono text-xs font-semibold tabular-nums"
                            data-testid="robot-volume-value"
                          >
                            {volumeDraft}%
                          </span>
                        </div>
                        <input
                          id="robot-volume-slider"
                          type="range"
                          min={0}
                          max={100}
                          value={volumeDraft}
                          onChange={(e) =>
                            setVolumeDraft(Number(e.target.value))
                          }
                          className="h-2 w-full cursor-pointer accent-primary"
                        />
                      </div>

                      <div className="space-y-2">
                        <div className="flex items-center justify-between text-sm">
                          <label
                            htmlFor="robot-brightness-slider"
                            className="flex items-center gap-1.5 font-medium"
                          >
                            <SunMedium className="h-4 w-4 text-muted-foreground" />
                            Display Brightness
                          </label>
                          <span
                            className="font-mono text-xs font-semibold tabular-nums"
                            data-testid="robot-brightness-value"
                          >
                            {brightnessDraft}%
                          </span>
                        </div>
                        <input
                          id="robot-brightness-slider"
                          type="range"
                          min={0}
                          max={100}
                          value={brightnessDraft}
                          onChange={(e) =>
                            setBrightnessDraft(Number(e.target.value))
                          }
                          className="h-2 w-full cursor-pointer accent-primary"
                        />
                      </div>
                    </div>

                    <div className="space-y-2">
                      <Button
                        className="w-full"
                        disabled={settingsMutation.isPending}
                        onClick={() =>
                          settingsMutation.mutate({
                            robotId: selectedRobot.id,
                            volume: volumeDraft,
                            brightness: brightnessDraft,
                          })
                        }
                      >
                        {settingsMutation.isPending
                          ? "Saving settings..."
                          : "Save Robot Settings"}
                      </Button>
                      <p className="text-[11px] text-muted-foreground">
                        Persists to PostgreSQL and pushes{" "}
                        <code className="font-mono">SET_VOLUME</code> /{" "}
                        <code className="font-mono">SET_BRIGHTNESS</code> over
                        WebSocket if the robot is connected.
                      </p>
                    </div>
                  </div>
                </CardContent>
              </Card>

              {/* Events Log */}
              <Card>
                <CardHeader className="flex flex-row items-center justify-between">
                  <div>
                    <CardTitle>Robot Events Log</CardTitle>
                    <CardDescription>
                      Latest 50 persisted events from{" "}
                      <code className="font-mono">
                        GET /api/v1/robots/{selectedRobot.id.slice(0, 8)}…/events
                      </code>
                    </CardDescription>
                  </div>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => void eventsQuery.refetch()}
                  >
                    <RefreshCw className="h-3.5 w-3.5" />
                  </Button>
                </CardHeader>
                <CardContent>
                  {eventsQuery.isLoading ? (
                    <div className="space-y-2">
                      <Skeleton className="h-10 w-full" />
                      <Skeleton className="h-10 w-full" />
                    </div>
                  ) : (eventsQuery.data?.items ?? []).length === 0 ? (
                    <p className="text-sm text-muted-foreground">
                      No events recorded for this robot yet.
                    </p>
                  ) : (
                    <ul className="divide-y divide-border text-xs">
                      {(eventsQuery.data?.items ?? []).map((ev) => (
                        <li
                          key={ev.id}
                          className="flex flex-col justify-between gap-1 py-2.5 sm:flex-row sm:items-center"
                        >
                          <div className="flex items-center gap-2">
                            <Badge variant="outline" className="font-mono">
                              {ev.eventType}
                            </Badge>
                            <span className="font-mono text-muted-foreground">
                              {ev.payload}
                            </span>
                          </div>
                          <span className="shrink-0 text-muted-foreground tabular-nums">
                            {formatTimestamp(ev.createdAt)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  )}
                </CardContent>
              </Card>
            </>
          ) : (
            <Card className="border-dashed">
              <CardContent className="flex flex-col items-center gap-4 p-10 text-center">
                <NovaFace emotion="SLEEPING" size={120} />
                <div className="space-y-1">
                  <h3 className="text-base font-semibold">No robot selected</h3>
                  <p className="max-w-md text-sm text-muted-foreground">
                    Generate a short-lived pairing code to connect a physical
                    ESP32-S3 NOVA unit or the Phase 2 robot simulator.
                  </p>
                </div>
                <Button onClick={() => pairingMutation.mutate()}>
                  <KeyRound className="h-4 w-4" />
                  Generate Pairing Code
                </Button>
              </CardContent>
            </Card>
          )}
        </div>
      </div>

      {/* Pairing Code Dialog */}
      <Dialog
        open={pairingDialogOpen}
        onOpenChange={setPairingDialogOpen}
        title="One-Time Robot Pairing Code"
        description="Enter this code on your ESP32-S3 serial console or robot simulator before it expires."
      >
        {pairingToken && (
          <div className="space-y-4">
            <div className="flex items-center justify-between rounded-xl border border-primary/30 bg-primary/8 px-4 py-4">
              <code
                className="font-mono text-2xl font-bold tracking-[0.2em] text-primary"
                data-testid="pairing-code-value"
              >
                {pairingToken.pairingCode}
              </code>
              <Button
                variant="outline"
                size="sm"
                onClick={copyPairingCode}
                aria-label="Copy pairing code"
              >
                {copiedCode ? (
                  <>
                    <Check className="h-3.5 w-3.5" />
                    Copied
                  </>
                ) : (
                  <>
                    <Copy className="h-3.5 w-3.5" />
                    Copy
                  </>
                )}
              </Button>
            </div>
            <div className="space-y-1 text-xs text-muted-foreground">
              <p>
                Expires at:{" "}
                <strong className="text-foreground tabular-nums">
                  {formatTimestamp(pairingToken.expiresAt)}
                </strong>
              </p>
              <p>
                ESP32-S3 serial command:{" "}
                <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-foreground">
                  pair {pairingToken.pairingCode}
                </code>
              </p>
            </div>
            <div className="flex justify-end">
              <Button
                variant="secondary"
                onClick={() => setPairingDialogOpen(false)}
              >
                Done
              </Button>
            </div>
          </div>
        )}
      </Dialog>
    </div>
  );
}
