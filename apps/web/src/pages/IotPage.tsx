import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import {
  Check,
  CheckCircle2,
  Clock,
  Copy,
  Cpu,
  DoorOpen,
  Fan,
  Lightbulb,
  Pencil,
  Plug,
  Plus,
  Power,
  PowerOff,
  Radio,
  RefreshCw,
  Search,
  Terminal,
  Trash2,
  XCircle,
} from "lucide-react";
import { roomsApi } from "@/api/smartHubApi";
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
import { devicesApi } from "@/lib/api";
import { useAuth } from "@/lib/auth";
import type {
  DeviceCommandAction,
  DeviceCommandHistoryItem,
  DeviceCommandStatus,
  IotDeviceDto,
  IotDeviceType,
} from "@/lib/types";
import { formatTimestamp, generateUuid } from "@/lib/utils";
import { useRealtime } from "@/lib/ws";

const createDeviceSchema = z.object({
  deviceCode: z
    .string()
    .trim()
    .min(2, "Device code must be at least 2 characters.")
    .max(64, "Device code must be at most 64 characters."),
  name: z
    .string()
    .trim()
    .min(2, "Device name must be at least 2 characters.")
    .max(80, "Device name must be at most 80 characters."),
  deviceType: z.enum(["LIGHT", "FAN", "PLUG", "SENSOR"]),
  roomName: z.string().trim().max(64).optional(),
});

const editDeviceSchema = z.object({
  name: z
    .string()
    .trim()
    .min(2, "Device name must be at least 2 characters.")
    .max(100, "Device name must be at most 100 characters."),
  roomName: z.string().trim().max(64).optional(),
});

type CreateDeviceForm = z.infer<typeof createDeviceSchema>;
type EditDeviceForm = z.infer<typeof editDeviceSchema>;

interface TrackedCommand extends DeviceCommandHistoryItem {
  deviceName: string;
}

function DeviceTelemetry({ deviceId }: { deviceId: string }) {
  const [open, setOpen] = useState(false);
  const [metric, setMetric] = useState("");
  const history = useQuery({
    queryKey: ["devices", deviceId, "telemetry"],
    queryFn: () => devicesApi.telemetry(deviceId),
    enabled: open,
    refetchInterval: open ? 15000 : false,
  });
  const series = new Map<string, { time: string; value: number }[]>();
  for (const point of [...(history.data ?? [])].reverse()) {
    for (const [key, value] of Object.entries({
      ...point.metrics,
      rssiDbm: point.rssiDbm,
    })) {
      if (typeof value !== "number" || !Number.isFinite(value)) continue;
      const points = series.get(key) ?? [];
      points.push({ time: point.recordedAt, value });
      series.set(key, points);
    }
  }
  const selected = series.has(metric)
    ? metric
    : (series.keys().next().value ?? "");
  const values = series.get(selected) ?? [];
  const min = values.length
    ? Math.min(...values.map(({ value }) => value))
    : 0;
  const max = values.length
    ? Math.max(...values.map(({ value }) => value))
    : 0;

  return (
    <details
      className="rounded-lg border border-border px-3 py-2 text-sm"
      onToggle={(event) => setOpen(event.currentTarget.open)}
    >
      <summary className="cursor-pointer select-none font-medium text-foreground">
        Telemetry history
      </summary>
      {open && history.isPending && <p role="status">Loading readings…</p>}
      {open && history.isError && <ProblemAlert error={history.error} />}
      {open && history.isSuccess && values.length === 0 && (
        <p className="mt-1 text-xs text-muted-foreground">
          No numeric readings yet.
        </p>
      )}
      {open && values.length > 0 && (
        <div className="mt-2 space-y-2">
          <label className="flex items-center gap-2 text-xs">
            Metric
            <select
              className="rounded border border-border bg-background px-2 py-1 text-xs"
              value={selected}
              onChange={(event) => setMetric(event.target.value)}
            >
              {[...series.keys()].map((key) => (
                <option key={key}>{key}</option>
              ))}
            </select>
          </label>
          <figure className="space-y-1">
            <div
              className="flex h-20 items-end gap-1 border-b border-border"
              aria-hidden="true"
            >
              {values.map(({ time, value }, index) => (
                <div
                  key={`${time}-${index}`}
                  className="flex-1 rounded-t bg-primary"
                  style={{
                    height: `${
                      max === min
                        ? 50
                        : 5 + (95 * (value - min)) / (max - min)
                    }%`,
                  }}
                  title={`${formatTimestamp(time)} · ${value}`}
                />
              ))}
            </div>
            <figcaption className="text-xs text-muted-foreground">
              {selected} · {values.length} readings · {min} to {max} · Latest{" "}
              {values.at(-1)?.value}
              {" · "}
              {formatTimestamp(values.at(-1)?.time)}
            </figcaption>
          </figure>
        </div>
      )}
    </details>
  );
}

function deviceIcon(type: IotDeviceType) {
  switch (type) {
    case "LIGHT":
      return Lightbulb;
    case "FAN":
      return Fan;
    case "PLUG":
      return Plug;
    default:
      return Radio;
  }
}

function commandStatusBadge(status: DeviceCommandStatus): {
  label: string;
  variant: "success" | "warning" | "destructive";
} {
  switch (status) {
    case "ACKNOWLEDGED":
      return { label: "ACKNOWLEDGED", variant: "success" };
    case "PENDING_ACK":
      return { label: "PENDING_ACK (Awaiting Device)", variant: "warning" };
    case "TIMEOUT":
      return { label: "TIMEOUT (No ACK)", variant: "warning" };
    case "FAILED":
      return { label: "FAILED", variant: "destructive" };
  }
}

function readNumericState(
  state: Record<string, unknown> | undefined,
  key: string,
  fallback: number
): number {
  const raw = state?.[key];
  if (typeof raw === "number" && Number.isFinite(raw)) {
    return raw;
  }
  return fallback;
}

export function IotPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const { user } = useAuth();
  const { lastEvent } = useRealtime();

  const [createOpen, setCreateOpen] = useState(false);
  const [editingDevice, setEditingDevice] = useState<IotDeviceDto | null>(null);
  const [deletingDevice, setDeletingDevice] = useState<IotDeviceDto | null>(
    null
  );
  const [mqttDevice, setMqttDevice] = useState<IotDeviceDto | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const [searchTerm, setSearchTerm] = useState("");
  const [typeFilter, setTypeFilter] = useState<"ALL" | IotDeviceType>("ALL");
  const [statusFilter, setStatusFilter] = useState<
    "ALL" | "ONLINE" | "OFFLINE"
  >("ALL");
  const [roomFilter, setRoomFilter] = useState<string>("ALL");

  const [brightnessDrafts, setBrightnessDrafts] = useState<
    Record<string, number>
  >({});
  const [sessionCommands, setSessionCommands] = useState<TrackedCommand[]>([]);
  const [historyDeviceId, setHistoryDeviceId] = useState<string>("");

  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  const roomsQuery = useQuery({
    queryKey: ["rooms"],
    queryFn: () => roomsApi.list().catch(() => ({ items: [] })),
    retry: false,
  });

  const devices = devicesQuery.data?.items ?? [];
  const effectiveHistoryDeviceId = useMemo(() => {
    if (historyDeviceId && devices.some((d) => d.id === historyDeviceId)) {
      return historyDeviceId;
    }
    return devices[0]?.id ?? "";
  }, [historyDeviceId, devices]);

  const persistentCommandsQuery = useQuery({
    queryKey: ["devices", effectiveHistoryDeviceId, "commands"],
    queryFn: () =>
      devicesApi
        .listCommands(effectiveHistoryDeviceId)
        .catch(() => ({ items: [] })),
    enabled: Boolean(effectiveHistoryDeviceId),
    retry: false,
  });

  // Update tracked command statuses live when /ws/client pushes DEVICE_STATE_UPDATED
  useEffect(() => {
    if (!lastEvent) return;
    if (
      lastEvent.eventType === "DEVICE_STATE_UPDATED" ||
      lastEvent.eventType === "DEVICE_DELETED"
    ) {
      const cmdId = lastEvent.payload?.commandId;
      const cmdStatus = lastEvent.payload?.commandStatus;
      if (typeof cmdId === "string" && typeof cmdStatus === "string") {
        setSessionCommands((prev) =>
          prev.map((c) =>
            c.commandId === cmdId
              ? { ...c, status: cmdStatus as DeviceCommandStatus }
              : c
          )
        );
      }
      if (effectiveHistoryDeviceId) {
        void queryClient.invalidateQueries({
          queryKey: ["devices", effectiveHistoryDeviceId, "commands"],
        });
      }
    }
  }, [lastEvent, effectiveHistoryDeviceId, queryClient]);

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<CreateDeviceForm>({
    resolver: zodResolver(createDeviceSchema),
    defaultValues: {
      deviceCode: "",
      name: "",
      deviceType: "LIGHT",
      roomName: "",
    },
  });

  const editForm = useForm<EditDeviceForm>({
    resolver: zodResolver(editDeviceSchema),
    defaultValues: {
      name: "",
      roomName: "",
    },
  });

  useEffect(() => {
    if (editingDevice) {
      editForm.reset({
        name: editingDevice.name,
        roomName: editingDevice.roomName ?? "",
      });
    }
  }, [editingDevice, editForm]);

  const createDeviceMutation = useMutation({
    mutationFn: (values: CreateDeviceForm) =>
      devicesApi.create({
        deviceCode: values.deviceCode,
        name: values.name,
        deviceType: values.deviceType,
        roomName: values.roomName || undefined,
      }),
    onSuccess: (created) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      setCreateOpen(false);
      reset();
      pushToast({
        title: "IoT device registered",
        description: `${created.name} (${created.deviceCode}) added.`,
        tone: "success",
      });
    },
  });

  const updateDeviceMutation = useMutation({
    mutationFn: ({
      deviceId,
      values,
    }: {
      deviceId: string;
      values: EditDeviceForm;
    }) =>
      devicesApi.update(deviceId, {
        name: values.name,
        roomName: values.roomName ?? "",
      }),
    onSuccess: (updated) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      setEditingDevice(null);
      pushToast({
        title: "IoT device updated",
        description: `${updated.name} saved.`,
        tone: "success",
      });
    },
  });

  const deleteDeviceMutation = useMutation({
    mutationFn: (deviceId: string) => devicesApi.remove(deviceId),
    onSuccess: (_, deviceId) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      setSessionCommands((prev) => prev.filter((c) => c.deviceId !== deviceId));
      setDeletingDevice(null);
      pushToast({
        title: "IoT device removed",
        description: "Device and its telemetry history were deleted.",
        tone: "success",
      });
    },
  });

  const sendCommandMutation = useMutation({
    mutationFn: ({
      deviceId,
      deviceName,
      action,
      parameters,
    }: {
      deviceId: string;
      deviceName: string;
      action: DeviceCommandAction;
      parameters?: Record<string, unknown>;
    }) =>
      devicesApi
        .sendCommand(deviceId, { action, parameters }, generateUuid())
        .then((res) => ({
          ...res,
          deviceName,
          action,
          parameters: parameters ?? {},
          acknowledgedAt: null,
        })),
    onSuccess: (tracked) => {
      setSessionCommands((prev) => [tracked, ...prev].slice(0, 30));
      setHistoryDeviceId(tracked.deviceId);
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      const isAck = tracked.status === "ACKNOWLEDGED";
      pushToast({
        title: isAck
          ? `${tracked.deviceName}: ${tracked.action} confirmed`
          : `${tracked.deviceName}: ${tracked.action} dispatched (${tracked.status})`,
        description: isAck
          ? "Device acknowledged the command."
          : "Awaiting MQTT ACK from device — state is not marked confirmed yet.",
        tone: isAck ? "success" : "warning",
      });
    },
  });

  const pollStatusMutation = useMutation({
    mutationFn: ({
      deviceId,
      commandId,
    }: {
      deviceId: string;
      commandId: string;
    }) => devicesApi.getCommandStatus(deviceId, commandId),
    onSuccess: (updated) => {
      setSessionCommands((prev) =>
        prev.map((c) =>
          c.commandId === updated.commandId
            ? { ...c, status: updated.status }
            : c
        )
      );
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
    },
  });

  const availableRooms = useMemo(() => {
    const set = new Set<string>();
    for (const r of roomsQuery.data?.items ?? []) {
      if (r.name) set.add(r.name);
    }
    for (const d of devices) {
      if (d.roomName) set.add(d.roomName);
    }
    return [...set].sort((a, b) => a.localeCompare(b));
  }, [roomsQuery.data, devices]);

  const filteredDevices = useMemo(() => {
    const q = searchTerm.trim().toLowerCase();
    return devices.filter((device) => {
      if (typeFilter !== "ALL" && device.deviceType !== typeFilter) return false;
      if (statusFilter !== "ALL" && device.connectivityStatus !== statusFilter)
        return false;
      if (roomFilter !== "ALL") {
        if (roomFilter === "__UNASSIGNED__") {
          if (device.roomName) return false;
        } else if (device.roomName !== roomFilter) {
          return false;
        }
      }
      if (q) {
        const hay = `${device.name} ${device.deviceCode} ${
          device.roomName ?? ""
        }`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [devices, searchTerm, typeFilter, statusFilter, roomFilter]);

  const deviceNameById = useMemo(() => {
    const map = new Map<string, string>();
    for (const d of devices) {
      map.set(d.id, d.name);
    }
    return map;
  }, [devices]);

  const mergedCommands = useMemo(() => {
    const byId = new Map<string, TrackedCommand>();
    for (const item of persistentCommandsQuery.data?.items ?? []) {
      byId.set(item.commandId, {
        ...item,
        deviceName:
          deviceNameById.get(item.deviceId) ?? item.deviceId.slice(0, 8),
      });
    }
    for (const item of sessionCommands) {
      byId.set(item.commandId, item);
    }
    return [...byId.values()]
      .sort((a, b) => b.dispatchedAt.localeCompare(a.dispatchedAt))
      .slice(0, 20);
  }, [persistentCommandsQuery.data, sessionCommands, deviceNameById]);

  const onlineCount = devices.filter(
    (d) => d.connectivityStatus === "ONLINE"
  ).length;
  const offlineCount = devices.length - onlineCount;

  async function handleCopyText(key: string, text: string) {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedKey(key);
      window.setTimeout(() => setCopiedKey(null), 1800);
    } catch {
      pushToast({
        title: "Clipboard unavailable",
        description: "Copy the command manually from the box.",
        tone: "warning",
      });
    }
  }

  return (
    <div className="space-y-6">
      <datalist id="nova-room-suggestions">
        {availableRooms.map((room) => (
          <option key={room} value={room} />
        ))}
      </datalist>

      {/* Header */}
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">IoT Devices</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Register MQTT smart-home nodes, control lights/fans/plugs, inspect
            telemetry, and verify real device ACKs.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            onClick={() => void devicesQuery.refetch()}
          >
            <RefreshCw className="h-4 w-4" />
            Refresh
          </Button>
          <Button size="sm" onClick={() => setCreateOpen(true)}>
            <Plus className="h-4 w-4" />
            Register Device
          </Button>
        </div>
      </div>

      {/* KPI Summary Bar */}
      {!devicesQuery.isLoading && devices.length > 0 && (
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <Card>
            <CardContent className="p-4">
              <p className="text-xs font-medium text-muted-foreground">
                Total Devices
              </p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {devices.length}
              </p>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-4">
              <p className="text-xs font-medium text-muted-foreground">
                Online Nodes
              </p>
              <p className="mt-1 text-2xl font-semibold text-emerald-500 tabular-nums">
                {onlineCount}
              </p>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-4">
              <p className="text-xs font-medium text-muted-foreground">
                Offline Nodes
              </p>
              <p className="mt-1 text-2xl font-semibold text-muted-foreground tabular-nums">
                {offlineCount}
              </p>
            </CardContent>
          </Card>
          <Card>
            <CardContent className="p-4">
              <p className="text-xs font-medium text-muted-foreground">
                Active Rooms
              </p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {availableRooms.length}
              </p>
            </CardContent>
          </Card>
        </div>
      )}

      {/* Search & Filters */}
      {devices.length > 0 && (
        <Card>
          <CardContent className="grid gap-3 p-4 sm:grid-cols-2 lg:grid-cols-4">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-3 h-4 w-4 text-muted-foreground" />
              <Input
                aria-label="Search devices"
                className="pl-9"
                placeholder="Search name, code, or room..."
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
              />
            </div>

            <select
              aria-label="Filter by type"
              value={typeFilter}
              onChange={(e) =>
                setTypeFilter(e.target.value as "ALL" | IotDeviceType)
              }
              className="flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <option value="ALL">All Types</option>
              <option value="LIGHT">LIGHT</option>
              <option value="FAN">FAN</option>
              <option value="PLUG">PLUG</option>
              <option value="SENSOR">SENSOR</option>
            </select>

            <select
              aria-label="Filter by status"
              value={statusFilter}
              onChange={(e) =>
                setStatusFilter(e.target.value as "ALL" | "ONLINE" | "OFFLINE")
              }
              className="flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <option value="ALL">All Statuses</option>
              <option value="ONLINE">ONLINE</option>
              <option value="OFFLINE">OFFLINE</option>
            </select>

            <select
              aria-label="Filter by room"
              value={roomFilter}
              onChange={(e) => setRoomFilter(e.target.value)}
              className="flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <option value="ALL">All Rooms</option>
              {availableRooms.map((room) => (
                <option key={room} value={room}>
                  {room}
                </option>
              ))}
              <option value="__UNASSIGNED__">Unassigned</option>
            </select>
          </CardContent>
        </Card>
      )}

      {(devicesQuery.error ||
        createDeviceMutation.error ||
        updateDeviceMutation.error ||
        deleteDeviceMutation.error ||
        sendCommandMutation.error ||
        pollStatusMutation.error) && (
        <ProblemAlert
          error={
            devicesQuery.error ??
            createDeviceMutation.error ??
            updateDeviceMutation.error ??
            deleteDeviceMutation.error ??
            sendCommandMutation.error ??
            pollStatusMutation.error
          }
        />
      )}

      {/* Device Grid */}
      {devicesQuery.isLoading ? (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          <Skeleton className="h-48 w-full" />
          <Skeleton className="h-48 w-full" />
          <Skeleton className="h-48 w-full" />
        </div>
      ) : devices.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-3 p-10 text-center">
            <Cpu className="h-8 w-8 text-muted-foreground" />
            <p className="text-sm font-medium">No IoT devices registered yet</p>
            <p className="max-w-md text-xs text-muted-foreground">
              Add a LIGHT, FAN, PLUG, or SENSOR node to test MQTT QoS 1 command
              dispatch and ACK telemetry.
            </p>
            <Button size="sm" onClick={() => setCreateOpen(true)}>
              <Plus className="h-4 w-4" />
              Register First Device
            </Button>
          </CardContent>
        </Card>
      ) : filteredDevices.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-2 p-8 text-center">
            <p className="text-sm font-medium">
              No devices match the current filters
            </p>
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                setSearchTerm("");
                setTypeFilter("ALL");
                setStatusFilter("ALL");
                setRoomFilter("ALL");
              }}
            >
              Clear Filters
            </Button>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          {filteredDevices.map((device) => {
            const Icon = deviceIcon(device.deviceType);
            const stateEntries = Object.entries(device.currentState ?? {});
            const isOnline = device.connectivityStatus === "ONLINE";
            const brightnessValue =
              brightnessDrafts[device.id] ??
              readNumericState(device.currentState, "brightness", 80);
            const currentFanSpeed = readNumericState(
              device.currentState,
              "speed",
              0
            );

            return (
              <Card key={device.id} className="flex flex-col justify-between">
                <CardHeader className="pb-3">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2.5">
                      <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary">
                        <Icon className="h-4 w-4" />
                      </div>
                      <div className="min-w-0">
                        <CardTitle className="truncate text-sm">
                          {device.name}
                        </CardTitle>
                        <CardDescription className="truncate font-mono text-[11px]">
                          {device.deviceCode} · {device.deviceType}
                        </CardDescription>
                      </div>
                    </div>
                    <Badge variant={isOnline ? "success" : "secondary"}>
                      {device.connectivityStatus}
                    </Badge>
                  </div>

                  {/* Room & action buttons */}
                  <div className="mt-2 flex items-center justify-between gap-2 pt-1">
                    <div className="flex min-w-0 flex-wrap items-center gap-1.5 text-[11px] text-muted-foreground">
                      {device.roomName && (
                        <span className="inline-flex items-center gap-1 rounded-md bg-muted px-2 py-0.5 font-medium text-foreground">
                          <DoorOpen className="h-3 w-3" />
                          {device.roomName}
                        </span>
                      )}
                      {device.lastSeenAt && (
                        <span title={device.lastSeenAt}>
                          Seen {formatTimestamp(device.lastSeenAt)}
                        </span>
                      )}
                    </div>
                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        aria-label={`MQTT info for ${device.name}`}
                        title="MQTT Connection & Simulator"
                        onClick={() => setMqttDevice(device)}
                        className="rounded p-1 text-muted-foreground transition-colors hover:bg-muted hover:text-foreground"
                      >
                        <Terminal className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        aria-label={`Edit ${device.name}`}
                        title="Edit device"
                        onClick={() => setEditingDevice(device)}
                        className="rounded p-1 text-muted-foreground transition-colors hover:bg-muted hover:text-foreground"
                      >
                        <Pencil className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        aria-label={`Delete ${device.name}`}
                        title="Delete device"
                        onClick={() => setDeletingDevice(device)}
                        className="rounded p-1 text-muted-foreground transition-colors hover:bg-rose-500/10 hover:text-rose-500"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                </CardHeader>

                <CardContent className="space-y-4">
                  {/* Telemetry / State */}
                  <div className="rounded-lg border border-border bg-muted/35 p-3">
                    <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
                      Reported State / Telemetry
                    </p>
                    {stateEntries.length === 0 ? (
                      <p className="text-xs text-muted-foreground">
                        No telemetry reported yet
                      </p>
                    ) : (
                      <dl className="grid grid-cols-2 gap-1.5 text-xs">
                        {stateEntries.map(([k, v]) => (
                          <div key={k} className="truncate">
                            <dt className="inline text-muted-foreground">
                              {k}:{" "}
                            </dt>
                            <dd className="inline font-mono font-medium text-foreground">
                              {String(v)}
                            </dd>
                          </div>
                        ))}
                      </dl>
                    )}
                  </div>

                  {/* Rich Device-Specific Controls */}
                  {device.deviceType === "LIGHT" && (
                    <div className="space-y-2 rounded-lg border border-border/70 p-2.5">
                      <div className="flex items-center justify-between text-xs">
                        <label
                          htmlFor={`brightness-${device.id}`}
                          className="font-medium text-foreground"
                        >
                          Brightness
                        </label>
                        <span className="font-mono text-muted-foreground">
                          {brightnessValue}%
                        </span>
                      </div>
                      <div className="flex items-center gap-2">
                        <input
                          id={`brightness-${device.id}`}
                          aria-label={`Brightness for ${device.name}`}
                          type="range"
                          min={0}
                          max={100}
                          value={brightnessValue}
                          onChange={(e) =>
                            setBrightnessDrafts((prev) => ({
                              ...prev,
                              [device.id]: Number(e.target.value),
                            }))
                          }
                          className="h-2 w-full cursor-pointer accent-primary"
                        />
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={sendCommandMutation.isPending}
                          onClick={() =>
                            sendCommandMutation.mutate({
                              deviceId: device.id,
                              deviceName: device.name,
                              action: "SET_BRIGHTNESS",
                              parameters: { brightness: brightnessValue },
                            })
                          }
                        >
                          Apply
                        </Button>
                      </div>
                    </div>
                  )}

                  {device.deviceType === "FAN" && (
                    <div className="space-y-1.5 rounded-lg border border-border/70 p-2.5">
                      <p className="text-xs font-medium text-foreground">
                        Fan Speed
                      </p>
                      <div className="grid grid-cols-3 gap-1.5">
                        {[1, 2, 3].map((spd) => (
                          <Button
                            key={spd}
                            size="sm"
                            variant={
                              currentFanSpeed === spd ? "default" : "outline"
                            }
                            disabled={sendCommandMutation.isPending}
                            onClick={() =>
                              sendCommandMutation.mutate({
                                deviceId: device.id,
                                deviceName: device.name,
                                action: "SET_SPEED",
                                parameters: { speed: spd },
                              })
                            }
                          >
                            Speed {spd}
                          </Button>
                        ))}
                      </div>
                    </div>
                  )}

                  <DeviceTelemetry deviceId={device.id} />

                  {/* Primary Power / Sync Controls */}
                  {device.deviceType !== "SENSOR" ? (
                    <div className="flex items-center gap-2">
                      <Button
                        size="sm"
                        className="flex-1"
                        disabled={sendCommandMutation.isPending}
                        onClick={() =>
                          sendCommandMutation.mutate({
                            deviceId: device.id,
                            deviceName: device.name,
                            action: "TURN_ON",
                          })
                        }
                      >
                        <Power className="h-3.5 w-3.5" />
                        Turn ON
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        className="flex-1"
                        disabled={sendCommandMutation.isPending}
                        onClick={() =>
                          sendCommandMutation.mutate({
                            deviceId: device.id,
                            deviceName: device.name,
                            action: "TURN_OFF",
                          })
                        }
                      >
                        <PowerOff className="h-3.5 w-3.5" />
                        Turn OFF
                      </Button>
                    </div>
                  ) : (
                    <Button
                      size="sm"
                      variant="outline"
                      className="w-full"
                      disabled={sendCommandMutation.isPending}
                      onClick={() =>
                        sendCommandMutation.mutate({
                          deviceId: device.id,
                          deviceName: device.name,
                          action: "SYNC_STATE",
                        })
                      }
                    >
                      <RefreshCw className="h-3.5 w-3.5" />
                      Request State Sync
                    </Button>
                  )}
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      {/* Command Dispatch & ACK History */}
      <Card>
        <CardHeader className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <CardTitle>Recent Command Dispatch &amp; ACK History</CardTitle>
            <CardDescription>
              Tracks persisted commands from{" "}
              <code className="font-mono">GET/POST /devices/:id/commands</code>{" "}
              and live <code className="font-mono">/ws/client</code> ACKs.
            </CardDescription>
          </div>
          {devices.length > 0 && (
            <div className="flex items-center gap-2">
              <label
                htmlFor="history-device-select"
                className="text-xs text-muted-foreground"
              >
                History for:
              </label>
              <select
                id="history-device-select"
                value={effectiveHistoryDeviceId}
                onChange={(e) => setHistoryDeviceId(e.target.value)}
                className="h-9 rounded-lg border border-input bg-background px-2.5 text-xs text-foreground"
              >
                {devices.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name} · {d.deviceType}
                  </option>
                ))}
              </select>
            </div>
          )}
        </CardHeader>
        <CardContent>
          {mergedCommands.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No commands dispatched yet.
            </p>
          ) : (
            <ul className="divide-y divide-border text-xs">
              {mergedCommands.map((cmd) => {
                const badge = commandStatusBadge(cmd.status);
                const paramKeys = Object.keys(cmd.parameters ?? {});
                return (
                  <li
                    key={cmd.commandId}
                    className="flex flex-col justify-between gap-2 py-3 sm:flex-row sm:items-center"
                  >
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-semibold text-foreground">
                        {cmd.deviceName}
                      </span>
                      <code className="rounded bg-muted px-1.5 py-0.5 font-mono">
                        {cmd.action}
                      </code>
                      {paramKeys.length > 0 && (
                        <code className="rounded bg-muted/60 px-1.5 py-0.5 font-mono text-[11px] text-muted-foreground">
                          {JSON.stringify(cmd.parameters)}
                        </code>
                      )}
                      <Badge variant={badge.variant}>
                        {cmd.status === "ACKNOWLEDGED" ? (
                          <CheckCircle2 className="h-3 w-3" />
                        ) : cmd.status === "FAILED" ? (
                          <XCircle className="h-3 w-3" />
                        ) : (
                          <Clock className="h-3 w-3" />
                        )}
                        {badge.label}
                      </Badge>
                    </div>

                    <div className="flex items-center gap-3">
                      <span className="text-muted-foreground tabular-nums">
                        {formatTimestamp(cmd.dispatchedAt)}
                      </span>
                      {cmd.status === "PENDING_ACK" && (
                        <Button
                          size="sm"
                          variant="outline"
                          disabled={pollStatusMutation.isPending}
                          onClick={() =>
                            pollStatusMutation.mutate({
                              deviceId: cmd.deviceId,
                              commandId: cmd.commandId,
                            })
                          }
                        >
                          Check ACK
                        </Button>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </CardContent>
      </Card>

      {/* Create Device Modal */}
      <Dialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        title="Register IoT Device"
        description="Add a new MQTT device to your tenant workspace."
      >
        <form
          onSubmit={handleSubmit((vals) => createDeviceMutation.mutate(vals))}
          noValidate
          className="space-y-4"
        >
          <div className="space-y-1.5">
            <label htmlFor="dev-code" className="text-sm font-medium">
              Device code
            </label>
            <Input
              id="dev-code"
              placeholder="lamp-desk-01"
              {...register("deviceCode")}
            />
            {errors.deviceCode && (
              <p className="text-xs text-rose-600">
                {errors.deviceCode.message}
              </p>
            )}
          </div>

          <div className="space-y-1.5">
            <label htmlFor="dev-name" className="text-sm font-medium">
              Display name
            </label>
            <Input
              id="dev-name"
              placeholder="Desk Lamp"
              {...register("name")}
            />
            {errors.name && (
              <p className="text-xs text-rose-600">{errors.name.message}</p>
            )}
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1.5">
              <label htmlFor="dev-type" className="text-sm font-medium">
                Device type
              </label>
              <select
                id="dev-type"
                {...register("deviceType")}
                className="flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                <option value="LIGHT">LIGHT</option>
                <option value="FAN">FAN</option>
                <option value="PLUG">PLUG</option>
                <option value="SENSOR">SENSOR</option>
              </select>
            </div>

            <div className="space-y-1.5">
              <label htmlFor="dev-room" className="text-sm font-medium">
                Room (optional)
              </label>
              <Input
                id="dev-room"
                list="nova-room-suggestions"
                placeholder="Study Room"
                {...register("roomName")}
              />
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setCreateOpen(false)}
            >
              Cancel
            </Button>
            <Button type="submit" disabled={createDeviceMutation.isPending}>
              {createDeviceMutation.isPending
                ? "Registering..."
                : "Register Device"}
            </Button>
          </div>
        </form>
      </Dialog>

      {/* Edit Device Modal */}
      <Dialog
        open={Boolean(editingDevice)}
        onOpenChange={(open) => {
          if (!open) setEditingDevice(null);
        }}
        title="Edit IoT Device"
        description={
          editingDevice
            ? `Update name and room assignment for ${editingDevice.deviceCode}.`
            : ""
        }
      >
        <form
          onSubmit={editForm.handleSubmit((vals) => {
            if (!editingDevice) return;
            updateDeviceMutation.mutate({
              deviceId: editingDevice.id,
              values: vals,
            });
          })}
          noValidate
          className="space-y-4"
        >
          <div className="space-y-1.5">
            <label htmlFor="edit-dev-name" className="text-sm font-medium">
              Device name
            </label>
            <Input id="edit-dev-name" {...editForm.register("name")} />
            {editForm.formState.errors.name && (
              <p className="text-xs text-rose-600">
                {editForm.formState.errors.name.message}
              </p>
            )}
          </div>

          <div className="space-y-1.5">
            <label htmlFor="edit-dev-room" className="text-sm font-medium">
              Room
            </label>
            <Input
              id="edit-dev-room"
              list="nova-room-suggestions"
              placeholder="Study Room"
              {...editForm.register("roomName")}
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setEditingDevice(null)}
            >
              Cancel
            </Button>
            <Button type="submit" disabled={updateDeviceMutation.isPending}>
              {updateDeviceMutation.isPending ? "Saving..." : "Save Changes"}
            </Button>
          </div>
        </form>
      </Dialog>

      {/* Delete Confirmation Modal */}
      <Dialog
        open={Boolean(deletingDevice)}
        onOpenChange={(open) => {
          if (!open) setDeletingDevice(null);
        }}
        title="Delete IoT Device"
        description="This permanently removes the device along with its command and telemetry history."
      >
        {deletingDevice && (
          <div className="space-y-4">
            <p className="text-sm text-muted-foreground">
              Are you sure you want to delete{" "}
              <span className="font-semibold text-foreground">
                {deletingDevice.name}
              </span>{" "}
              (<code className="font-mono">{deletingDevice.deviceCode}</code>)?
            </p>
            <div className="flex justify-end gap-2">
              <Button
                type="button"
                variant="outline"
                onClick={() => setDeletingDevice(null)}
              >
                Cancel
              </Button>
              <Button
                type="button"
                variant="destructive"
                disabled={deleteDeviceMutation.isPending}
                onClick={() => deleteDeviceMutation.mutate(deletingDevice.id)}
              >
                {deleteDeviceMutation.isPending ? "Deleting..." : "Confirm Delete"}
              </Button>
            </div>
          </div>
        )}
      </Dialog>

      {/* MQTT Connection & Simulator Onboarding Modal */}
      <Dialog
        open={Boolean(mqttDevice)}
        onOpenChange={(open) => {
          if (!open) setMqttDevice(null);
        }}
        title="MQTT Connection & Simulator Info"
        description={
          mqttDevice
            ? `Topics and simulator command for ${mqttDevice.name} (${mqttDevice.deviceCode}).`
            : ""
        }
      >
        {mqttDevice && (() => {
          const tenantId = user?.tenantId ?? "<TENANT_UUID>";
          const baseTopic = `nova/${tenantId}/iot/${mqttDevice.deviceCode}`;
          const simCmd = `powershell -ExecutionPolicy Bypass -File .\\scripts\\run-iot-simulator.ps1 -TenantId ${tenantId} -DeviceCode ${mqttDevice.deviceCode} -DeviceType ${mqttDevice.deviceType}`;
          return (
            <div className="space-y-3 text-xs">
              <div className="space-y-1.5 rounded-lg border border-border bg-muted/40 p-3 font-mono">
                <p>
                  <span className="text-muted-foreground">Device ID: </span>
                  {mqttDevice.id}
                </p>
                <p>
                  <span className="text-muted-foreground">Tenant ID: </span>
                  {tenantId}
                </p>
                <p>
                  <span className="text-muted-foreground">Command TX: </span>
                  {baseTopic}/command
                </p>
                <p>
                  <span className="text-muted-foreground">ACK RX: </span>
                  {baseTopic}/ack
                </p>
                <p>
                  <span className="text-muted-foreground">Telemetry: </span>
                  {baseTopic}/telemetry
                </p>
              </div>

              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <span className="font-medium text-foreground">
                    Simulator CLI Command
                  </span>
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => void handleCopyText("sim", simCmd)}
                  >
                    {copiedKey === "sim" ? (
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
                <pre className="overflow-x-auto rounded-lg border border-border bg-muted p-2.5 font-mono text-[11px] text-foreground">
                  {simCmd}
                </pre>
              </div>

              <div className="flex justify-end pt-1">
                <Button
                  type="button"
                  variant="outline"
                  onClick={() => setMqttDevice(null)}
                >
                  Close
                </Button>
              </div>
            </div>
          );
        })()}
      </Dialog>
    </div>
  );
}
