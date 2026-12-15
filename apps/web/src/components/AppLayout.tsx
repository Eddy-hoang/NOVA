import { useState } from "react";
import { Link, NavLink, Outlet, useNavigate } from "react-router-dom";
import {
  BellRing,
  BookOpen,
  Bot,
  Box,
  Cpu,
  GraduationCap,
  Home,
  Timer,
  LayoutDashboard,
  LogOut,
  Menu,
  MessageSquare,
  Moon,
  Radio,
  ScanFace,
  Settings,
  Sparkles,
  Sun,
  X,
} from "lucide-react";
import { Badge } from "@/components/ui/Badge";
import { Button } from "@/components/ui/Button";
import { useAuth } from "@/lib/auth";
import { useTheme } from "@/lib/theme";
import { cn } from "@/lib/utils";
import { useRealtime, type WsConnectionState } from "@/lib/ws";

const NAV_ITEMS = [
  { to: "/app", label: "Overview", icon: LayoutDashboard, end: true },
  { to: "/app/robots", label: "Robots", icon: Bot, end: false },
  { to: "/app/chat", label: "AI Chat & Voice", icon: MessageSquare, end: false },
  { to: "/app/iot", label: "IoT Devices", icon: Cpu, end: false },
  { to: "/app/smart-home", label: "Smart Home Hub", icon: Home, end: false },
  { to: "/app/reminders", label: "Reminders", icon: BellRing, end: false },
  { to: "/app/study", label: "Study Timer", icon: Timer, end: false },
  { to: "/app/knowledge", label: "Knowledge & Vision", icon: BookOpen, end: false },
  { to: "/app/vision", label: "Computer Vision", icon: ScanFace, end: false },
  { to: "/app/learning", label: "AI Learning", icon: GraduationCap, end: false },
  { to: "/app/digital-twin", label: "3D Digital Twin", icon: Box, end: false },
  { to: "/app/settings", label: "Settings", icon: Settings, end: false },
] as const;

const WS_BADGE_MAP: Record<
  WsConnectionState,
  { label: string; variant: "success" | "warning" | "secondary" }
> = {
  connected: { label: "WS Live", variant: "success" },
  connecting: { label: "WS Connecting", variant: "warning" },
  reconnecting: { label: "WS Reconnecting", variant: "warning" },
  disconnected: { label: "WS Offline", variant: "secondary" },
};

export function AppLayout() {
  const { user, logout } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const { status: wsStatus } = useRealtime();
  const navigate = useNavigate();
  const [mobileNavOpen, setMobileNavOpen] = useState(false);

  const wsBadge = WS_BADGE_MAP[wsStatus];

  async function handleLogout() {
    await logout();
    navigate("/login", { replace: true });
  }

  return (
    <div className="flex min-h-screen bg-background text-foreground">
      {/* Desktop Sidebar */}
      <aside className="hidden w-64 shrink-0 flex-col border-r border-border bg-card lg:flex">
        <div className="flex h-16 items-center gap-2.5 border-b border-border px-5">
          <Link to="/app" className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary text-primary-foreground">
              <Sparkles className="h-4 w-4" />
            </div>
            <div>
              <p className="text-sm font-semibold leading-none tracking-tight">
                NOVA Studio
              </p>
              <p className="mt-1 text-[11px] text-muted-foreground">
                AIoT Control Plane
              </p>
            </div>
          </Link>
        </div>

        <nav
          aria-label="Primary"
          className="flex-1 space-y-1 px-3 py-4"
        >
          {NAV_ITEMS.map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              className={({ isActive }) =>
                cn(
                  "flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors",
                  isActive
                    ? "bg-primary/12 text-primary"
                    : "text-muted-foreground hover:bg-muted hover:text-foreground"
                )
              }
            >
              <Icon className="h-4 w-4 shrink-0" />
              <span>{label}</span>
            </NavLink>
          ))}

          <div className="pt-5">
            <p className="px-3 text-[11px] font-medium uppercase tracking-wider text-muted-foreground/80">
              Release Track
            </p>
            <div className="mt-2 space-y-1 px-3 text-xs text-muted-foreground">
              <div className="flex items-center justify-between py-1">
                <span>NOVA Platform</span>
                <Badge variant="success" className="text-[10px]">
                  v1.0 RC
                </Badge>
              </div>
            </div>
          </div>
        </nav>

        <div className="border-t border-border p-3">
          <div className="mb-2.5 rounded-lg bg-muted/60 px-3 py-2">
            <p className="truncate text-xs font-semibold text-foreground">
              {user?.displayName ?? "Operator"}
            </p>
            <p className="truncate text-[11px] text-muted-foreground">
              {user?.email ?? ""}
            </p>
          </div>
          <Button
            variant="ghost"
            size="sm"
            onClick={handleLogout}
            className="w-full justify-start text-muted-foreground hover:text-foreground"
          >
            <LogOut className="h-4 w-4" />
            Sign out
          </Button>
        </div>
      </aside>

      {/* Mobile Drawer */}
      {mobileNavOpen && (
        <div className="fixed inset-0 z-40 flex lg:hidden">
          <div
            className="fixed inset-0 bg-slate-950/50"
            onClick={() => setMobileNavOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-10 flex w-64 flex-col border-r border-border bg-card">
            <div className="flex h-16 items-center justify-between border-b border-border px-4">
              <span className="text-sm font-semibold">NOVA Studio</span>
              <button
                type="button"
                onClick={() => setMobileNavOpen(false)}
                aria-label="Close navigation"
                className="rounded-lg p-1.5 text-muted-foreground hover:bg-muted"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <nav className="flex-1 space-y-1 px-3 py-4">
              {NAV_ITEMS.map(({ to, label, icon: Icon, end }) => (
                <NavLink
                  key={to}
                  to={to}
                  end={end}
                  onClick={() => setMobileNavOpen(false)}
                  className={({ isActive }) =>
                    cn(
                      "flex items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors",
                      isActive
                        ? "bg-primary/12 text-primary"
                        : "text-muted-foreground hover:bg-muted hover:text-foreground"
                    )
                  }
                >
                  <Icon className="h-4 w-4 shrink-0" />
                  <span>{label}</span>
                </NavLink>
              ))}
            </nav>
            <div className="border-t border-border p-3">
              <Button
                variant="ghost"
                size="sm"
                onClick={handleLogout}
                className="w-full justify-start"
              >
                <LogOut className="h-4 w-4" />
                Sign out
              </Button>
            </div>
          </aside>
        </div>
      )}

      {/* Main Content Shell */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-16 items-center justify-between gap-4 border-b border-border bg-card/85 px-4 backdrop-blur sm:px-6">
          <div className="flex items-center gap-3">
            <Button
              variant="ghost"
              size="icon"
              className="lg:hidden"
              onClick={() => setMobileNavOpen(true)}
              aria-label="Open navigation"
            >
              <Menu className="h-5 w-5" />
            </Button>
            <Badge variant={wsBadge.variant} data-testid="ws-status-badge">
              <Radio className="h-3 w-3" />
              {wsBadge.label}
            </Badge>
          </div>

          <div className="flex items-center gap-2">
            <Button
              variant="ghost"
              size="icon"
              onClick={toggleTheme}
              aria-label={
                theme === "dark" ? "Switch to light mode" : "Switch to dark mode"
              }
            >
              {theme === "dark" ? (
                <Sun className="h-4 w-4" />
              ) : (
                <Moon className="h-4 w-4" />
              )}
            </Button>
            <Button
              variant="outline"
              size="sm"
              onClick={handleLogout}
              className="hidden sm:inline-flex"
            >
              <LogOut className="h-3.5 w-3.5" />
              Sign out
            </Button>
          </div>
        </header>

        <main className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 sm:px-6 lg:px-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
