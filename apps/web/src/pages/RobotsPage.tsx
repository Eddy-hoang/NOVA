import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useEffect, useMemo, useState } from "react";
import {
  Activity,
  Bot,
  Box,
  Check,
  Copy,
  KeyRound,
  MessageSquare,
  Pencil,
  RefreshCw,
  RotateCcw,
  Search,
  Sliders,
  SunMedium,
  Trash2,
  Volume2,
  Wifi,
  WifiOff,
} from "lucide-react";
import { Link } from "react-router-dom";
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
import { Input } from "@/components/ui/Input";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import { robotsApi } from "@/lib/api";
import {
  ALL_ROBOT_EMOTIONS,
  type DeviceEventDto,
  type PairingTokenResponse,
  type RobotEmotion,
} from "@/lib/types";
import { formatRelativeTime, formatTimestamp } from "@/lib/utils";

type FleetStatusFilter = "ALL" | "ONLINE" | "OFFLINE";
type EventCategoryFilter = "ALL" | "CONNECTION" | "SETTINGS" | "COMMANDS";

const VOLUME_PRESETS = [
  { label: "Mute 0%", value: 0 },
  { label: "Normal 65%", value: 65 },
  { label: "Max 100%", value: 100 },
] as const;

const BRIGHTNESS_PRESETS = [
  { label: "Dim 20%", value: 20 },
  { label: "Day 80%", value: 80 },
  { label: "Max 100%", value: 100 },
] as const;

const EVENT_CATEGORY_FILTERS: ReadonlyArray<{
  key: EventCategoryFilter;
  label: string;
}> = [
  { key: "ALL", label: "All" },
  { key: "CONNECTION", label: "Connection" },
  { key: "SETTINGS", label: "Settings" },
  { key: "COMMANDS", label: "Commands" },
];

function classifyEventCategory(eventType: string): EventCategoryFilter {
  const upper = eventType.toUpperCase();
  if (
    upper.includes("CONNECTED") ||
    upper.includes("DISCONNECTED") ||
    upper.includes("PROVISION")
  ) {
    return "CONNECTION";
  }
  if (upper.includes("SETTINGS") || upper.includes("UPDATED")) {
    return "SETTINGS";
  }
  return "COMMANDS";
}

function parseEventPayloadEntries(
  raw: string
): Array<[string, string]> | null {
  try {
    const parsed: unknown = JSON.parse(raw);
    if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
      const entries = Object.entries(parsed as Record<string, unknown>).map(
        ([k, v]): [string, string] => [
          k,
          typeof v === "string" ? v : JSON.stringify(v),
        ]
      );
      return entries.length > 0 ? entries : null;
    }
  } catch {
    // Fallback to raw payload string
  }
  return null;
}

function buildWindowsPairOneLiner(code: string): string {
  return `.\\.venv-tools\\Scripts\\python.exe -c "import serial, time; s=serial.Serial(); s.port='COM11'; s.baudrate=115200; s.dtr=False; s.rts=False; s.timeout=1; s.open(); s.write(b'pair ${code}\\n'); time.sleep(3); print(s.read(4096).decode(errors='replace')); s.close()"`;
}

function EventPayloadView({ ev }: { ev: DeviceEventDto }) {
  const entries = useMemo(
    () => parseEventPayloadEntries(ev.payload),
    [ev.payload]
  );

  if (!entries) {
    return (
      <span className="font-mono text-muted-foreground">{ev.payload}</span>
    );
  }

  return (
    <div className="flex flex-wrap items-center gap-1.5">
      {entries.map(([key, val]) => (
        <span
          key={key}
          className="inline-flex items-center gap-1 rounded border border-border bg-muted/40 px-1.5 py-0.5 font-mono text-[11px] text-muted-foreground"
        >
          <span className="text-foreground/70">{key}:</span>
          <span className="font-medium text-foreground">{val}</span>
        </span>
      ))}
    </div>
  );
}

export function RobotsPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();

  const [selectedRobotId, setSelectedRobotId] = useState<string | null>(null);
  const [fleetSearch, setFleetSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState<FleetStatusFilter>("ALL");
  const [eventFilter, setEventFilter] = useState<EventCategoryFilter>("ALL");

  const [pairingDialogOpen, setPairingDialogOpen] = useState(false);
  const [pairingToken, setPairingToken] = useState<PairingTokenResponse | null>(
    null
  );
  const [copiedCode, setCopiedCode] = useState(false);
  const [copiedOneLiner, setCopiedOneLiner] = useState(false);
  const [copiedUid, setCopiedUid] = useState(false);

  const [renameDialogOpen, setRenameDialogOpen] = useState(false);
  const [renameDraft, setRenameDraft] = useState("");
  const [deleteDialogOpen, setDeleteDialogOpen] = useState(false);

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

  const fleetCounts = useMemo(() => {
    const online = robots.filter((r) => r.status === "ONLINE").length;
    return {
      total: robots.length,
      online,
      offline: robots.length - online,
    };
  }, [robots]);

  const filteredRobots = useMemo(() => {
    const query = fleetSearch.trim().toLowerCase();
    return robots.filter((robot) => {
      if (statusFilter === "ONLINE" && robot.status !== "ONLINE") return false;
      if (statusFilter === "OFFLINE" && robot.status === "ONLINE") return false;
      if (!query) return true;
      return (
        robot.name.toLowerCase().includes(query) ||
        robot.hardwareUid.toLowerCase().includes(query)
      );
    });
  }, [robots, fleetSearch, statusFilter]);

  const selectedRobot =
    filteredRobots.find((r) => r.id === selectedRobotId) ??
    filteredRobots[0] ??
    robots.find((r) => r.id === selectedRobotId) ??
    robots[0] ??
    null;

  useEffect(() => {
    if (selectedRobot) {
      setSelectedRobotId(selectedRobot.id);
      setVolumeDraft(selectedRobot.volume);
      setBrightnessDraft(selectedRobot.brightness);
      setPreviewEmotion(null);
    } else {
      setSelectedRobotId(null);
    }
  }, [selectedRobot?.id, selectedRobot?.volume, selectedRobot?.brightness]);

  const hasUnsavedSettings = Boolean(
    selectedRobot &&
      (volumeDraft !== selectedRobot.volume ||
        brightnessDraft !== selectedRobot.brightness)
  );

  const eventsQuery = useQuery({
    queryKey: ["robot-events", selectedRobot?.id],
    queryFn: () => robotsApi.getEvents(selectedRobot!.id),
    enabled: Boolean(selectedRobot?.id),
  });

  const filteredEvents = useMemo(() => {
    const allEvents = eventsQuery.data?.items ?? [];
    if (eventFilter === "ALL") return allEvents;
    return allEvents.filter(
      (ev) => classifyEventCategory(ev.eventType) === eventFilter
    );
  }, [eventsQuery.data?.items, eventFilter]);

  const pairingMutation = useMutation({
    mutationFn: () => robotsApi.createPairingToken(),
    onSuccess: (data) => {
      setPairingToken(data);
      setPairingDialogOpen(true);
      setCopiedCode(false);
      setCopiedOneLiner(false);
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

  const renameMutation = useMutation({
    mutationFn: ({ robotId, name }: { robotId: string; name: string }) =>
      robotsApi.update(robotId, { name }),
    onSuccess: (updated) => {
      setRenameDialogOpen(false);
      void queryClient.invalidateQueries({ queryKey: ["robots"] });
      void queryClient.invalidateQueries({
        queryKey: ["robot-events", updated.id],
      });
      pushToast({
        title: "Robot renamed",
        description: `Display name updated to "${updated.name}".`,
        tone: "success",
      });
    },
  });

  const deleteMutation = useMutation({
    mutationFn: (robotId: string) => robotsApi.remove(robotId),
    onSuccess: (_data, deletedId) => {
      setDeleteDialogOpen(false);
      if (selectedRobotId === deletedId) {
        setSelectedRobotId(null);
      }
      void queryClient.invalidateQueries({ queryKey: ["robots"] });
      queryClient.removeQueries({ queryKey: ["robot-events", deletedId] });
      pushToast({
        title: "Robot removed",
        description:
          "Device credentials revoked and robot removed from your fleet.",
        tone: "success",
      });
    },
  });

  async function copyToClipboard(
    text: string,
    onFlag: (value: boolean) => void
  ) {
    try {
      await navigator.clipboard.writeText(text);
      onFlag(true);
      window.setTimeout(() => onFlag(false), 2000);
    } catch {
      // Ignore clipboard restrictions
    }
  }

  function openRenameDialog() {
    if (!selectedRobot) return;
    renameMutation.reset();
    setRenameDraft(selectedRobot.name);
    setRenameDialogOpen(true);
  }

  function handleRenameSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (!selectedRobot) return;
    const trimmed = renameDraft.trim();
    if (!trimmed) return;
    renameMutation.mutate({ robotId: selectedRobot.id, name: trimmed });
  }

  const combinedError =
    robotsQuery.error ??
    pairingMutation.error ??
    settingsMutation.error ??
    renameMutation.error ??
    deleteMutation.error;

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Robots</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Pair ESP32-S3 or simulated NOVA robots, adjust volume &amp; display
            brightness, manage fleet identity, and inspect device event logs.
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

      {/* Fleet Summary Strip */}
      <div className="grid grid-cols-3 gap-3">
        <Card>
          <CardContent className="flex items-center justify-between p-3.5">
            <div>
              <p className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                Total Robots
              </p>
              <p
                className="mt-0.5 text-xl font-semibold tabular-nums"
                data-testid="fleet-total-count"
              >
                {fleetCounts.total}
              </p>
            </div>
            <Bot className="h-5 w-5 text-primary/80" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center justify-between p-3.5">
            <div>
              <p className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                Online
              </p>
              <p
                className="mt-0.5 text-xl font-semibold text-emerald-500 tabular-nums"
                data-testid="fleet-online-count"
              >
                {fleetCounts.online}
              </p>
            </div>
            <Wifi className="h-5 w-5 text-emerald-500/80" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center justify-between p-3.5">
            <div>
              <p className="text-[11px] font-medium uppercase tracking-wider text-muted-foreground">
                Offline
              </p>
              <p
                className="mt-0.5 text-xl font-semibold text-muted-foreground tabular-nums"
                data-testid="fleet-offline-count"
              >
                {fleetCounts.offline}
              </p>
            </div>
            <WifiOff className="h-5 w-5 text-muted-foreground/70" />
          </CardContent>
        </Card>
      </div>

      {combinedError && <ProblemAlert error={combinedError} />}

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Robot List & Filters */}
        <div className="space-y-3 lg:col-span-4">
          <h2 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
            Registered Fleet ({robots.length})
          </h2>

          {robots.length > 0 && (
            <div className="space-y-2">
              <div className="relative">
                <Search className="pointer-events-none absolute left-2.5 top-2.5 h-4 w-4 text-muted-foreground" />
                <Input
                  value={fleetSearch}
                  onChange={(e) => setFleetSearch(e.target.value)}
                  placeholder="Search name or UID..."
                  aria-label="Search robots"
                  className="h-9 pl-8 text-xs"
                />
              </div>
              <div
                className="flex items-center gap-1"
                role="group"
                aria-label="Filter robots by status"
              >
                {(["ALL", "ONLINE", "OFFLINE"] as const).map((tab) => {
                  const active = statusFilter === tab;
                  const label =
                    tab === "ALL"
                      ? `All (${fleetCounts.total})`
                      : tab === "ONLINE"
                        ? `Online (${fleetCounts.online})`
                        : `Offline (${fleetCounts.offline})`;
                  return (
                    <button
                      key={tab}
                      type="button"
                      onClick={() => setStatusFilter(tab)}
                      className={`rounded-md border px-2.5 py-1 text-xs font-medium transition-colors ${
                        active
                          ? "border-primary bg-primary/15 text-primary"
                          : "border-border bg-card text-muted-foreground hover:text-foreground"
                      }`}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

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
          ) : filteredRobots.length === 0 ? (
            <Card className="border-dashed">
              <CardContent className="p-6 text-center text-xs text-muted-foreground">
                No robots match your current search or filter.
              </CardContent>
            </Card>
          ) : (
            <div className="space-y-2.5">
              {filteredRobots.map((robot) => {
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
                        <span className="text-sm font-semibold text-foreground">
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
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <CardTitle>{selectedRobot.name}</CardTitle>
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
                      <div className="flex flex-wrap items-center gap-1.5">
                        <CardDescription className="font-mono text-xs">
                          {selectedRobot.hardwareUid}
                          {selectedRobot.firmwareVersion
                            ? ` · Firmware ${selectedRobot.firmwareVersion}`
                            : ""}
                        </CardDescription>
                        <button
                          type="button"
                          onClick={() =>
                            void copyToClipboard(
                              selectedRobot.hardwareUid,
                              setCopiedUid
                            )
                          }
                          aria-label="Copy hardware UID"
                          className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] text-muted-foreground hover:bg-muted hover:text-foreground"
                        >
                          {copiedUid ? (
                            <>
                              <Check className="h-3 w-3 text-emerald-500" />
                              Copied
                            </>
                          ) : (
                            <>
                              <Copy className="h-3 w-3" />
                              UID
                            </>
                          )}
                        </button>
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5">
                      <Link
                        to="/app/chat"
                        className="inline-flex h-8 items-center gap-1.5 rounded-md border border-input bg-card px-2.5 text-xs font-medium text-foreground transition-colors hover:bg-muted/70"
                      >
                        <MessageSquare className="h-3.5 w-3.5" />
                        AI Chat
                      </Link>
                      <Link
                        to="/app/digital-twin"
                        className="inline-flex h-8 items-center gap-1.5 rounded-md border border-input bg-card px-2.5 text-xs font-medium text-foreground transition-colors hover:bg-muted/70"
                      >
                        <Box className="h-3.5 w-3.5" />
                        3D Twin
                      </Link>
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={openRenameDialog}
                        aria-label="Rename robot"
                      >
                        <Pencil className="h-3.5 w-3.5" />
                        Rename
                      </Button>
                      <Button
                        variant="outline"
                        size="sm"
                        onClick={() => {
                          deleteMutation.reset();
                          setDeleteDialogOpen(true);
                        }}
                        aria-label="Delete robot"
                        className="border-destructive/40 text-destructive hover:bg-destructive/10"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                        Unpair
                      </Button>
                    </div>
                  </div>
                </CardHeader>

                <CardContent className="space-y-6">
                  <div className="grid gap-6 md:grid-cols-2">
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
                                    ? "border-primary bg-primary/15 font-semibold text-primary"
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
                        <div className="flex items-center justify-between gap-2">
                          <div className="flex items-center gap-2 text-sm font-semibold">
                            <Sliders className="h-4 w-4 text-primary" />
                            Hardware Controls
                          </div>
                          {hasUnsavedSettings && (
                            <div className="flex items-center gap-1.5">
                              <Badge variant="warning">Unsaved</Badge>
                              <button
                                type="button"
                                onClick={() => {
                                  setVolumeDraft(selectedRobot.volume);
                                  setBrightnessDraft(selectedRobot.brightness);
                                }}
                                aria-label="Reset hardware controls"
                                className="inline-flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
                              >
                                <RotateCcw className="h-3 w-3" />
                                Reset
                              </button>
                            </div>
                          )}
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
                          <div className="flex flex-wrap gap-1.5">
                            {VOLUME_PRESETS.map((preset) => (
                              <button
                                key={preset.label}
                                type="button"
                                onClick={() => setVolumeDraft(preset.value)}
                                className={`rounded border px-2 py-0.5 text-[11px] transition-colors ${
                                  volumeDraft === preset.value
                                    ? "border-primary bg-primary/15 font-medium text-primary"
                                    : "border-border bg-background text-muted-foreground hover:text-foreground"
                                }`}
                              >
                                {preset.label}
                              </button>
                            ))}
                          </div>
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
                          <div className="flex flex-wrap gap-1.5">
                            {BRIGHTNESS_PRESETS.map((preset) => (
                              <button
                                key={preset.label}
                                type="button"
                                onClick={() =>
                                  setBrightnessDraft(preset.value)
                                }
                                className={`rounded border px-2 py-0.5 text-[11px] transition-colors ${
                                  brightnessDraft === preset.value
                                    ? "border-primary bg-primary/15 font-medium text-primary"
                                    : "border-border bg-background text-muted-foreground hover:text-foreground"
                                }`}
                              >
                                {preset.label}
                              </button>
                            ))}
                          </div>
                        </div>
                      </div>

                      <div className="space-y-2">
                        {selectedRobot.status === "OFFLINE" && (
                          <div className="rounded-lg border border-amber-500/30 bg-amber-500/10 px-3 py-2 text-[11px] text-amber-800 dark:text-amber-300">
                            Robot is currently <strong>OFFLINE</strong>. Changes
                            will persist to PostgreSQL and sync when the robot
                            reconnects over WebSocket.
                          </div>
                        )}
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
                  </div>

                  {/* Hardware Metadata & Sync Diagnostics */}
                  <div className="rounded-xl border border-border bg-muted/20 p-4">
                    <div className="mb-3 flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-muted-foreground">
                      <Activity className="h-3.5 w-3.5 text-primary" />
                      Hardware Metadata &amp; Live Sync
                    </div>
                    <dl className="grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
                      <div>
                        <dt className="text-muted-foreground">Robot ID</dt>
                        <dd className="mt-0.5 truncate font-mono font-medium text-foreground">
                          {selectedRobot.id}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-muted-foreground">Firmware</dt>
                        <dd className="mt-0.5 font-mono font-medium text-foreground">
                          {selectedRobot.firmwareVersion ?? "Unknown"}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-muted-foreground">Live State</dt>
                        <dd className="mt-0.5 font-medium text-foreground">
                          {selectedRobot.status} · {selectedRobot.emotionState}
                        </dd>
                      </div>
                      <div>
                        <dt className="text-muted-foreground">Last Seen</dt>
                        <dd className="mt-0.5 font-medium text-foreground tabular-nums">
                          {selectedRobot.lastSeenAt
                            ? `${formatRelativeTime(selectedRobot.lastSeenAt)} (${formatTimestamp(selectedRobot.lastSeenAt)})`
                            : "Never"}
                        </dd>
                      </div>
                    </dl>
                  </div>
                </CardContent>
              </Card>

              {/* Events Log */}
              <Card>
                <CardHeader className="flex flex-col justify-between gap-3 sm:flex-row sm:items-center">
                  <div>
                    <CardTitle>Robot Events Log</CardTitle>
                    <CardDescription>
                      Latest 50 persisted events from{" "}
                      <code className="font-mono">
                        GET /api/v1/robots/{selectedRobot.id.slice(0, 8)}…/events
                      </code>
                    </CardDescription>
                  </div>
                  <div className="flex flex-wrap items-center gap-1.5">
                    {EVENT_CATEGORY_FILTERS.map((cat) => {
                      const active = eventFilter === cat.key;
                      return (
                        <button
                          key={cat.key}
                          type="button"
                          onClick={() => setEventFilter(cat.key)}
                          className={`rounded-md border px-2.5 py-1 text-xs font-medium transition-colors ${
                            active
                              ? "border-primary bg-primary/15 text-primary"
                              : "border-border bg-card text-muted-foreground hover:text-foreground"
                          }`}
                        >
                          {cat.label}
                        </button>
                      );
                    })}
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label="Refresh robot events"
                      onClick={() => void eventsQuery.refetch()}
                    >
                      <RefreshCw className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                </CardHeader>
                <CardContent>
                  {eventsQuery.isLoading ? (
                    <div className="space-y-2">
                      <Skeleton className="h-10 w-full" />
                      <Skeleton className="h-10 w-full" />
                    </div>
                  ) : filteredEvents.length === 0 ? (
                    <p className="text-sm text-muted-foreground">
                      {(eventsQuery.data?.items ?? []).length === 0
                        ? "No events recorded for this robot yet."
                        : "No events match the selected category filter."}
                    </p>
                  ) : (
                    <ul className="divide-y divide-border text-xs">
                      {filteredEvents.map((ev) => (
                        <li
                          key={ev.id}
                          className="flex flex-col justify-between gap-2 py-2.5 sm:flex-row sm:items-center"
                        >
                          <div className="flex flex-wrap items-center gap-2">
                            <Badge variant="outline" className="font-mono">
                              {ev.eventType}
                            </Badge>
                            <EventPayloadView ev={ev} />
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
                onClick={() =>
                  void copyToClipboard(pairingToken.pairingCode, setCopiedCode)
                }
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
            <div className="space-y-2 text-xs text-muted-foreground">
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
              <div className="space-y-1.5 rounded-lg border border-border bg-muted/30 p-3">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-medium text-foreground">
                    Windows USB Serial One-Liner (COM11)
                  </span>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() =>
                      void copyToClipboard(
                        buildWindowsPairOneLiner(pairingToken.pairingCode),
                        setCopiedOneLiner
                      )
                    }
                    aria-label="Copy Windows serial pair command"
                  >
                    {copiedOneLiner ? (
                      <>
                        <Check className="h-3.5 w-3.5" />
                        Copied
                      </>
                    ) : (
                      <>
                        <Copy className="h-3.5 w-3.5" />
                        Copy command
                      </>
                    )}
                  </Button>
                </div>
                <pre className="overflow-x-auto whitespace-pre-wrap break-all font-mono text-[11px] text-muted-foreground">
                  {buildWindowsPairOneLiner(pairingToken.pairingCode)}
                </pre>
              </div>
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

      {/* Rename Robot Dialog */}
      <Dialog
        open={renameDialogOpen}
        onOpenChange={setRenameDialogOpen}
        title="Edit Robot Name"
        description="Update the display name for this robot in your workspace."
      >
        <form onSubmit={handleRenameSubmit} className="space-y-4">
          <div className="space-y-1.5">
            <label
              htmlFor="robot-rename-input"
              className="text-xs font-medium text-foreground"
            >
              Robot Name
            </label>
            <Input
              id="robot-rename-input"
              value={renameDraft}
              onChange={(e) => setRenameDraft(e.target.value)}
              maxLength={100}
              required
              placeholder="e.g. NOVA Study Buddy"
              autoFocus
            />
          </div>
          {renameMutation.error && (
            <ProblemAlert error={renameMutation.error} />
          )}
          <div className="flex justify-end gap-2">
            <Button
              variant="outline"
              onClick={() => setRenameDialogOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="submit"
              disabled={renameMutation.isPending || !renameDraft.trim()}
            >
              {renameMutation.isPending ? "Saving..." : "Save Name"}
            </Button>
          </div>
        </form>
      </Dialog>

      {/* Delete / Unpair Confirmation Dialog */}
      <Dialog
        open={deleteDialogOpen}
        onOpenChange={setDeleteDialogOpen}
        title="Unpair & Delete Robot"
        description={
          selectedRobot
            ? `Remove "${selectedRobot.name}" (${selectedRobot.hardwareUid}) from this tenant?`
            : undefined
        }
      >
        <div className="space-y-4">
          <p className="text-sm text-muted-foreground">
            This action revokes the robot&apos;s device token, immediately
            disconnects any active{" "}
            <code className="font-mono">/ws/robot</code> session, and clears its
            device logs. You can re-pair the hardware later with a new pairing
            code.
          </p>
          {deleteMutation.error && (
            <ProblemAlert error={deleteMutation.error} />
          )}
          <div className="flex justify-end gap-2">
            <Button
              variant="outline"
              onClick={() => setDeleteDialogOpen(false)}
            >
              Cancel
            </Button>
            <Button
              variant="destructive"
              disabled={deleteMutation.isPending || !selectedRobot}
              onClick={() => {
                if (selectedRobot) {
                  deleteMutation.mutate(selectedRobot.id);
                }
              }}
            >
              {deleteMutation.isPending ? "Removing..." : "Confirm Delete"}
            </Button>
          </div>
        </div>
      </Dialog>
    </div>
  );
}
