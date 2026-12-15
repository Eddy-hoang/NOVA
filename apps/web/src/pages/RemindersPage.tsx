import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { BellRing, Check, Plus, Trash2, X } from "lucide-react";
import { Badge, type BadgeVariant } from "@/components/ui/Badge";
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
import { remindersApi } from "@/api/smartHubApi";
import type { ReminderStatus } from "@/api/smartHubTypes";
import { formatTimestamp } from "@/lib/utils";

type Filter = "ALL" | ReminderStatus;
const FILTERS: Filter[] = ["ALL", "PENDING", "COMPLETED", "CANCELLED"];

const selectClass =
  "flex h-10 w-full rounded-lg border border-input bg-background px-3 text-sm text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";

function statusVariant(status: ReminderStatus): BadgeVariant {
  return status === "PENDING"
    ? "info"
    : status === "COMPLETED"
      ? "success"
      : "secondary";
}

function defaultTimezone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
  } catch {
    return "UTC";
  }
}

export function RemindersPage() {
  const queryClient = useQueryClient();
  const { pushToast } = useToast();
  const [filter, setFilter] = useState<Filter>("ALL");
  const [title, setTitle] = useState("");
  const [dueLocal, setDueLocal] = useState("");
  const [timezone, setTimezone] = useState(defaultTimezone);

  const remindersQuery = useQuery({
    queryKey: ["reminders", filter],
    queryFn: () => remindersApi.list(filter === "ALL" ? undefined : filter),
  });
  const reminders = remindersQuery.data?.items ?? [];

  function refresh() {
    void queryClient.invalidateQueries({ queryKey: ["reminders"] });
  }

  const create = useMutation({
    mutationFn: () => {
      const due = new Date(dueLocal);
      if (Number.isNaN(due.getTime())) throw new Error("Pick a valid due date/time.");
      return remindersApi.create({
        title: title.trim(),
        dueAt: due.toISOString(),
        timezone: timezone.trim() || "UTC",
      });
    },
    onSuccess: (r) => {
      refresh();
      setTitle("");
      setDueLocal("");
      pushToast({ title: `Reminder "${r.title}" created`, tone: "success" });
    },
  });
  const complete = useMutation({
    mutationFn: (id: string) => remindersApi.complete(id),
    onSuccess: refresh,
  });
  const cancel = useMutation({
    mutationFn: (id: string) => remindersApi.cancel(id),
    onSuccess: refresh,
  });
  const remove = useMutation({
    mutationFn: (id: string) => remindersApi.remove(id),
    onSuccess: refresh,
  });
  const notifyRobot = useMutation({
    mutationFn: (id: string) => remindersApi.notifyRobot(id),
    onSuccess: (res) => {
      pushToast({
        title:
          res.notifiedRobots > 0
            ? `Notified ${res.notifiedRobots} online robot(s)`
            : "No online robot connected",
        tone: res.notifiedRobots > 0 ? "success" : "warning",
      });
    },
  });

  function onSubmit(ev: FormEvent) {
    ev.preventDefault();
    if (title.trim().length === 0 || !dueLocal) return;
    create.mutate();
  }

  const error =
    remindersQuery.error ??
    create.error ??
    complete.error ??
    cancel.error ??
    remove.error ??
    notifyRobot.error;

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Reminders</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Timezone-aware reminders stored in your NOVA workspace.
        </p>
      </div>

      {error ? <ProblemAlert error={error} /> : null}

      <Card>
        <CardHeader>
          <CardTitle>New reminder</CardTitle>
        </CardHeader>
        <CardContent>
          <form onSubmit={onSubmit} noValidate className="grid gap-3 sm:grid-cols-4">
            <div className="space-y-1.5 sm:col-span-2">
              <label htmlFor="rem-title" className="text-sm font-medium">
                Title
              </label>
              <Input
                id="rem-title"
                value={title}
                maxLength={200}
                placeholder="Submit homework"
                onChange={(e) => setTitle(e.target.value)}
              />
            </div>
            <div className="space-y-1.5">
              <label htmlFor="rem-due" className="text-sm font-medium">
                Due at
              </label>
              <Input
                id="rem-due"
                type="datetime-local"
                value={dueLocal}
                onChange={(e) => setDueLocal(e.target.value)}
              />
            </div>
            <div className="space-y-1.5">
              <label htmlFor="rem-tz" className="text-sm font-medium">
                Timezone
              </label>
              <Input
                id="rem-tz"
                value={timezone}
                onChange={(e) => setTimezone(e.target.value)}
              />
            </div>
            <div className="sm:col-span-4">
              <Button type="submit" disabled={create.isPending}>
                <Plus className="h-4 w-4" />
                Add Reminder
              </Button>
            </div>
          </form>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <CardTitle>Your reminders</CardTitle>
              <CardDescription>Filter by status.</CardDescription>
            </div>
            <div className="w-40">
              <select
                aria-label="Status filter"
                className={selectClass}
                value={filter}
                onChange={(e) => setFilter(e.target.value as Filter)}
              >
                {FILTERS.map((f) => (
                  <option key={f} value={f}>
                    {f}
                  </option>
                ))}
              </select>
            </div>
          </div>
        </CardHeader>
        <CardContent>
          {remindersQuery.isLoading ? (
            <Skeleton className="h-20 w-full" />
          ) : reminders.length === 0 ? (
            <div className="flex flex-col items-center gap-2 py-6 text-center">
              <BellRing className="h-6 w-6 text-muted-foreground" />
              <p className="text-sm text-muted-foreground">No reminders found.</p>
            </div>
          ) : (
            <ul className="divide-y divide-border">
              {reminders.map((r) => (
                <li
                  key={r.id}
                  className="flex flex-col justify-between gap-2 py-3 sm:flex-row sm:items-center"
                >
                  <div className="space-y-0.5">
                    <div className="flex items-center gap-2">
                      <span className="text-sm font-medium">{r.title}</span>
                      <Badge variant={statusVariant(r.status)}>{r.status}</Badge>
                    </div>
                    <p className="text-xs text-muted-foreground">
                      Due {formatTimestamp(r.dueAt)} ({r.timezone})
                    </p>
                  </div>
                  <div className="flex gap-2">
                    {r.status === "PENDING" ? (
                      <>
                        <Button
                          size="sm"
                          variant="outline"
                          aria-label={`Notify robot for ${r.title}`}
                          disabled={notifyRobot.isPending}
                          onClick={() => notifyRobot.mutate(r.id)}
                        >
                          <BellRing className="h-3.5 w-3.5" />
                          Notify Robot
                        </Button>
                        <Button
                          size="sm"
                          aria-label={`Complete ${r.title}`}
                          disabled={complete.isPending}
                          onClick={() => complete.mutate(r.id)}
                        >
                          <Check className="h-3.5 w-3.5" />
                          Complete
                        </Button>
                        <Button
                          size="sm"
                          variant="outline"
                          aria-label={`Cancel ${r.title}`}
                          disabled={cancel.isPending}
                          onClick={() => cancel.mutate(r.id)}
                        >
                          <X className="h-3.5 w-3.5" />
                          Cancel
                        </Button>
                      </>
                    ) : null}
                    <Button
                      size="sm"
                      variant="outline"
                      aria-label={`Delete ${r.title}`}
                      disabled={remove.isPending}
                      onClick={() => remove.mutate(r.id)}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                      Delete
                    </Button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
