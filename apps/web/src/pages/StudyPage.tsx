import { PomodoroTimer } from "@/components/smarthub/PomodoroTimer";

export function StudyPage() {
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Study Timer</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Run focus sessions with the Pomodoro technique and track real totals
          from your NOVA workspace.
        </p>
      </div>
      <PomodoroTimer />
    </div>
  );
}
