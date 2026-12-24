import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import {
  AlertOctagon,
  GitCommitHorizontal,
  Hash,
  KanbanSquare,
  List,
  Loader2,
  SlidersHorizontal,
  User,
} from 'lucide-react';
import { itemApi, sprintApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useRealtime } from '../hooks/useRealtime';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { ProjectHealthBanner } from '../components/ProjectHealthBanner';
import { KanbanBoard } from '../components/KanbanBoard';
import { TaskListView } from '../components/TaskListView';
import { TaskDetailDrawer } from '../components/TaskDetailDrawer';
import {
  getBoardColumns,
  getStatusLabel,
  METHODOLOGY_LABELS,
} from '../utils/methodology';
import type { BacklogItem, ItemStatus, Sprint, UpdateItemRequest } from '../types/api';

type ViewMode = 'board' | 'list';

export function BoardPage() {
  const { user } = useAuth();
  const { teams, selectedTeam, selectedProject, loadingProject, searchQuery, openModal } = useWorkspace();
  const { showError, showSuccess, showUndo } = useToast();
  const { t } = useI18n();
  const [searchParams, setSearchParams] = useSearchParams();

  const [viewMode, setViewMode] = useState<ViewMode>('board');
  const [compactCards, setCompactCards] = useState(true);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [items, setItems] = useState<BacklogItem[]>([]);
  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [activeSprint, setActiveSprint] = useState<Sprint | null>(null);
  const [loading, setLoading] = useState(false);
  const [onlyMine, setOnlyMine] = useState(false);
  const [onlyBlocked, setOnlyBlocked] = useState(false);
  const [onlySuggestedCommits, setOnlySuggestedCommits] = useState(
    () => searchParams.get('filter') === 'commits'
  );
  const [onlyUnestimated, setOnlyUnestimated] = useState(false);
  const [assigneeFilter, setAssigneeFilter] = useState<string>(
    () => searchParams.get('assigneeId') ?? ''
  );
  const [statusFilter, setStatusFilter] = useState<ItemStatus | 'ALL'>('ALL');
  const [activeItemId, setActiveItemId] = useState<string | null>(() => searchParams.get('item'));
  const [loadedProjectId, setLoadedProjectId] = useState<string | null>(null);
  const filtersRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleOutside = (e: MouseEvent) => {
      if (filtersRef.current && !filtersRef.current.contains(e.target as Node)) {
        setFiltersOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  useEffect(() => {
    setActiveItemId(searchParams.get('item'));
    setAssigneeFilter(searchParams.get('assigneeId') ?? '');
    setOnlySuggestedCommits(searchParams.get('filter') === 'commits');
  }, [searchParams]);

  const loadReqIdRef = useRef(0);
  const itemsRef = useRef<BacklogItem[]>(items);
  itemsRef.current = items;
  const transitionQueuesRef = useRef<Map<string, Promise<BacklogItem | null>>>(new Map());
  const inFlightCountRef = useRef(0);
  const pendingRefreshRef = useRef(false);

  const loadItems = useCallback(async (silent = false) => {
    const reqId = ++loadReqIdRef.current;
    if (!selectedProject?.id) {
      setItems([]);
      setSprints([]);
      setActiveSprint(null);
      setLoadedProjectId(null);
      if (!silent) setLoading(false);
      return;
    }
    if (!silent) setLoading(true);
    try {
      const [data, sprintsData] = await Promise.all([
        itemApi.listItems(selectedProject.id),
        selectedProject.methodology === 'SCRUM'
          ? sprintApi.listSprints(selectedProject.id).catch(() => [] as Sprint[])
          : Promise.resolve([] as Sprint[]),
      ]);
      if (reqId !== loadReqIdRef.current) return;
      setItems(data);
      setSprints(sprintsData);
      setActiveSprint(sprintsData.find((s) => s.status === 'ACTIVE') ?? null);
      setLoadedProjectId(selectedProject.id);
    } catch (err) {
      if (reqId !== loadReqIdRef.current) return;
      if (!silent) showError(err, 'No se pudieron cargar las tareas del proyecto.');
    } finally {
      if (!silent && reqId === loadReqIdRef.current) setLoading(false);
    }
  }, [selectedProject?.id, selectedProject?.methodology, showError]);

  useEffect(() => {
    setOnlyUnestimated(false);
    setOnlyBlocked(false);
    setStatusFilter('ALL');
  }, [selectedProject?.id]);

  useEffect(() => {
    if (
      activeItemId &&
      selectedProject?.id &&
      loadedProjectId === selectedProject.id &&
      !items.some((it) => it.id === activeItemId)
    ) {
      setActiveItemId(null);
      if (searchParams.has('item')) {
        const next = new URLSearchParams(searchParams);
        next.delete('item');
        setSearchParams(next, { replace: true });
      }
    }
  }, [activeItemId, selectedProject?.id, loadedProjectId, items, searchParams, setSearchParams]);

  const validActiveItemId =
    activeItemId &&
    selectedProject?.id &&
    loadedProjectId === selectedProject.id &&
    items.some((it) => it.id === activeItemId)
      ? activeItemId
      : null;

  useEffect(() => {
    void loadItems(false);
  }, [loadItems]);

  // Actualización en tiempo real (SSE)
  const { connected: liveConnected } = useRealtime({
    enabled: Boolean(selectedProject?.id),
    projectId: selectedProject?.id ?? null,
    handlers: {
      onBoardChanged: () => {
        if (inFlightCountRef.current > 0) {
          pendingRefreshRef.current = true;
          return;
        }
        void loadItems(true);
      },
    },
  });

  const handleOpenItem = useCallback(
    (id: string) => {
      setActiveItemId(id);
      const next = new URLSearchParams(searchParams);
      next.set('item', id);
      setSearchParams(next, { replace: true });
    },
    [searchParams, setSearchParams]
  );

  const handleCloseDrawer = useCallback(() => {
    setActiveItemId(null);
    if (searchParams.has('item')) {
      const next = new URLSearchParams(searchParams);
      next.delete('item');
      setSearchParams(next, { replace: true });
    }
  }, [searchParams, setSearchParams]);

  const handleQuickCreate = useCallback(
    async (title: string, status: ItemStatus) => {
      if (!selectedProject) return;
      try {
        const created = await itemApi.createItem(selectedProject.id, { title, status });
        setItems((prev) => (prev.some((i) => i.id === created.id) ? prev : [...prev, created]));
        showSuccess(`Tarea ${created.itemKey} creada.`);
      } catch (err) {
        showError(err, 'No se pudo crear la tarea.');
      }
    },
    [selectedProject, showError, showSuccess]
  );

  const handleTransition = useCallback(
    async (item: BacklogItem, targetStatus: ItemStatus): Promise<BacklogItem | null> => {
      if (item.status === targetStatus) return item;

      // Cancel any in-flight board reload so stale SSE data cannot snap the card back
      loadReqIdRef.current++;

      // Immediate optimistic move
      setItems((prev) =>
        prev.map((it) => (it.id === item.id ? { ...it, status: targetStatus } : it))
      );

      const previousTask = transitionQueuesRef.current.get(item.id);
      const run = async (): Promise<BacklogItem | null> => {
        let prevResult: BacklogItem | null = null;
        if (previousTask) {
          prevResult = await previousTask.catch(() => null);
        }

        const latest =
          prevResult ??
          itemsRef.current.find((it) => it.id === item.id) ??
          item;

        const baseStatus = prevResult ? prevResult.status : item.status;
        const baseVersion = latest.version;

        if (baseStatus === targetStatus) {
          return latest;
        }

        inFlightCountRef.current++;
        try {
          const updated = await itemApi.transitionItem(item.id, {
            targetStatus,
            version: baseVersion,
          });
          loadReqIdRef.current++;
          setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));

          showUndo(
            t('home.transitionSuccess', { key: updated.itemKey, status: getStatusLabel(targetStatus) }),
            async () => {
              const undoLatest =
                itemsRef.current.find((it) => it.id === updated.id) ?? updated;
              try {
                const reverted = await itemApi.transitionItem(updated.id, {
                  targetStatus: baseStatus,
                  version: undoLatest.version,
                });
                loadReqIdRef.current++;
                setItems((prev) => prev.map((it) => (it.id === reverted.id ? reverted : it)));
              } catch (revertErr) {
                showError(revertErr, 'No se pudo deshacer el movimiento.');
                void loadItems(true);
              }
            },
            5000
          );
          return updated;
        } catch (err) {
          setItems((prev) =>
            prev.map((it) =>
              it.id === item.id ? { ...it, status: baseStatus, version: baseVersion } : it
            )
          );
          showError(err, 'No se pudo mover la tarea.');
          return null;
        } finally {
          inFlightCountRef.current = Math.max(0, inFlightCountRef.current - 1);
          if (inFlightCountRef.current === 0 && pendingRefreshRef.current) {
            pendingRefreshRef.current = false;
            void loadItems(true);
          }
        }
      };

      const promise = run();
      transitionQueuesRef.current.set(item.id, promise);
      promise.finally(() => {
        if (transitionQueuesRef.current.get(item.id) === promise) {
          transitionQueuesRef.current.delete(item.id);
        }
      });
      return promise;
    },
    [loadItems, showError, showUndo]
  );

  const handleInlineUpdate = useCallback(
    async (item: BacklogItem, patch: UpdateItemRequest) => {
      try {
        const updated = await itemApi.updateItem(item.id, { ...patch, version: item.version });
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      } catch (err) {
        showError(err, 'No se pudo actualizar la tarea.');
        void loadItems(true);
      }
    },
    [showError]
  );

  const handleItemDeleted = useCallback(
    (deleted: BacklogItem) => {
      setItems((prev) => prev.filter((it) => it.id !== deleted.id));
      showUndo(
        `Tarea ${deleted.itemKey} eliminada`,
        async () => {
          try {
            const restored = await itemApi.restoreItem(deleted.id);
            setItems((prev) => [...prev, restored]);
          } catch (err) {
            showError(err, 'No se pudo restaurar la tarea.');
          }
        },
        5000
      );
    },
    [showError, showUndo]
  );

  const handleConfirmCommit = useCallback(
    async (item: BacklogItem, linkId: string) => {
      try {
        const updated = await itemApi.confirmCommitLink(item.id, linkId);
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
        showSuccess(`Commit confirmado en ${item.itemKey}.`);
      } catch (err) {
        showError(err, 'No se pudo confirmar el commit.');
      }
    },
    [showError, showSuccess]
  );

  const handleDismissCommit = useCallback(
    async (item: BacklogItem, linkId: string) => {
      try {
        const updated = await itemApi.dismissCommitLink(item.id, linkId);
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
        showSuccess('Sugerencia descartada.');
      } catch (err) {
        showError(err, 'No se pudo descartar la sugerencia.');
      }
    },
    [showError, showSuccess]
  );

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items.filter((item) => {
      if (onlyMine && (!user || item.assigneeId !== user.id)) return false;
      if (assigneeFilter && item.assigneeId !== assigneeFilter) return false;
      if (onlyBlocked && !item.isBlocked) return false;
      if (onlySuggestedCommits && !item.hasSuggestedCommits) return false;
      if (onlyUnestimated && item.storyPoints !== null && item.storyPoints !== undefined) return false;
      if (statusFilter !== 'ALL' && item.status !== statusFilter) return false;
      if (q) {
        const matchesTitle = item.title.toLowerCase().includes(q);
        const matchesKey = item.itemKey.toLowerCase().includes(q);
        const matchesDesc = (item.description ?? '').toLowerCase().includes(q);
        if (!matchesTitle && !matchesKey && !matchesDesc) return false;
      }
      return true;
    });
  }, [items, onlyMine, assigneeFilter, onlyBlocked, onlySuggestedCommits, onlyUnestimated, statusFilter, searchQuery, user]);

  const activeFilterCount =
    (onlyBlocked ? 1 : 0) +
    (onlySuggestedCommits ? 1 : 0) +
    (onlyUnestimated ? 1 : 0) +
    (assigneeFilter ? 1 : 0) +
    (statusFilter !== 'ALL' ? 1 : 0);

  const sprintSummary = useMemo(() => {
    if (!activeSprint) return null;
    const spItems = items.filter((it) => it.sprintId === activeSprint.id);
    const doneCount = spItems.filter((it) => it.status === 'DONE').length;
    const pct = spItems.length > 0 ? Math.round((doneCount / spItems.length) * 100) : 0;
    const daysLeft = Math.ceil(
      (new Date(activeSprint.endDate).getTime() - Date.now()) / (1000 * 60 * 60 * 24)
    );
    return { doneCount, total: spItems.length, pct, daysLeft };
  }, [activeSprint, items]);

  if (loadingProject) {
    return (
      <div className="flex flex-1 flex-col px-5 py-5 space-y-4 animate-pulse">
        <div className="h-9 w-64 rounded-md bg-border-subtle/70" />
        <div className="flex gap-4 overflow-hidden">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-96 min-w-[280px] flex-1 rounded-lg border border-border-subtle bg-surface" />
          ))}
        </div>
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">Selecciona o crea un proyecto</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Necesitas un proyecto activo para abrir el Tablero o la Vista Lista.
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              to="/"
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app"
            >
              Volver al inicio
            </Link>
            <button
              type="button"
              onClick={() => openModal(selectedTeam ? 'project' : 'team')}
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              {selectedTeam ? 'Crear proyecto' : 'Crear equipo'}
            </button>
          </div>
        </div>
      </div>
    );
  }

  const columns = getBoardColumns(selectedProject.methodology, selectedProject.simpleUseInReview);
  const members =
    teams.find((t) => t.id === selectedProject.teamId)?.members ?? selectedTeam?.members ?? [];

  return (
    <div className="flex flex-1 flex-col px-5 py-4 space-y-3.5">
      {/* Cabecera minimalista + contexto de sprint activo */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2.5 min-w-0">
          <h1 className="text-base font-semibold tracking-tight">{selectedProject.name}</h1>
          <span className="rounded border border-border-subtle bg-surface px-2 py-0.5 text-[11px] font-medium text-text-secondary">
            {METHODOLOGY_LABELS[selectedProject.methodology]}
          </span>
          <span
            title={liveConnected ? 'Sincronizado en tiempo real' : 'Reconectando'}
            className="inline-flex items-center gap-1.5 text-[11px] text-text-secondary"
          >
            <span
              className={`h-2 w-2 rounded-full ${liveConnected ? 'bg-emerald-500' : 'bg-amber-400'}`}
            />
            {liveConnected ? t('board.live') : t('board.offline')}
          </span>

          {activeSprint && sprintSummary && (
            <div className="flex items-center gap-2 rounded-full border border-accent/30 bg-accent/5 px-3 py-0.5 text-[11px] text-text-primary tabular-nums">
              <span className="font-semibold text-accent">{activeSprint.name}</span>
              <span className="text-text-secondary">
                {sprintSummary.pct}% ({sprintSummary.doneCount}/{sprintSummary.total})
              </span>
              <span className="text-text-secondary">
                · {sprintSummary.daysLeft >= 0 ? `${sprintSummary.daysLeft}d` : t('board.overdue')}
              </span>
            </div>
          )}

          <ProjectHealthBanner
            projectId={selectedProject.id}
            compact
            refreshKey={items.length}
            onSelectItem={(itemId) => setActiveItemId(itemId)}
          />
        </div>

        {/* Barra derecha limpia: Mis tareas + Filtros desplegable + Tablero/Lista */}
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setOnlyMine((prev) => !prev)}
            className={`inline-flex items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
              onlyMine
                ? 'border-accent bg-accent/10 text-accent'
                : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
            }`}
          >
            <User className="h-3.5 w-3.5" />
            {t('board.myTasks')}
          </button>

          {/* Popover plegable de filtros y densidad */}
          <div ref={filtersRef} className="relative">
            <button
              type="button"
              onClick={() => setFiltersOpen((prev) => !prev)}
              className={`inline-flex items-center gap-1.5 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                activeFilterCount > 0 || filtersOpen
                  ? 'border-accent bg-accent/10 text-accent'
                  : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
              }`}
            >
              <SlidersHorizontal className="h-3.5 w-3.5" />
              {t('common.filters')}
              {activeFilterCount > 0 && (
                <span className="inline-flex h-4 min-w-[16px] items-center justify-center rounded-full bg-accent px-1 text-[10px] font-semibold text-white tabular-nums">
                  {activeFilterCount}
                </span>
              )}
            </button>

            {filtersOpen && (
              <div className="ao-popover absolute right-0 z-30 mt-1.5 w-72 rounded-lg border border-border-subtle bg-surface-elevated p-3.5 space-y-3 text-xs ring-1 ring-black/5 dark:ring-white/5">
                <div className="space-y-1.5">
                  <p className="text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                    {t('board.quickFilters')}
                  </p>
                  <button
                    type="button"
                    onClick={() => setOnlyBlocked((prev) => !prev)}
                    className={`flex w-full items-center gap-2 rounded-md border px-2.5 py-1.5 text-left font-medium cursor-pointer ${
                      onlyBlocked ? 'ao-badge-danger' : 'border-border-subtle bg-app text-text-primary'
                    }`}
                  >
                    <AlertOctagon className="h-3.5 w-3.5" />
                    {t('board.onlyBlocked')}
                  </button>
                  <button
                    type="button"
                    onClick={() => setOnlySuggestedCommits((prev) => !prev)}
                    className={`flex w-full items-center gap-2 rounded-md border px-2.5 py-1.5 text-left font-medium cursor-pointer ${
                      onlySuggestedCommits ? 'ao-badge-warn' : 'border-border-subtle bg-app text-text-primary'
                    }`}
                  >
                    <GitCommitHorizontal className="h-3.5 w-3.5" />
                    {t('board.onlySuggestedCommits')}
                  </button>
                  {selectedProject.methodology === 'SCRUM' && (
                    <button
                      type="button"
                      onClick={() => setOnlyUnestimated((prev) => !prev)}
                      className={`flex w-full items-center gap-2 rounded-md border px-2.5 py-1.5 text-left font-medium cursor-pointer ${
                        onlyUnestimated
                          ? 'border-accent bg-accent/10 text-accent'
                          : 'border-border-subtle bg-app text-text-primary'
                      }`}
                    >
                      <Hash className="h-3.5 w-3.5" />
                      {t('board.onlyUnestimated')}
                    </button>
                  )}
                </div>

                <div className="space-y-2 border-t border-border-subtle pt-2.5">
                  <select
                    value={assigneeFilter}
                    onChange={(e) => setAssigneeFilter(e.target.value)}
                    aria-label={t('board.filterMemberAria')}
                    className="w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none"
                  >
                    <option value="">{t('board.allMembers')}</option>
                    {members.map((m) => (
                      <option key={m.userId} value={m.userId}>
                        {m.name}
                      </option>
                    ))}
                  </select>

                  <select
                    value={statusFilter}
                    onChange={(e) => setStatusFilter(e.target.value as ItemStatus | 'ALL')}
                    aria-label={t('board.filterStatusAria')}
                    className="w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none"
                  >
                    <option value="ALL">{t('board.allStatuses')}</option>
                    <option value="BACKLOG">{getStatusLabel('BACKLOG')}</option>
                    {columns.map((st) => (
                      <option key={st} value={st}>
                        {getStatusLabel(st)}
                      </option>
                    ))}
                  </select>
                </div>

                {viewMode === 'board' && (
                  <div className="border-t border-border-subtle pt-2.5">
                    <p className="mb-1.5 text-[10px] font-semibold uppercase tracking-wider text-text-secondary">
                      {t('board.boardCards')}
                    </p>
                    <div className="grid grid-cols-2 gap-1 rounded-md border border-border-subtle bg-app p-0.5 text-[11px]">
                      <button
                        type="button"
                        onClick={() => setCompactCards(true)}
                        className={`rounded py-1 font-medium cursor-pointer ${
                          compactCards ? 'bg-surface text-text-primary' : 'text-text-secondary'
                        }`}
                      >
                        {t('board.compact')}
                      </button>
                      <button
                        type="button"
                        onClick={() => setCompactCards(false)}
                        className={`rounded py-1 font-medium cursor-pointer ${
                          !compactCards ? 'bg-surface text-text-primary' : 'text-text-secondary'
                        }`}
                      >
                        {t('board.detailed')}
                      </button>
                    </div>
                  </div>
                )}

                {activeFilterCount > 0 && (
                  <button
                    type="button"
                    onClick={() => {
                      setOnlyBlocked(false);
                      setOnlySuggestedCommits(false);
                      setOnlyUnestimated(false);
                      setAssigneeFilter('');
                      setStatusFilter('ALL');
                    }}
                    className="w-full text-center text-[11px] font-medium text-accent hover:underline cursor-pointer"
                  >
                    Limpiar filtros
                  </button>
                )}
              </div>
            )}
          </div>

          <div className="inline-flex rounded-md border border-border-subtle bg-surface p-0.5 text-xs">
            <button
              type="button"
              onClick={() => setViewMode('board')}
              className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1.5 font-medium transition-colors cursor-pointer ${
                viewMode === 'board'
                  ? 'bg-accent text-white'
                  : 'text-text-secondary hover:text-text-primary'
              }`}
            >
              <KanbanSquare className="h-3.5 w-3.5" />
              {t('board.viewBoard')}
            </button>
            <button
              type="button"
              onClick={() => setViewMode('list')}
              className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1.5 font-medium transition-colors cursor-pointer ${
                viewMode === 'list'
                  ? 'bg-accent text-white'
                  : 'text-text-secondary hover:text-text-primary'
              }`}
            >
              <List className="h-3.5 w-3.5" />
              {t('board.viewList')}
            </button>
          </div>

          {loading && <Loader2 className="h-3.5 w-3.5 animate-spin text-text-secondary" />}
        </div>
      </div>

      {/* Vista principal */}
      {viewMode === 'board' ? (
        <KanbanBoard
          project={selectedProject}
          items={filteredItems}
          compactCards={compactCards}
          onQuickCreate={handleQuickCreate}
          onTransition={async (item, target) => {
            await handleTransition(item, target);
          }}
          onOpenItem={handleOpenItem}
          onConfirmCommit={handleConfirmCommit}
          onDismissCommit={handleDismissCommit}
        />
      ) : (
        <TaskListView
          project={selectedProject}
          items={filteredItems}
          members={members}
          closedSprintIds={new Set(sprints.filter((s) => s.status === 'CLOSED').map((s) => s.id))}
          activeSprintIds={new Set(sprints.filter((s) => s.status === 'ACTIVE').map((s) => s.id))}
          onInlineUpdate={handleInlineUpdate}
          onTransition={async (item, target) => {
            await handleTransition(item, target);
          }}
          onOpenItem={handleOpenItem}
        />
      )}

      <TaskDetailDrawer
        itemId={validActiveItemId}
        project={selectedProject}
        members={members}
        onClose={handleCloseDrawer}
        onItemChanged={(updated) =>
          setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)))
        }
        onItemDeleted={handleItemDeleted}
        onTransition={handleTransition}
      />
    </div>
  );
}
