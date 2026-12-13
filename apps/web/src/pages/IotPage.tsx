import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { useForm } from "react-hook-form";
import { z } from "zod";
import {
  CheckCircle2,
  Clock,
  Cpu,
  Fan,
  Lightbulb,
  Plug,
  Plus,
  Power,
  PowerOff,
  Radio,
  RefreshCw,
  XCircle,
} from "lucide-react";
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
import type {
  DeviceCommandAction,
  DeviceCommandResponse,
  DeviceCommandStatus,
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
    for (const [key, value] of Object.entries({ ...point.metrics, rssiDbm: point.rssiDbm })) {
      if (typeof value !== "number" || !Number.isFinite(value)) continue;
      const points = series.get(key) ?? [];
      points.push({ time: point.recordedAt, value });
      series.set(key, points);
    }
  }
  const selected = series.has(metric) ? metric : (series.keys().next().value ?? "");
  const values = series.get(selected) ?? [];
  const min = Math.min(...values.map(({ value }) => value));
  const max = Math.max(...values.map(({ value }) => value));

  return (
    <details className="rounded-lg border border-border px-3 py-2 text-sm"
      onToggle={(event) => setOpen(event.currentTarget.open)}>
      <summary className="cursor-pointer">Telemetry history</summary>
      {open && history.isPending && <p role="status">Loading readings…</p>}
      {open && history.isError && <ProblemAlert error={history.error} />}
      {open && history.isSuccess && values.length === 0 && <p>No numeric readings yet.</p>}
      {open && values.length > 0 && (
        <div className="mt-2 space-y-2">
          <label className="flex items-center gap-2">
            Metric
            <select className="rounded border border-border bg-background px-2 py-1"
              value={selected} onChange={(event) => setMetric(event.target.value)}>
              {[...series.keys()].map((key) => <option key={key}>{key}</option>)}
            </select>
          </label>
          <figure className="space-y-1">
            <div className="flex h-20 items-end gap-1 border-b border-border" aria-hidden="true">
              {values.map(({ time, value }, index) => (
                <div key={`${time}-${index}`} className="flex-1 rounded-t bg-primary"
                  style={{ height: `${max === min ? 50 : 5 + 95 * (value - min) / (max - min)}%` }}
                  title={`${formatTimestamp(time)} · ${value}`} />
              ))}
            </div>
            <figcaption className="text-xs text-muted-foreground">
              {selected} · {values.length} readings · {min} to {max} · Latest {values.at(-1)?.value}
              {" · "}{formatTimestamp(values.at(-1)?.time)}
            </figcaption>
          </figure>
        </div>
      )}
    </details>
  );
}

type CreateDeviceForm = z.infer<typeof createDeviceSchema>;

interface TrackedCommand extends DeviceCommandResponse {
  deviceName: string;
  action: DeviceCommandAction;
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

export function IotPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const { lastEvent } = useRealtime();

  const [createOpen, setCreateOpen] = useState(false);
  const [commandHistory, setCommandHistory] = useState<TrackedCommand[]>([]);

  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  // Update tracked command statuses live when /ws/client pushes DEVICE_STATE_UPDATED
  useEffect(() => {
    if (!lastEvent || lastEvent.eventType !== "DEVICE_STATE_UPDATED") return;
    const cmdId = lastEvent.payload?.commandId;
    const cmdStatus = lastEvent.payload?.commandStatus;
    if (typeof cmdId === "string" && typeof cmdStatus === "string") {
      setCommandHistory((prev) =>
        prev.map((c) =>
          c.commandId === cmdId
            ? { ...c, status: cmdStatus as DeviceCommandStatus }
            : c
        )
      );
    }
  }, [lastEvent]);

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

  const sendCommandMutation = useMutation({
    mutationFn: ({
      deviceId,
      deviceName,
      action,
    }: {
      deviceId: string;
      deviceName: string;
      action: DeviceCommandAction;
    }) =>
      devicesApi
        .sendCommand(deviceId, { action }, generateUuid())
        .then((res) => ({ ...res, deviceName, action })),
    onSuccess: (tracked) => {
      setCommandHistory((prev) => [tracked, ...prev].slice(0, 20));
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
      setCommandHistory((prev) =>
        prev.map((c) =>
          c.commandId === updated.commandId
            ? { ...c, status: updated.status }
            : c
        )
      );
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
    },
  });

  const devices = devicesQuery.data?.items ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">IoT Devices</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Register MQTT smart-home nodes, dispatch idempotent commands, and
            verify real device ACKs.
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

      {(devicesQuery.error ||
        createDeviceMutation.error ||
        sendCommandMutation.error ||
        pollStatusMutation.error) && (
        <ProblemAlert
          error={
            devicesQuery.error ??
            createDeviceMutation.error ??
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
      ) : (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          {devices.map((device) => {
            const Icon = deviceIcon(device.deviceType);
            const stateEntries = Object.entries(device.currentState ?? {});
            const isOnline = device.connectivityStatus === "ONLINE";

            return (
              <Card key={device.id} className="flex flex-col justify-between">
                <CardHeader className="pb-3">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2.5">
                      <div className="flex h-9 w-9 items-center justify-center rounded-lg bg-primary/10 text-primary">
                        <Icon className="h-4 w-4" />
                      </div>
                      <div>
                        <CardTitle className="text-sm">{device.name}</CardTitle>
                        <CardDescription className="font-mono text-[11px]">
                          {device.deviceCode} · {device.deviceType}
                        </CardDescription>
                      </div>
                    </div>
                    <Badge variant={isOnline ? "success" : "secondary"}>
                      {device.connectivityStatus}
                    </Badge>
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

                  <DeviceTelemetry deviceId={device.id} />

                  {/* Controls */}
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
        <CardHeader>
          <CardTitle>Recent Command Dispatch &amp; ACK History</CardTitle>
          <CardDescription>
            Tracks real backend status from{" "}
            <code className="font-mono">POST /devices/:id/commands</code> and{" "}
            <code className="font-mono">/ws/client</code> ACK notifications.
          </CardDescription>
        </CardHeader>
        <CardContent>
          {commandHistory.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No commands dispatched in this session yet.
            </p>
          ) : (
            <ul className="divide-y divide-border text-xs">
              {commandHistory.map((cmd) => {
                const badge = commandStatusBadge(cmd.status);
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
    </div>
  );
}
