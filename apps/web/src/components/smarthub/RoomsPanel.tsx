import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { DoorOpen, Plus, Power, PowerOff, Trash2 } from "lucide-react";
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
import { roomsApi } from "@/api/smartHubApi";
import { devicesApi } from "@/lib/api";
import type { DeviceCommandAction } from "@/lib/types";
import { formatTimestamp, generateUuid } from "@/lib/utils";

export function RoomsPanel() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [name, setName] = useState("");

  const roomsQuery = useQuery({ queryKey: ["rooms"], queryFn: roomsApi.list });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  const createRoom = useMutation({
    mutationFn: (roomName: string) => roomsApi.create({ name: roomName }),
    onSuccess: (room) => {
      void queryClient.invalidateQueries({ queryKey: ["rooms"] });
      setName("");
      pushToast({ title: `Room "${room.name}" created`, tone: "success" });
    },
  });

  const deleteRoom = useMutation({
    mutationFn: (roomId: string) => roomsApi.remove(roomId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["rooms"] });
      pushToast({ title: "Room deleted", tone: "success" });
    },
  });

  const sendCommand = useMutation({
    mutationFn: ({
      deviceId,
      action,
    }: {
      deviceId: string;
      deviceName: string;
      action: DeviceCommandAction;
    }) => devicesApi.sendCommand(deviceId, { action }, generateUuid()),
    onSuccess: (res, vars) => {
      pushToast({
        title: `${vars.deviceName}: ${vars.action} ${res.status}`,
        description:
          res.status === "ACKNOWLEDGED"
            ? "Device acknowledged the command."
            : "Awaiting MQTT ACK from device.",
        tone: res.status === "ACKNOWLEDGED" ? "success" : "warning",
      });
    },
  });

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    const trimmed = name.trim();
    if (trimmed.length === 0) return;
    createRoom.mutate(trimmed);
  }

  const rooms = roomsQuery.data?.items ?? [];
  const devices = devicesQuery.data?.items ?? [];
  const error =
    roomsQuery.error ??
    createRoom.error ??
    deleteRoom.error ??
    sendCommand.error ??
    devicesQuery.error;

  return (
    <div className="space-y-6">
      {error ? <ProblemAlert error={error} /> : null}

      <Card>
        <CardHeader>
          <CardTitle>Rooms</CardTitle>
          <CardDescription>
            Group your smart-home devices by room (tenant-scoped).
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          <form onSubmit={onSubmit} className="flex gap-2" noValidate>
            <Input
              aria-label="Room name"
              placeholder="Study Room"
              value={name}
              maxLength={64}
              onChange={(e) => setName(e.target.value)}
            />
            <Button type="submit" disabled={createRoom.isPending}>
              <Plus className="h-4 w-4" />
              Add Room
            </Button>
          </form>

          {roomsQuery.isLoading ? (
            <Skeleton className="h-16 w-full" />
          ) : rooms.length === 0 ? (
            <p className="text-sm text-muted-foreground">No rooms yet.</p>
          ) : (
            <ul className="divide-y divide-border">
              {rooms.map((room) => (
                <li
                  key={room.id}
                  className="flex items-center justify-between gap-3 py-2.5"
                >
                  <div className="flex items-center gap-2.5">
                    <DoorOpen className="h-4 w-4 text-primary" />
                    <span className="text-sm font-medium">{room.name}</span>
                    <span className="text-xs text-muted-foreground">
                      {formatTimestamp(room.createdAt)}
                    </span>
                  </div>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`Delete room ${room.name}`}
                    disabled={deleteRoom.isPending}
                    onClick={() => deleteRoom.mutate(room.id)}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete
                  </Button>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Devices</CardTitle>
          <CardDescription>
            Quick controls — commands go through the idempotent device command
            API and wait for a real MQTT ACK.
          </CardDescription>
        </CardHeader>
        <CardContent>
          {devicesQuery.isLoading ? (
            <Skeleton className="h-16 w-full" />
          ) : devices.length === 0 ? (
            <p className="text-sm text-muted-foreground">
              No IoT devices registered. Add one in the IoT Devices page.
            </p>
          ) : (
            <ul className="divide-y divide-border">
              {devices.map((d) => (
                <li
                  key={d.id}
                  className="flex flex-col justify-between gap-2 py-2.5 sm:flex-row sm:items-center"
                >
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-medium">{d.name}</span>
                    <code className="rounded bg-muted px-1.5 py-0.5 font-mono text-[11px]">
                      {d.deviceCode}
                    </code>
                    <Badge
                      variant={
                        d.connectivityStatus === "ONLINE"
                          ? "success"
                          : "secondary"
                      }
                    >
                      {d.connectivityStatus}
                    </Badge>
                  </div>
                  {d.deviceType !== "SENSOR" ? (
                    <div className="flex gap-2">
                      <Button
                        size="sm"
                        aria-label={`Turn on ${d.name}`}
                        disabled={sendCommand.isPending}
                        onClick={() =>
                          sendCommand.mutate({
                            deviceId: d.id,
                            deviceName: d.name,
                            action: "TURN_ON",
                          })
                        }
                      >
                        <Power className="h-3.5 w-3.5" />
                        ON
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        aria-label={`Turn off ${d.name}`}
                        disabled={sendCommand.isPending}
                        onClick={() =>
                          sendCommand.mutate({
                            deviceId: d.id,
                            deviceName: d.name,
                            action: "TURN_OFF",
                          })
                        }
                      >
                        <PowerOff className="h-3.5 w-3.5" />
                        OFF
                      </Button>
                    </div>
                  ) : null}
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
