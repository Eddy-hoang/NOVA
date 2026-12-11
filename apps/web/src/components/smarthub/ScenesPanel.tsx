import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import {
  CheckCircle2,
  Clapperboard,
  Play,
  Plus,
  Trash2,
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
import { scenesApi } from "@/api/smartHubApi";
import type {
  SceneActionItem,
  SceneExecutionResponse,
  SceneExecutionStatus,
} from "@/api/smartHubTypes";
import { devicesApi } from "@/lib/api";
import type { DeviceCommandAction } from "@/lib/types";
import { formatTimestamp } from "@/lib/utils";

const SCENE_ACTIONS: DeviceCommandAction[] = [
  "TURN_ON",
  "TURN_OFF",
  "SET_BRIGHTNESS",
  "SET_SPEED",
  "SYNC_STATE",
];

const selectClass =
  "flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";

export function sceneStatusVariant(
  status: SceneExecutionStatus
): "success" | "warning" | "destructive" {
  switch (status) {
    case "SUCCESS":
      return "success";
    case "PARTIAL_FAILURE":
      return "warning";
    case "FAILED":
      return "destructive";
  }
}

export function SceneResultView({ result }: { result: SceneExecutionResponse }) {
  return (
    <div
      className="mt-3 rounded-lg border border-border bg-muted/35 p-3"
      data-testid={`scene-result-${result.sceneId}`}
    >
      <div className="mb-2 flex flex-wrap items-center gap-2">
        <Badge variant={sceneStatusVariant(result.status)}>
          {result.status}
        </Badge>
        <span className="text-xs text-muted-foreground">
          {result.succeededCount}/{result.totalActions} dispatched ·{" "}
          {result.failedCount} failed
        </span>
      </div>
      <p className="mb-2 text-xs text-foreground">{result.summary}</p>
      <ul className="divide-y divide-border text-xs">
        {result.results.map((r, idx) => (
          <li
            key={`${r.deviceId}-${idx}`}
            className="flex flex-wrap items-center gap-2 py-1.5"
          >
            {r.status === "DISPATCHED" ? (
              <CheckCircle2 className="h-3.5 w-3.5 text-emerald-600" />
            ) : (
              <XCircle className="h-3.5 w-3.5 text-rose-600" />
            )}
            <code className="rounded bg-muted px-1.5 py-0.5 font-mono">
              {r.action}
            </code>
            <span className="font-mono text-muted-foreground">
              {r.deviceId.slice(0, 8)}
            </span>
            <Badge variant={r.status === "DISPATCHED" ? "success" : "destructive"}>
              {r.status}
            </Badge>
            {r.errorCode ? (
              <span className="font-mono text-rose-600">{r.errorCode}</span>
            ) : null}
            {r.detail ? (
              <span className="text-muted-foreground">{r.detail}</span>
            ) : null}
          </li>
        ))}
      </ul>
    </div>
  );
}

export function ScenesPanel() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [createOpen, setCreateOpen] = useState(false);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [actions, setActions] = useState<SceneActionItem[]>([]);
  const [results, setResults] = useState<Record<string, SceneExecutionResponse>>(
    {}
  );

  const scenesQuery = useQuery({
    queryKey: ["scenes"],
    queryFn: scenesApi.list,
  });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });
  const devices = devicesQuery.data?.items ?? [];
  const scenes = scenesQuery.data?.items ?? [];

  function resetForm() {
    setName("");
    setDescription("");
    setActions([]);
  }

  const createScene = useMutation({
    mutationFn: () =>
      scenesApi.create({
        name: name.trim(),
        ...(description.trim() ? { description: description.trim() } : {}),
        actions,
      }),
    onSuccess: (scene) => {
      void queryClient.invalidateQueries({ queryKey: ["scenes"] });
      setCreateOpen(false);
      resetForm();
      pushToast({ title: `Scene "${scene.name}" created`, tone: "success" });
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
      setResults((prev) => ({ ...prev, [res.sceneId]: res }));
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

  function addAction() {
    const first = devices[0];
    if (!first) return;
    setActions((prev) => [...prev, { deviceId: first.id, action: "TURN_ON" }]);
  }

  function updateAction(idx: number, patch: Partial<SceneActionItem>) {
    setActions((prev) =>
      prev.map((a, i) => (i === idx ? { ...a, ...patch } : a))
    );
  }

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (name.trim().length < 2 || actions.length === 0) return;
    createScene.mutate();
  }

  const deviceName = (id: string) =>
    devices.find((d) => d.id === id)?.name ?? id.slice(0, 8);

  const error =
    scenesQuery.error ??
    createScene.error ??
    deleteScene.error ??
    executeScene.error;

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <p className="text-sm text-muted-foreground">
          A scene dispatches multiple device actions at once and reports
          per-action results.
        </p>
        <Button size="sm" onClick={() => setCreateOpen(true)}>
          <Plus className="h-4 w-4" />
          New Scene
        </Button>
      </div>

      {error ? <ProblemAlert error={error} /> : null}

      {scenesQuery.isLoading ? (
        <Skeleton className="h-32 w-full" />
      ) : scenes.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-2 p-8 text-center">
            <Clapperboard className="h-7 w-7 text-muted-foreground" />
            <p className="text-sm font-medium">No scenes yet</p>
          </CardContent>
        </Card>
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {scenes.map((scene) => (
            <Card key={scene.id}>
              <CardHeader className="pb-3">
                <CardTitle className="text-sm">{scene.name}</CardTitle>
                <CardDescription>
                  {scene.description ?? "No description"} ·{" "}
                  {scene.actions.length} action
                  {scene.actions.length === 1 ? "" : "s"} · updated{" "}
                  {formatTimestamp(scene.updatedAt)}
                </CardDescription>
              </CardHeader>
              <CardContent>
                <ul className="mb-3 space-y-1 text-xs">
                  {scene.actions.map((a, i) => (
                    <li key={i} className="flex items-center gap-2">
                      <code className="rounded bg-muted px-1.5 py-0.5 font-mono">
                        {a.action}
                      </code>
                      <span className="text-muted-foreground">
                        {deviceName(a.deviceId)}
                      </span>
                    </li>
                  ))}
                </ul>
                <div className="flex gap-2">
                  <Button
                    size="sm"
                    aria-label={`Execute scene ${scene.name}`}
                    disabled={executeScene.isPending}
                    onClick={() => executeScene.mutate(scene.id)}
                  >
                    <Play className="h-3.5 w-3.5" />
                    Execute Scene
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
                {results[scene.id] ? (
                  <SceneResultView result={results[scene.id]} />
                ) : null}
              </CardContent>
            </Card>
          ))}
        </div>
      )}

      <Dialog
        open={createOpen}
        onOpenChange={setCreateOpen}
        title="Create Scene"
        description="Bundle several device actions into one click."
      >
        <form onSubmit={onSubmit} noValidate className="space-y-4">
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
                disabled={devices.length === 0}
                onClick={addAction}
              >
                <Plus className="h-3.5 w-3.5" />
                Add action
              </Button>
            </div>
            {devices.length === 0 ? (
              <p className="text-xs text-muted-foreground">
                Register an IoT device first to build scene actions.
              </p>
            ) : null}
            {actions.map((a, idx) => (
              <div key={idx} className="grid grid-cols-[1fr_1fr_auto] gap-2">
                <select
                  aria-label={`Action ${idx + 1} device`}
                  className={selectClass}
                  value={a.deviceId}
                  onChange={(e) => updateAction(idx, { deviceId: e.target.value })}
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
                    updateAction(idx, {
                      action: e.target.value as DeviceCommandAction,
                    })
                  }
                >
                  {SCENE_ACTIONS.map((act) => (
                    <option key={act} value={act}>
                      {act}
                    </option>
                  ))}
                </select>
                <Button
                  type="button"
                  size="icon"
                  variant="ghost"
                  aria-label={`Remove action ${idx + 1}`}
                  onClick={() =>
                    setActions((prev) => prev.filter((_, i) => i !== idx))
                  }
                >
                  <Trash2 className="h-4 w-4" />
                </Button>
              </div>
            ))}
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => setCreateOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="submit"
              disabled={
                createScene.isPending ||
                name.trim().length < 2 ||
                actions.length === 0
              }
            >
              {createScene.isPending ? "Creating..." : "Create Scene"}
            </Button>
          </div>
        </form>
      </Dialog>
    </div>
  );
}
