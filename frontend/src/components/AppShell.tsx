import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate, useParams } from 'react-router-dom';
import {
  BarChart3,
  CalendarDays,
  ChevronDown,
  FolderKanban,
  FolderPlus,
  Inbox,
  Kanban,
  KeyRound,
  LayoutGrid,
  ListTodo,
  Loader2,
  LogOut,
  MessageCircle,
  Moon,
  Repeat,
  Search,
  Settings,
  Sun,
  UserPlus,
  Users,
  X,
} from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useTheme } from '../hooks/useTheme';
import { useI18n } from '../i18n/I18nContext';
import { useRealtime } from '../hooks/useRealtime';
import { chatApi } from '../api/endpoints';
import { useToast } from './ToastProvider';
import { CreateTeamProjectModal } from './CreateTeamProjectModal';
import { NotificationBell } from './NotificationBell';
import { LanguageSelector } from './LanguageSelector';
import { Avatar } from './Avatar';
import { getRoleLabel, getVisibleModules, METHODOLOGY_LABELS, type AppModuleKey } from '../utils/methodology';

const MODULE_NAV_META: Record<AppModuleKey, { label: string; to: string; icon: typeof Kanban }> = {
  board: { label: 'Tablero', to: '/board', icon: Kanban },
  calendar: { label: 'Calendario', to: '/calendar', icon: CalendarDays },
  backlog: { label: 'Backlog', to: '/backlog', icon: ListTodo },
  sprints: { label: 'Sprints', to: '/sprints', icon: Repeat },
  metrics: { label: 'Métricas', to: '/metrics', icon: BarChart3 },
  chat: { label: 'Chat', to: '/chat', icon: MessageCircle },
  team: { label: 'Equipo', to: '/team', icon: Users },
  settings: { label: 'Ajustes', to: '/settings', icon: Settings },
};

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
  const { t } = useI18n();
  const { showSuccess, showError } = useToast();
  const navigate = useNavigate();
  const location = useLocation();
  const { projectId: routeProjectId } = useParams();

  const lastSyncedRouteProjectIdRef = useRef<string | null>(null);
  const unreadRefreshTimerRef = useRef<number | null>(null);

  useEffect(() => {
    if (!routeProjectId) {
      lastSyncedRouteProjectIdRef.current = null;
      return;
    }
    if (lastSyncedRouteProjectIdRef.current === routeProjectId) {
      return;
    }
    lastSyncedRouteProjectIdRef.current = routeProjectId;
    if (routeProjectId !== selectedProjectId) {
      selectProject(routeProjectId);
    }
  }, [routeProjectId, selectedProjectId, selectProject]);

  useEffect(() => {
    return () => {
      if (unreadRefreshTimerRef.current !== null) {
        window.clearTimeout(unreadRefreshTimerRef.current);
      }
    };
  }, []);

  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [mobileSearchOpen, setMobileSearchOpen] = useState(false);
  const [githubInput, setGithubInput] = useState(user?.githubUsername ?? '');
  const [savingGithub, setSavingGithub] = useState(false);
  const [chatUnread, setChatUnread] = useState(0);

  const refreshChatUnread = useCallback(() => {
    if (!selectedTeam?.id) {
      setChatUnread(0);
      return;
    }
    chatApi
      .getUnread(selectedTeam.id)
      .then((res) => setChatUnread(res.totalUnread))
      .catch(() => {});
  }, [selectedTeam?.id]);

  useEffect(() => {
    refreshChatUnread();
  }, [refreshChatUnread, location.pathname, location.search]);

  useEffect(() => {
    const handler = () => refreshChatUnread();
    window.addEventListener('ao:chat-unread-changed', handler);
    return () => window.removeEventListener('ao:chat-unread-changed', handler);
  }, [refreshChatUnread]);

  useRealtime({
    enabled: Boolean(selectedTeam?.id || user?.id),
    teamId: selectedTeam?.id ?? null,
    handlers: {
      onChatMessage: (raw) => {
        const msg = raw as { senderId?: string };
        if (msg?.senderId === user?.id) return;
        const onChatRoute = location.pathname === '/chat' || location.pathname.endsWith('/chat');
        if (onChatRoute) {
          if (unreadRefreshTimerRef.current !== null) {
            window.clearTimeout(unreadRefreshTimerRef.current);
          }
          unreadRefreshTimerRef.current = window.setTimeout(() => {
            unreadRefreshTimerRef.current = null;
            refreshChatUnread();
          }, 350);
        } else {
          refreshChatUnread();
        }
      },
      onChatRead: () => {
        refreshChatUnread();
      },
      onNotification: (raw) => {
        window.dispatchEvent(new CustomEvent('ao:notification-new', { detail: raw }));
      },
    },
  });

  const visibleModules = selectedProject ? getVisibleModules(selectedProject.methodology) : [];
  const projectScopedRoutes = ['/board', '/calendar', '/backlog', '/sprints', '/metrics', '/settings'];
  const isProjectRoute =
    Boolean(selectedProject) &&
    (location.pathname.startsWith('/projects/') || projectScopedRoutes.includes(location.pathname));
  const showContextualNav = Boolean(selectedProject) && isProjectRoute;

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
          aria-label={t('shell.goHomeAria')}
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
            <div className="ao-popover absolute left-0 mt-1.5 w-72 rounded-lg border border-border-subtle bg-surface-elevated p-2 ring-1 ring-black/5 dark:ring-white/5">
              {teams.length === 0 ? (
                <p className="px-2 py-2 text-xs text-text-secondary">
                  {t('shell.noTeams')}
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
                          {getRoleLabel(team.myRole)}
                        </span>
                      </button>

                      {team.projects.length === 0 ? (
                        <div className="px-2 py-1 text-[11px] text-text-secondary">
                          {t('shell.noProjects')}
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
                                if (routeProjectId && location.pathname.startsWith(`/projects/${routeProjectId}`)) {
                                  const nextPath = location.pathname.replace(
                                    `/projects/${routeProjectId}`,
                                    `/projects/${proj.id}`
                                  );
                                  const params = new URLSearchParams(location.search);
                                  params.delete('item');
                                  params.delete('assigneeId');
                                  const nextSearch = params.toString();
                                  lastSyncedRouteProjectIdRef.current = proj.id;
                                  navigate(`${nextPath}${nextSearch ? `?${nextSearch}` : ''}`);
                                }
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
                  {t('shell.newTeam')}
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
                  {t('shell.newProject')}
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
                  {t('shell.joinWithCode')}
                </button>
              </div>
            </div>
          )}
        </div>

        {/* Nivel EQUIPO: Proyectos, Equipo y Chat claramente separados del proyecto */}
        {selectedTeam && (
          <div className="hidden items-center gap-1 rounded-md border border-border-subtle bg-app p-0.5 lg:flex shrink-0">
            <NavLink
              to="/my-work"
              className={({ isActive }) =>
                `inline-flex items-center gap-1.5 rounded px-2.5 py-1 text-xs font-medium transition-colors ${
                  isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
                }`
              }
            >
              <Inbox className="h-3.5 w-3.5" />
              {t('nav.myWork')}
            </NavLink>
            <NavLink
              to="/projects"
              className={({ isActive }) =>
                `inline-flex items-center gap-1.5 rounded px-2.5 py-1 text-xs font-medium transition-colors ${
                  isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
                }`
              }
            >
              <FolderKanban className="h-3.5 w-3.5" />
              {t('nav.projects')}
            </NavLink>
            <NavLink
              to="/team"
              className={({ isActive }) =>
                `inline-flex items-center gap-1.5 rounded px-2.5 py-1 text-xs font-medium transition-colors ${
                  isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
                }`
              }
            >
              <Users className="h-3.5 w-3.5" />
              {t('nav.team')}
            </NavLink>
            <NavLink
              to="/chat"
              className={({ isActive }) =>
                `inline-flex items-center gap-1.5 rounded px-2.5 py-1 text-xs font-medium transition-colors ${
                  isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
                }`
              }
            >
              <MessageCircle className="h-3.5 w-3.5" />
              {t('nav.chat')}
              {chatUnread > 0 && (
                <span className="ml-0.5 inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold leading-none text-white tabular-nums">
                  {chatUnread > 99 ? '99+' : chatUnread}
                </span>
              )}
            </NavLink>
          </div>
        )}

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
            placeholder={t('shell.searchPlaceholder')}
            aria-label={t('shell.searchLabel')}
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
          {/* Botón de búsqueda móvil */}
          <button
            type="button"
            onClick={() => setMobileSearchOpen((prev) => !prev)}
            aria-label="Buscar tareas"
            className="inline-flex h-9 w-9 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary transition-colors hover:text-text-primary md:hidden cursor-pointer"
          >
            {mobileSearchOpen ? <X className="h-4 w-4" /> : <Search className="h-4 w-4" />}
          </button>

          {/* Selector de idioma (ES / EN / FR) */}
          <LanguageSelector />

          {/* 4. Campanita de notificaciones */}
          <NotificationBell />

          {/* 5. Botón sol / luna (tema) */}
          <button
            type="button"
            onClick={() => toggleTheme(Boolean(user))}
            aria-label={isDark ? t('theme.toLight') : t('theme.toDark')}
            title={isDark ? t('theme.toLight') : t('theme.toDark')}
            className="inline-flex h-9 w-9 items-center justify-center rounded-md border border-border-subtle bg-surface text-text-secondary transition-colors hover:text-text-primary cursor-pointer"
          >
            {isDark ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
          </button>

          {/* 6. Menú de perfil */}
          <div ref={profileRef} className="relative">
            <button
              type="button"
              onClick={() => setProfileOpen((prev) => !prev)}
              aria-label={t('shell.profileMenuAria')}
              className="inline-flex h-9 items-center gap-2 rounded-md border border-border-subtle bg-surface px-2 text-sm transition-colors hover:border-text-secondary cursor-pointer"
            >
              <Avatar name={user?.name} src={user?.avatarUrl} size="sm" />
              <span className="hidden max-w-[120px] truncate text-xs font-medium text-text-primary sm:inline">
                {user?.name}
              </span>
            </button>

            {profileOpen && user && (
              <div className="ao-popover absolute right-0 mt-1.5 w-72 rounded-lg border border-border-subtle bg-surface-elevated p-4 ring-1 ring-black/5 dark:ring-white/5">
                <div className="border-b border-border-subtle pb-3">
                  <p className="truncate text-sm font-semibold text-text-primary">{user.name}</p>
                  <p className="truncate text-xs text-text-secondary">{user.email}</p>
                  {selectedTeam && (
                    <span className="mt-2 inline-block rounded border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-secondary">
                      {t('shell.roleInTeam', { team: selectedTeam.name, role: getRoleLabel(selectedTeam.myRole) })}
                    </span>
                  )}
                </div>

                <form onSubmit={handleSaveGithub} className="mt-3 space-y-2">
                  <label
                    htmlFor="profile-github"
                    className="block text-xs font-medium text-text-secondary"
                  >
                    {t('shell.githubUsername')}
                  </label>
                  <div className="flex gap-2">
                    <input
                      id="profile-github"
                      type="text"
                      value={githubInput}
                      onChange={(e) => setGithubInput(e.target.value)}
                      placeholder={t('shell.githubPlaceholder')}
                      className="min-w-0 flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                    />
                    <button
                      type="submit"
                      disabled={savingGithub}
                      className="inline-flex shrink-0 items-center justify-center rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                    >
                      {savingGithub ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : t('common.save')}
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
                  {t('shell.logout')}
                </button>
              </div>
            )}
          </div>
        </div>
      </header>

      {/* Búsqueda desplegable en móvil */}
      {mobileSearchOpen && (
        <div className="border-b border-border-subtle bg-surface px-4 py-2 md:hidden no-print">
          <div className="relative">
            <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-text-secondary" />
            <input
              type="search"
              autoFocus
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Escape') {
                  setMobileSearchOpen(false);
                } else if (e.key === 'Enter' && selectedProject) {
                  setMobileSearchOpen(false);
                  navigate('/board');
                }
              }}
              placeholder="Buscar tareas por título o clave…"
              className="h-9 w-full rounded-md border border-border-subtle bg-app pl-8 pr-8 text-sm text-text-primary outline-none focus:border-accent"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                className="absolute right-2 top-1/2 -translate-y-1/2 text-text-secondary hover:text-text-primary"
                aria-label="Limpiar búsqueda"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            )}
          </div>
        </div>
      )}

      {/* Nivel EQUIPO móvil / tablet (< lg) */}
      {selectedTeam && (
        <nav
          aria-label={t('shell.teamNavLabel')}
          className="no-print flex h-10 items-center gap-1 overflow-x-auto border-b border-border-subtle bg-app/70 px-4 lg:hidden"
        >
          <NavLink
            to="/my-work"
            className={({ isActive }) =>
              `inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${
                isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
              }`
            }
          >
            <Inbox className="h-3.5 w-3.5" />
            {t('nav.myWork')}
          </NavLink>
          <NavLink
            to="/projects"
            className={({ isActive }) =>
              `inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${
                isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
              }`
            }
          >
            <FolderKanban className="h-3.5 w-3.5" />
            {t('nav.projects')}
          </NavLink>
          <NavLink
            to="/team"
            className={({ isActive }) =>
              `inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${
                isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
              }`
            }
          >
            <Users className="h-3.5 w-3.5" />
            {t('nav.team')}
          </NavLink>
          <NavLink
            to="/chat"
            className={({ isActive }) =>
              `inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${
                isActive ? 'bg-surface text-accent shadow-xs' : 'text-text-secondary hover:text-text-primary'
              }`
            }
          >
            <MessageCircle className="h-3.5 w-3.5" />
            {t('nav.chat')}
            {chatUnread > 0 && (
              <span className="ml-0.5 inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-red-600 px-1 text-[10px] font-semibold leading-none text-white tabular-nums">
                {chatUnread > 99 ? '99+' : chatUnread}
              </span>
            )}
          </NavLink>
        </nav>
      )}

      {/* Sub-barra contextual de módulos (estilo Odoo) */}
      {showContextualNav && (
        <nav
          aria-label={t('shell.modulesNavLabel')}
          className="no-print flex h-10 items-center gap-1 overflow-x-auto border-b border-border-subtle bg-surface px-4"
        >
          {visibleModules.map((mod) => {
            const meta = MODULE_NAV_META[mod.key];
            if (!meta) return null;
            const Icon = meta.icon;
            const to =
              mod.key === 'chat' && selectedProject
                ? `/chat?project=${selectedProject.id}`
                : meta.to;
            const label = mod.key === 'chat' ? t('nav.projectChat') : mod.label;
            return (
              <NavLink
                key={mod.key}
                to={to}
                className={({ isActive }) =>
                  `inline-flex h-full shrink-0 items-center gap-1.5 border-b-2 px-3 text-xs font-medium transition-colors ${
                    isActive
                      ? 'border-accent text-accent'
                      : 'border-transparent text-text-secondary hover:text-text-primary'
                  }`
                }
              >
                <Icon className="h-3.5 w-3.5 shrink-0" />
                {label}
              </NavLink>
            );
          })}
        </nav>
      )}

      <main className="flex-1 flex flex-col">
        <Outlet />
      </main>

      <CreateTeamProjectModal />
    </div>
  );
}
