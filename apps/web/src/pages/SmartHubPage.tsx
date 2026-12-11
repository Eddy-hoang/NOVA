import { useState } from "react";
import { DoorOpen, Clapperboard, Workflow } from "lucide-react";
import { AutomationsPanel } from "@/components/smarthub/AutomationsPanel";
import { RoomsPanel } from "@/components/smarthub/RoomsPanel";
import { ScenesPanel } from "@/components/smarthub/ScenesPanel";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/Tabs";

export function SmartHubPage() {
  const [tab, setTab] = useState("rooms");
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold tracking-tight">Smart Home Hub</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Organise rooms, trigger multi-device scenes and manage guarded
          automation rules.
        </p>
      </div>
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList>
          <TabsTrigger value="rooms">
            <span className="inline-flex items-center gap-1.5">
              <DoorOpen className="h-3.5 w-3.5" />
              Rooms &amp; Devices
            </span>
          </TabsTrigger>
          <TabsTrigger value="scenes">
            <span className="inline-flex items-center gap-1.5">
              <Clapperboard className="h-3.5 w-3.5" />
              Scenes
            </span>
          </TabsTrigger>
          <TabsTrigger value="automations">
            <span className="inline-flex items-center gap-1.5">
              <Workflow className="h-3.5 w-3.5" />
              Automations
            </span>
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
