import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState, type FormEvent } from "react";
import {
  History,
  Pencil,
  Play,
  Plus,
  Power,
  PowerOff,
  Trash2,
  Workflow,
} from "lucide-react";
import { Badge, type BadgeVariant } from "@/components/ui/Badge";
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
import { automationsApi, scenesApi } from "@/api/smartHubApi";
import type {
  AutomationAction,
  AutomationRuleDto,
  AutomationRunStatus,
  AutomationTriggerType,
} from "@/api/smartHubTypes";
import { devicesApi } from "@/lib/api";
import type { DeviceCommandAction } from "@/lib/types";
import { formatTimestamp } from "@/lib/utils";

const selectClass =
  "flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";

const TRIGGERS: AutomationTriggerType[] = [
  "MANUAL",
  "SCHEDULE",
  "TELEMETRY_THRESHOLD",
  "DEVICE_STATE",
];

type ActionKind = AutomationAction["type"];
type StatusFilter = "all" | "enabled" | "paused";

export interface ActionLookups {
  deviceNames?: Map<string, string>;
  sceneNames?: Map<string, string>;
  ruleNames?: Map<string, string>;
}

export function runStatusVariant(status: AutomationRunStatus): BadgeVariant {
  switch (status) {
    case "SUCCESS":
      return "success";
    case "SKIPPED_COOLDOWN":
    case "SKIPPED_DISABLED":
    case "PARTIAL_FAILURE":
      return "warning";
    case "BLOCKED_LOOP":
    case "FAILED":
      return "destructive";
    default:
      return "secondary";
  }
}

export function describeAction(
  action: AutomationAction,
  lookups?: ActionLookups,
): string {
  switch (action.type) {
    case "IOT_COMMAND": {
      const target =
        lookups?.deviceNames?.get(action.deviceId) ?? action.deviceId.slice(0, 8);
      return `IOT_COMMAND ${action.action} → ${target}`;
    }
    case "EXECUTE_SCENE": {
      const target =
        lookups?.sceneNames?.get(action.sceneId) ?? action.sceneId.slice(0, 8);
      return `EXECUTE_SCENE ${target}`;
    }
    case "TRIGGER_AUTOMATION": {
      const target =
        lookups?.ruleNames?.get(action.ruleId) ?? action.ruleId.slice(0, 8);
      return `TRIGGER_AUTOMATION ${target}`;
    }
  }
}

function RunHistory({ ruleId }: { ruleId: string }) {
  const runsQuery = useQuery({
    queryKey: ["automation-runs", ruleId],
    queryFn: () => automationsApi.listRuns(ruleId),
  });
  const runs = runsQuery.data?.items ?? [];
  return (
    <div
      className="mt-3 rounded-lg border border-border bg-muted/35 p-3"
      data-testid={`runs-${ruleId}`}
    >
      <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
        Recent runs
      </p>
      {runsQuery.error ? <ProblemAlert error={runsQuery.error} /> : null}
      {runsQuery.isLoading ? (
        <Skeleton className="h-8 w-full" />
      ) : runs.length === 0 ? (
        <p className="text-xs text-muted-foreground">No runs recorded.</p>
      ) : (
        <ul className="divide-y divide-border text-xs">
          {runs.map((run) => (
            <li key={run.id} className="flex flex-wrap items-center gap-2 py-1.5">
              <Badge variant={runStatusVariant(run.status)}>{run.status}</Badge>
              <span className="text-muted-foreground tabular-nums">
                {formatTimestamp(run.executedAt)}
              </span>
              {run.summary ? <span>{run.summary}</span> : null}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

export function AutomationsPanel() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editingRuleId, setEditingRuleId] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<string | null>(null);
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");

  const [name, setName] = useState("");
  const [triggerType, setTriggerType] = useState<AutomationTriggerType>("MANUAL");
  const [cooldown, setCooldown] = useState("60");
  const [scheduleCron, setScheduleCron] = useState("0 19 * * *");
  const [metricName, setMetricName] = useState("temperature");
  const [metricThreshold, setMetricThreshold] = useState("30");
  const [actionKind, setActionKind] = useState<ActionKind>("IOT_COMMAND");
  const [deviceId, setDeviceId] = useState("");
  const [deviceAction, setDeviceAction] = useState<DeviceCommandAction>("TURN_ON");
  const [sceneId, setSceneId] = useState("");
  const [targetRuleId, setTargetRuleId] = useState("");

  const rulesQuery = useQuery({
    queryKey: ["automations"],
    queryFn: automationsApi.list,
  });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });
  const scenesQuery = useQuery({ queryKey: ["scenes"], queryFn: scenesApi.list });

  const rules = rulesQuery.data?.items ?? [];
  const devices = devicesQuery.data?.items ?? [];
  const scenes = scenesQuery.data?.items ?? [];

  const lookups = useMemo<ActionLookups>(
    () => ({
      deviceNames: new Map(devices.map((d) => [d.id, d.name])),
      sceneNames: new Map(scenes.map((s) => [s.id, s.name])),
      ruleNames: new Map(rules.map((r) => [r.id, r.name])),
    }),
    [devices, rules, scenes],
  );

  const filteredRules = useMemo(() => {
    if (statusFilter === "enabled") return rules.filter((r) => r.enabled);
    if (statusFilter === "paused") return rules.filter((r) => !r.enabled);
    return rules;
  }, [rules, statusFilter]);

  function buildAction(): AutomationAction | null {
    if (actionKind === "IOT_COMMAND") {
      const id = deviceId || devices[0]?.id;
      return id ? { type: "IOT_COMMAND", deviceId: id, action: deviceAction } : null;
    }
    if (actionKind === "EXECUTE_SCENE") {
      const id = sceneId || scenes[0]?.id;
      return id ? { type: "EXECUTE_SCENE", sceneId: id } : null;
    }
    const id = targetRuleId || rules[0]?.id;
    return id ? { type: "TRIGGER_AUTOMATION", ruleId: id } : null;
  }

  function buildTriggerConfig(): Record<string, unknown> | undefined {
    if (triggerType === "SCHEDULE" && scheduleCron.trim()) {
      return { cron: scheduleCron.trim() };
    }
    if (triggerType === "TELEMETRY_THRESHOLD") {
      const val = Number.parseFloat(metricThreshold);
      return {
        metric: metricName.trim() || "temperature",
        operator: ">",
        threshold: Number.isFinite(val) ? val : 30,
      };
    }
    return undefined;
  }

  const action = buildAction();

  const saveRule = useMutation({
    mutationFn: () => {
      const act = buildAction();
      if (!act) throw new Error("Select a valid action target.");
      const payload = {
        name: name.trim(),
        triggerType,
        triggerConfig: buildTriggerConfig(),
        action: act,
        cooldownSeconds: Math.max(0, Number.parseInt(cooldown, 10) || 0),
      };
      return editingRuleId
        ? automationsApi.update(editingRuleId, payload)
        : automationsApi.create({ ...payload, enabled: true });
    },
    onSuccess: (rule) => {
      void queryClient.invalidateQueries({ queryKey: ["automations"] });
      setDialogOpen(false);
      setEditingRuleId(null);
      setName("");
      pushToast({
        title: editingRuleId
          ? `Rule "${rule.name}" updated`
          : `Rule "${rule.name}" created`,
        tone: "success",
      });
    },
  });

  const toggleRule = useMutation({
    mutationFn: (rule: AutomationRuleDto) =>
      automationsApi.setEnabled(rule.id, !rule.enabled),
    onSuccess: (rule) => {
      void queryClient.invalidateQueries({ queryKey: ["automations"] });
      pushToast({
        title: `${rule.name} ${rule.enabled ? "enabled" : "disabled"}`,
        tone: "info",
      });
    },
  });

  const deleteRule = useMutation({
    mutationFn: (ruleId: string) => automationsApi.remove(ruleId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["automations"] });
      pushToast({ title: "Rule deleted", tone: "success" });
    },
  });

  const runRule = useMutation({
    mutationFn: (rule: AutomationRuleDto) => automationsApi.run(rule.id),
    onSuccess: (run, rule) => {
      void queryClient.invalidateQueries({ queryKey: ["automations"] });
      void queryClient.invalidateQueries({
        queryKey: ["automation-runs", rule.id],
      });
      setExpanded(rule.id);
      pushToast({
        title: `${rule.name}: ${run.status}`,
        description: run.summary ?? undefined,
        tone:
          run.status === "SUCCESS"
            ? "success"
            : runStatusVariant(run.status) === "destructive"
              ? "error"
              : "warning",
      });
    },
  });

  function openCreate() {
    setEditingRuleId(null);
    setName("");
    setTriggerType("MANUAL");
    setCooldown("60");
    setScheduleCron("0 19 * * *");
    setMetricName("temperature");
    setMetricThreshold("30");
    setActionKind("IOT_COMMAND");
    setDeviceId("");
    setDeviceAction("TURN_ON");
    setSceneId("");
    setTargetRuleId("");
    setDialogOpen(true);
  }

  function openEdit(rule: AutomationRuleDto) {
    setEditingRuleId(rule.id);
    setName(rule.name);
    setTriggerType(rule.triggerType);
    setCooldown(String(rule.cooldownSeconds));
    const cfg = rule.triggerConfig ?? {};
    setScheduleCron(typeof cfg.cron === "string" ? cfg.cron : "0 19 * * *");
    setMetricName(typeof cfg.metric === "string" ? cfg.metric : "temperature");
    setMetricThreshold(
      typeof cfg.threshold === "number" ? String(cfg.threshold) : "30",
    );
    setActionKind(rule.action.type);
    if (rule.action.type === "IOT_COMMAND") {
      setDeviceId(rule.action.deviceId);
      setDeviceAction(rule.action.action);
    } else if (rule.action.type === "EXECUTE_SCENE") {
      setSceneId(rule.action.sceneId);
    } else {
      setTargetRuleId(rule.action.ruleId);
    }
    setDialogOpen(true);
  }

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (name.trim().length < 2 || !action) return;
    saveRule.mutate();
  }

  const error =
    rulesQuery.error ??
    saveRule.error ??
    toggleRule.error ??
    deleteRule.error ??
    runRule.error;

  const enabledCount = rules.filter((r) => r.enabled).length;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-muted-foreground">
          Rules run server-side with cooldown and anti-loop guards (max depth 3).
        </p>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex gap-1">
            <Button
              size="sm"
              variant={statusFilter === "all" ? "default" : "outline"}
              onClick={() => setStatusFilter("all")}
            >
              All ({rules.length})
            </Button>
            <Button
              size="sm"
              variant={statusFilter === "enabled" ? "default" : "outline"}
              onClick={() => setStatusFilter("enabled")}
            >
              Enabled ({enabledCount})
            </Button>
            <Button
              size="sm"
              variant={statusFilter === "paused" ? "default" : "outline"}
              onClick={() => setStatusFilter("paused")}
            >
              Paused ({rules.length - enabledCount})
            </Button>
          </div>
          <Button size="sm" onClick={openCreate}>
            <Plus className="h-4 w-4" />
            New Rule
          </Button>
        </div>
      </div>

      {error ? <ProblemAlert error={error} /> : null}

      {rulesQuery.isLoading ? (
        <Skeleton className="h-32 w-full" />
      ) : filteredRules.length === 0 ? (
        <Card className="border-dashed">
          <CardContent className="flex flex-col items-center gap-2 p-8 text-center">
            <Workflow className="h-7 w-7 text-muted-foreground" />
            <p className="text-sm font-medium">
              {rules.length === 0
                ? "No automation rules yet"
                : "No rules match this filter"}
            </p>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {filteredRules.map((rule) => (
            <Card key={rule.id}>
              <CardHeader className="pb-3">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <CardTitle className="text-sm">{rule.name}</CardTitle>
                    <CardDescription>
                      {rule.triggerType} · cooldown {rule.cooldownSeconds}s ·{" "}
                      {describeAction(rule.action, lookups)}
                    </CardDescription>
                  </div>
                  <Badge variant={rule.enabled ? "success" : "secondary"}>
                    {rule.enabled ? "ENABLED" : "DISABLED"}
                  </Badge>
                </div>
              </CardHeader>
              <CardContent>
                <p className="mb-3 text-xs text-muted-foreground">
                  Last triggered: {formatTimestamp(rule.lastTriggeredAt)}
                </p>
                <div className="flex flex-wrap gap-2">
                  <Button
                    size="sm"
                    aria-label={`Run ${rule.name} now`}
                    disabled={runRule.isPending}
                    onClick={() => runRule.mutate(rule)}
                  >
                    <Play className="h-3.5 w-3.5" />
                    Run Now
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`${rule.enabled ? "Disable" : "Enable"} ${rule.name}`}
                    disabled={toggleRule.isPending}
                    onClick={() => toggleRule.mutate(rule)}
                  >
                    {rule.enabled ? (
                      <PowerOff className="h-3.5 w-3.5" />
                    ) : (
                      <Power className="h-3.5 w-3.5" />
                    )}
                    {rule.enabled ? "Disable" : "Enable"}
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`Edit rule ${rule.name}`}
                    onClick={() => openEdit(rule)}
                  >
                    <Pencil className="h-3.5 w-3.5" />
                    Edit
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`History for ${rule.name}`}
                    onClick={() =>
                      setExpanded((cur) => (cur === rule.id ? null : rule.id))
                    }
                  >
                    <History className="h-3.5 w-3.5" />
                    History
                  </Button>
                  <Button
                    size="sm"
                    variant="outline"
                    aria-label={`Delete rule ${rule.name}`}
                    disabled={deleteRule.isPending}
                    onClick={() => deleteRule.mutate(rule.id)}
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete
                  </Button>
                </div>
                {expanded === rule.id ? <RunHistory ruleId={rule.id} /> : null}
              </CardContent>
            </Card>
          ))}
        </div>
      )}

      <Dialog
        open={dialogOpen}
        onOpenChange={(open) => {
          setDialogOpen(open);
          if (!open) setEditingRuleId(null);
        }}
        title={editingRuleId ? "Edit Automation Rule" : "Create Automation Rule"}
        description="Pick a trigger and one action. Self-referencing rules are rejected."
      >
        <form onSubmit={onSubmit} noValidate className="space-y-4">
          <div className="space-y-1.5">
            <label htmlFor="rule-name" className="text-sm font-medium">
              Rule name
            </label>
            <Input
              id="rule-name"
              value={name}
              placeholder="Evening lights"
              onChange={(e) => setName(e.target.value)}
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1.5">
              <label htmlFor="rule-trigger" className="text-sm font-medium">
                Trigger type
              </label>
              <select
                id="rule-trigger"
                className={selectClass}
                value={triggerType}
                onChange={(e) =>
                  setTriggerType(e.target.value as AutomationTriggerType)
                }
              >
                {TRIGGERS.map((t) => (
                  <option key={t} value={t}>
                    {t}
                  </option>
                ))}
              </select>
            </div>
            <div className="space-y-1.5">
              <label htmlFor="rule-cooldown" className="text-sm font-medium">
                Cooldown (seconds)
              </label>
              <Input
                id="rule-cooldown"
                type="number"
                min={0}
                value={cooldown}
                onChange={(e) => setCooldown(e.target.value)}
              />
            </div>
          </div>

          {triggerType === "SCHEDULE" ? (
            <div className="space-y-1.5">
              <label htmlFor="rule-cron" className="text-sm font-medium">
                Schedule cron
              </label>
              <Input
                id="rule-cron"
                value={scheduleCron}
                placeholder="0 19 * * *"
                onChange={(e) => setScheduleCron(e.target.value)}
              />
            </div>
          ) : null}

          {triggerType === "TELEMETRY_THRESHOLD" ? (
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1.5">
                <label htmlFor="rule-metric" className="text-sm font-medium">
                  Metric
                </label>
                <Input
                  id="rule-metric"
                  value={metricName}
                  placeholder="temperature"
                  onChange={(e) => setMetricName(e.target.value)}
                />
              </div>
              <div className="space-y-1.5">
                <label htmlFor="rule-threshold" className="text-sm font-medium">
                  Threshold (&gt;)
                </label>
                <Input
                  id="rule-threshold"
                  type="number"
                  value={metricThreshold}
                  onChange={(e) => setMetricThreshold(e.target.value)}
                />
              </div>
            </div>
          ) : null}

          <div className="space-y-1.5">
            <label htmlFor="rule-action-kind" className="text-sm font-medium">
              Action type
            </label>
            <select
              id="rule-action-kind"
              className={selectClass}
              value={actionKind}
              onChange={(e) => setActionKind(e.target.value as ActionKind)}
            >
              <option value="IOT_COMMAND">IOT_COMMAND</option>
              <option value="EXECUTE_SCENE">EXECUTE_SCENE</option>
              <option value="TRIGGER_AUTOMATION">TRIGGER_AUTOMATION</option>
            </select>
          </div>

          {actionKind === "IOT_COMMAND" ? (
            <div className="grid grid-cols-2 gap-3">
              <select
                aria-label="Target device"
                className={selectClass}
                value={deviceId || devices[0]?.id || ""}
                onChange={(e) => setDeviceId(e.target.value)}
              >
                {devices.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </select>
              <select
                aria-label="Device command"
                className={selectClass}
                value={deviceAction}
                onChange={(e) =>
                  setDeviceAction(e.target.value as DeviceCommandAction)
                }
              >
                <option value="TURN_ON">TURN_ON</option>
                <option value="TURN_OFF">TURN_OFF</option>
                <option value="SYNC_STATE">SYNC_STATE</option>
              </select>
            </div>
          ) : actionKind === "EXECUTE_SCENE" ? (
            <select
              aria-label="Target scene"
              className={selectClass}
              value={sceneId || scenes[0]?.id || ""}
              onChange={(e) => setSceneId(e.target.value)}
            >
              {scenes.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </select>
          ) : (
            <select
              aria-label="Target rule"
              className={selectClass}
              value={targetRuleId || rules[0]?.id || ""}
              onChange={(e) => setTargetRuleId(e.target.value)}
            >
              {rules.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.name}
                </option>
              ))}
            </select>
          )}
          {!action ? (
            <p className="text-xs text-muted-foreground">
              No valid target available for this action type yet.
            </p>
          ) : null}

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
              disabled={saveRule.isPending || name.trim().length < 2 || !action}
            >
              {saveRule.isPending
                ? "Saving..."
                : editingRuleId
                  ? "Save Rule"
                  : "Create Rule"}
            </Button>
          </div>
        </form>
      </Dialog>
    </div>
  );
}
