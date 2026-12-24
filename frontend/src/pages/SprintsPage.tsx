import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  ArrowRight,
  CheckCircle2,
  ClipboardCopy,
  IterationCcw,
  Loader2,
  MessageCircle,
  Pencil,
  Play,
  Plus,
  Square,
  Trash2,
  X,
} from 'lucide-react';
import { ApiError } from '../api/client';
import { chatApi, itemApi, sprintApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import {
  canManageSprints,
  formatDateOnly,
  getRetroCategoryLabel,
  getSprintStatusLabel,
  getStatusLabel,
  toLocalDateInput,
} from '../utils/methodology';
import type {
  BacklogItem,
  CarryOverTarget,
  RetroCategory,
  RetroNote,
  Sprint,
  SprintStatus,
} from '../types/api';

const SPRINT_BADGE_CLASSES: Record<SprintStatus, string> = {
  ACTIVE: 'border-accent/40 bg-accent/10 text-accent',
  PLANNED: 'ao-badge-info',
  CLOSED: 'border-border-subtle bg-app text-text-secondary',
};

const RETRO_COLUMNS: { category: RetroCategory; accent: string }[] = [
  { category: 'WENT_WELL', accent: 'text-emerald-700 dark:text-emerald-400' },
  { category: 'TO_IMPROVE', accent: 'text-amber-700 dark:text-amber-400' },
  { category: 'ACTION_ITEM', accent: 'text-accent' },
];

export function SprintsPage() {
  const { selectedTeam, selectedProject, loadingProject, openModal } = useWorkspace();
  const { showError, showSuccess } = useToast();
  const { t } = useI18n();

  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [items, setItems] = useState<BacklogItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [actionError, setActionError] = useState<{ message: string; actionHint?: string } | null>(null);

  // Create / edit sprint modal
  const [createOpen, setCreateOpen] = useState(false);
  const [editingSprint, setEditingSprint] = useState<Sprint | null>(null);
  const [name, setName] = useState('');
  const [goal, setGoal] = useState('');
  const [startDate, setStartDate] = useState(() => toLocalDateInput(new Date()));
  const [endDate, setEndDate] = useState(() => {
    const d = new Date();
    d.setDate(d.getDate() + 14);
    return toLocalDateInput(d);
  });
  const [creating, setCreating] = useState(false);
  const [deletingId, setDeletingId] = useState<string | null>(null);

  // Starting sprint state
  const [startingId, setStartingId] = useState<string | null>(null);

  // Close sprint modal (mandatory carry-over)
  const [closingSprint, setClosingSprint] = useState<Sprint | null>(null);
  const [carryOverTarget, setCarryOverTarget] = useState<CarryOverTarget>('BACKLOG');
  const [nextSprintId, setNextSprintId] = useState('');
  const [publishSummaryOnClose, setPublishSummaryOnClose] = useState(true);
  const [closingBusy, setClosingBusy] = useState(false);
  const [publishingSprintId, setPublishingSprintId] = useState<string | null>(null);

  // Retro board
  const [retroSprintId, setRetroSprintId] = useState<string>('');
  const [retroNotes, setRetroNotes] = useState<RetroNote[]>([]);
  const [loadingRetro, setLoadingRetro] = useState(false);
  const [retroDrafts, setRetroDrafts] = useState<Record<RetroCategory, string>>({
    WENT_WELL: '',
    TO_IMPROVE: '',
    ACTION_ITEM: '',
  });
  const [addingRetro, setAddingRetro] = useState<RetroCategory | null>(null);
  const [convertingNoteId, setConvertingNoteId] = useState<string | null>(null);

  const canManage = canManageSprints(selectedProject?.myRole);

  const dataReqIdRef = useRef(0);
  const retroReqIdRef = useRef(0);

  const loadData = useCallback(async () => {
    const reqId = ++dataReqIdRef.current;
    if (!selectedProject?.id || selectedProject.methodology !== 'SCRUM') {
      setSprints([]);
      setItems([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const [sprintsData, itemsData] = await Promise.all([
        sprintApi.listSprints(selectedProject.id),
        itemApi.listItems(selectedProject.id),
      ]);
      if (reqId !== dataReqIdRef.current) return;
      setSprints(sprintsData);
      setItems(itemsData);
      setRetroSprintId((prev) => {
        if (prev && sprintsData.some((s) => s.id === prev)) return prev;
        const active = sprintsData.find((s) => s.status === 'ACTIVE');
        const closed = sprintsData.find((s) => s.status === 'CLOSED');
        return active?.id ?? closed?.id ?? sprintsData[0]?.id ?? '';
      });
    } catch (err) {
      if (reqId !== dataReqIdRef.current) return;
      showError(err, t('sprints.loadError'));
    } finally {
      if (reqId === dataReqIdRef.current) {
        setLoading(false);
      }
    }
  }, [selectedProject?.id, selectedProject?.methodology, showError, t]);

  useEffect(() => {
    setActionError(null);
    void loadData();
  }, [loadData]);

  const loadRetro = useCallback(async (sprintId: string) => {
    const reqId = ++retroReqIdRef.current;
    if (!sprintId) {
      setRetroNotes([]);
      setLoadingRetro(false);
      return;
    }
    setLoadingRetro(true);
    try {
      const notes = await sprintApi.listRetroNotes(sprintId);
      if (reqId !== retroReqIdRef.current) return;
      setRetroNotes(notes);
    } catch (err) {
      if (reqId !== retroReqIdRef.current) return;
      showError(err, t('sprints.retroLoadError'));
    } finally {
      if (reqId === retroReqIdRef.current) {
        setLoadingRetro(false);
      }
    }
  }, [showError, t]);

  useEffect(() => {
    void loadRetro(retroSprintId);
  }, [retroSprintId, loadRetro]);

  const itemsBySprint = useMemo(() => {
    const map = new Map<string, BacklogItem[]>();
    for (const item of items) {
      if (!item.sprintId) continue;
      const list = map.get(item.sprintId) ?? [];
      list.push(item);
      map.set(item.sprintId, list);
    }
    return map;
  }, [items]);

  const plannedSprints = useMemo(
    () => sprints.filter((s) => s.status === 'PLANNED'),
    [sprints]
  );

  useEffect(() => {
    if (!closingSprint) return;
    if (nextSprintId && !plannedSprints.some((s) => s.id === nextSprintId)) {
      setNextSprintId(plannedSprints[0]?.id ?? '');
    }
  }, [closingSprint, plannedSprints, nextSprintId]);

  const orderedSprints = useMemo(() => {
    const rank: Record<SprintStatus, number> = { ACTIVE: 0, PLANNED: 1, CLOSED: 2 };
    return [...sprints].sort((a, b) => {
      if (rank[a.status] !== rank[b.status]) return rank[a.status] - rank[b.status];
      return b.startDate.localeCompare(a.startDate);
    });
  }, [sprints]);

  const openCreateSprintModal = () => {
    setEditingSprint(null);
    setName('');
    setGoal('');
    const today = new Date();
    setStartDate(toLocalDateInput(today));
    const twoWeeks = new Date(today);
    twoWeeks.setDate(twoWeeks.getDate() + 14);
    setEndDate(toLocalDateInput(twoWeeks));
    setCreateOpen(true);
    setActionError(null);
  };

  const openEditSprintModal = (sprint: Sprint) => {
    setEditingSprint(sprint);
    setName(sprint.name);
    setGoal(sprint.goal ?? '');
    setStartDate(sprint.startDate);
    setEndDate(sprint.endDate);
    setCreateOpen(true);
    setActionError(null);
  };

  const handleSaveSprint = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedProject || !name.trim()) return;
    setCreating(true);
    setActionError(null);
    try {
      if (editingSprint) {
        const updated = await sprintApi.updateSprint(editingSprint.id, {
          name: name.trim(),
          goal: goal.trim(),
          startDate,
          endDate,
        });
        setSprints((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
        setCreateOpen(false);
        setEditingSprint(null);
        showSuccess(t('sprints.updatedToast', { name: updated.name }));
      } else {
        const created = await sprintApi.createSprint(selectedProject.id, {
          name: name.trim(),
          goal: goal.trim() || undefined,
          startDate,
          endDate,
        });
        setSprints((prev) => [...prev, created]);
        setCreateOpen(false);
        setName('');
        setGoal('');
        showSuccess(t('sprints.createdToast', { name: created.name }));
      }
    } catch (err) {
      if (err instanceof ApiError) {
        setActionError({ message: err.message, actionHint: err.actionHint });
      }
      showError(err, editingSprint ? t('sprints.updateError') : t('sprints.createError'));
    } finally {
      setCreating(false);
    }
  };

  const handleDeleteSprint = async (sprint: Sprint) => {
    if (!window.confirm(t('sprints.deleteConfirm', { name: sprint.name }))) {
      return;
    }
    setDeletingId(sprint.id);
    setActionError(null);
    try {
      await sprintApi.deleteSprint(sprint.id);
      showSuccess(t('sprints.deletedToast', { name: sprint.name }));
      await loadData();
    } catch (err) {
      if (err instanceof ApiError) {
        setActionError({ message: err.message, actionHint: err.actionHint });
      }
      showError(err, t('sprints.deleteError'));
    } finally {
      setDeletingId(null);
    }
  };

  const handleStartSprint = async (sprint: Sprint) => {
    setStartingId(sprint.id);
    setActionError(null);
    try {
      const started = await sprintApi.startSprint(sprint.id);
      setSprints((prev) => prev.map((s) => (s.id === started.id ? started : s)));
      setRetroSprintId(started.id);
      showSuccess(t('sprints.startedToast', { name: started.name }));
    } catch (err) {
      if (err instanceof ApiError) {
        setActionError({ message: err.message, actionHint: err.actionHint });
      }
      showError(err, t('sprints.startError'));
    } finally {
      setStartingId(null);
    }
  };

  const openCloseModal = (sprint: Sprint) => {
    setClosingSprint(sprint);
    setCarryOverTarget('BACKLOG');
    setNextSprintId(plannedSprints[0]?.id ?? '');
    setActionError(null);
  };

  const buildSprintSummaryMarkdown = (sprint: Sprint) => {
    const sprintItems = itemsBySprint.get(sprint.id) ?? [];
    const done = sprintItems.filter((i) => i.status === 'DONE');
    const inProgress = sprintItems.filter((i) => i.status === 'IN_PROGRESS' || i.status === 'IN_REVIEW');
    const pending = sprintItems.filter((i) => i.status !== 'DONE');
    const blocked = sprintItems.filter((i) => i.isBlocked);
    const totalPts = sprintItems.reduce((acc, i) => acc + (i.storyPoints ?? 0), 0);
    const donePts = done.reduce((acc, i) => acc + (i.storyPoints ?? 0), 0);
    const retroForSprint = sprint.id === retroSprintId ? retroNotes : [];

    return [
      t('sprints.summaryMinutesTitle', { name: sprint.name, status: getSprintStatusLabel(sprint.status) }),
      sprint.goal ? t('sprints.summaryGoal', { goal: sprint.goal }) : '',
      t('sprints.summaryStats', { donePts, totalPts, done: done.length, pending: pending.length }),
      '',
      t('sprints.summaryDoneHeading', { count: done.length }),
      ...(done.length > 0
        ? done.map((i) => `- **${i.itemKey}** ${i.title}${i.latestCommitUrl ? ` — [${t('sprints.summaryViewCode')}](${i.latestCommitUrl})` : ''}`)
        : [t('sprints.summaryNone')]),
      '',
      t('sprints.summaryPendingHeading', { count: inProgress.length }),
      ...(inProgress.length > 0
        ? inProgress.map((i) => `- **${i.itemKey}** ${i.title} (${getStatusLabel(i.status)})`)
        : [t('sprints.summaryNone')]),
      ...(blocked.length > 0
        ? ['', t('sprints.summaryBlockedHeading', { count: blocked.length }), ...blocked.map((i) => `- **${i.itemKey}** ${i.title}: ${i.blockReason || t('sprints.summaryNoReason')}`)]
        : []),
      ...(retroForSprint.length > 0
        ? [
            '',
            t('sprints.summaryRetroHeading', { count: retroForSprint.length }),
            ...retroForSprint.slice(0, 6).map((n) => `- [${getRetroCategoryLabel(n.category)}] ${n.content}`),
          ]
        : []),
    ]
      .filter((l, idx, arr) => !(l === '' && arr[idx - 1] === ''))
      .join('\n');
  };

  const handlePublishSprintSummary = async (sprint: Sprint) => {
    if (!selectedTeam?.id || !selectedProject?.id) return;
    setPublishingSprintId(sprint.id);
    try {
      await chatApi.sendMessage(selectedTeam.id, {
        channelType: 'PROJECT',
        projectId: selectedProject.id,
        content: buildSprintSummaryMarkdown(sprint),
      });
      showSuccess(t('sprints.publishedToast', { name: sprint.name, project: selectedProject.name }));
    } catch (err) {
      showError(err, t('sprints.publishError'));
    } finally {
      setPublishingSprintId(null);
    }
  };

  const handleCloseSprint = async (e: FormEvent) => {
    e.preventDefault();
    if (!closingSprint) return;
    if (carryOverTarget === 'SPRINT' && !nextSprintId) {
      setActionError({
        message: t('sprints.closeSelectSprintErr'),
        actionHint: t('sprints.closeSelectSprintHint'),
      });
      return;
    }
    setClosingBusy(true);
    setActionError(null);
    try {
      const summaryMd = buildSprintSummaryMarkdown({ ...closingSprint, status: 'CLOSED' });
      await sprintApi.closeSprint(closingSprint.id, {
        carryOverTarget,
        nextSprintId: carryOverTarget === 'SPRINT' ? nextSprintId : undefined,
      });
      if (publishSummaryOnClose && selectedTeam?.id && selectedProject?.id) {
        await chatApi
          .sendMessage(selectedTeam.id, {
            channelType: 'PROJECT',
            projectId: selectedProject.id,
            content: summaryMd,
          })
          .catch(() => {});
      }
      showSuccess(
        publishSummaryOnClose
          ? t('sprints.closedWithSummaryToast', { name: closingSprint.name })
          : t('sprints.closedToast', { name: closingSprint.name })
      );
      setClosingSprint(null);
      await loadData();
    } catch (err) {
      if (err instanceof ApiError) {
        setActionError({ message: err.message, actionHint: err.actionHint });
      }
      showError(err, t('sprints.closeError'));
    } finally {
      setClosingBusy(false);
    }
  };

  const handleAddRetro = async (e: FormEvent, category: RetroCategory) => {
    e.preventDefault();
    const content = retroDrafts[category].trim();
    if (!retroSprintId || !content) return;
    setAddingRetro(category);
    try {
      const note = await sprintApi.addRetroNote(retroSprintId, { category, content });
      setRetroNotes((prev) => [...prev, note]);
      setRetroDrafts((prev) => ({ ...prev, [category]: '' }));
    } catch (err) {
      showError(err, t('sprints.retroAddError'));
    } finally {
      setAddingRetro(null);
    }
  };

  const handleConvertRetroNote = async (note: RetroNote) => {
    if (!retroSprintId) return;
    setConvertingNoteId(note.id);
    try {
      const updated = await sprintApi.convertRetroNote(retroSprintId, note.id);
      setRetroNotes((prev) => prev.map((n) => (n.id === updated.id ? updated : n)));
      showSuccess(t('sprints.retroConvertedToast', { key: updated.convertedItemKey ?? '' }));
      await loadData();
    } catch (err) {
      showError(err, t('sprints.retroConvertError'));
    } finally {
      setConvertingNoteId(null);
    }
  };

  const handleCopySprintSummary = async (sprint: Sprint) => {
    const lines = buildSprintSummaryMarkdown(sprint);

    try {
      await navigator.clipboard.writeText(lines);
      showSuccess(t('sprints.summaryCopiedToast', { name: sprint.name }));
    } catch {
      showError(new Error(t('sprints.summaryCopyError')));
    }
  };

  if (loadingProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        {t('sprints.loadingProject')}
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">{t('sprints.noProjectTitle')}</h1>
          <p className="mt-2 text-sm text-text-secondary">
            {t('sprints.noProjectSubtitle')}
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
              {selectedTeam ? t('sprints.createProject') : t('sprints.createTeam')}
            </button>
          </div>
        </div>
      </div>
    );
  }

  if (selectedProject.methodology !== 'SCRUM') {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <div className="mx-auto flex h-10 w-10 items-center justify-center rounded-md border border-border-subtle bg-app text-text-secondary">
            <IterationCcw className="h-5 w-5" />
          </div>
          <h1 className="mt-4 text-base font-semibold">{t('sprints.scrumOnlyTitle')}</h1>
          <p className="mt-2 text-sm text-text-secondary">
            {t('sprints.scrumOnlyBody', { name: selectedProject.name, methodology: selectedProject.methodology })}
          </p>
          <div className="mt-5 flex justify-center gap-2">
            <Link
              to="/"
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-text-primary hover:bg-app"
            >
              {t('sprints.goHome')}
            </Link>
            <Link
              to="/settings"
              className="rounded-md bg-accent px-3.5 py-2 text-sm font-medium text-white hover:bg-accent-hover"
            >
              {t('sprints.openSettings')}
            </Link>
          </div>
        </div>
      </div>
    );
  }

  const closingItems = closingSprint ? itemsBySprint.get(closingSprint.id) ?? [] : [];
  const pendingToCarry = closingItems.filter((it) => it.status !== 'DONE');
  const completedInClosing = closingItems.filter((it) => it.status === 'DONE');

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6">
      {/* Cabecera */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <IterationCcw className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('sprints.title')}</h1>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {t('sprints.subtitle')}
          </p>
        </div>

        {canManage && (
          <button
            type="button"
            onClick={openCreateSprintModal}
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white transition-colors hover:bg-accent-hover cursor-pointer"
          >
            <Plus className="h-4 w-4" />
            {t('sprints.newSprint')}
          </button>
        )}
      </div>

      {/* Banner de error accionable (422 / 409) */}
      {actionError && (
        <div
          role="alert"
          className="flex items-start gap-3 rounded-lg border border-red-300 bg-red-50/70 p-4 text-sm text-red-900 dark:border-red-900/70 dark:bg-red-950/30 dark:text-red-200"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <div className="min-w-0 flex-1">
            <p className="font-medium">{actionError.message}</p>
            {actionError.actionHint && (
              <p className="mt-1 text-xs opacity-90">{actionError.actionHint}</p>
            )}
          </div>
          <button
            type="button"
            onClick={() => setActionError(null)}
            aria-label={t('sprints.closeAlertAria')}
            className="text-red-700 hover:opacity-75 dark:text-red-300 cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      )}

      {/* Listado de sprints */}
      {loading ? (
        <div className="flex items-center justify-center rounded-lg border border-border-subtle bg-surface p-10 text-sm text-text-secondary">
          <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
          {t('sprints.loading')}
        </div>
      ) : orderedSprints.length === 0 ? (
        <div className="rounded-lg border border-border-subtle bg-surface p-10 text-center">
          <p className="text-sm font-medium text-text-primary">{t('sprints.emptyTitle')}</p>
          <p className="mt-1 text-xs text-text-secondary">
            {canManage
              ? t('sprints.emptyCanManage')
              : t('sprints.emptyReadOnly')}
          </p>
        </div>
      ) : (
        <div className="space-y-4">
          {orderedSprints.map((sprint) => {
            const sprintItems = itemsBySprint.get(sprint.id) ?? [];
            const totalPts = sprintItems.reduce((acc, it) => acc + (it.storyPoints ?? 0), 0);
            const donePts = sprintItems
              .filter((it) => it.status === 'DONE')
              .reduce((acc, it) => acc + (it.storyPoints ?? 0), 0);
            const pct = totalPts > 0 ? Math.round((donePts / totalPts) * 100) : 0;

            return (
              <article
                key={sprint.id}
                className={`rounded-lg border bg-surface p-5 space-y-4 ${
                  sprint.status === 'ACTIVE' ? 'border-accent/60' : 'border-border-subtle'
                }`}
              >
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="text-sm font-semibold text-text-primary">{sprint.name}</h2>
                      <span
                        className={`rounded border px-2 py-0.5 text-[10px] font-medium ${SPRINT_BADGE_CLASSES[sprint.status]}`}
                      >
                        {getSprintStatusLabel(sprint.status)}
                      </span>
                    </div>
                    <p className="text-xs text-text-secondary">
                      {formatDateOnly(sprint.startDate)} — {formatDateOnly(sprint.endDate)}
                      {sprint.goal ? ` · ${sprint.goal}` : ` · ${t('sprints.noGoal')}`}
                    </p>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <div className="text-right text-xs">
                      <div className="font-semibold tabular-nums text-text-primary">
                        {donePts} / {totalPts} pts ({pct}%)
                      </div>
                      <div className="text-[11px] text-text-secondary">
                        {t('sprints.taskCount', { count: sprintItems.length })}
                      </div>
                    </div>

                    <button
                      type="button"
                      onClick={() => void handleCopySprintSummary(sprint)}
                      title={t('sprints.copySummaryTooltip')}
                      className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs font-medium text-text-secondary hover:border-accent hover:text-accent cursor-pointer"
                    >
                      <ClipboardCopy className="h-3.5 w-3.5" />
                      {t('sprints.copySummary')}
                    </button>

                    <button
                      type="button"
                      disabled={publishingSprintId === sprint.id}
                      onClick={() => void handlePublishSprintSummary(sprint)}
                      title={t('sprints.publishMinutesTooltip')}
                      className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs font-medium text-text-secondary hover:border-accent hover:text-accent disabled:opacity-50 cursor-pointer"
                    >
                      {publishingSprintId === sprint.id ? (
                        <Loader2 className="h-3.5 w-3.5 animate-spin" />
                      ) : (
                        <MessageCircle className="h-3.5 w-3.5" />
                      )}
                      {t('sprints.publishMinutes')}
                    </button>

                    {canManage && sprint.status === 'PLANNED' && (
                      <>
                        <button
                          type="button"
                          onClick={() => openEditSprintModal(sprint)}
                          title={t('sprints.editSprintTooltip')}
                          className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs font-medium text-text-secondary hover:border-accent hover:text-accent cursor-pointer"
                        >
                          <Pencil className="h-3.5 w-3.5" />
                          {t('common.edit')}
                        </button>
                        <button
                          type="button"
                          disabled={deletingId === sprint.id}
                          onClick={() => void handleDeleteSprint(sprint)}
                          title={t('sprints.deleteSprintTooltip')}
                          className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs font-medium text-text-secondary hover:border-red-400 hover:text-red-600 disabled:opacity-50 cursor-pointer"
                        >
                          {deletingId === sprint.id ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Trash2 className="h-3.5 w-3.5" />
                          )}
                          {t('common.delete')}
                        </button>
                        <button
                          type="button"
                          disabled={startingId === sprint.id}
                          onClick={() => void handleStartSprint(sprint)}
                          className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3 py-1.5 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                        >
                          {startingId === sprint.id ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Play className="h-3.5 w-3.5" />
                          )}
                          {t('sprints.startSprint')}
                        </button>
                      </>
                    )}

                    {canManage && sprint.status === 'ACTIVE' && (
                      <button
                        type="button"
                        onClick={() => openCloseModal(sprint)}
                        className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-app px-3 py-1.5 text-xs font-medium text-text-primary hover:border-accent hover:text-accent cursor-pointer"
                      >
                        <Square className="h-3.5 w-3.5" />
                        {t('sprints.closeSprint')}
                      </button>
                    )}
                  </div>
                </div>

                {/* Barra de progreso en puntos */}
                <div className="h-1.5 w-full overflow-hidden rounded-full bg-app">
                  <div
                    className="h-full rounded-full bg-accent transition-[width] duration-300"
                    style={{ width: `${pct}%` }}
                  />
                </div>

                {/* Resumen compacto de tareas del sprint */}
                {sprintItems.length > 0 && (
                  <div className="grid grid-cols-1 gap-1.5 sm:grid-cols-2 lg:grid-cols-3">
                    {sprintItems.slice(0, 6).map((it) => (
                      <Link
                        key={it.id}
                        to={`/projects/${selectedProject.id}/board?item=${it.id}`}
                        className="flex items-center justify-between gap-2 rounded-md border border-border-subtle bg-app/50 px-2.5 py-1.5 text-xs hover:border-accent"
                      >
                        <span className="flex min-w-0 items-center gap-1.5">
                          <span className="shrink-0 font-mono text-[10px] text-text-secondary">
                            {it.itemKey}
                          </span>
                          <span
                            className={`truncate ${
                              it.status === 'DONE'
                                ? 'line-through text-text-secondary'
                                : 'text-text-primary'
                            }`}
                          >
                            {it.title}
                          </span>
                        </span>
                        <span className="shrink-0 text-[10px] font-medium tabular-nums text-text-secondary">
                          {it.storyPoints ?? '—'} pts
                        </span>
                      </Link>
                    ))}
                    {sprintItems.length > 6 && (
                      <Link
                        to={`/projects/${selectedProject.id}/board`}
                        className="flex items-center justify-center rounded-md border border-dashed border-border-subtle px-2.5 py-1.5 text-xs text-text-secondary hover:border-accent hover:text-accent"
                      >
                        {t('sprints.moreTasksOnBoard', { count: sprintItems.length - 6 })}
                      </Link>
                    )}
                  </div>
                )}
              </article>
            );
          })}
        </div>
      )}

      {/* Tablero de Retrospectiva */}
      {orderedSprints.length > 0 && (
        <section className="space-y-3 border-t border-border-subtle pt-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="text-base font-semibold tracking-tight">{t('sprints.retroTitle')}</h2>
              <p className="text-xs text-text-secondary">
                {t('sprints.retroSubtitle')}
              </p>
            </div>
            <select
              value={retroSprintId}
              onChange={(e) => setRetroSprintId(e.target.value)}
              aria-label={t('sprints.retroSelectAria')}
              className="rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
            >
              {orderedSprints.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({getSprintStatusLabel(s.status)})
                </option>
              ))}
            </select>
          </div>

          {loadingRetro ? (
            <div className="flex items-center justify-center rounded-lg border border-border-subtle bg-surface p-8 text-xs text-text-secondary">
              <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
              {t('sprints.retroLoading')}
            </div>
          ) : (
            <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
              {RETRO_COLUMNS.map(({ category, accent }) => {
                const colNotes = retroNotes.filter((n) => n.category === category);
                return (
                  <div
                    key={category}
                    className="flex flex-col rounded-lg border border-border-subtle bg-surface p-4"
                  >
                    <div className="flex items-center justify-between border-b border-border-subtle pb-2.5">
                      <h3 className={`text-xs font-semibold uppercase tracking-wide ${accent}`}>
                        {getRetroCategoryLabel(category)}
                      </h3>
                      <span className="rounded bg-app px-1.5 py-0.5 text-[11px] font-medium tabular-nums text-text-secondary">
                        {colNotes.length}
                      </span>
                    </div>

                    <div className="mt-3 flex-1 space-y-2">
                      {colNotes.length === 0 ? (
                        <p className="text-xs text-text-secondary">{t('sprints.retroEmpty')}</p>
                      ) : (
                        colNotes.map((note) => (
                          <div
                            key={note.id}
                            className="rounded-md border border-border-subtle bg-app p-2.5 text-xs"
                          >
                            <p className="whitespace-pre-wrap text-text-primary leading-relaxed">
                              {note.content}
                            </p>
                            <div className="mt-2 flex items-center justify-between gap-2">
                              <span className="text-[10px] text-text-secondary">
                                {note.ownerName}
                              </span>
                              {category === 'ACTION_ITEM' &&
                                (note.convertedItemId ? (
                                  <Link
                                    to={`/projects/${selectedProject.id}/board?item=${note.convertedItemId}`}
                                    className="ao-badge-success inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium"
                                  >
                                    {t('sprints.retroConverted', { key: note.convertedItemKey ?? t('sprints.retroViewFallback') })}
                                  </Link>
                                ) : canManage ? (
                                  <button
                                    type="button"
                                    disabled={convertingNoteId === note.id}
                                    onClick={() => void handleConvertRetroNote(note)}
                                    className="inline-flex items-center gap-1 rounded border border-accent/40 bg-accent/10 px-1.5 py-0.5 text-[10px] font-medium text-accent hover:bg-accent/20 disabled:opacity-50 cursor-pointer"
                                  >
                                    {convertingNoteId === note.id ? (
                                      <Loader2 className="h-2.5 w-2.5 animate-spin" />
                                    ) : (
                                      <ArrowRight className="h-2.5 w-2.5" />
                                    )}
                                    {t('sprints.retroCreateTask')}
                                  </button>
                                ) : null)}
                            </div>
                          </div>
                        ))
                      )}
                    </div>

                    {orderedSprints.find((s) => s.id === retroSprintId)?.status !== 'CLOSED' && (
                      <form onSubmit={(e) => void handleAddRetro(e, category)} className="mt-3 flex gap-1.5">
                        <input
                          type="text"
                          value={retroDrafts[category]}
                          onChange={(e) =>
                            setRetroDrafts((prev) => ({ ...prev, [category]: e.target.value }))
                          }
                          placeholder={t('sprints.retroAddPlaceholder')}
                          className="min-w-0 flex-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                        />
                        <button
                          type="submit"
                          disabled={addingRetro === category || !retroDrafts[category].trim()}
                          aria-label={t('sprints.retroAddAria', { category: getRetroCategoryLabel(category) })}
                          className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-accent text-white hover:bg-accent-hover disabled:opacity-50 cursor-pointer"
                        >
                          {addingRetro === category ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Plus className="h-3.5 w-3.5" />
                          )}
                        </button>
                      </form>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </section>
      )}

      {/* Modal Crear / Editar Sprint */}
      {createOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={editingSprint ? t('sprints.modalEditAria') : t('sprints.modalCreateAria')}
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/40 p-4"
          onClick={() => {
            setCreateOpen(false);
            setEditingSprint(null);
          }}
        >
          <div
            className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-border-subtle pb-3">
              <h2 className="text-base font-semibold">
                {editingSprint ? t('sprints.modalEditTitle', { name: editingSprint.name }) : t('sprints.newSprint')}
              </h2>
              <button
                type="button"
                onClick={() => {
                  setCreateOpen(false);
                  setEditingSprint(null);
                }}
                aria-label={t('sprints.closeModalAria')}
                className="text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={handleSaveSprint} className="mt-4 space-y-3.5">
              <div>
                <label htmlFor="sprint-name" className="block text-xs font-medium text-text-secondary">
                  {t('sprints.fieldName')}
                </label>
                <input
                  id="sprint-name"
                  type="text"
                  required
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder={t('sprints.fieldNamePlaceholder')}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div>
                <label htmlFor="sprint-goal" className="block text-xs font-medium text-text-secondary">
                  {t('sprints.fieldGoal')}
                </label>
                <textarea
                  id="sprint-goal"
                  rows={2}
                  value={goal}
                  onChange={(e) => setGoal(e.target.value)}
                  placeholder={t('sprints.fieldGoalPlaceholder')}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="sprint-start" className="block text-xs font-medium text-text-secondary">
                    {t('sprints.fieldStart')}
                  </label>
                  <input
                    id="sprint-start"
                    type="date"
                    required
                    value={startDate}
                    onChange={(e) => setStartDate(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
                <div>
                  <label htmlFor="sprint-end" className="block text-xs font-medium text-text-secondary">
                    {t('sprints.fieldEnd')}
                  </label>
                  <input
                    id="sprint-end"
                    type="date"
                    required
                    value={endDate}
                    onChange={(e) => setEndDate(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
              </div>

              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => {
                    setCreateOpen(false);
                    setEditingSprint(null);
                  }}
                  className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
                >
                  {t('common.cancel')}
                </button>
                <button
                  type="submit"
                  disabled={creating || !name.trim()}
                  className="inline-flex items-center gap-1.5 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                >
                  {creating && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  {editingSprint ? t('sprints.saveChanges') : t('sprints.createSprint')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal obligatorio de cierre con Carry-over */}
      {closingSprint && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={t('sprints.closeModalAriaLabel')}
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/40 p-4"
          onClick={() => setClosingSprint(null)}
        >
          <div
            className="w-full max-w-lg rounded-lg border border-border-subtle bg-surface p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-border-subtle pb-3">
              <h2 className="text-base font-semibold">{t('sprints.closeModalTitle', { name: closingSprint.name })}</h2>
              <button
                type="button"
                onClick={() => setClosingSprint(null)}
                aria-label={t('sprints.closeModalAria')}
                className="text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={handleCloseSprint} className="mt-4 space-y-4">
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div className="rounded-md border border-border-subtle bg-app p-3">
                  <div className="flex items-center gap-1.5 font-medium text-emerald-700 dark:text-emerald-400">
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    {t('sprints.completedLabel')}
                  </div>
                  <p className="mt-1 text-lg font-semibold tabular-nums text-text-primary">
                    {completedInClosing.length}
                  </p>
                </div>
                <div className="rounded-md border border-border-subtle bg-app p-3">
                  <div className="font-medium text-amber-700 dark:text-amber-400">
                    {t('sprints.pendingCarryLabel')}
                  </div>
                  <p className="mt-1 text-lg font-semibold tabular-nums text-text-primary">
                    {pendingToCarry.length}
                  </p>
                </div>
              </div>

              {pendingToCarry.length > 0 && (
                <div className="max-h-36 overflow-y-auto rounded-md border border-border-subtle bg-app/50 p-2.5 space-y-1">
                  {pendingToCarry.map((it) => (
                    <div key={it.id} className="flex items-center justify-between text-xs">
                      <span className="truncate">
                        <span className="font-mono text-[10px] text-text-secondary mr-1.5">
                          {it.itemKey}
                        </span>
                        {it.title}
                      </span>
                      <span className="shrink-0 ml-2 text-[10px] text-text-secondary">
                        {getStatusLabel(it.status)}
                      </span>
                    </div>
                  ))}
                </div>
              )}

              <fieldset className="space-y-2">
                <legend className="text-xs font-semibold text-text-primary">
                  {t('sprints.carryLegend')}
                </legend>

                <label className="flex cursor-pointer items-start gap-2.5 rounded-md border border-border-subtle bg-app/60 p-3 text-xs">
                  <input
                    type="radio"
                    name="carryOverTarget"
                    checked={carryOverTarget === 'BACKLOG'}
                    onChange={() => setCarryOverTarget('BACKLOG')}
                    className="mt-0.5 accent-accent"
                  />
                  <div>
                    <p className="font-medium text-text-primary">{t('sprints.carryBacklogTitle')}</p>
                    <p className="text-text-secondary">
                      {t('sprints.carryBacklogDesc')}
                    </p>
                  </div>
                </label>

                <label className="flex cursor-pointer items-start gap-2.5 rounded-md border border-border-subtle bg-app/60 p-3 text-xs">
                  <input
                    type="radio"
                    name="carryOverTarget"
                    disabled={plannedSprints.length === 0}
                    checked={carryOverTarget === 'SPRINT'}
                    onChange={() => setCarryOverTarget('SPRINT')}
                    className="mt-0.5 accent-accent"
                  />
                  <div className="min-w-0 flex-1">
                    <p className="font-medium text-text-primary">
                      {t('sprints.carryNextTitle')}
                    </p>
                    {plannedSprints.length === 0 ? (
                      <p className="text-text-secondary">
                        {t('sprints.carryNoPlanned')}
                      </p>
                    ) : (
                      <select
                        value={nextSprintId}
                        disabled={carryOverTarget !== 'SPRINT'}
                        onChange={(e) => setNextSprintId(e.target.value)}
                        className="mt-2 w-full rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent disabled:opacity-50"
                      >
                        {plannedSprints.map((s) => (
                          <option key={s.id} value={s.id}>
                            {s.name}
                          </option>
                        ))}
                      </select>
                    )}
                  </div>
                </label>
              </fieldset>

              <label className="flex cursor-pointer items-center gap-2 rounded-md border border-border-subtle bg-app/60 px-3 py-2 text-xs text-text-primary">
                <input
                  type="checkbox"
                  checked={publishSummaryOnClose}
                  onChange={(e) => setPublishSummaryOnClose(e.target.checked)}
                  className="h-3.5 w-3.5 accent-accent"
                />
                {t('sprints.publishOnClose', { project: selectedProject.name })}
              </label>

              <p className="text-[11px] text-text-secondary">
                {t('sprints.closeImmutableHint')}
              </p>

              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setClosingSprint(null)}
                  className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
                >
                  {t('common.cancel')}
                </button>
                <button
                  type="submit"
                  disabled={closingBusy}
                  className="inline-flex items-center gap-1.5 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                >
                  {closingBusy && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                  {t('sprints.confirmClose')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
