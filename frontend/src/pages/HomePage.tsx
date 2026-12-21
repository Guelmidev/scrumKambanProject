import { useEffect, useMemo, useState, type ComponentType } from 'react';
import { Link } from 'react-router-dom';
import {
  BarChart3,
  Calendar,
  Clock,
  Eye,
  FolderPlus,
  IterationCcw,
  KanbanSquare,
  KeyRound,
  ListTodo,
  Loader2,
  PlayCircle,
  Settings,
  UserPlus,
  Users,
} from 'lucide-react';
import { calendarApi, itemApi, sprintApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import {
  formatLocalTime,
  getVisibleModules,
  isTodayLocal,
  METHODOLOGY_LABELS,
  type AppModuleKey,
} from '../utils/methodology';
import type { BacklogItem, CalendarEntry, Sprint } from '../types/api';

const MODULE_ICONS: Record<AppModuleKey, ComponentType<{ className?: string }>> = {
  board: KanbanSquare,
  calendar: Calendar,
  backlog: ListTodo,
  sprints: IterationCcw,
  metrics: BarChart3,
  team: Users,
  settings: Settings,
};

export function HomePage() {
  const { user } = useAuth();
  const { teams, loadingTeams, selectedTeam, selectedProject, openModal } = useWorkspace();
  const [items, setItems] = useState<BacklogItem[]>([]);
  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [todayEvents, setTodayEvents] = useState<CalendarEntry[]>([]);
  const [loadingItems, setLoadingItems] = useState(false);

  useEffect(() => {
    if (!selectedProject?.id) {
      setItems([]);
      setSprints([]);
      setTodayEvents([]);
      return;
    }
    let active = true;
    setLoadingItems(true);
    const now = new Date();
    const dayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 0, 0, 0, 0);
    const dayEnd = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 23, 59, 59, 999);

    Promise.all([
      itemApi.listItems(selectedProject.id).catch(() => [] as BacklogItem[]),
      selectedProject.methodology === 'SCRUM'
        ? sprintApi.listSprints(selectedProject.id).catch(() => [] as Sprint[])
        : Promise.resolve([] as Sprint[]),
      calendarApi
        .getCalendar(selectedProject.id, dayStart.toISOString(), dayEnd.toISOString())
        .then((res) => res.items.filter((en) => en.kind === 'EVENT'))
        .catch(() => [] as CalendarEntry[]),
    ])
      .then(([itemsData, sprintsData, eventsData]) => {
        if (!active) return;
        setItems(itemsData);
        setSprints(sprintsData);
        setTodayEvents(eventsData);
      })
      .finally(() => {
        if (active) setLoadingItems(false);
      });
    return () => {
      active = false;
    };
  }, [selectedProject?.id, selectedProject?.methodology]);

  const myInProgress = useMemo(
    () =>
      items.filter(
        (item) => item.status === 'IN_PROGRESS' && user && item.assigneeId === user.id
      ),
    [items, user]
  );

  const dueToday = useMemo(
    () =>
      items.filter(
        (item) =>
          item.status !== 'DONE' &&
          (isTodayLocal(item.scheduledEnd) || isTodayLocal(item.scheduledStart))
      ),
    [items]
  );

  const pendingReviews = useMemo(
    () => items.filter((item) => item.status === 'IN_REVIEW'),
    [items]
  );

  const backlogCount = useMemo(
    () => items.filter((item) => item.status === 'BACKLOG').length,
    [items]
  );

  const activeBoardCount = useMemo(
    () => items.filter((item) => item.status !== 'BACKLOG' && item.status !== 'DONE').length,
    [items]
  );

  const activeSprint = useMemo(
    () => sprints.find((s) => s.status === 'ACTIVE') ?? null,
    [sprints]
  );

  const plannedSprintsCount = useMemo(
    () => sprints.filter((s) => s.status === 'PLANNED').length,
    [sprints]
  );

  const nextTodayEvent = useMemo(() => {
    const sorted = [...todayEvents].sort(
      (a, b) => new Date(a.startAt).getTime() - new Date(b.startAt).getTime()
    );
    return sorted[0] ?? null;
  }, [todayEvents]);

  if (loadingTeams) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        Cargando espacio de trabajo…
      </div>
    );
  }

  if (teams.length === 0 || !selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-lg rounded-lg border border-border-subtle bg-surface p-8 text-center">
          <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-lg bg-accent/10 text-accent">
            <KanbanSquare className="h-5 w-5" />
          </div>
          <h1 className="mt-4 text-lg font-semibold tracking-tight">
            {teams.length === 0
              ? 'Bienvenido a Agile Organizer'
              : `Crea un proyecto en ${selectedTeam?.name ?? 'tu equipo'}`}
          </h1>
          <p className="mt-2 text-sm text-text-secondary">
            {teams.length === 0
              ? 'Crea tu primer equipo o únete mediante un código de invitación para empezar a gestionar tareas.'
              : 'Este equipo aún no tiene proyectos. Crea uno eligiendo Scrum, Kanban o flujo Simple.'}
          </p>

          <div className="mt-6 flex flex-wrap items-center justify-center gap-2.5">
            {teams.length === 0 ? (
              <>
                <button
                  type="button"
                  onClick={() => openModal('team')}
                  className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover cursor-pointer"
                >
                  <UserPlus className="h-4 w-4" />
                  Crear equipo
                </button>
                <button
                  type="button"
                  onClick={() => openModal('join')}
                  className="inline-flex items-center gap-2 rounded-md border border-border-subtle bg-surface px-4 py-2 text-sm font-medium text-text-primary transition-colors hover:bg-app cursor-pointer"
                >
                  <KeyRound className="h-4 w-4" />
                  Unirme con código
                </button>
              </>
            ) : (
              <button
                type="button"
                onClick={() => openModal('project')}
                className="inline-flex items-center gap-2 rounded-md bg-accent px-4 py-2 text-sm font-medium text-white transition-colors hover:bg-accent-hover cursor-pointer"
              >
                <FolderPlus className="h-4 w-4" />
                Crear proyecto
              </button>
            )}
          </div>
        </div>
      </div>
    );
  }

  const visibleModules = getVisibleModules(selectedProject.methodology);

  const getModuleBadge = (key: AppModuleKey): string | null => {
    if (key === 'board') {
      if (pendingReviews.length > 0) return `${pendingReviews.length} en revisión`;
      if (activeBoardCount > 0) return `${activeBoardCount} activas`;
      return null;
    }
    if (key === 'calendar') {
      if (nextTodayEvent) {
        const shortTitle =
          nextTodayEvent.title.length > 14
            ? `${nextTodayEvent.title.slice(0, 14)}…`
            : nextTodayEvent.title;
        return `${shortTitle} ${formatLocalTime(nextTodayEvent.startAt)}`;
      }
      return null;
    }
    if (key === 'backlog' && backlogCount > 0) return `${backlogCount} en backlog`;
    if (key === 'sprints') {
      if (activeSprint) {
        return activeSprint.name.length > 18
          ? `${activeSprint.name.slice(0, 18)}…`
          : activeSprint.name;
      }
      if (plannedSprintsCount > 0) return `${plannedSprintsCount} planificados`;
      return null;
    }
    if (key === 'team' && selectedTeam) return `${selectedTeam.members.length} miembros`;
    if (key === 'settings') return METHODOLOGY_LABELS[selectedProject.methodology];
    return null;
  };

  return (
    <div className="mx-auto w-full max-w-6xl px-6 py-8 space-y-8">
      {/* Cabecera */}
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-xs font-medium uppercase tracking-wider text-text-secondary">
            {selectedTeam?.name} · {selectedProject.projectKey}
          </p>
          <h1 className="mt-1 text-2xl font-semibold tracking-tight">{selectedProject.name}</h1>
        </div>
        <span className="rounded-md border border-border-subtle bg-surface px-2.5 py-1 text-xs font-medium text-text-secondary">
          Metodología: <strong className="text-text-primary">{METHODOLOGY_LABELS[selectedProject.methodology]}</strong>
        </span>
      </div>

      {/* Tira superior "Mi Hoy" */}
      <section aria-labelledby="mi-hoy-heading" className="space-y-3">
        <div className="flex items-center justify-between">
          <h2 id="mi-hoy-heading" className="text-sm font-semibold tracking-tight text-text-primary">
            Mi Hoy
          </h2>
          {loadingItems && (
            <span className="inline-flex items-center gap-1.5 text-xs text-text-secondary">
              <Loader2 className="h-3 w-3 animate-spin" />
              Actualizando…
            </span>
          )}
        </div>

        <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
          {/* En progreso */}
          <div className="rounded-lg border border-border-subtle bg-surface p-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 text-xs font-medium text-text-secondary">
                <PlayCircle className="h-4 w-4 text-accent" />
                Mis tareas en progreso
              </div>
              <span className="rounded bg-app px-1.5 py-0.5 text-xs font-semibold tabular-nums text-text-primary">
                {myInProgress.length}
              </span>
            </div>
            <div className="mt-3 space-y-1.5">
              {myInProgress.length === 0 ? (
                <p className="text-xs text-text-secondary">No tienes tareas en progreso.</p>
              ) : (
                myInProgress.slice(0, 3).map((item) => (
                  <Link
                    key={item.id}
                    to={`/board?item=${item.id}`}
                    className="flex items-center gap-2 rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-app"
                  >
                    <span className="shrink-0 font-mono text-[11px] text-text-secondary">
                      {item.itemKey}
                    </span>
                    <span className="truncate font-medium text-text-primary">{item.title}</span>
                  </Link>
                ))
              )}
            </div>
          </div>

          {/* Vencimientos de hoy */}
          <div className="rounded-lg border border-border-subtle bg-surface p-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 text-xs font-medium text-text-secondary">
                <Clock className="h-4 w-4 text-amber-600 dark:text-amber-400" />
                Vencimientos de hoy
              </div>
              <span className="rounded bg-app px-1.5 py-0.5 text-xs font-semibold tabular-nums text-text-primary">
                {dueToday.length}
              </span>
            </div>
            <div className="mt-3 space-y-1.5">
              {dueToday.length === 0 ? (
                <p className="text-xs text-text-secondary">Sin vencimientos para hoy.</p>
              ) : (
                dueToday.slice(0, 3).map((item) => (
                  <Link
                    key={item.id}
                    to={`/board?item=${item.id}`}
                    className="flex items-center gap-2 rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-app"
                  >
                    <span className="shrink-0 font-mono text-[11px] text-text-secondary">
                      {item.itemKey}
                    </span>
                    <span className="truncate font-medium text-text-primary">{item.title}</span>
                  </Link>
                ))
              )}
            </div>
          </div>

          {/* Revisiones pendientes */}
          <div className="rounded-lg border border-border-subtle bg-surface p-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 text-xs font-medium text-text-secondary">
                <Eye className="h-4 w-4 text-sky-600 dark:text-sky-400" />
                Revisiones pendientes
              </div>
              <span className="rounded bg-app px-1.5 py-0.5 text-xs font-semibold tabular-nums text-text-primary">
                {pendingReviews.length}
              </span>
            </div>
            <div className="mt-3 space-y-1.5">
              {pendingReviews.length === 0 ? (
                <p className="text-xs text-text-secondary">No hay tareas en revisión.</p>
              ) : (
                pendingReviews.slice(0, 3).map((item) => (
                  <Link
                    key={item.id}
                    to={`/board?item=${item.id}`}
                    className="flex items-center gap-2 rounded-md px-2 py-1.5 text-xs transition-colors hover:bg-app"
                  >
                    <span className="shrink-0 font-mono text-[11px] text-text-secondary">
                      {item.itemKey}
                    </span>
                    <span className="truncate font-medium text-text-primary">{item.title}</span>
                  </Link>
                ))
              )}
            </div>
          </div>
        </div>
      </section>

      {/* Cuadrícula App Switcher */}
      <section aria-labelledby="apps-heading" className="space-y-3">
        <h2 id="apps-heading" className="text-sm font-semibold tracking-tight text-text-primary">
          Módulos
        </h2>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {visibleModules.map((mod) => {
            const Icon = MODULE_ICONS[mod.key];
            const badge = getModuleBadge(mod.key);

            return (
              <Link
                key={mod.key}
                to={mod.path}
                className="group flex flex-col rounded-lg border border-border-subtle bg-surface p-5 transition-colors hover:border-accent"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex h-10 w-10 items-center justify-center rounded-md border border-border-subtle bg-app text-text-primary transition-colors group-hover:border-accent group-hover:text-accent">
                    <Icon className="h-5 w-5" />
                  </div>
                  {badge && (
                    <span className="max-w-[140px] truncate rounded-md border border-border-subtle bg-app px-2 py-0.5 text-[11px] font-medium text-text-secondary">
                      {badge}
                    </span>
                  )}
                </div>

                <h3 className="mt-4 text-sm font-semibold text-text-primary">{mod.label}</h3>
                <p className="mt-1 text-xs leading-relaxed text-text-secondary">
                  {mod.description}
                </p>
              </Link>
            );
          })}
        </div>
      </section>
    </div>
  );
}
