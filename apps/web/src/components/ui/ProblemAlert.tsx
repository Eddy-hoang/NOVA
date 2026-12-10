import { AlertCircle } from "lucide-react";
import { ApiError } from "@/lib/api";

export function ProblemAlert({
  error,
  className = "",
}: {
  error: unknown;
  className?: string;
}) {
  if (!error) return null;

  const isApi = error instanceof ApiError;
  const title = isApi
    ? error.problem.title || "Request Error"
    : "Unexpected Error";
  const detail = isApi
    ? error.problem.detail || error.message
    : error instanceof Error
      ? error.message
      : "An unexpected error occurred.";
  const errorCode = isApi ? error.problem.errorCode : undefined;
  const requestId = isApi ? error.problem.requestId : undefined;
  const fieldErrors = isApi ? error.problem.errors : undefined;

  return (
    <div
      role="alert"
      className={`rounded-xl border border-rose-500/35 bg-rose-500/10 p-3.5 text-sm text-rose-900 dark:text-rose-200 ${className}`}
    >
      <div className="flex items-start gap-2.5">
        <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-rose-600 dark:text-rose-400" />
        <div className="min-w-0 flex-1 space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-semibold">{title}</span>
            {errorCode && (
              <code className="rounded bg-rose-500/15 px-1.5 py-0.5 font-mono text-[11px]">
                {errorCode}
              </code>
            )}
          </div>
          <p className="text-xs leading-relaxed opacity-90">{detail}</p>
          {fieldErrors && fieldErrors.length > 0 && (
            <ul className="mt-1.5 list-disc space-y-0.5 pl-4 text-xs">
              {fieldErrors.map((fe, idx) => (
                <li key={`${fe.field}-${idx}`}>
                  <span className="font-mono font-medium">{fe.field}</span>:{" "}
                  {fe.message}
                </li>
              ))}
            </ul>
          )}
          {requestId && (
            <p className="pt-1 font-mono text-[11px] opacity-75">
              Request ID: {requestId}
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
