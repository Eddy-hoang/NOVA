import { useEffect, useState } from "react";
import { Link, useLocation, useSearchParams } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import {
  ArrowUpRight,
  Cpu,
  Home,
  Layers,
  RefreshCw,
  Workflow,
} from "lucide-react";
import { automationsApi, roomsApi, scenesApi } from "@/api/smartHubApi";
import { RoomsPanel } from "@/components/smarthub/RoomsPanel";
import { ScenesPanel } from "@/components/smarthub/ScenesPanel";
import { AutomationsPanel } from "@/components/smarthub/AutomationsPanel";
import { Button } from "@/components/ui/Button";
import { Card, CardContent } from "@/components/ui/Card";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/Tabs";
import { devicesApi } from "@/lib/api";

type SmartHubTab = "rooms" | "scenes" | "automations";

function resolveTab(raw: string | null, pathname: string): SmartHubTab {
  if (raw === "rooms" || raw === "scenes" || raw === "automations") {
    return raw;
  }
  if (pathname.endsWith("/automations")) {
    return "automations";
  }
  return "rooms";
}

export function SmartHubPage() {
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<SmartHubTab>(() =>
    resolveTab(searchParams.get("tab"), location.pathname),
  );

  useEffect(() => {
    const next = resolveTab(searchParams.get("tab"), location.pathname);
    setTab(next);
  }, [location.pathname, searchParams]);

  const roomsQuery = useQuery({ queryKey: ["rooms"], queryFn: roomsApi.list });
  const devicesQuery = useQuery({
    queryKey: ["devices", 0, 50],
    queryFn: () => devicesApi.list(0, 50),
  });
  const scenesQuery = useQuery({ queryKey: ["scenes"], queryFn: scenesApi.list });
  const automationsQuery = useQuery({
    queryKey: ["automations"],
    queryFn: automationsApi.list,
  });

  const rooms = roomsQuery.data?.items ?? [];
  const devices = devicesQuery.data?.items ?? [];
  const scenes = scenesQuery.data?.items ?? [];
  const rules = automationsQuery.data?.items ?? [];

  const onlineDevices = devices.filter(
    (d) => d.connectivityStatus === "ONLINE",
  ).length;
  const offlineDevices = devices.length - onlineDevices;
  const enabledRules = rules.filter((r) => r.enabled).length;

  const isRefreshing =
    roomsQuery.isFetching ||
    devicesQuery.isFetching ||
    scenesQuery.isFetching ||
    automationsQuery.isFetching;

  function handleTabChange(nextTab: string) {
    const resolved = resolveTab(nextTab, location.pathname);
    setTab(resolved);
    setSearchParams({ tab: resolved }, { replace: true });
  }

  function handleRefreshAll() {
    void queryClient.invalidateQueries({ queryKey: ["rooms"] });
    void queryClient.invalidateQueries({ queryKey: ["devices"] });
    void queryClient.invalidateQueries({ queryKey: ["scenes"] });
    void queryClient.invalidateQueries({ queryKey: ["automations"] });
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight">Smart Home Hub</h1>
          <p className="text-sm text-muted-foreground">
            Organize rooms, assign IoT devices, run multi-device scenes, and manage automation rules.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Link
            to="/app/iot"
            className="inline-flex items-center gap-1 rounded-md border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground transition-colors hover:bg-muted"
          >
            IoT Devices
            <ArrowUpRight className="h-3.5 w-3.5 text-muted-foreground" />
          </Link>
          <Link
            to="/app/reminders"
            className="inline-flex items-center gap-1 rounded-md border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground transition-colors hover:bg-muted"
          >
            Reminders
            <ArrowUpRight className="h-3.5 w-3.5 text-muted-foreground" />
          </Link>
          <Link
            to="/app/study"
            className="inline-flex items-center gap-1 rounded-md border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground transition-colors hover:bg-muted"
          >
            Study Timer
            <ArrowUpRight className="h-3.5 w-3.5 text-muted-foreground" />
          </Link>
          <Button
            size="sm"
            variant="outline"
            onClick={handleRefreshAll}
            disabled={isRefreshing}
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${isRefreshing ? "animate-spin" : ""}`}
            />
            Refresh
          </Button>
        </div>
      </div>

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Card>
          <CardContent className="flex items-center justify-between p-4">
            <div>
              <p className="text-xs font-medium text-muted-foreground">Rooms</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {rooms.length}
              </p>
              <p className="text-xs text-muted-foreground">
                Configured spaces
              </p>
            </div>
            <Home className="h-5 w-5 text-muted-foreground" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center justify-between p-4">
            <div>
              <p className="text-xs font-medium text-muted-foreground">
                IoT Devices
              </p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {devices.length}
              </p>
              <p className="text-xs text-muted-foreground">
                {onlineDevices} online · {offlineDevices} offline
              </p>
            </div>
            <Cpu className="h-5 w-5 text-muted-foreground" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center justify-between p-4">
            <div>
              <p className="text-xs font-medium text-muted-foreground">Scenes</p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {scenes.length}
              </p>
              <p className="text-xs text-muted-foreground">
                Multi-device presets
              </p>
            </div>
            <Layers className="h-5 w-5 text-muted-foreground" />
          </CardContent>
        </Card>
        <Card>
          <CardContent className="flex items-center justify-between p-4">
            <div>
              <p className="text-xs font-medium text-muted-foreground">
                Automations
              </p>
              <p className="mt-1 text-2xl font-semibold tabular-nums">
                {rules.length}
              </p>
              <p className="text-xs text-muted-foreground">
                {enabledRules} enabled · {rules.length - enabledRules} paused
              </p>
            </div>
            <Workflow className="h-5 w-5 text-muted-foreground" />
          </CardContent>
        </Card>
      </div>

      <Tabs value={tab} onValueChange={handleTabChange}>
        <TabsList>
          <TabsTrigger value="rooms">Rooms ({rooms.length})</TabsTrigger>
          <TabsTrigger value="scenes">Scenes ({scenes.length})</TabsTrigger>
          <TabsTrigger value="automations">
            Automations ({rules.length})
          </TabsTrigger>
        </TabsList>

        <TabsContent value="rooms">
          <RoomsPanel />
        </TabsContent>
        <TabsContent value="scenes">
          <ScenesPanel />
        </TabsContent>
        <TabsContent value="automations">
          <AutomationsPanel />
        </TabsContent>
      </Tabs>
    </div>
  );
}
