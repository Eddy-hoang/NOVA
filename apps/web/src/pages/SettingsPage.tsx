import { useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  LogOut,
  Moon,
  RefreshCw,
  Shield,
  Sun,
  Trash2,
  User,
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
import { ProblemAlert } from "@/components/ui/ProblemAlert";
import { useToast } from "@/components/ui/Toaster";
import { useAuth } from "@/lib/auth";
import { useTheme } from "@/lib/theme";

export function SettingsPage() {
  const {
    user,
    tokenExpiresInSeconds,
    refreshProfile,
    logout,
    clearLocalSession,
  } = useAuth();
  const { theme, setTheme } = useTheme();
  const { pushToast } = useToast();
  const navigate = useNavigate();

  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<unknown>(null);

  async function handleRefreshProfile() {
    setRefreshing(true);
    setError(null);
    try {
      await refreshProfile();
      pushToast({
        title: "Profile synchronized",
        description: "Fetched latest metadata from GET /api/v1/users/me.",
        tone: "success",
      });
    } catch (err) {
      setError(err);
    } finally {
      setRefreshing(false);
    }
  }

  async function handleSignOut() {
    await logout();
    navigate("/login", { replace: true });
  }

  function handleClearLocalTokens() {
    clearLocalSession();
    navigate("/login", { replace: true });
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Settings</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Inspect your tenant identity, switch visual theme, and manage session
          token security.
        </p>
      </div>

      {error ? <ProblemAlert error={error} /> : null}

      <div className="grid gap-6 lg:grid-cols-2">
        {/* User Profile Card */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between">
            <div>
              <CardTitle className="flex items-center gap-2">
                <User className="h-4 w-4 text-primary" />
                Account &amp; Tenant Profile
              </CardTitle>
              <CardDescription>
                Authoritative record from{" "}
                <code className="font-mono">GET /api/v1/users/me</code>
              </CardDescription>
            </div>
            <Button
              variant="outline"
              size="sm"
              onClick={() => void handleRefreshProfile()}
              disabled={refreshing}
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Sync
            </Button>
          </CardHeader>
          <CardContent className="space-y-3 text-sm">
            <div className="grid grid-cols-3 gap-2 border-b border-border py-2">
              <span className="text-muted-foreground">Display Name</span>
              <span className="col-span-2 font-medium">
                {user?.displayName ?? "—"}
              </span>
            </div>
            <div className="grid grid-cols-3 gap-2 border-b border-border py-2">
              <span className="text-muted-foreground">Email</span>
              <span className="col-span-2 font-medium">
                {user?.email ?? "—"}
              </span>
            </div>
            <div className="grid grid-cols-3 gap-2 border-b border-border py-2">
              <span className="text-muted-foreground">User ID</span>
              <code className="col-span-2 truncate font-mono text-xs">
                {user?.id ?? "—"}
              </code>
            </div>
            <div className="grid grid-cols-3 gap-2 border-b border-border py-2">
              <span className="text-muted-foreground">Tenant ID</span>
              <code className="col-span-2 truncate font-mono text-xs">
                {user?.tenantId ?? "—"}
              </code>
            </div>
            <div className="grid grid-cols-3 items-center gap-2 py-2">
              <span className="text-muted-foreground">Roles</span>
              <div className="col-span-2 flex flex-wrap gap-1.5">
                {(user?.roles ?? []).map((role) => (
                  <Badge key={role} variant="secondary" className="font-mono">
                    {role}
                  </Badge>
                ))}
              </div>
            </div>
          </CardContent>
        </Card>

        {/* Appearance & Security */}
        <div className="space-y-6">
          <Card>
            <CardHeader>
              <CardTitle>Appearance</CardTitle>
              <CardDescription>
                Choose between light and dark NOVA Studio palettes.
              </CardDescription>
            </CardHeader>
            <CardContent className="flex gap-3">
              <Button
                variant={theme === "light" ? "default" : "outline"}
                onClick={() => setTheme("light")}
                className="flex-1"
              >
                <Sun className="h-4 w-4" />
                Light Mode
              </Button>
              <Button
                variant={theme === "dark" ? "default" : "outline"}
                onClick={() => setTheme("dark")}
                className="flex-1"
              >
                <Moon className="h-4 w-4" />
                Dark Mode
              </Button>
            </CardContent>
          </Card>

          <Card>
            <CardHeader>
              <CardTitle className="flex items-center gap-2">
                <Shield className="h-4 w-4 text-emerald-600 dark:text-emerald-400" />
                Token &amp; Privacy Controls
              </CardTitle>
              <CardDescription>
                Stateless Bearer JWT security model for NOVA Studio SPA
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-4 text-xs text-muted-foreground">
              <ul className="list-disc space-y-1.5 pl-4">
                <li>
                  <strong className="text-foreground">Access Token:</strong>{" "}
                  Stored strictly in React memory (never persisted to{" "}
                  <code className="font-mono">localStorage</code>).
                  {tokenExpiresInSeconds
                    ? ` Current TTL: ${tokenExpiresInSeconds}s.`
                    : ""}
                </li>
                <li>
                  <strong className="text-foreground">Refresh Token:</strong>{" "}
                  Scoped to <code className="font-mono">sessionStorage</code>{" "}
                  for tab-level SPA reload with automatic rotation and reuse
                  detection on the Java backend.
                </li>
                <li>
                  <strong className="text-foreground">Voice Audio:</strong>{" "}
                  Push-to-Talk microphone capture is strictly user-initiated;
                  microphone tracks are stopped immediately upon release.
                </li>
              </ul>

              <div className="flex flex-wrap gap-2 pt-2">
                <Button variant="destructive" size="sm" onClick={handleSignOut}>
                  <LogOut className="h-4 w-4" />
                  Revoke &amp; Sign Out
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  onClick={handleClearLocalTokens}
                >
                  <Trash2 className="h-4 w-4" />
                  Clear Local Session
                </Button>
              </div>
            </CardContent>
          </Card>
        </div>
      </div>
    </div>
  );
}
