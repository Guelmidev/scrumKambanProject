import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertOctagon,
  ArrowDown,
  ArrowUp,
  ListTodo,
  Loader2,
  Plus,
  X,
} from 'lucide-react';
import { itemApi, sprintApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { Avatar } from '../components/Avatar';
import { TaskDetailDrawer } from '../components/TaskDetailDrawer';
import {
  canManageItems,
  FIBONACCI_POINTS,
  getPriorityLabel,
  getSprintStatusLabel,
  getStatusLabel,
  getTypeLabel,
  isStoryPointsEnabled,
  METHODOLOGY_LABELS,
} from '../utils/methodology';
import type {
  BacklogItem,
  ItemStatus,
  ItemType,
  Priority,
  Sprint,
} from '../types/api';

const TYPE_BADGE_CLASSES: Record<ItemType, string> = {
  STORY: 'ao-badge-info',
  BUG: 'ao-badge-warn',
  TASK: 'border-border-subtle bg-app text-text-secondary',
};

export function BacklogPage() {
  const { teams, selectedTeam, selectedProject, loadingProject, searchQuery, openModal } = useWorkspace();
  const { showError, showSuccess, showUndo } = useToast();
  const { t } = useI18n();

  const [items, setItems] = useState<BacklogItem[]>([]);
  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [loading, setLoading] = useState(false);
  const [scopeFilter, setScopeFilter] = useState<string>('ALL'); // ALL | BACKLOG_ONLY | sprintId
  const [activeItemId, setActiveItemId] = useState<string | null>(null);

  const [creating, setCreating] = useState(false);
  const [newTitle, setNewTitle] = useState('');
  const [newType, setNewType] = useState<ItemType>('TASK');
  const [newSprintId, setNewSprintId] = useState('');
  const [showQuickCreate, setShowQuickCreate] = useState(false);
  const [selectedIds, setSelectedIds] = useState<string[]>([]);
  const [bulkBusy, setBulkBusy] = useState(false);

  const isScrum = selectedProject?.methodology === 'SCRUM';
  const showPoints = selectedProject ? isStoryPointsEnabled(selectedProject.methodology) : false;
  const canEdit = canManageItems(selectedProject?.myRole);

  const loadReqIdRef = useRef(0);

  const loadData = useCallback(async () => {
    const reqId = ++loadReqIdRef.current;
    if (!selectedProject?.id) {
      setItems([]);
      setSprints([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const [itemsData, sprintsData] = await Promise.all([
        itemApi.listItems(selectedProject.id),
        isScrum ? sprintApi.listSprints(selectedProject.id) : Promise.resolve([]),
      ]);
      if (reqId !== loadReqIdRef.current) return;
      setItems(itemsData);
      setSprints(sprintsData);
    } catch (err) {
      if (reqId !== loadReqIdRef.current) return;
      showError(err, t('backlog.loadError'));
    } finally {
      if (reqId === loadReqIdRef.current) {
        setLoading(false);
      }
    }
  }, [selectedProject?.id, isScrum, showError, t]);

  useEffect(() => {
    setNewSprintId('');
    setSelectedIds([]);
    setScopeFilter('ALL');
  }, [selectedProject?.id]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const plannedSprints = useMemo(
    () => sprints.filter((s) => s.status === 'PLANNED'),
    [sprints]
  );

  useEffect(() => {
    if (
      scopeFilter !== 'ALL' &&
      scopeFilter !== 'BACKLOG_ONLY' &&
      !plannedSprints.some((s) => s.id === scopeFilter)
    ) {
      setScopeFilter('ALL');
    }
  }, [scopeFilter, plannedSprints]);

  const assignableSprints = useMemo(
    () => sprints.filter((s) => s.status === 'PLANNED' || s.status === 'ACTIVE'),
    [sprints]
  );

  const plannedSprintIds = useMemo(
    () => new Set(plannedSprints.map((s) => s.id)),
    [plannedSprints]
  );

  const sprintById = useMemo(() => {
    const map = new Map<string, Sprint>();
    for (const s of sprints) map.set(s.id, s);
    return map;
  }, [sprints]);

  // Items in BACKLOG or in a PLANNED sprint
  const backlogItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return items
      .filter((item) => {
        const inPlanned = Boolean(item.sprintId && plannedSprintIds.has(item.sprintId));
        const inBacklog = item.status === 'BACKLOG' && !item.sprintId;
        if (!inBacklog && !inPlanned && !(isScrum && item.status === 'BACKLOG')) {
          return false;
        }
        if (scopeFilter === 'BACKLOG_ONLY' && item.sprintId) return false;
        if (scopeFilter !== 'ALL' && scopeFilter !== 'BACKLOG_ONLY' && item.sprintId !== scopeFilter) {
          return false;
        }
        if (q) {
          const matchesTitle = item.title.toLowerCase().includes(q);
          const matchesKey = item.itemKey.toLowerCase().includes(q);
          if (!matchesTitle && !matchesKey) return false;
        }
        return true;
      })
      .sort((a, b) => {
        const pa = a.position ?? Number.MAX_SAFE_INTEGER;
        const pb = b.position ?? Number.MAX_SAFE_INTEGER;
        if (pa !== pb) return pa - pb;
        return new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime();
      });
  }, [items, plannedSprintIds, isScrum, scopeFilter, searchQuery]);

  const totalPoints = useMemo(
    () => backlogItems.reduce((sum, it) => sum + (it.storyPoints ?? 0), 0),
    [backlogItems]
  );

  const unestimatedCount = useMemo(
    () => backlogItems.filter((it) => it.storyPoints === null || it.storyPoints === undefined).length,
    [backlogItems]
  );

  const handleQuickCreate = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedProject || !newTitle.trim()) return;
    setCreating(true);
    try {
      const targetSprint = isScrum && newSprintId ? newSprintId : undefined;
      const created = await itemApi.createItem(selectedProject.id, {
        title: newTitle.trim(),
        type: newType,
        status: targetSprint ? 'TODO' : 'BACKLOG',
        sprintId: targetSprint,
        position: backlogItems.length,
      });
      setItems((prev) => [...prev, created]);
      setNewTitle('');
      setShowQuickCreate(false);
      showSuccess(t('backlog.createdToast', { key: created.itemKey }));
    } catch (err) {
      showError(err, t('backlog.createError'));
    } finally {
      setCreating(false);
    }
  };

  // RBAC: send ONLY storyPoints/clearStoryPoints and version so DEV can estimate without FORBIDDEN_ROLE
  const handleChangePoints = async (item: BacklogItem, rawValue: string) => {
    if (!rawValue) {
      if (item.storyPoints === null || item.storyPoints === undefined) return;
      try {
        const updated = await itemApi.updateItem(item.id, {
          clearStoryPoints: true,
          version: item.version,
        });
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      } catch (err) {
        showError(err, t('backlog.clearPointsError'));
      }
      return;
    }
    const points = Number(rawValue);
    try {
      const updated = await itemApi.updateItem(item.id, {
        storyPoints: points,
        version: item.version,
      });
      setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
    } catch (err) {
      showError(err, t('backlog.updatePointsError'));
    }
  };

  const handleAssignSprint = async (item: BacklogItem, nextSprintId: string) => {
    try {
      const updated = await itemApi.updateItem(item.id, {
        ...(nextSprintId ? { sprintId: nextSprintId } : { unassignSprint: true }),
        version: item.version,
      });
      setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      if (nextSprintId) {
        const sprintName = sprintById.get(nextSprintId)?.name ?? 'sprint';
        showSuccess(t('backlog.sprintAssigned', { key: updated.itemKey, sprint: sprintName }));
      } else {
        showSuccess(t('backlog.sprintCleared', { key: updated.itemKey }));
      }
    } catch (err) {
      showError(err, t('backlog.sprintError'));
    }
  };

  const handleAssignMember = async (item: BacklogItem, nextAssigneeId: string) => {
    try {
      const updated = await itemApi.updateItem(item.id, {
        ...(nextAssigneeId ? { assigneeId: nextAssigneeId } : { unassign: true }),
        version: item.version,
      });
      setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
      showSuccess(
        nextAssigneeId
          ? t('backlog.memberAssigned', { key: updated.itemKey, member: updated.assigneeName ?? t('backlog.memberFallback') })
          : t('backlog.memberUnassigned', { key: updated.itemKey })
      );
    } catch (err) {
      showError(err, t('backlog.assignError'));
    }
  };

  const toggleSelect = (id: string) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const allSelected = backlogItems.length > 0 && backlogItems.every((i) => selectedIds.includes(i.id));

  const handleBulkUpdate = async (
    patch: { sprintId?: string; unassignSprint?: boolean; priority?: Priority; assigneeId?: string },
    label: string
  ) => {
    if (selectedIds.length === 0) return;
    setBulkBusy(true);
    try {
      const targets = backlogItems.filter((it) => selectedIds.includes(it.id));
      const results = await Promise.allSettled(
        targets.map((it) => itemApi.updateItem(it.id, { ...patch, version: it.version }))
      );
      const succeeded: BacklogItem[] = [];
      let firstError: unknown = null;
      let failedCount = 0;
      for (const res of results) {
        if (res.status === 'fulfilled') {
          succeeded.push(res.value);
        } else {
          failedCount++;
          if (firstError === null) firstError = res.reason;
        }
      }
      if (succeeded.length > 0) {
        const byId = new Map(succeeded.map((u) => [u.id, u]));
        setItems((prev) => prev.map((it) => byId.get(it.id) ?? it));
      }
      if (failedCount === 0) {
        setSelectedIds([]);
        showSuccess(t('backlog.bulkUpdated', { count: succeeded.length, label }));
      } else {
        setSelectedIds((prev) => prev.filter((id) => !succeeded.some((u) => u.id === id)));
        showError(
          firstError,
          t('backlog.bulkPartial', { ok: succeeded.length, failed: failedCount, label })
        );
        void loadData();
      }
    } finally {
      setBulkBusy(false);
    }
  };

  const handleMove = async (index: number, direction: -1 | 1) => {
    const targetIndex = index + direction;
    if (targetIndex < 0 || targetIndex >= backlogItems.length) return;
    const current = backlogItems[index];
    const neighbor = backlogItems[targetIndex];
    const posCurrent = current.position ?? index;
    const posNeighbor = neighbor.position ?? targetIndex;
    const nextPosCurrent = posCurrent === posNeighbor ? targetIndex : posNeighbor;
    const nextPosNeighbor = posCurrent === posNeighbor ? index : posCurrent;

    try {
      const [u1, u2] = await Promise.all([
        itemApi.updateItem(current.id, { position: nextPosCurrent, version: current.version }),
        itemApi.updateItem(neighbor.id, { position: nextPosNeighbor, version: neighbor.version }),
      ]);
      setItems((prev) =>
        prev.map((it) => (it.id === u1.id ? u1 : it.id === u2.id ? u2 : it))
      );
    } catch (err) {
      showError(err, t('backlog.reorderError'));
    }
  };

  const handleTransition = useCallback(
    async (item: BacklogItem, targetStatus: ItemStatus): Promise<BacklogItem | null> => {
      try {
        const updated = await itemApi.transitionItem(item.id, {
          targetStatus,
          version: item.version,
        });
        setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
        return updated;
      } catch (err) {
        showError(err, t('backlog.transitionError'));
        return null;
      }
    },
    [showError, t]
  );

  const handleItemDeleted = useCallback(
    (deleted: BacklogItem) => {
      setItems((prev) => prev.filter((it) => it.id !== deleted.id));
      showUndo(
        t('backlog.deletedToast', { key: deleted.itemKey }),
        async () => {
          try {
            const restored = await itemApi.restoreItem(deleted.id);
            setItems((prev) => [...prev, restored]);
          } catch (err) {
            showError(err, t('backlog.restoreError'));
          }
        },
        5000
      );
    },
    [showError, showUndo, t]
  );

  if (loadingProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        {t('backlog.loadingProject')}
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">{t('backlog.noProjectTitle')}</h1>
          <p className="mt-2 text-sm text-text-secondary">
            {t('backlog.noProjectSubtitle')}
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              to="/"
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app"
            >
              {t('common.backHome')}
            </Link>
            <button
              type="button"
              onClick={() => openModal(selectedTeam ? 'project' : 'team')}
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover cursor-pointer"
            >
              {selectedTeam ? t('backlog.createProject') : t('backlog.createTeam')}
            </button>
          </div>
        </div>
      </div>
    );
  }

  const members =
    teams.find((t) => t.id === selectedProject.teamId)?.members ?? selectedTeam?.members ?? [];

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-5">
      {/* Cabecera */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <ListTodo className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('backlog.title')}</h1>
            <span className="rounded border border-border-subtle bg-surface px-2 py-0.5 text-[11px] font-medium text-text-secondary">
              {METHODOLOGY_LABELS[selectedProject.methodology]}
            </span>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {t('backlog.countTasks', { count: backlogItems.length })}
            {showPoints && (
              <>
                {' · '}
                <strong className="text-text-primary tabular-nums">{totalPoints} pts</strong>
                {unestimatedCount > 0 && (
                  <span className="ml-1 text-amber-700 dark:text-amber-400">
                    {t('backlog.unestimated', { count: unestimatedCount })}
                  </span>
                )}
              </>
            )}
          </p>
        </div>

        {canEdit && (
          <button
            type="button"
            onClick={() => setShowQuickCreate((prev) => !prev)}
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white transition-colors hover:bg-accent-hover cursor-pointer"
          >
            <Plus className="h-4 w-4" />
            {t('backlog.newTask')}
          </button>
        )}
      </div>

      {/* Formulario rápido de creación */}
      {showQuickCreate && canEdit && (
        <form
          onSubmit={handleQuickCreate}
          className="flex flex-wrap items-center gap-2.5 rounded-lg border border-accent/40 bg-surface p-3"
        >
          <input
            type="text"
            required
            autoFocus
            value={newTitle}
            onChange={(e) => setNewTitle(e.target.value)}
            placeholder={t('backlog.titlePlaceholder')}
            className="min-w-[220px] flex-1 rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
          />
          <select
            value={newType}
            onChange={(e) => setNewType(e.target.value as ItemType)}
            aria-label={t('backlog.typeAria')}
            className="rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
          >
            <option value="TASK">{getTypeLabel('TASK')}</option>
            <option value="STORY">{getTypeLabel('STORY')}</option>
            <option value="BUG">{getTypeLabel('BUG')}</option>
          </select>
          {isScrum && assignableSprints.length > 0 && (
            <select
              value={newSprintId}
              onChange={(e) => setNewSprintId(e.target.value)}
              aria-label={t('backlog.sprintAria')}
              className="rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
            >
              <option value="">{t('backlog.noSprintOption')}</option>
              {assignableSprints.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({getSprintStatusLabel(s.status)})
                </option>
              ))}
            </select>
          )}
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => {
                setShowQuickCreate(false);
                setNewTitle('');
              }}
              className="rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
            >
              {t('common.cancel')}
            </button>
            <button
              type="submit"
              disabled={creating || !newTitle.trim()}
              className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
            >
              {creating && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
              {t('common.create')}
            </button>
          </div>
        </form>
      )}

      {/* Filtros de alcance */}
      {isScrum && (
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setScopeFilter('ALL')}
            className={`rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
              scopeFilter === 'ALL'
                ? 'border-accent bg-accent/10 text-accent'
                : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
            }`}
          >
            {t('backlog.scopeAll')}
          </button>
          <button
            type="button"
            onClick={() => setScopeFilter('BACKLOG_ONLY')}
            className={`rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
              scopeFilter === 'BACKLOG_ONLY'
                ? 'border-accent bg-accent/10 text-accent'
                : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
            }`}
          >
            {t('backlog.scopeOnly')}
          </button>
          {plannedSprints.map((s) => (
            <button
              key={s.id}
              type="button"
              onClick={() => setScopeFilter(s.id)}
              className={`rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                scopeFilter === s.id
                  ? 'border-accent bg-accent/10 text-accent'
                  : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
              }`}
            >
              {s.name}
            </button>
          ))}
        </div>
      )}

      {/* Tabla priorizada */}
      <div className="overflow-x-auto rounded-lg border border-border-subtle bg-surface">
        {loading ? (
          <div className="flex items-center justify-center p-10 text-sm text-text-secondary">
            <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
            {t('backlog.loading')}
          </div>
        ) : backlogItems.length === 0 ? (
          <div className="p-10 text-center">
            <p className="text-sm font-medium text-text-primary">{t('backlog.emptyTitle')}</p>
            <p className="mt-1 text-xs text-text-secondary">
              {canEdit
                ? isScrum
                  ? t('backlog.emptyScrum')
                  : t('backlog.emptyOther')
                : t('backlog.emptyReadOnly')}
            </p>
          </div>
        ) : (
          <table className="w-full min-w-[760px] border-collapse text-left text-xs">
            <thead>
              <tr className="border-b border-border-subtle bg-app/70 text-[11px] font-semibold uppercase tracking-wide text-text-secondary">
                {canEdit && (
                  <th className="w-8 px-2 py-2.5">
                    <input
                      type="checkbox"
                      checked={allSelected}
                      onChange={() =>
                        setSelectedIds(allSelected ? [] : backlogItems.map((i) => i.id))
                      }
                      aria-label={t('backlog.selectAllAria')}
                      className="h-3.5 w-3.5 accent-accent cursor-pointer"
                    />
                  </th>
                )}
                {canEdit && <th className="w-14 px-2 py-2.5">{t('backlog.colOrder')}</th>}
                <th className="w-20 px-2 py-2.5">{t('backlog.colKey')}</th>
                <th className="min-w-[220px] px-3 py-2.5">{t('backlog.colTitle')}</th>
                <th className="w-20 px-2 py-2.5">{t('backlog.colType')}</th>
                <th className="w-20 px-2 py-2.5">{t('backlog.colPriority')}</th>
                <th className="w-24 px-2 py-2.5">{t('backlog.colStatus')}</th>
                {showPoints && <th className="w-20 px-2 py-2.5">{t('backlog.colPoints')}</th>}
                {isScrum && <th className="w-36 px-2 py-2.5">{t('backlog.colSprint')}</th>}
                <th className="w-32 px-2 py-2.5">{t('backlog.colAssignee')}</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border-subtle">
              {backlogItems.map((item, idx) => (
                <tr key={item.id} className="transition-colors hover:bg-app/50">
                  {canEdit && (
                    <td className="px-3 py-2">
                      <input
                        type="checkbox"
                        checked={selectedIds.includes(item.id)}
                        onChange={() => toggleSelect(item.id)}
                        aria-label={t('backlog.selectItemAria', { key: item.itemKey })}
                        className="h-3.5 w-3.5 accent-accent cursor-pointer"
                      />
                    </td>
                  )}
                  {canEdit && (
                    <td className="px-3 py-2">
                      <div className="flex items-center gap-0.5">
                        <button
                          type="button"
                          disabled={idx === 0}
                          onClick={() => void handleMove(idx, -1)}
                          title={t('backlog.moveUp')}
                          aria-label={t('backlog.moveUp')}
                          className="rounded p-1 text-text-secondary hover:bg-app hover:text-text-primary disabled:opacity-30 cursor-pointer"
                        >
                          <ArrowUp className="h-3.5 w-3.5" />
                        </button>
                        <button
                          type="button"
                          disabled={idx === backlogItems.length - 1}
                          onClick={() => void handleMove(idx, 1)}
                          title={t('backlog.moveDown')}
                          aria-label={t('backlog.moveDown')}
                          className="rounded p-1 text-text-secondary hover:bg-app hover:text-text-primary disabled:opacity-30 cursor-pointer"
                        >
                          <ArrowDown className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </td>
                  )}
                  <td className="px-3 py-2 font-mono text-[11px] text-text-secondary">
                    {item.itemKey}
                  </td>
                  <td className="px-3 py-2">
                    <button
                      type="button"
                      onClick={() => setActiveItemId(item.id)}
                      className="flex items-center gap-2 text-left font-medium text-text-primary hover:text-accent cursor-pointer"
                    >
                      <span className="line-clamp-1">{item.title}</span>
                      {item.isBlocked && (
                        <AlertOctagon
                          className="h-3.5 w-3.5 shrink-0 text-rose-600 dark:text-rose-400"
                          aria-label={t('backlog.blockedAria')}
                        />
                      )}
                      {(item.openBlockerCount ?? 0) > 0 && (
                        <span
                          title={t('backlog.depTooltip', { count: item.openBlockerCount ?? 0 })}
                          className="ao-badge-warn shrink-0 rounded border px-1 py-0.5 text-[10px] font-medium tabular-nums"
                        >
                          {t('backlog.depShort', { count: item.openBlockerCount ?? 0 })}
                        </span>
                      )}
                    </button>
                  </td>
                  <td className="px-3 py-2">
                    <span
                      className={`inline-block rounded border px-1.5 py-0.5 text-[10px] font-medium ${TYPE_BADGE_CLASSES[item.type]}`}
                    >
                      {getTypeLabel(item.type)}
                    </span>
                  </td>
                  <td className="px-3 py-2 text-text-secondary">
                    {getPriorityLabel(item.priority)}
                  </td>
                  <td className="px-3 py-2">
                    <span className="rounded border border-border-subtle bg-app px-1.5 py-0.5 text-[10px] font-medium text-text-primary">
                      {getStatusLabel(item.status)}
                    </span>
                  </td>
                  {showPoints && (
                    <td className="px-3 py-2">
                      <select
                        value={item.storyPoints ?? ''}
                        onChange={(e) => void handleChangePoints(item, e.target.value)}
                        aria-label={t('backlog.pointsAria', { key: item.itemKey })}
                        className="rounded border border-border-subtle bg-app px-2 py-1 text-xs tabular-nums text-text-primary outline-none focus:border-accent cursor-pointer"
                      >
                        <option value="">—</option>
                        {FIBONACCI_POINTS.map((pt) => (
                          <option key={pt} value={pt}>
                            {pt}
                          </option>
                        ))}
                      </select>
                    </td>
                  )}
                  {isScrum && (
                    <td className="px-3 py-2">
                      {canEdit ? (
                        <select
                          value={item.sprintId ?? ''}
                          onChange={(e) => void handleAssignSprint(item, e.target.value)}
                          aria-label={t('backlog.sprintForAria', { key: item.itemKey })}
                          className="w-full rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
                        >
                          <option value="">{t('backlog.noSprint')}</option>
                          {assignableSprints.map((s) => (
                            <option key={s.id} value={s.id}>
                              {s.name}
                            </option>
                          ))}
                        </select>
                      ) : (
                        <span className="text-text-secondary">
                          {item.sprintId ? sprintById.get(item.sprintId)?.name ?? 'Sprint' : t('backlog.noSprint')}
                        </span>
                      )}
                    </td>
                  )}
                  <td className="px-3 py-2">
                    {canEdit ? (
                      <div className="flex items-center gap-1.5">
                        {item.assigneeName && <Avatar name={item.assigneeName} size="xs" />}
                        <select
                          value={item.assigneeId ?? ''}
                          onChange={(e) => void handleAssignMember(item, e.target.value)}
                          aria-label={t('backlog.assigneeForAria', { key: item.itemKey })}
                          className="w-full min-w-[120px] rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
                        >
                          <option value="">{t('backlog.unassigned')}</option>
                          {members.map((m) => (
                            <option key={m.userId} value={m.userId}>
                              {m.name}
                            </option>
                          ))}
                        </select>
                      </div>
                    ) : item.assigneeName ? (
                      <div className="flex items-center gap-1.5">
                        <Avatar name={item.assigneeName} size="xs" />
                        <span className="truncate text-text-secondary">{item.assigneeName}</span>
                      </div>
                    ) : (
                      <span className="text-text-secondary/60">{t('backlog.unassigned')}</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {/* Barra flotante de acciones masivas */}
      {canEdit && selectedIds.length > 0 && (
        <div className="ao-popover fixed bottom-5 left-1/2 z-30 flex -translate-x-1/2 flex-wrap items-center gap-2 rounded-lg border border-border-subtle bg-surface-elevated px-4 py-2.5 text-xs ring-1 ring-black/5 dark:ring-white/5">
          <span className="font-semibold text-text-primary tabular-nums">
            {t(selectedIds.length === 1 ? 'backlog.selectedOne' : 'backlog.selectedMany', { count: selectedIds.length })}
          </span>
          <span className="h-4 w-px bg-border-subtle" />
          <select
            disabled={bulkBusy}
            defaultValue=""
            onChange={(e) => {
              const v = e.target.value;
              e.target.value = '';
              if (!v) return;
              if (v === '__BACKLOG__') {
                void handleBulkUpdate({ unassignSprint: true }, 'Backlog');
              } else {
                void handleBulkUpdate({ sprintId: v }, 'Sprint');
              }
            }}
            aria-label={t('backlog.bulkSprintAria')}
            className="rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none"
          >
            <option value="">{t('backlog.bulkMoveTo')}</option>
            <option value="__BACKLOG__">{t('backlog.noSprintOption')}</option>
            {assignableSprints.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
          <select
            disabled={bulkBusy}
            defaultValue=""
            onChange={(e) => {
              const v = e.target.value as Priority | '';
              e.target.value = '';
              if (!v) return;
              void handleBulkUpdate({ priority: v }, getPriorityLabel(v));
            }}
            aria-label={t('backlog.bulkPriorityAria')}
            className="rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none"
          >
            <option value="">{t('backlog.bulkPriority')}</option>
            {(['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as Priority[]).map((p) => (
              <option key={p} value={p}>
                {getPriorityLabel(p)}
              </option>
            ))}
          </select>
          <select
            disabled={bulkBusy}
            defaultValue=""
            onChange={(e) => {
              const v = e.target.value;
              e.target.value = '';
              if (!v) return;
              void handleBulkUpdate({ assigneeId: v }, t('backlog.colAssignee'));
            }}
            aria-label={t('backlog.bulkAssigneeAria')}
            className="rounded border border-border-subtle bg-app px-2 py-1 text-xs text-text-primary outline-none"
          >
            <option value="">{t('backlog.bulkAssignTo')}</option>
            {members.map((m) => (
              <option key={m.userId} value={m.userId}>
                {m.name}
              </option>
            ))}
          </select>
          <button
            type="button"
            onClick={() => setSelectedIds([])}
            className="ml-1 inline-flex items-center rounded p-1 text-text-secondary hover:bg-app hover:text-text-primary cursor-pointer"
            title={t('backlog.deselect')}
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      <TaskDetailDrawer
        itemId={activeItemId}
        project={selectedProject}
        members={members}
        onClose={() => setActiveItemId(null)}
        onItemChanged={(updated) => {
          setItems((prev) => prev.map((it) => (it.id === updated.id ? updated : it)));
        }}
        onItemDeleted={handleItemDeleted}
        onTransition={handleTransition}
      />
    </div>
  );
}
