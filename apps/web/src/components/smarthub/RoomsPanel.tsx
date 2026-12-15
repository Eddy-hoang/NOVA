import { type FormEvent, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Home, Plus, Power, PowerOff, Trash2 } from "lucide-react";
import { roomsApi } from "@/api/smartHubApi";
import type { RoomDto } from "@/api/smartHubTypes";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/Card";
import { Input } from "@/components/ui/Input";
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import { devicesApi } from "@/lib/api";
import type { DeviceCommandAction, IotDeviceDto } from "@/lib/types";
import { generateUuid } from "@/lib/utils";

const selectClass =
  "flex h-9 w-full rounded-md border border-input bg-background px-2.5 py-1 text-xs shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";

function formatDeviceState(state: Record<string, unknown> | null | undefined): string {
  if (!state || Object.keys(state).length === 0) {
    return "No reported state";
  }
  const parts: string[] = [];
  if (typeof state.power === "boolean") {
    parts.push(`Power: ${state.power ? "ON" : "OFF"}`);
  } else if (typeof state.power === "string") {
    parts.push(`Power: ${state.power.toUpperCase()}`);
  }
  if (typeof state.brightness === "number") {
    parts.push(`Brightness: ${state.brightness}%`);
  }
  if (typeof state.speed === "number") {
    parts.push(`Speed: ${state.speed}`);
  }
  if (typeof state.temperature === "number") {
    parts.push(`Temp: ${state.temperature}°C`);
  }
  if (typeof state.humidity === "number") {
    parts.push(`Humidity: ${state.humidity}%`);
  }
  if (parts.length > 0) {
    return parts.join(" · ");
  }
  return Object.entries(state)
    .slice(0, 3)
    .map(([k, v]) => `${k}: ${String(v)}`)
    .join(" · ");
}

export function RoomsPanel() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [name, setName] = useState("");
  const [selectedRoom, setSelectedRoom] = useState<string>("__ALL__");

  const roomsQuery = useQuery({ queryKey: ["rooms"], queryFn: roomsApi.list });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  const rooms = roomsQuery.data?.items ?? [];
  const devices = devicesQuery.data?.items ?? [];

  const roomNamesSet = useMemo(
    () => new Set(rooms.map((r) => r.name)),
    [rooms],
  );

  const devicesByRoom = useMemo(() => {
    const map = new Map<string, IotDeviceDto[]>();
    for (const r of rooms) {
      map.set(r.name, []);
    }
    const unassigned: IotDeviceDto[] = [];
    for (const d of devices) {
      const rn = d.roomName?.trim();
      if (rn && roomNamesSet.has(rn)) {
        map.get(rn)?.push(d);
      } else {
        unassigned.push(d);
      }
    }
    return { map, unassigned };
  }, [devices, roomNamesSet, rooms]);

  const filteredDevices = useMemo(() => {
    if (selectedRoom === "__ALL__") return devices;
    if (selectedRoom === "__UNASSIGNED__") return devicesByRoom.unassigned;
    return devicesByRoom.map.get(selectedRoom) ?? [];
  }, [devices, devicesByRoom, selectedRoom]);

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
      pushToast({ title: "Room removed", tone: "success" });
    },
  });

  const sendCommand = useMutation({
    mutationFn: ({
      deviceId,
      action,
    }: {
      deviceId: string;
      action: DeviceCommandAction;
    }) => devicesApi.sendCommand(deviceId, { action }, generateUuid()),
    onSuccess: (cmd, variables) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      pushToast({
        title: `Command ${variables.action} ${cmd.status}`,
        tone: cmd.status === "FAILED" ? "error" : "info",
      });
    },
  });

  const assignRoom = useMutation({
    mutationFn: ({
      device,
      roomName,
    }: {
      device: IotDeviceDto;
      roomName: string | null;
    }) =>
      devicesApi.update(device.id, {
        name: device.name,
        roomName,
      }),
    onSuccess: (updated) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      pushToast({
        title: updated.roomName
          ? `${updated.name} moved to ${updated.roomName}`
          : `${updated.name} unassigned from room`,
        tone: "success",
      });
    },
  });

  const batchRoomCommand = useMutation({
    mutationFn: async ({
      room,
      action,
    }: {
      room: RoomDto;
      action: "TURN_ON" | "TURN_OFF";
    }) => {
      const targets = devicesByRoom.map.get(room.name) ?? [];
      if (targets.length === 0) return { room, action, count: 0 };
      await Promise.all(
        targets.map((d) =>
          devicesApi.sendCommand(d.id, { action }, generateUuid()),
        ),
      );
      return { room, action, count: targets.length };
    },
    onSuccess: ({ room, action, count }) => {
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      pushToast({
        title: `${room.name}: ${action} dispatched to ${count} device(s)`,
        tone: "info",
      });
    },
  });

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    const trimmed = name.trim();
    if (trimmed.length < 2) return;
    createRoom.mutate(trimmed);
  }

  const error =
    roomsQuery.error ??
    devicesQuery.error ??
    createRoom.error ??
    deleteRoom.error ??
    sendCommand.error ??
    assignRoom.error ??
    batchRoomCommand.error;

  return (
    <div className="space-y-6">
      <form onSubmit={onSubmit} noValidate className="flex flex-wrap gap-2">
        <Input
          value={name}
          placeholder="Room name"
          aria-label="Room name"
          onChange={(e) => setName(e.target.value)}
          className="max-w-xs"
        />
        <Button type="submit" disabled={createRoom.isPending || name.trim().length < 2}>
          <Plus className="h-4 w-4" />
          Add room
        </Button>
      </form>

      {error ? <ProblemAlert error={error} /> : null}

      {roomsQuery.isLoading ? (
        <Skeleton className="h-28 w-full" />
      ) : rooms.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-2 p-8 text-center">
            <Home className="h-7 w-7 text-muted-foreground" />
            <p className="text-sm font-medium">No rooms yet</p>
            <p className="text-xs text-muted-foreground">
              Add a room to group your IoT devices.
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {rooms.map((room) => {
            const roomDevices = devicesByRoom.map.get(room.name) ?? [];
            const onlineCount = roomDevices.filter(
              (d) => d.connectivityStatus === "ONLINE",
            ).length;
            const isSelected = selectedRoom === room.name;
            return (
              <Card
                key={room.id}
                className={isSelected ? "border-primary/60" : undefined}
              >
                <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
                  <button
                    type="button"
                    onClick={() =>
                      setSelectedRoom((cur) =>
                        cur === room.name ? "__ALL__" : room.name,
                      )
                    }
                    className="text-left hover:underline"
                  >
                    <CardTitle className="text-sm">{room.name}</CardTitle>
                  </button>
                  <Button
                    size="sm"
                    variant="ghost"
                    aria-label={`Delete room ${room.name}`}
                    onClick={() => {
                      if (selectedRoom === room.name) setSelectedRoom("__ALL__");
                      deleteRoom.mutate(room.id);
                    }}
                  >
                    <Trash2 className="h-4 w-4" />
                  </Button>
                </CardHeader>
                <CardContent className="space-y-3">
                  <div className="flex items-center justify-between text-xs text-muted-foreground">
                    <span>
                      {roomDevices.length} device{roomDevices.length === 1 ? "" : "s"}
                    </span>
                    <Badge variant={onlineCount > 0 ? "success" : "secondary"}>
                      {onlineCount} online
                    </Badge>
                  </div>
                  <div className="flex gap-2">
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={
                        roomDevices.length === 0 || batchRoomCommand.isPending
                      }
                      aria-label={`All on in ${room.name}`}
                      onClick={() =>
                        batchRoomCommand.mutate({ room, action: "TURN_ON" })
                      }
                    >
                      <Power className="h-3.5 w-3.5" />
                      All ON
                    </Button>
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={
                        roomDevices.length === 0 || batchRoomCommand.isPending
                      }
                      aria-label={`All off in ${room.name}`}
                      onClick={() =>
                        batchRoomCommand.mutate({ room, action: "TURN_OFF" })
                      }
                    >
                      <PowerOff className="h-3.5 w-3.5" />
                      All OFF
                    </Button>
                  </div>
                </CardContent>
              </Card>
            );
          })}
        </div>
      )}

      <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-semibold">
            Devices ({filteredDevices.length})
          </h3>
          <div className="flex flex-wrap gap-1.5">
            <Button
              size="sm"
              variant={selectedRoom === "__ALL__" ? "default" : "outline"}
              onClick={() => setSelectedRoom("__ALL__")}
            >
              All ({devices.length})
            </Button>
            {rooms.map((r) => (
              <Button
                key={r.id}
                size="sm"
                variant={selectedRoom === r.name ? "default" : "outline"}
                onClick={() => setSelectedRoom(r.name)}
              >
                {r.name} ({devicesByRoom.map.get(r.name)?.length ?? 0})
              </Button>
            ))}
            {devicesByRoom.unassigned.length > 0 ? (
              <Button
                size="sm"
                variant={selectedRoom === "__UNASSIGNED__" ? "default" : "outline"}
                onClick={() => setSelectedRoom("__UNASSIGNED__")}
              >
                Unassigned ({devicesByRoom.unassigned.length})
              </Button>
            ) : null}
          </div>
        </div>

        {devicesQuery.isLoading ? (
          <Skeleton className="h-20 w-full" />
        ) : filteredDevices.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            {devices.length === 0
              ? "No IoT devices registered yet."
              : "No devices in this room yet. Assign one from All."}
          </p>
        ) : (
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {filteredDevices.map((d) => {
              const currentRoom =
                d.roomName && roomNamesSet.has(d.roomName) ? d.roomName : "";
              return (
                <Card key={d.id}>
                  <CardContent className="space-y-3 p-4">
                    <div className="flex items-center justify-between gap-2">
                      <div>
                        <p className="text-sm font-medium">{d.name}</p>
                        <p className="text-xs text-muted-foreground">
                          {d.deviceType} · {d.roomName ?? "Unassigned"}
                        </p>
                      </div>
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
                    <p className="text-xs text-muted-foreground">
                      {formatDeviceState(d.currentState)}
                    </p>
                    <div className="space-y-1">
                      <label className="text-[11px] font-medium text-muted-foreground">
                        Room assignment
                      </label>
                      <select
                        aria-label={`Assign room for ${d.name}`}
                        className={selectClass}
                        value={currentRoom}
                        disabled={assignRoom.isPending}
                        onChange={(e) =>
                          assignRoom.mutate({
                            device: d,
                            roomName: e.target.value || null,
                          })
                        }
                      >
                        <option value="">Unassigned</option>
                        {rooms.map((r) => (
                          <option key={r.id} value={r.name}>
                            {r.name}
                          </option>
                        ))}
                      </select>
                    </div>
                    <div className="flex gap-2">
                      <Button
                        size="sm"
                        variant="outline"
                        aria-label={`Turn on ${d.name}`}
                        disabled={sendCommand.isPending}
                        onClick={() =>
                          sendCommand.mutate({
                            deviceId: d.id,
                            action: "TURN_ON",
                          })
                        }
                      >
                        <Power className="h-3.5 w-3.5" />
                        On
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        aria-label={`Turn off ${d.name}`}
                        disabled={sendCommand.isPending}
                        onClick={() =>
                          sendCommand.mutate({
                            deviceId: d.id,
                            action: "TURN_OFF",
                          })
                        }
                      >
                        <PowerOff className="h-3.5 w-3.5" />
                        Off
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
