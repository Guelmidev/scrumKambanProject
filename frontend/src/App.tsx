import { lazy, Suspense } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { ThemeProvider } from './hooks/useTheme';
import { I18nProvider, useI18n } from './i18n/I18nContext';
import { ToastProvider } from './components/ToastProvider';
import { AuthProvider } from './context/AuthContext';
import { WorkspaceProvider } from './context/WorkspaceContext';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AppShell } from './components/AppShell';
import { LoginPage } from './pages/LoginPage';
import { RegisterPage } from './pages/RegisterPage';
import { AuthCallbackPage } from './pages/AuthCallbackPage';

const HomePage = lazy(() => import('./pages/HomePage').then((m) => ({ default: m.HomePage })));
const BoardPage = lazy(() => import('./pages/BoardPage').then((m) => ({ default: m.BoardPage })));
const BacklogPage = lazy(() => import('./pages/BacklogPage').then((m) => ({ default: m.BacklogPage })));
const SprintsPage = lazy(() => import('./pages/SprintsPage').then((m) => ({ default: m.SprintsPage })));
const CalendarPage = lazy(() => import('./pages/CalendarPage').then((m) => ({ default: m.CalendarPage })));
const MetricsPage = lazy(() => import('./pages/MetricsPage').then((m) => ({ default: m.MetricsPage })));
const ChatPage = lazy(() => import('./pages/ChatPage').then((m) => ({ default: m.ChatPage })));
const ProjectsPage = lazy(() => import('./pages/ProjectsPage').then((m) => ({ default: m.ProjectsPage })));
const TeamPage = lazy(() => import('./pages/TeamPage').then((m) => ({ default: m.TeamPage })));
const SettingsPage = lazy(() => import('./pages/SettingsPage').then((m) => ({ default: m.SettingsPage })));
const MyWorkPage = lazy(() => import('./pages/MyWorkPage').then((m) => ({ default: m.MyWorkPage })));
const ActivityPage = lazy(() => import('./pages/ActivityPage').then((m) => ({ default: m.ActivityPage })));

function PageFallback() {
  const { t } = useI18n();
  return (
    <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
      <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
      {t('common.loadingView')}
    </div>
  );
}

export function App() {
  return (
    <BrowserRouter>
      <I18nProvider>
        <ThemeProvider>
          <ToastProvider>
          <AuthProvider>
            <WorkspaceProvider>
              <Suspense fallback={<PageFallback />}>
                <Routes>
                  <Route path="/login" element={<LoginPage />} />
                  <Route path="/register" element={<RegisterPage />} />
                  <Route path="/auth/callback" element={<AuthCallbackPage />} />

                  <Route element={<ProtectedRoute />}>
                    <Route element={<AppShell />}>
                      <Route path="/" element={<HomePage />} />
                      <Route path="/my-work" element={<MyWorkPage />} />
                      <Route path="/board" element={<BoardPage />} />
                      <Route path="/calendar" element={<CalendarPage />} />
                      <Route path="/backlog" element={<BacklogPage />} />
                      <Route path="/sprints" element={<SprintsPage />} />
                      <Route path="/metrics" element={<MetricsPage />} />
                      <Route path="/chat" element={<ChatPage />} />
                      <Route path="/projects" element={<ProjectsPage />} />
                      <Route path="/team" element={<TeamPage />} />
                      <Route path="/teams" element={<Navigate to="/team" replace />} />
                      <Route path="/activity" element={<ActivityPage />} />
                      <Route path="/settings" element={<SettingsPage />} />

                      <Route path="/projects/:projectId/board" element={<BoardPage />} />
                      <Route path="/projects/:projectId/calendar" element={<CalendarPage />} />
                      <Route path="/projects/:projectId/backlog" element={<BacklogPage />} />
                      <Route path="/projects/:projectId/sprints" element={<SprintsPage />} />
                      <Route path="/projects/:projectId/metrics" element={<MetricsPage />} />
                      <Route path="/projects/:projectId/chat" element={<ChatPage />} />
                      <Route path="/projects/:projectId/team" element={<TeamPage />} />
                      <Route path="/projects/:projectId/activity" element={<ActivityPage />} />
                      <Route path="/projects/:projectId/settings" element={<SettingsPage />} />
                    </Route>
                  </Route>

                  <Route path="*" element={<Navigate to="/" replace />} />
                </Routes>
              </Suspense>
            </WorkspaceProvider>
          </AuthProvider>
          </ToastProvider>
        </ThemeProvider>
      </I18nProvider>
    </BrowserRouter>
  );
}

export default App;
