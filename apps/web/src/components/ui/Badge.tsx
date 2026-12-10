import type { HTMLAttributes } from "react";
import { cn } from "@/lib/utils";

export type BadgeVariant =
  | "default"
  | "secondary"
  | "outline"
  | "success"
  | "warning"
  | "destructive"
  | "info";

export interface BadgeProps extends HTMLAttributes<HTMLSpanElement> {
  variant?: BadgeVariant;
}

const variantClasses: Record<BadgeVariant, string> = {
  default: "bg-primary/15 text-primary border-primary/25",
  secondary: "bg-secondary text-secondary-foreground border-border",
  outline: "bg-transparent text-foreground border-border",
  success:
    "bg-emerald-500/12 text-emerald-700 dark:text-emerald-300 border-emerald-500/30",
  warning:
    "bg-amber-500/12 text-amber-800 dark:text-amber-300 border-amber-500/30",
  destructive:
    "bg-rose-500/12 text-rose-700 dark:text-rose-300 border-rose-500/30",
  info: "bg-sky-500/12 text-sky-700 dark:text-sky-300 border-sky-500/30",
};

export function Badge({
  className,
  variant = "default",
  ...props
}: BadgeProps) {
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-xs font-medium tracking-tight",
        variantClasses[variant],
        className
      )}
      {...props}
    />
  );
}
