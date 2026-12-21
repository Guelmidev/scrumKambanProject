import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, Outlet, useNavigate, useParams } from 'react-router-dom';
import {
  ChevronDown,
  FolderPlus,
  KeyRound,
  LayoutGrid,
  Loader2,
  LogOut,
  Moon,
  Search,
  Sun,
  UserPlus,
  X,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useTheme } from '../hooks/useTheme';
import { useToast } from './ToastProvider';
import { CreateTeamProjectModal } from './CreateTeamProjectModal';
import { NotificationBell } from './NotificationBell';
import { getInitials, METHODOLOGY_LABELS, ROLE_LABELS } from '../utils/methodology';

export function AppShell() {
  const { user, logout, updateProfile } = useAuth();
  const {
    teams,
    selectedTeam,
    selectedProject,
    selectedTeamId,
    selectedProjectId,
    selectTeam,
    selectProject,
    searchQuery,
    setSearchQuery,
    openModal,
  } = useWorkspace();
  const { isDark, toggleTheme } = useTheme();
  const { showSuccess, showError } = useToast();
  const navigate = useNavigate();
  const { projectId: routeProjectId } = useParams();

  useEffect(() => {
    if (routeProjectId && routeProjectId !== selectedProjectId) {
      selectProject(routeProjectId);
    }
  }, [routeProjectId, selectedProjectId, selectProject]);

  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [githubInput, setGithubInput] = useState(user?.githubUsername ?? '');
  const [savingGithub, setSavingGithub] = useState(false);

  const switcherRef = useRef<HTMLDivElement>(null);
  const profileRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setGithubInput(user?.githubUsername ?? '');
  }, [user?.githubUsername]);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      const target = event.target as Node;
      if (switcherRef.current && !switcherRef.current.contains(target)) {
        setSwitcherOpen(false);
      }
      if (profileRef.current && !profileRef.current.contains(target)) {
        setProfileOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const handleSaveGithub = async (e: FormEvent) => {
    e.preventDefault();
    setSavingGithub(true);
    try {
      await updateProfile({ githubUsername: githubInput.trim() });
      showSuccess('Usuario de GitHub actualizado.');
    } catch (err) {
      showError(err, 'No se pudo actualizar el usuario de GitHub.');
    } finally {
      setSavingGithub(false);
    }
  };

  return (
    <div className="min-h-screen bg-app text-text-primary flex flex-col">
      <header className="sticky top-0 z-30 h-14 border-b border-border-subtle bg-surface px-4 flex items-center gap-3">
        {/* 1. Botón cuadrícula 9 puntos (Home /) */}
        <Link
          to="/"
          aria-label="Ir al inicio (App Switcher)"
          title="Inicio"
          className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-accent"
        >
          <LayoutGrid className="h-5 w-5" />
        </Link>

        {/* 2. Selector de equipo / proyecto */}
        <div ref={switcherRef} className="relative shrink-0">
          <button
            type="button"
            onClick={() => setSwitcherOpen((prev) => !prev)}
            className="inline-flex h-9 max-w-[230px] items-center gap-2 rounded-md border border-border-subtle bg-app px-3 text-sm transition-colors hover:border-text-secondary cursor-pointer"
          >
            <div className="min-w-0 truncate text-left">
              {selectedProject ? (
                <span className="flex items-center gap-1.5 truncate">
                  <span className="font-medium text-text-primary truncate">
                    {selectedProject.name}
                  </span>
                  <span className="hidden rounded border border-border-subtle bg-surface px-1.5 py-0.5 text-[10px] font-medium text-text-secondary sm:inline">
                    {METHODOLOGY_LABELS[selectedProject.methodology]}
                  </span>
                </span>
              ) : selectedTeam ? (
                <span className="font-medium text-text-primary truncate">{selectedTeam.name}</span>
              ) : (
                <span className="text-text-secondary">Sin proyecto</span>
              )}
            </div>
            <ChevronDown className="h-3.5 w-3.5 shrink-0 text-text-secondary" />
          </button>

          {switcherOpen && (
            <div className="absolute left-0 mt-1.5 w-72 rounded-lg border border-border-subtle bg-surface p-2">
              {teams.length === 0 ? (
                <p className="px-2 py-2 text-xs text-text-secondary">
                  Aún no perteneces a ningún equipo.
                </p>
              ) : (
                <div className="max-h-72 space-y-2 overflow-y-auto">
                  {teams.map((team) => (
                    <div key={team.id} className="space-y-0.5">
                      <button
                        type="button"
                        onClick={() => {
                          selectTeam(team.id);
                          if (team.projects.length === 0) {
                            setSwitcherOpen(false);
                          }
                        }}
                        className={`flex w-full items-center justify-between rounded-md px-2 py-1 text-left text-xs font-semibold cursor-pointer ${
                          team.id === selectedTeamId
                            ? 'text-accent'
                            : 'text-text-secondary hover:text-text-primary'
                        }`}
                      >
                        <span className="truncate">{team.name}</span>
                        <span className="text-[10px] font-normal">
                          {ROLE_LABELS[team.myRole]}
                        </span>
                      </button>

                      {team.projects.length === 0 ? (
                        <div className="px-2 py-1 text-[11px] text-text-secondary">
                          Sin proyectos en este equipo.
                        </div>
                      ) : (
                        team.projects.map((proj) => {
                          const isActive = proj.id === selectedProjectId;
                          return (
                            <button
                              key={proj.id}
                              type="button"
                              onClick={() => {
                                selectProject(proj.id);
                                setSwitcherOpen(false);
                              }}
                              className={`flex w-full items-center justify-between rounded-md px-2.5 py-1.5 text-left text-sm transition-colors cursor-pointer ${
                                isActive
                                  ? 'bg-accent/10 font-medium text-accent'
                                  : 'text-text-primary hover:bg-app'
                              }`}
                            >
                              <span className="truncate">{proj.name}</span>
                              <span className="ml-2 shrink-0 text-[10px] text-text-secondary">
                                {proj.projectKey} · {METHODOLOGY_LABELS[proj.methodology]}
                              </span>
                            </button>
                          );
                        })
                      )}
                    </div>
                  ))}
                </div>
              )}

              <div className="mt-2 border-t border-border-subtle pt-2 space-y-1">
                <button
                  type="button"
                  onClick={() => {
                    setSwitcherOpen(false);
                    openModal('team');
                  }}
                  className="flex w-full items-center gap-2 rounded-md px-2.5 py-1.5 text-left text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                >
                  <UserPlus className="h-3.5 w-3.5 text-text-secondary" />
                  Nuevo equipo
                </button>
                <button
                  type="button"
                  disabled={teams.length === 0}
                  onClick={() => {
                    setSwitcherOpen(false);
                    openModal('project');
                  }}
                  className="flex w-full items-center gap-2 rounded-md px-2.5 py-1.5 text-left text-xs font-medium text-text-primary hover:bg-app disabled:opacity-40 cursor-pointer"
                >
                  <FolderPlus className="h-3.5 w-3.5 text-text-secondary" />
                  Nuevo proyecto
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setSwitcherOpen(false);
                    openModal('join');
                  }}
                  className="flex w-full items-center gap-2 rounded-md px-2.5 py-1.5 text-left text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                >
                  <KeyRound className="h-3.5 w-3.5 text-text-secondary" />
                  Unirse con código
                </button>
              </div>
            </div>
          )}
        </div>

        {/* 3. Barra de búsqueda directa y visible (sin Ctrl+K) */}
        <div className="relative hidden flex-1 max-w-md md:block">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-text-secondary" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && selectedProject) {
                navigate('/board');
              }
            }}
            placeholder="Buscar tareas por título o clave…"
            aria-label="Buscar tareas"
            className="h-9 w-full rounded-md border border-border-subtle bg-app pl-8 pr-8 text-sm text-text-primary outline-none transition-colors focus:border-accent"
          />
          {searchQuery && (
            <button
              type="button"
              onClick={() => setSearchQuery('')}
              aria-label="Limpiar búsqueda"
              className="absolute right-2 top-1/2 -translate-y-1/2 text-text-secondary hover:text-text-primary cursor-pointer"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        <div className="ml-auto flex items-center gap-2">
          {/* 4. Campanita de notificaciones */}
          <NotificationBell />

          {/* 5. Botón sol / luna (tema) */}
          <button
            type="button"
            onClick={() => toggleTheme(Boolean(user))}
            aria-label={isDark ? 'Cambiar a tema claro' : 'Cambiar a tema oscuro'}
            title={isDark ? 'Cambiar a tema claro' : 'Cambiar a tema oscuro'}
            className="inline-flex h-9 w-9 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary transition-colors hover:text-text-primary cursor-pointer"
          >
            {isDark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </button>

          {/* 6. Menú de perfil */}
          <div ref={profileRef} className="relative">
            <button
              type="button"
              onClick={() => setProfileOpen((prev) => !prev)}
              aria-label="Menú de perfil"
              className="inline-flex h-9 items-center gap-2 rounded-md border border-border-subtle bg-surface px-2 text-sm transition-colors hover:border-text-secondary cursor-pointer"
            >
              <span className="flex h-6 w-6 items-center justify-center rounded-full bg-accent text-[11px] font-semibold text-white">
                {getInitials(user?.name)}
              </span>
              <span className="hidden max-w-[120px] truncate text-xs font-medium text-text-primary sm:inline">
                {user?.name}
              </span>
            </button>

            {profileOpen && user && (
              <div className="absolute right-0 mt-1.5 w-72 rounded-lg border border-border-subtle bg-surface p-4">
                <div className="border-b border-border-subtle pb-3">
                  <p className="truncate text-sm font-semibold text-text-primary">{user.name}</p>
                  <p className="truncate text-xs text-text-secondary">{user.email}</p>
                  {selectedTeam && (
                    <span className="mt-2 inline-block rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-secondary">
                      Rol en {selectedTeam.name}: {ROLE_LABELS[selectedTeam.myRole]}
                    </span>
                  )}
                </div>

                <form onSubmit={handleSaveGithub} className="mt-3 space-y-2">
                  <label
                    htmlFor="profile-github"
                    className="block text-xs font-medium text-text-secondary"
                  >
                    Usuario de GitHub
                  </label>
                  <div className="flex gap-2">
                    <input
                      id="profile-github"
                      type="text"
                      value={githubInput}
                      onChange={(e) => setGithubInput(e.target.value)}
                      placeholder="ej. ana-dev"
                      className="min-w-0 flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                    />
                    <button
                      type="submit"
                      disabled={savingGithub}
                      className="inline-flex shrink-0 items-center justify-center rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                    >
                      {savingGithub ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : 'Guardar'}
                    </button>
                  </div>
                </form>

                <button
                  type="button"
                  onClick={() => {
                    setProfileOpen(false);
                    void logout();
                  }}
                  className="mt-4 flex w-full items-center gap-2 rounded-md border border-border-subtle px-3 py-2 text-xs font-medium text-text-primary transition-colors hover:bg-app cursor-pointer"
                >
                  <LogOut className="h-3.5 w-3.5 text-text-secondary" />
                  Cerrar sesión
                </button>
              </div>
            )}
          </div>
        </div>
      </header>

      <main className="flex-1 flex flex-col">
        <Outlet />
      </main>

      <CreateTeamProjectModal />
    </div>
  );
}
