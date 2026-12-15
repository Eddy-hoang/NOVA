import { type FormEvent, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Layers, Pencil, Play, Plus, Sparkles, Trash2 } from "lucide-react";
import { scenesApi } from "@/api/smartHubApi";
import type {
  SceneActionItem,
  SceneActionType,
  SceneDto,
  SceneExecutionResponse,
} from "@/api/smartHubTypes";
import { ProblemAlert } from "@/components/ui/ProblemAlert";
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
import { Skeleton } from "@/components/ui/Skeleton";
import { useToast } from "@/components/ui/Toaster";
import { devicesApi } from "@/lib/api";

const ACTIONS: SceneActionType[] = [
  "TURN_ON",
  "TURN_OFF",
  "SET_BRIGHTNESS",
  "SET_SPEED",
  "SYNC_STATE",
];

const selectClass =
  "flex h-9 w-full rounded-md border border-input bg-background px-2.5 py-1 text-xs shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";

function defaultParametersFor(action: SceneActionType): Record<string, unknown> | undefined {
  if (action === "SET_BRIGHTNESS") return { brightness: 80 };
  if (action === "SET_SPEED") return { speed: 2 };
  return undefined;
}

function formatActionLabel(
  action: SceneActionItem,
  deviceNameMap: Map<string, string>,
): string {
  const name = deviceNameMap.get(action.deviceId) ?? action.deviceId.slice(0, 8);
  const params = action.parameters;
  if (action.action === "SET_BRIGHTNESS" && params && typeof params.brightness === "number") {
    return `${name}: SET_BRIGHTNESS (${params.brightness}%)`;
  }
  if (action.action === "SET_SPEED" && params && typeof params.speed === "number") {
    return `${name}: SET_SPEED (${params.speed})`;
  }
  return `${name}: ${action.action}`;
}

export function ScenesPanel() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editingSceneId, setEditingSceneId] = useState<string | null>(null);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [draftActions, setDraftActions] = useState<SceneActionItem[]>([]);
  const [lastExecution, setLastExecution] =
    useState<SceneExecutionResponse | null>(null);

  const scenesQuery = useQuery({ queryKey: ["scenes"], queryFn: scenesApi.list });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });

  const scenes = scenesQuery.data?.items ?? [];
  const devices = devicesQuery.data?.items ?? [];
  const deviceNameMap = new Map(devices.map((d) => [d.id, d.name]));

  const saveScene = useMutation({
    mutationFn: () => {
      const payload = {
        name: name.trim(),
        description: description.trim() || undefined,
        actions: draftActions,
      };
      return editingSceneId
        ? scenesApi.update(editingSceneId, payload)
        : scenesApi.create(payload);
    },
    onSuccess: (scene) => {
      void queryClient.invalidateQueries({ queryKey: ["scenes"] });
      setDialogOpen(false);
      setEditingSceneId(null);
      setName("");
      setDescription("");
      setDraftActions([]);
      pushToast({
        title: editingSceneId
          ? `Scene "${scene.name}" updated`
          : `Scene "${scene.name}" created`,
        tone: "success",
      });
    },
  });

  const deleteScene = useMutation({
    mutationFn: (sceneId: string) => scenesApi.remove(sceneId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["scenes"] });
      pushToast({ title: "Scene deleted", tone: "success" });
    },
  });

  const executeScene = useMutation({
    mutationFn: (sceneId: string) => scenesApi.execute(sceneId),
    onSuccess: (res) => {
      setLastExecution(res);
      void queryClient.invalidateQueries({ queryKey: ["devices"] });
      pushToast({
        title: `${res.sceneName}: ${res.status}`,
        description: res.summary,
        tone:
          res.status === "SUCCESS"
            ? "success"
            : res.status === "PARTIAL_FAILURE"
              ? "warning"
              : "error",
      });
    },
  });

  function openCreate() {
    setEditingSceneId(null);
    setName("");
    setDescription("");
    setDraftActions(
      devices[0] ? [{ deviceId: devices[0].id, action: "TURN_ON" }] : [],
    );
    setDialogOpen(true);
  }

  function openEdit(scene: SceneDto) {
    setEditingSceneId(scene.id);
    setName(scene.name);
    setDescription(scene.description ?? "");
    setDraftActions(
      scene.actions.map((a) => ({
        deviceId: a.deviceId,
        action: a.action,
        parameters: a.parameters ? { ...a.parameters } : undefined,
      })),
    );
    setDialogOpen(true);
  }

  function addDraftAction() {
    if (devices.length === 0) return;
    setDraftActions((prev) => [
      ...prev,
      { deviceId: devices[0].id, action: "TURN_ON" },
    ]);
  }

  function applyPreset(preset: "study" | "all-off") {
    if (devices.length === 0) return;
    if (preset === "study") {
      if (!name.trim()) setName("Study Mode");
      if (!description.trim()) {
        setDescription("Turn on all study room devices");
      }
      setDraftActions(
        devices.map((d) => ({ deviceId: d.id, action: "TURN_ON" })),
      );
    } else {
      if (!name.trim()) setName("All Off");
      if (!description.trim()) {
        setDescription("Power off all connected devices");
      }
      setDraftActions(
        devices.map((d) => ({ deviceId: d.id, action: "TURN_OFF" })),
      );
    }
  }

  function updateActionType(index: number, nextAction: SceneActionType) {
    setDraftActions((prev) =>
      prev.map((item, idx) =>
        idx === index
          ? {
              ...item,
              action: nextAction,
              parameters: defaultParametersFor(nextAction),
            }
          : item,
      ),
    );
  }

  function updateActionParam(index: number, key: string, value: number) {
    setDraftActions((prev) =>
      prev.map((item, idx) =>
        idx === index
          ? {
              ...item,
              parameters: { ...(item.parameters ?? {}), [key]: value },
            }
          : item,
      ),
    );
  }

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (name.trim().length < 2 || draftActions.length === 0) return;
    saveScene.mutate();
  }

  const error =
    scenesQuery.error ??
    saveScene.error ??
    deleteScene.error ??
    executeScene.error;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <p className="text-sm text-muted-foreground">
          Scenes dispatch one or more IoT actions and report per-device outcomes.
        </p>
        <Button size="sm" onClick={openCreate}>
          <Plus className="h-4 w-4" />
          New Scene
        </Button>
      </div>

      {error ? <ProblemAlert error={error} /> : null}

      {lastExecution ? (
        <Card
          className="border-primary/40"
          data-testid={`scene-result-${lastExecution.sceneId}`}
        >
          <CardHeader className="pb-2">
            <div className="flex items-center justify-between">
              <CardTitle className="text-sm">
                Last execution: {lastExecution.sceneName}
              </CardTitle>
              <Badge
                variant={
                  lastExecution.status === "SUCCESS"
                    ? "success"
                    : lastExecution.status === "PARTIAL_FAILURE"
                      ? "warning"
                      : "destructive"
                }
              >
                {lastExecution.status}
              </Badge>
            </div>
            <CardDescription>{lastExecution.summary}</CardDescription>
          </CardHeader>
          <CardContent className="space-y-1.5 text-xs">
            {lastExecution.results.map((r, i) => (
              <div
                key={`${r.deviceId}-${i}`}
                className="flex items-center justify-between rounded-md border border-border px-2.5 py-1.5"
              >
                <span>
                  {deviceNameMap.get(r.deviceId) ?? r.deviceId.slice(0, 8)} ·{" "}
                  {r.action}
                  {r.detail ? ` — ${r.detail}` : ""}
                </span>
                <div className="flex items-center gap-1.5">
                  {r.errorCode ? (
                    <Badge variant="destructive">{r.errorCode}</Badge>
                  ) : null}
                  <Badge
                    variant={r.status === "DISPATCHED" ? "success" : "destructive"}
                  >
                    {r.status}
                  </Badge>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      ) : null}

      {scenesQuery.isLoading ? (
        <Skeleton className="h-32 w-full" />
      ) : scenes.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-2 p-8 text-center">
            <Layers className="h-7 w-7 text-muted-foreground" />
            <p className="text-sm font-medium">No scenes yet</p>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {scenes.map((scene) => (
            <Card key={scene.id}>
              <CardHeader className="pb-3">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <CardTitle className="text-sm">{scene.name}</CardTitle>
                    {scene.description ? (
                      <CardDescription>{scene.description}</CardDescription>
                    ) : null}
                  </div>
                  <Badge variant="outline">{scene.actions.length} actions</Badge>
                </div>
              </CardHeader>
              <CardContent className="space-y-3">
                <div className="flex flex-wrap gap-1.5">
                  {scene.actions.map((a, idx) => (
                    <Badge key={`${a.deviceId}-${idx}`} variant="secondary">
                      {formatActionLabel(a, deviceNameMap)}
                    </Badge>
                  ))}
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    size="sm"
                    aria-label={`Execute scene ${scene.name}`}
                    disabled={executeScene.isPending}
                    onClick={() => executeScene.mutate(scene.id)}
                  >
                    <Play className="h-3.5 w-3.5" />
                    Execute
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`Edit scene ${scene.name}`}
                    onClick={() => openEdit(scene)}
                  >
                    <Pencil className="h-3.5 w-3.5" />
                    Edit
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`Delete scene ${scene.name}`}
                    disabled={deleteScene.isPending}
                    onClick={() => deleteScene.mutate(scene.id)}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete
                  </Button>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}

      <Dialog
        open={dialogOpen}
        onOpenChange={(open) => {
          setDialogOpen(open);
          if (!open) setEditingSceneId(null);
        }}
        title={editingSceneId ? "Edit Scene" : "Create Scene"}
        description="Configure ordered device actions for this scene."
      >
        <form onSubmit={onSubmit} noValidate className="space-y-4">
          {!editingSceneId && devices.length > 0 ? (
            <div className="flex flex-wrap items-center gap-2 rounded-md border border-border bg-muted/30 p-2.5">
              <span className="inline-flex items-center gap-1 text-xs font-medium text-muted-foreground">
                <Sparkles className="h-3.5 w-3.5" />
                Templates:
              </span>
              <Button
                type="button"
                size="sm"
                variant="outline"
                onClick={() => applyPreset("study")}
              >
                Study Mode (All ON)
              </Button>
              <Button
                type="button"
                size="sm"
                variant="outline"
                onClick={() => applyPreset("all-off")}
              >
                All Off (Sleep)
              </Button>
            </div>
          ) : null}

          <div className="space-y-1.5">
            <label htmlFor="scene-name" className="text-sm font-medium">
              Scene name
            </label>
            <Input
              id="scene-name"
              value={name}
              placeholder="Study mode"
              onChange={(e) => setName(e.target.value)}
            />
          </div>
          <div className="space-y-1.5">
            <label htmlFor="scene-desc" className="text-sm font-medium">
              Description (optional)
            </label>
            <Input
              id="scene-desc"
              value={description}
              placeholder="Desk lamp on for focus"
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-sm font-medium">Actions</span>
              <Button
                type="button"
                size="sm"
                variant="outline"
                onClick={addDraftAction}
                disabled={devices.length === 0}
              >
                <Plus className="h-3.5 w-3.5" />
                Add action
              </Button>
            </div>
            {devices.length === 0 ? (
              <p className="text-xs text-muted-foreground">
                Register an IoT device first to attach scene actions.
              </p>
            ) : (
              draftActions.map((a, idx) => (
                <div
                  key={idx}
                  className="space-y-2 rounded-md border border-border p-2"
                >
                  <div className="grid grid-cols-[1fr_1fr_auto] gap-2">
                    <select
                      aria-label={`Action ${idx + 1} device`}
                      className={selectClass}
                      value={a.deviceId}
                      onChange={(e) =>
                        setDraftActions((prev) =>
                          prev.map((item, i) =>
                            i === idx
                              ? { ...item, deviceId: e.target.value }
                              : item,
                          ),
                        )
                      }
                    >
                      {devices.map((d) => (
                        <option key={d.id} value={d.id}>
                          {d.name}
                        </option>
                      ))}
                    </select>
                    <select
                      aria-label={`Action ${idx + 1} command`}
                      className={selectClass}
                      value={a.action}
                      onChange={(e) =>
                        updateActionType(idx, e.target.value as SceneActionType)
                      }
                    >
                      {ACTIONS.map((act) => (
                        <option key={act} value={act}>
                          {act}
                        </option>
                      ))}
                    </select>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      aria-label={`Remove action ${idx + 1}`}
                      onClick={() =>
                        setDraftActions((prev) =>
                          prev.filter((_, i) => i !== idx),
                        )
                      }
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </Button>
                  </div>
                  {a.action === "SET_BRIGHTNESS" ? (
                    <div className="flex items-center gap-2">
                      <label className="text-xs text-muted-foreground">
                        Brightness (0-100%):
                      </label>
                      <Input
                        type="number"
                        min={0}
                        max={100}
                        aria-label={`Action ${idx + 1} brightness`}
                        value={
                          typeof a.parameters?.brightness === "number"
                            ? a.parameters.brightness
                            : 80
                        }
                        onChange={(e) =>
                          updateActionParam(
                            idx,
                            "brightness",
                            Math.min(
                              100,
                              Math.max(0, Number.parseInt(e.target.value, 10) || 0),
                            ),
                          )
                        }
                        className="h-8 w-24 text-xs"
                      />
                    </div>
                  ) : null}
                  {a.action === "SET_SPEED" ? (
                    <div className="flex items-center gap-2">
                      <label className="text-xs text-muted-foreground">
                        Fan speed (1-5):
                      </label>
                      <Input
                        type="number"
                        min={1}
                        max={5}
                        aria-label={`Action ${idx + 1} speed`}
                        value={
                          typeof a.parameters?.speed === "number"
                            ? a.parameters.speed
                            : 2
                        }
                        onChange={(e) =>
                          updateActionParam(
                            idx,
                            "speed",
                            Math.min(
                              5,
                              Math.max(1, Number.parseInt(e.target.value, 10) || 1),
                            ),
                          )
                        }
                        className="h-8 w-24 text-xs"
                      />
                    </div>
                  ) : null}
                </div>
              ))
            )}
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setDialogOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="submit"
              disabled={
                saveScene.isPending ||
                name.trim().length < 2 ||
                draftActions.length === 0
              }
            >
              {saveScene.isPending
                ? "Saving..."
                : editingSceneId
                  ? "Save Scene"
                  : "Create Scene"}
            </Button>
          </div>
        </form>
      </Dialog>
    </div>
  );
}
