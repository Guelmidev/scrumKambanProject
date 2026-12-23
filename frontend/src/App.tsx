import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { ThemeProvider } from './hooks/useTheme';
import { ToastProvider } from './components/ToastProvider';
import { AuthProvider } from './context/AuthContext';
import { WorkspaceProvider } from './context/WorkspaceContext';
import { ProtectedRoute } from './components/ProtectedRoute';
import { AppShell } from './components/AppShell';
import { LoginPage } from './pages/LoginPage';
import { RegisterPage } from './pages/RegisterPage';
import { AuthCallbackPage } from './pages/AuthCallbackPage';
import { HomePage } from './pages/HomePage';
import { BoardPage } from './pages/BoardPage';
import { BacklogPage } from './pages/BacklogPage';
import { SprintsPage } from './pages/SprintsPage';
import { CalendarPage } from './pages/CalendarPage';
import { MetricsPage } from './pages/MetricsPage';
import { ChatPage } from './pages/ChatPage';
import { ProjectsPage } from './pages/ProjectsPage';
import { TeamPage } from './pages/TeamPage';
import { SettingsPage } from './pages/SettingsPage';

export function App() {
  return (
    <BrowserRouter>
      <ThemeProvider>
        <ToastProvider>
          <AuthProvider>
            <WorkspaceProvider>
              <Routes>
                <Route path="/login" element={<LoginPage />} />
                <Route path="/register" element={<RegisterPage />} />
                <Route path="/auth/callback" element={<AuthCallbackPage />} />

                <Route element={<ProtectedRoute />}>
                  <Route element={<AppShell />}>
                    <Route path="/" element={<HomePage />} />
                    <Route path="/board" element={<BoardPage />} />
                    <Route path="/calendar" element={<CalendarPage />} />
                    <Route path="/backlog" element={<BacklogPage />} />
                    <Route path="/sprints" element={<SprintsPage />} />
                    <Route path="/metrics" element={<MetricsPage />} />
                    <Route path="/chat" element={<ChatPage />} />
                    <Route path="/projects" element={<ProjectsPage />} />
                    <Route path="/team" element={<TeamPage />} />
                    <Route path="/teams" element={<Navigate to="/team" replace />} />
                    <Route path="/settings" element={<SettingsPage />} />

                    <Route path="/projects/:projectId/board" element={<BoardPage />} />
                    <Route path="/projects/:projectId/calendar" element={<CalendarPage />} />
                    <Route path="/projects/:projectId/backlog" element={<BacklogPage />} />
                    <Route path="/projects/:projectId/sprints" element={<SprintsPage />} />
                    <Route path="/projects/:projectId/metrics" element={<MetricsPage />} />
                    <Route path="/projects/:projectId/chat" element={<ChatPage />} />
                    <Route path="/projects/:projectId/team" element={<TeamPage />} />
                    <Route path="/projects/:projectId/settings" element={<SettingsPage />} />
                  </Route>
                </Route>

                <Route path="*" element={<Navigate to="/" replace />} />
              </Routes>
            </WorkspaceProvider>
          </AuthProvider>
        </ToastProvider>
      </ThemeProvider>
    </BrowserRouter>
  );
}

export default App;
