import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { AppLayout } from "@/components/AppLayout";
import { ToastProvider } from "@/components/ui/Toaster";
import { AuthProvider, RequireAuth } from "@/lib/auth";
import { ThemeProvider } from "@/lib/theme";
import { RealtimeProvider } from "@/lib/ws";
import { ChatPage } from "@/pages/ChatPage";
import { DashboardPage } from "@/pages/DashboardPage";
import { lazy, Suspense } from "react";
import { IotPage } from "@/pages/IotPage";
import { KnowledgePage } from "@/pages/KnowledgePage";
import { LandingPage } from "@/pages/LandingPage";
import { LearningHubPage } from "@/pages/LearningHubPage";
import { LoginPage } from "@/pages/LoginPage";
import { RegisterPage } from "@/pages/RegisterPage";
import { RemindersPage } from "@/pages/RemindersPage";
import { RobotsPage } from "@/pages/RobotsPage";
import { SettingsPage } from "@/pages/SettingsPage";
import { SmartHubPage } from "@/pages/SmartHubPage";
import { StudyPage } from "@/pages/StudyPage";
import { VisionPage } from "@/pages/VisionPage";

const DigitalTwinPage = lazy(async () => ({ default: (await import("@/pages/DigitalTwinPage")).DigitalTwinPage }));

export function createAppQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: 1,
        refetchOnWindowFocus: false,
      },
    },
  });
}

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<LandingPage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />
      <Route
        path="/app"
        element={
          <RequireAuth>
            <RealtimeProvider>
              <AppLayout />
            </RealtimeProvider>
          </RequireAuth>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route path="robots" element={<RobotsPage />} />
        <Route path="chat" element={<ChatPage />} />
        <Route path="iot" element={<IotPage />} />
        <Route path="smart-home" element={<SmartHubPage />} />
        <Route path="automations" element={<SmartHubPage />} />
        <Route path="reminders" element={<RemindersPage />} />
        <Route path="study" element={<StudyPage />} />
        <Route path="knowledge" element={<KnowledgePage />} />
        <Route path="vision" element={<VisionPage />} />
        <Route path="learning" element={<LearningHubPage />} />
        <Route path="digital-twin" element={<Suspense fallback={<p role="status">Loading Digital Twin...</p>}><DigitalTwinPage /></Suspense>} />
        <Route path="settings" element={<SettingsPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

const defaultQueryClient = createAppQueryClient();

export function App() {
  return (
    <ThemeProvider>
      <QueryClientProvider client={defaultQueryClient}>
        <ToastProvider>
          <AuthProvider>
            <BrowserRouter
              future={{
                v7_startTransition: true,
                v7_relativeSplatPath: true,
              }}
            >
              <AppRoutes />
            </BrowserRouter>
          </AuthProvider>
        </ToastProvider>
      </QueryClientProvider>
    </ThemeProvider>
  );
}

export default App;
