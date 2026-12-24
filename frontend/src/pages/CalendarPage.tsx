import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent, type PointerEvent as ReactPointerEvent } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertOctagon,
  Calendar as CalendarIcon,
  Check,
  ChevronLeft,
  ChevronRight,
  Copy,
  Download,
  ExternalLink,
  Flag,
  GitCommitHorizontal,
  Loader2,
  Plus,
  RefreshCw,
  Repeat,
  RotateCcw,
  Rss,
  Trash2,
  User,
  Users,
  X,
} from 'lucide-react';
import { calendarApi, itemApi, sprintApi } from '../api/endpoints';
import { useAuth } from '../context/AuthContext';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { TaskDetailDrawer } from '../components/TaskDetailDrawer';
import {
  canManageItems,
  EVENT_TYPE_LABELS,
  formatLocalTime,
  RECURRENCE_LABELS,
  STATUS_LABELS,
  toDateTimeLocalInput,
  toLocalDateInput,
} from '../utils/methodology';
import type {
  BacklogItem,
  CalendarEntry,
  CalendarEventType,
  ItemStatus,
  RecurrenceRule,
  Sprint,
} from '../types/api';

type CalendarView = 'month' | 'week' | 'day';

const HOUR_HEIGHT = 48; // px per hour in week/day grid
const DAY_LABELS_BY_LOCALE = {
  es: ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'],
  en: ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'],
  fr: ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'],
};
const HOURS = Array.from({ length: 24 }, (_, i) => i);
const MILESTONE_EVENT_TYPES = new Set<CalendarEventType>(['PLANNING', 'REVIEW', 'RETRO']);
const MEETING_EVENT_TYPES = new Set<CalendarEventType>(['DAILY', 'CUSTOM']);

function startOfLocalDay(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 0, 0, 0, 0);
}

function endOfLocalDay(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), d.getDate(), 23, 59, 59, 999);
}

function startOfLocalWeek(d: Date): Date {
  const base = startOfLocalDay(d);
  const dow = (base.getDay() + 6) % 7; // Monday = 0
  base.setDate(base.getDate() - dow);
  return base;
}

function addDays(d: Date, days: number): Date {
  const next = new Date(d);
  next.setDate(next.getDate() + days);
  return next;
}

function sameLocalDay(a: Date, b: Date): boolean {
  return (
    a.getFullYear() === b.getFullYear() &&
    a.getMonth() === b.getMonth() &&
    a.getDate() === b.getDate()
  );
}

function isEntryOnDay(entry: CalendarEntry, day: Date): boolean {
  const dayStart = startOfLocalDay(day).getTime();
  const dayEnd = endOfLocalDay(day).getTime();
  const start = new Date(entry.startAt).getTime();
  const end = new Date(entry.endAt).getTime();
  if (entry.allDay) {
    return start <= dayEnd && end > dayStart;
  }
  return start <= dayEnd && end >= dayStart;
}

function getEntryClasses(entry: CalendarEntry): string {
  const doneClass = entry.itemStatus === 'DONE' ? ' opacity-75 line-through' : '';

  if (entry.kind === 'EVENT') {
    return `border-accent/40 bg-accent/15 text-accent dark:border-accent/55 dark:bg-accent/30 dark:text-[#F0DAEB]${doneClass}`;
  }
  if (entry.isBlocked) {
    return `border-red-300 bg-red-50 text-red-900 dark:border-red-800/80 dark:bg-red-950/70 dark:text-red-100${doneClass}`;
  }
  if (entry.itemType === 'STORY') {
    return `border-sky-300 bg-sky-50 text-sky-900 dark:border-sky-800/80 dark:bg-sky-950/70 dark:text-sky-100${doneClass}`;
  }
  if (entry.itemType === 'BUG') {
    return `border-amber-300 bg-amber-50 text-amber-900 dark:border-amber-800/80 dark:bg-amber-950/70 dark:text-amber-100${doneClass}`;
  }
  // TASK (pizarra)
  return `border-slate-300 bg-slate-100 text-slate-800 dark:border-zinc-600 dark:bg-zinc-800 dark:text-zinc-100${doneClass}`;
}

function getRangeForView(anchor: Date, view: CalendarView): { from: Date; to: Date; days: Date[] } {
  if (view === 'day') {
    const start = startOfLocalDay(anchor);
    return { from: start, to: endOfLocalDay(anchor), days: [start] };
  }
  if (view === 'week') {
    const start = startOfLocalWeek(anchor);
    const days = Array.from({ length: 7 }, (_, i) => addDays(start, i));
    return { from: start, to: endOfLocalDay(days[6]), days };
  }
  const monthFirst = new Date(anchor.getFullYear(), anchor.getMonth(), 1);
  const gridStart = startOfLocalWeek(monthFirst);
  const days = Array.from({ length: 42 }, (_, i) => addDays(gridStart, i));
  return { from: gridStart, to: endOfLocalDay(days[41]), days };
}

function formatRangeTitle(anchor: Date, view: CalendarView, days: Date[], intlLocale: string): string {
  if (view === 'day') {
    return new Intl.DateTimeFormat(intlLocale, {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    }).format(anchor);
  }
  if (view === 'week' && days.length === 7) {
    const fmt = new Intl.DateTimeFormat(intlLocale, { day: 'numeric', month: 'short' });
    return `${fmt.format(days[0])} — ${fmt.format(days[6])} ${days[6].getFullYear()}`;
  }
  return new Intl.DateTimeFormat(intlLocale, { month: 'long', year: 'numeric' }).format(anchor);
}

function makeInstanceKey(entry: CalendarEntry): string {
  return `${entry.kind}:${entry.sourceId}:${entry.startAt}`;
}

export function CalendarPage() {
  const { user } = useAuth();
  const { teams, selectedTeam, selectedProject, loadingProject, openModal } = useWorkspace();
  const { showError, showSuccess, showUndo } = useToast();
  const { t, locale, intlLocale } = useI18n();
  const DAY_LABELS = DAY_LABELS_BY_LOCALE[locale];

  const [view, setView] = useState<CalendarView>('week');
  const [anchor, setAnchor] = useState<Date>(() => new Date());
  const [entries, setEntries] = useState<CalendarEntry[]>([]);
  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [loading, setLoading] = useState(false);

  // Filters
  const [onlyMine, setOnlyMine] = useState(false);
  const [showTasks, setShowTasks] = useState(true);
  const [showMeetings, setShowMeetings] = useState(true);
  const [showMilestones, setShowMilestones] = useState(true);

  // Current time indicator
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 60000);
    return () => window.clearInterval(timer);
  }, []);

  // Scroll week/day grid to 08:00 with slight top padding so the label is not clipped
  const gridScrollRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if ((view === 'week' || view === 'day') && gridScrollRef.current) {
      gridScrollRef.current.scrollTop = Math.max(0, 8 * HOUR_HEIGHT - 16);
    }
  }, [view]);

  // Task quick popover & detail drawer
  const [quickEntry, setQuickEntry] = useState<CalendarEntry | null>(null);
  const [activeItemId, setActiveItemId] = useState<string | null>(null);

  // Event modal
  const [eventModalOpen, setEventModalOpen] = useState(false);
  const [icalModalOpen, setIcalModalOpen] = useState(false);
  const [icalFeedUrl, setIcalFeedUrl] = useState('');
  const [icalLoading, setIcalLoading] = useState(false);
  const [icalRegenerating, setIcalRegenerating] = useState(false);
  const [icalCopied, setIcalCopied] = useState(false);

  const openIcalModal = async () => {
    setIcalModalOpen(true);
    setIcalCopied(false);
    setIcalLoading(true);
    try {
      const res = await calendarApi.getIcalToken();
      setIcalFeedUrl(`${window.location.origin}${res.feedPath}?lang=${locale}`);
    } catch (err) {
      showError(err, t('calendar.icalLoadError'));
    } finally {
      setIcalLoading(false);
    }
  };

  const handleCopyIcalUrl = async () => {
    if (!icalFeedUrl) return;
    try {
      await navigator.clipboard.writeText(icalFeedUrl);
      setIcalCopied(true);
      showSuccess(t('calendar.icalCopied'));
      window.setTimeout(() => setIcalCopied(false), 2000);
    } catch {
      showError(t('calendar.icalCopyError'));
    }
  };

  const handleRegenerateIcal = async () => {
    if (!window.confirm(t('calendar.icalRegenConfirm'))) return;
    setIcalRegenerating(true);
    try {
      const res = await calendarApi.regenerateIcalToken();
      setIcalFeedUrl(`${window.location.origin}${res.feedPath}?lang=${locale}`);
      setIcalCopied(false);
      showSuccess(t('calendar.icalRegenSuccess'));
    } catch (err) {
      showError(err, t('calendar.icalRegenError'));
    } finally {
      setIcalRegenerating(false);
    }
  };
  const [editingEventId, setEditingEventId] = useState<string | null>(null);
  const [evTitle, setEvTitle] = useState('');
  const [evType, setEvType] = useState<CalendarEventType>('CUSTOM');
  const [evStart, setEvStart] = useState('');
  const [evEnd, setEvEnd] = useState('');
  const [evRecurrence, setEvRecurrence] = useState<RecurrenceRule>('NONE');
  const [evRecurrenceUntil, setEvRecurrenceUntil] = useState('');
  const [savingEvent, setSavingEvent] = useState(false);
  const [deletingEvent, setDeletingEvent] = useState(false);

  // Drag & resize refs
  const draggedEntryRef = useRef<CalendarEntry | null>(null);
  const [resizingPreview, setResizingPreview] = useState<{
    key: string;
    extraMinutes: number;
  } | null>(null);

  const range = useMemo(() => getRangeForView(anchor, view), [anchor, view]);

  const loadReqIdRef = useRef(0);

  const loadCalendar = useCallback(async () => {
    const reqId = ++loadReqIdRef.current;
    if (!selectedProject?.id) {
      setEntries([]);
      setSprints([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const [cal, sprintList] = await Promise.all([
        calendarApi.getCalendar(
          selectedProject.id,
          range.from.toISOString(),
          range.to.toISOString()
        ),
        selectedProject.methodology === 'SCRUM'
          ? sprintApi.listSprints(selectedProject.id)
          : Promise.resolve([]),
      ]);
      if (reqId !== loadReqIdRef.current) return;
      setEntries(cal.items);
      setSprints(sprintList);
    } catch (err) {
      if (reqId !== loadReqIdRef.current) return;
      showError(err, 'No se pudo cargar el calendario.');
    } finally {
      if (reqId === loadReqIdRef.current) {
        setLoading(false);
      }
    }
  }, [selectedProject?.id, selectedProject?.methodology, range.from, range.to, showError]);

  useEffect(() => {
    void loadCalendar();
  }, [loadCalendar]);

  const filteredEntries = useMemo(() => {
    return entries.filter((entry) => {
      if (entry.kind === 'TASK') {
        if (!showTasks) return false;
        if (onlyMine && (!user || entry.assigneeId !== user.id)) return false;
        return true;
      }
      const evType = entry.eventType ?? 'CUSTOM';
      if (MILESTONE_EVENT_TYPES.has(evType)) {
        return showMilestones;
      }
      if (MEETING_EVENT_TYPES.has(evType)) {
        return showMeetings;
      }
      return showMeetings;
    });
  }, [entries, showTasks, showMeetings, showMilestones, onlyMine, user]);

  // Sprint milestone markers (start / end dates)
  const sprintMilestonesByDay = useMemo(() => {
    const map = new Map<string, { label: string; kind: 'start' | 'end' }[]>();
    if (!showMilestones || selectedProject?.methodology !== 'SCRUM') return map;
    for (const s of sprints) {
      const startArr = map.get(s.startDate) ?? [];
      startArr.push({ label: `Inicio ${s.name}`, kind: 'start' });
      map.set(s.startDate, startArr);

      const endArr = map.get(s.endDate) ?? [];
      endArr.push({ label: `Fin ${s.name}`, kind: 'end' });
      map.set(s.endDate, endArr);
    }
    return map;
  }, [sprints, showMilestones, selectedProject?.methodology]);

  const navigate = (dir: -1 | 0 | 1) => {
    if (dir === 0) {
      setAnchor(new Date());
      return;
    }
    const next = new Date(anchor);
    if (view === 'day') next.setDate(next.getDate() + dir);
    else if (view === 'week') next.setDate(next.getDate() + dir * 7);
    else next.setMonth(next.getMonth() + dir);
    setAnchor(next);
  };

  const openCreateEvent = (defaultDay?: Date, defaultHour = 10) => {
    const base = defaultDay ? new Date(defaultDay) : new Date();
    base.setHours(defaultHour, 0, 0, 0);
    const end = new Date(base.getTime() + 60 * 60 * 1000);
    setEditingEventId(null);
    setEvTitle('');
    setEvType('CUSTOM');
    setEvStart(toDateTimeLocalInput(base.toISOString()));
    setEvEnd(toDateTimeLocalInput(end.toISOString()));
    setEvRecurrence('NONE');
    setEvRecurrenceUntil('');
    setEventModalOpen(true);
  };

  const openEditEvent = (entry: CalendarEntry) => {
    setEditingEventId(entry.sourceId);
    setEvTitle(entry.title);
    setEvType(entry.eventType ?? 'CUSTOM');
    setEvStart(toDateTimeLocalInput(entry.startAt));
    setEvEnd(toDateTimeLocalInput(entry.endAt));
    setEvRecurrence(entry.recurrenceRule ?? 'NONE');
    setEvRecurrenceUntil(entry.recurrenceUntil ?? '');
    setEventModalOpen(true);
  };

  const handleSaveEvent = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedProject || !evTitle.trim() || !evStart || !evEnd) return;
    if (new Date(evEnd).getTime() <= new Date(evStart).getTime()) {
      showError(new Error('La fecha de fin debe ser posterior a la fecha de inicio.'));
      return;
    }
    setSavingEvent(true);
    try {
      const startIso = new Date(evStart).toISOString();
      const endIso = new Date(evEnd).toISOString();
      if (editingEventId) {
        await calendarApi.updateEvent(editingEventId, {
          title: evTitle.trim(),
          type: evType,
          startAt: startIso,
          endAt: endIso,
          recurrenceRule: evRecurrence,
          recurrenceUntil: evRecurrence !== 'NONE' && evRecurrenceUntil ? evRecurrenceUntil : null,
        });
        showSuccess('Evento actualizado.');
      } else {
        await calendarApi.createEvent(selectedProject.id, {
          title: evTitle.trim(),
          type: evType,
          startAt: startIso,
          endAt: endIso,
          recurrenceRule: evRecurrence,
          recurrenceUntil: evRecurrence !== 'NONE' && evRecurrenceUntil ? evRecurrenceUntil : null,
        });
        showSuccess('Evento creado.');
      }
      setEventModalOpen(false);
      await loadCalendar();
    } catch (err) {
      showError(err, 'No se pudo guardar el evento.');
    } finally {
      setSavingEvent(false);
    }
  };

  const handleDeleteEvent = async () => {
    if (!editingEventId) return;
    setDeletingEvent(true);
    try {
      await calendarApi.deleteEvent(editingEventId);
      setEventModalOpen(false);
      showSuccess('Evento eliminado.');
      await loadCalendar();
    } catch (err) {
      showError(err, 'No se pudo eliminar el evento.');
    } finally {
      setDeletingEvent(false);
    }
  };

  // Persist moved/resized entry
  const persistEntryDates = useCallback(
    async (entry: CalendarEntry, nextStart: Date, nextEnd: Date) => {
      const targetKey = makeInstanceKey(entry);
      const nextStartIso = nextStart.toISOString();
      const nextEndIso = nextEnd.toISOString();

      // Optimistic update
      setEntries((curr) =>
        curr.map((it) =>
          makeInstanceKey(it) === targetKey
            ? { ...it, startAt: nextStartIso, endAt: nextEndIso, allDay: false }
            : it
        )
      );

      try {
        if (entry.kind === 'EVENT') {
          await calendarApi.updateEvent(entry.sourceId, {
            startAt: nextStartIso,
            endAt: nextEndIso,
          });
        } else {
          await itemApi.updateItem(entry.sourceId, {
            scheduledStart: nextStartIso,
            scheduledEnd: nextEndIso,
          });
        }
        await loadCalendar();
      } catch (err) {
        // Reload authoritative state so concurrent moves are never overwritten
        await loadCalendar();
        showError(err, 'No se pudo reprogramar este elemento.');
      }
    },
    [loadCalendar, showError]
  );

  const handleDropOnDay = (targetDay: Date) => {
    const entry = draggedEntryRef.current;
    draggedEntryRef.current = null;
    if (!entry) return;

    const oldStart = new Date(entry.startAt);
    const oldEnd = new Date(entry.endAt);
    const durationMs = Math.max(30 * 60 * 1000, oldEnd.getTime() - oldStart.getTime());

    const nextStart = new Date(
      targetDay.getFullYear(),
      targetDay.getMonth(),
      targetDay.getDate(),
      entry.allDay ? 9 : oldStart.getHours(),
      entry.allDay ? 0 : oldStart.getMinutes(),
      0,
      0
    );
    const nextEnd = new Date(nextStart.getTime() + (entry.allDay ? 60 * 60 * 1000 : durationMs));
    void persistEntryDates(entry, nextStart, nextEnd);
  };

  const handleDropOnHour = (targetDay: Date, hour: number) => {
    const entry = draggedEntryRef.current;
    draggedEntryRef.current = null;
    if (!entry) return;

    const oldStart = new Date(entry.startAt);
    const oldEnd = new Date(entry.endAt);
    const durationMs = entry.allDay
      ? 60 * 60 * 1000
      : Math.max(30 * 60 * 1000, oldEnd.getTime() - oldStart.getTime());

    const nextStart = new Date(
      targetDay.getFullYear(),
      targetDay.getMonth(),
      targetDay.getDate(),
      hour,
      0,
      0,
      0
    );
    const nextEnd = new Date(nextStart.getTime() + durationMs);
    void persistEntryDates(entry, nextStart, nextEnd);
  };

  const startResize = (
    e: ReactPointerEvent<HTMLDivElement>,
    entry: CalendarEntry
  ) => {
    e.preventDefault();
    e.stopPropagation();
    const startY = e.clientY;
    const key = makeInstanceKey(entry);
    const origStart = new Date(entry.startAt);
    const origEnd = new Date(entry.endAt);
    const origDurationMin = Math.max(30, Math.round((origEnd.getTime() - origStart.getTime()) / 60000));

    let lastExtraMin = 0;

    const onMove = (moveEvent: PointerEvent) => {
      const deltaPx = moveEvent.clientY - startY;
      const rawExtraMin = Math.round((deltaPx / HOUR_HEIGHT) * 2) * 30; // snap 30 min
      const clampedExtra = Math.max(30 - origDurationMin, rawExtraMin);
      lastExtraMin = clampedExtra;
      setResizingPreview({ key, extraMinutes: clampedExtra });
    };

    const onUp = () => {
      window.removeEventListener('pointermove', onMove);
      window.removeEventListener('pointerup', onUp);
      setResizingPreview(null);
      if (lastExtraMin !== 0) {
        const nextEnd = new Date(origEnd.getTime() + lastExtraMin * 60000);
        void persistEntryDates(entry, origStart, nextEnd);
      }
    };

    window.addEventListener('pointermove', onMove);
    window.addEventListener('pointerup', onUp);
  };

  const handleTransition = useCallback(
    async (item: BacklogItem, targetStatus: ItemStatus): Promise<BacklogItem | null> => {
      try {
        const updated = await itemApi.transitionItem(item.id, {
          targetStatus,
          version: item.version,
        });
        await loadCalendar();
        return updated;
      } catch (err) {
        showError(err, 'No se pudo cambiar el estado de la tarea.');
        return null;
      }
    },
    [loadCalendar, showError]
  );

  const handleItemDeleted = useCallback(
    (deleted: BacklogItem) => {
      void loadCalendar();
      showUndo(
        `Tarea ${deleted.itemKey} eliminada`,
        async () => {
          try {
            await itemApi.restoreItem(deleted.id);
            await loadCalendar();
          } catch (err) {
            showError(err, 'No se pudo restaurar la tarea.');
          }
        },
        5000
      );
    },
    [loadCalendar, showError, showUndo]
  );

  if (loadingProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-10 text-sm text-text-secondary">
        <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
        Cargando proyecto…
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">Selecciona o crea un proyecto</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Necesitas un proyecto activo para visualizar el calendario.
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

  const members =
    teams.find((t) => t.id === selectedProject.teamId)?.members ??
    selectedTeam?.members ??
    [];
  const canManageCalendar = canManageItems(selectedProject.myRole);
  const closedSprintIds = new Set(sprints.filter((s) => s.status === 'CLOSED').map((s) => s.id));
  const canDragEntry = (entry: CalendarEntry): boolean => {
    if (entry.kind === 'EVENT') {
      return canManageCalendar || entry.eventType === 'CUSTOM';
    }
    const inClosed = Boolean(entry.sprintId && closedSprintIds.has(entry.sprintId));
    return canManageCalendar && !inClosed;
  };
  const currentTimeTopPx = (now.getHours() + now.getMinutes() / 60) * HOUR_HEIGHT;

  return (
    <div className="flex flex-1 flex-col px-5 py-5 space-y-4">
      {/* Cabecera y navegación */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-2">
            <CalendarIcon className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('calendar.title')}</h1>
          </div>

          <div className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface p-0.5">
            <button
              type="button"
              onClick={() => navigate(-1)}
              aria-label={t('calendar.prev')}
              className="inline-flex h-7 w-7 items-center justify-center rounded text-text-secondary hover:bg-app hover:text-text-primary cursor-pointer"
            >
              <ChevronLeft className="h-4 w-4" />
            </button>
            <button
              type="button"
              onClick={() => navigate(0)}
              className="rounded px-2.5 py-1 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
            >
              {t('calendar.today')}
            </button>
            <button
              type="button"
              onClick={() => navigate(1)}
              aria-label={t('calendar.next')}
              className="inline-flex h-7 w-7 items-center justify-center rounded text-text-secondary hover:bg-app hover:text-text-primary cursor-pointer"
            >
              <ChevronRight className="h-4 w-4" />
            </button>
          </div>

          <span className="text-sm font-semibold capitalize text-text-primary">
            {formatRangeTitle(anchor, view, range.days, intlLocale)}
          </span>

          {loading && <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex rounded-md border border-border-subtle bg-surface p-0.5 text-xs">
            {(['month', 'week', 'day'] as CalendarView[]).map((v) => (
              <button
                key={v}
                type="button"
                onClick={() => setView(v)}
                className={`rounded px-2.5 py-1.5 font-medium transition-colors cursor-pointer ${
                  view === v
                    ? 'bg-accent text-white'
                    : 'text-text-secondary hover:text-text-primary'
                }`}
              >
                {v === 'month' ? t('calendar.month') : v === 'week' ? t('calendar.week') : t('calendar.day')}
              </button>
            ))}
          </div>

          <button
            type="button"
            onClick={() => void openIcalModal()}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:border-accent cursor-pointer"
          >
            <Rss className="h-3.5 w-3.5 text-accent" />
            {t('calendar.subscribeIcs')}
          </button>

          <button
            type="button"
            onClick={() => openCreateEvent(anchor)}
            className="inline-flex items-center gap-1.5 rounded-md bg-accent px-3 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
          >
            <Plus className="h-4 w-4" />
            {t('calendar.newEvent')}
          </button>
        </div>
      </div>

      {/* Filtros de 1 clic */}
      <div className="flex flex-wrap items-center gap-2">
        <div className="inline-flex rounded-md border border-border-subtle bg-surface p-0.5 text-xs">
          <button
            type="button"
            onClick={() => setOnlyMine(false)}
            className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1 font-medium cursor-pointer ${
              !onlyMine ? 'bg-accent/10 text-accent' : 'text-text-secondary hover:text-text-primary'
            }`}
          >
            <Users className="h-3.5 w-3.5" />
            {t('calendar.allTeam')}
          </button>
          <button
            type="button"
            onClick={() => setOnlyMine(true)}
            className={`inline-flex items-center gap-1.5 rounded px-2.5 py-1 font-medium cursor-pointer ${
              onlyMine ? 'bg-accent/10 text-accent' : 'text-text-secondary hover:text-text-primary'
            }`}
          >
            <User className="h-3.5 w-3.5" />
            {t('calendar.myTasks')}
          </button>
        </div>

        <button
          type="button"
          onClick={() => setShowTasks((prev) => !prev)}
          className={`rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            showTasks
              ? 'border-sky-300 bg-sky-50 text-sky-800 dark:border-sky-900/70 dark:bg-sky-950/40 dark:text-sky-300'
              : 'border-border-subtle bg-surface text-text-secondary'
          }`}
        >
          {t('calendar.tasks')}
        </button>

        <button
          type="button"
          onClick={() => setShowMeetings((prev) => !prev)}
          className={`rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            showMeetings
              ? 'border-accent/40 bg-accent/10 text-accent'
              : 'border-border-subtle bg-surface text-text-secondary'
          }`}
        >
          {t('calendar.meetings')}
        </button>

        <button
          type="button"
          onClick={() => setShowMilestones((prev) => !prev)}
          className={`inline-flex items-center gap-1 rounded-md border px-2.5 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
            showMilestones
              ? 'border-accent/40 bg-accent/10 text-accent'
              : 'border-border-subtle bg-surface text-text-secondary'
          }`}
        >
          <Flag className="h-3 w-3" />
          {t('calendar.milestones')}
        </button>

        {/* Leyenda compacta */}
        <div className="ml-auto hidden items-center gap-3 text-[11px] text-text-secondary lg:flex">
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-sm bg-sky-500" /> {t('calendar.legendStory')}
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-sm bg-slate-500" /> {t('calendar.legendTask')}
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-sm bg-amber-500" /> {t('calendar.legendBug')}
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-sm bg-red-500" /> {t('calendar.legendBlocked')}
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2.5 w-2.5 rounded-sm bg-accent" /> {t('calendar.legendMeeting')}
          </span>
        </div>
      </div>

      {/* Vista Mes */}
      {view === 'month' && (
        <div className="overflow-hidden rounded-lg border border-border-subtle bg-surface">
          <div className="grid grid-cols-7 border-b border-border-subtle bg-app/70 text-center text-[11px] font-semibold uppercase tracking-wide text-text-secondary">
            {DAY_LABELS.map((label) => (
              <div key={label} className="py-2">
                {label}
              </div>
            ))}
          </div>
          <div className="grid grid-cols-7 divide-x divide-y divide-border-subtle">
            {range.days.map((day) => {
              const isCurrentMonth = day.getMonth() === anchor.getMonth();
              const isToday = sameLocalDay(day, now);
              const dayKey = toLocalDateInput(day);
              const milestones = sprintMilestonesByDay.get(dayKey) ?? [];
              const dayEntries = filteredEntries.filter((en) => isEntryOnDay(en, day));

              return (
                <div
                  key={dayKey}
                  onDragOver={(e) => e.preventDefault()}
                  onDrop={() => handleDropOnDay(day)}
                  onDoubleClick={() => openCreateEvent(day)}
                  className={`group min-h-[112px] p-1.5 transition-colors ${
                    isCurrentMonth ? 'bg-surface' : 'bg-app/50 text-text-secondary'
                  }`}
                >
                  <div className="flex items-center justify-between">
                    <span
                      className={`inline-flex h-6 w-6 items-center justify-center rounded-full text-xs font-medium tabular-nums ${
                        isToday
                          ? 'bg-accent text-white'
                          : isCurrentMonth
                          ? 'text-text-primary'
                          : 'text-text-secondary'
                      }`}
                    >
                      {day.getDate()}
                    </span>
                    <button
                      type="button"
                      onClick={() => openCreateEvent(day)}
                      aria-label={`Crear evento el ${dayKey}`}
                      className="rounded p-0.5 text-text-secondary/60 opacity-0 hover:bg-app hover:text-text-primary group-hover:opacity-100 focus:opacity-100 cursor-pointer"
                    >
                      <Plus className="h-3 w-3" />
                    </button>
                  </div>

                  <div className="mt-1 space-y-1">
                    {milestones.map((m, idx) => (
                      <div
                        key={idx}
                        className="flex items-center gap-1 truncate rounded border border-accent/30 bg-accent/10 px-1.5 py-0.5 text-[10px] font-medium text-accent"
                      >
                        <Flag className="h-2.5 w-2.5 shrink-0" />
                        <span className="truncate">{m.label}</span>
                      </div>
                    ))}

                    {dayEntries.slice(0, 3).map((entry) => {
                      const entryDraggable = canDragEntry(entry);
                      return (
                      <button
                        key={makeInstanceKey(entry)}
                        type="button"
                        draggable={entryDraggable}
                        onDragStart={() => {
                          if (!entryDraggable) return;
                          draggedEntryRef.current = entry;
                        }}
                        onClick={() => {
                          if (entry.kind === 'EVENT') openEditEvent(entry);
                          else setQuickEntry(entry);
                        }}
                        className={`flex w-full items-center gap-1 truncate rounded border px-1.5 py-0.5 text-left text-[10px] font-medium cursor-pointer ${getEntryClasses(entry)}`}
                      >
                        {!entry.allDay && (
                          <span className="shrink-0 tabular-nums opacity-75">
                            {formatLocalTime(entry.startAt)}
                          </span>
                        )}
                        {entry.isBlocked && <AlertOctagon className="h-2.5 w-2.5 shrink-0" />}
                        <span className="truncate">
                          {entry.itemKey ? `${entry.itemKey} ` : ''}
                          {entry.title}
                        </span>
                      </button>
                      );
                    })}

                    {dayEntries.length > 3 && (
                      <button
                        type="button"
                        onClick={() => {
                          setAnchor(day);
                          setView('day');
                        }}
                        className="w-full rounded px-1 text-left text-[10px] font-medium text-text-secondary hover:text-accent cursor-pointer"
                      >
                        +{dayEntries.length - 3} más
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Vistas Semana y Día */}
      {(view === 'week' || view === 'day') && (
        <div className="flex flex-1 flex-col overflow-hidden rounded-lg border border-border-subtle bg-surface">
          {/* Cabecera de días */}
          <div className="flex border-b border-border-subtle bg-app/70">
            <div className="w-16 shrink-0 border-r border-border-subtle" />
            <div
              className={`grid flex-1 divide-x divide-border-subtle ${
                view === 'week' ? 'grid-cols-7' : 'grid-cols-1'
              }`}
            >
              {range.days.map((day) => {
                const isToday = sameLocalDay(day, now);
                const dayKey = toLocalDateInput(day);
                const milestones = sprintMilestonesByDay.get(dayKey) ?? [];
                const allDayEntries = filteredEntries.filter(
                  (en) => en.allDay && isEntryOnDay(en, day)
                );

                return (
                  <div key={dayKey} className="min-w-0 px-2 py-2 space-y-1">
                    <div className="flex items-center justify-center gap-1.5">
                      <span className="text-[11px] font-medium uppercase text-text-secondary">
                        {DAY_LABELS[(day.getDay() + 6) % 7]}
                      </span>
                      <span
                        className={`inline-flex h-6 w-6 items-center justify-center rounded-full text-xs font-semibold tabular-nums ${
                          isToday ? 'bg-accent text-white' : 'text-text-primary'
                        }`}
                      >
                        {day.getDate()}
                      </span>
                    </div>

                    {milestones.map((m, i) => (
                      <div
                        key={i}
                        className="flex items-center justify-center gap-1 truncate rounded border border-accent/30 bg-accent/10 px-1.5 py-0.5 text-[10px] font-medium text-accent"
                      >
                        <Flag className="h-2.5 w-2.5 shrink-0" />
                        <span className="truncate">{m.label}</span>
                      </div>
                    ))}

                    {allDayEntries.slice(0, 3).map((entry) => {
                      const entryDraggable = canDragEntry(entry);
                      return (
                      <button
                        key={makeInstanceKey(entry)}
                        type="button"
                        draggable={entryDraggable}
                        onDragStart={() => {
                          if (!entryDraggable) return;
                          draggedEntryRef.current = entry;
                        }}
                        onClick={() => setQuickEntry(entry)}
                        className={`flex w-full items-center gap-1 truncate rounded border px-1.5 py-0.5 text-left text-[10px] font-medium cursor-pointer ${getEntryClasses(entry)}`}
                      >
                        <span className="truncate">
                          {entry.itemKey ? `${entry.itemKey} ` : ''}
                          {entry.title}
                        </span>
                      </button>
                      );
                    })}
                    {allDayEntries.length > 3 && (
                      <div className="text-center text-[10px] text-text-secondary">
                        +{allDayEntries.length - 3} todo el día
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          {/* Rejilla horaria */}
          <div ref={gridScrollRef} className="relative max-h-[600px] overflow-y-auto">
            <div className="flex" style={{ height: `${24 * HOUR_HEIGHT}px` }}>
              {/* Columna de horas */}
              <div className="w-16 shrink-0 border-r border-border-subtle bg-surface">
                {HOURS.map((h) => (
                  <div
                    key={h}
                    className="relative pr-2 text-right text-[10px] tabular-nums text-text-secondary"
                    style={{ height: `${HOUR_HEIGHT}px` }}
                  >
                    <span className={h === 0 ? 'relative top-0.5' : 'relative -top-2'}>
                      {String(h).padStart(2, '0')}:00
                    </span>
                  </div>
                ))}
              </div>

              {/* Columnas de días */}
              <div
                className={`relative grid flex-1 divide-x divide-border-subtle ${
                  view === 'week' ? 'grid-cols-7' : 'grid-cols-1'
                }`}
              >
                {range.days.map((day) => {
                  const isToday = sameLocalDay(day, now);
                  const timedEntries = filteredEntries.filter(
                    (en) => !en.allDay && isEntryOnDay(en, day)
                  );

                  return (
                    <div key={toLocalDateInput(day)} className="relative">
                      {/* Slots de hora */}
                      {HOURS.map((h) => (
                        <div
                          key={h}
                          onDragOver={(e) => e.preventDefault()}
                          onDrop={() => handleDropOnHour(day, h)}
                          onDoubleClick={() => openCreateEvent(day, h)}
                          className="border-b border-border-subtle/70"
                          style={{ height: `${HOUR_HEIGHT}px` }}
                        />
                      ))}

                      {/* Indicador de hora actual */}
                      {isToday && (
                        <div
                          className="pointer-events-none absolute left-0 right-0 z-20 flex items-center"
                          style={{ top: `${currentTimeTopPx}px` }}
                        >
                          <span className="h-2.5 w-2.5 -ml-1 rounded-full bg-red-500" />
                          <span className="h-0.5 flex-1 bg-red-500" />
                        </div>
                      )}

                      {/* Bloques de eventos / tareas */}
                      {timedEntries.map((entry) => {
                        const key = makeInstanceKey(entry);
                        const start = new Date(entry.startAt);
                        const end = new Date(entry.endAt);

                        const dayStartMs = startOfLocalDay(day).getTime();
                        const dayEndMs = dayStartMs + 24 * 60 * 60 * 1000;
                        const clampedStartMs = Math.max(start.getTime(), dayStartMs);
                        const clampedEndMs = Math.min(end.getTime(), dayEndMs);
                        const startMin = (clampedStartMs - dayStartMs) / 60000;
                        const rawDurationMin = Math.max(30, (clampedEndMs - clampedStartMs) / 60000);
                        const previewExtra =
                          resizingPreview?.key === key ? resizingPreview.extraMinutes : 0;
                        const finalDurationMin = Math.max(30, rawDurationMin + previewExtra);

                        const topPx = (startMin / 60) * HOUR_HEIGHT;
                        const heightPx = Math.max(22, (finalDurationMin / 60) * HOUR_HEIGHT);

                        const entryDraggable = canDragEntry(entry);

                        return (
                          <div
                            key={key}
                            draggable={entryDraggable}
                            onDragStart={() => {
                              if (!entryDraggable) return;
                              draggedEntryRef.current = entry;
                            }}
                            onClick={() => {
                              if (entry.kind === 'EVENT') openEditEvent(entry);
                              else setQuickEntry(entry);
                            }}
                            style={{ top: `${topPx}px`, height: `${heightPx}px` }}
                            className={`group absolute left-1 right-1 z-10 flex flex-col overflow-hidden rounded-md border px-2 py-1 text-[11px] leading-tight cursor-pointer select-none ${getEntryClasses(entry)}`}
                          >
                            <div className="flex items-center gap-1 font-semibold">
                              {entry.isBlocked && <AlertOctagon className="h-3 w-3 shrink-0" />}
                              {entry.kind === 'EVENT' &&
                                entry.recurrenceRule &&
                                entry.recurrenceRule !== 'NONE' && (
                                  <Repeat className="h-3 w-3 shrink-0 opacity-75" />
                                )}
                              <span className="truncate">
                                {entry.itemKey ? `${entry.itemKey} · ` : ''}
                                {entry.title}
                              </span>
                            </div>
                            {heightPx >= 36 && (
                              <span className="text-[10px] tabular-nums opacity-80">
                                {formatLocalTime(entry.startAt)} — {formatLocalTime(entry.endAt)}
                              </span>
                            )}

                            {/* Handle de redimensionado */}
                            {entryDraggable && (
                              <div
                                onPointerDown={(e) => startResize(e, entry)}
                                onClick={(e) => e.stopPropagation()}
                                title="Arrastra para cambiar duración"
                                className="absolute bottom-0 left-0 right-0 h-2 cursor-ns-resize opacity-0 transition-opacity hover:bg-black/10 group-hover:opacity-100"
                              />
                            )}
                          </div>
                        );
                      })}
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal crear/editar/eliminar evento */}
      {eventModalOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label={editingEventId ? 'Editar evento' : 'Nuevo evento'}
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/40 p-4"
          onClick={() => setEventModalOpen(false)}
        >
          <div
            className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-center justify-between border-b border-border-subtle pb-3">
              <h2 className="text-base font-semibold">
                {editingEventId ? 'Editar evento' : 'Nuevo evento'}
              </h2>
              <button
                type="button"
                onClick={() => setEventModalOpen(false)}
                aria-label="Cerrar modal"
                className="text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={handleSaveEvent} className="mt-4 space-y-3.5">
              <div>
                <label htmlFor="ev-title" className="block text-xs font-medium text-text-secondary">
                  Título
                </label>
                <input
                  id="ev-title"
                  type="text"
                  required
                  value={evTitle}
                  onChange={(e) => setEvTitle(e.target.value)}
                  placeholder="ej. Daily Scrum"
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-3 py-2 text-sm text-text-primary outline-none focus:border-accent"
                />
              </div>

              <div>
                <label htmlFor="ev-type" className="block text-xs font-medium text-text-secondary">
                  Tipo
                </label>
                <select
                  id="ev-type"
                  value={evType}
                  onChange={(e) => setEvType(e.target.value as CalendarEventType)}
                  className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                >
                  {(Object.keys(EVENT_TYPE_LABELS) as CalendarEventType[]).map((t) => (
                    <option key={t} value={t}>
                      {EVENT_TYPE_LABELS[t]}
                    </option>
                  ))}
                </select>
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="ev-start" className="block text-xs font-medium text-text-secondary">
                    Inicio (hora local)
                  </label>
                  <input
                    id="ev-start"
                    type="datetime-local"
                    required
                    value={evStart}
                    onChange={(e) => setEvStart(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
                <div>
                  <label htmlFor="ev-end" className="block text-xs font-medium text-text-secondary">
                    Fin (hora local)
                  </label>
                  <input
                    id="ev-end"
                    type="datetime-local"
                    required
                    value={evEnd}
                    onChange={(e) => setEvEnd(e.target.value)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                  />
                </div>
              </div>

              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                <div>
                  <label htmlFor="ev-rec" className="block text-xs font-medium text-text-secondary">
                    Recurrencia
                  </label>
                  <select
                    id="ev-rec"
                    value={evRecurrence}
                    onChange={(e) => setEvRecurrence(e.target.value as RecurrenceRule)}
                    className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-2 text-xs text-text-primary outline-none focus:border-accent"
                  >
                    {(Object.keys(RECURRENCE_LABELS) as RecurrenceRule[]).map((r) => (
                      <option key={r} value={r}>
                        {RECURRENCE_LABELS[r]}
                      </option>
                    ))}
                  </select>
                </div>
                {evRecurrence !== 'NONE' && (
                  <div>
                    <label
                      htmlFor="ev-rec-until"
                      className="block text-xs font-medium text-text-secondary"
                    >
                      Repetir hasta
                    </label>
                    <input
                      id="ev-rec-until"
                      type="date"
                      value={evRecurrenceUntil}
                      onChange={(e) => setEvRecurrenceUntil(e.target.value)}
                      className="mt-1 w-full rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs text-text-primary outline-none focus:border-accent"
                    />
                  </div>
                )}
              </div>

              <div className="flex items-center justify-between pt-2">
                {editingEventId ? (
                  <button
                    type="button"
                    disabled={deletingEvent}
                    onClick={() => void handleDeleteEvent()}
                    className="inline-flex items-center gap-1.5 rounded-md border border-red-300 px-3 py-2 text-xs font-medium text-red-700 hover:bg-red-50 disabled:opacity-60 dark:border-red-900/70 dark:text-red-300 dark:hover:bg-red-950/30 cursor-pointer"
                  >
                    {deletingEvent ? (
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    ) : (
                      <Trash2 className="h-3.5 w-3.5" />
                    )}
                    Eliminar
                  </button>
                ) : (
                  <span />
                )}

                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setEventModalOpen(false)}
                    className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-xs font-medium text-text-secondary hover:text-text-primary cursor-pointer"
                  >
                    Cancelar
                  </button>
                  <button
                    type="submit"
                    disabled={savingEvent || !evTitle.trim()}
                    className="inline-flex items-center gap-1.5 rounded-md bg-accent px-4 py-2 text-xs font-medium text-white hover:bg-accent-hover disabled:opacity-60 cursor-pointer"
                  >
                    {savingEvent && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                    {editingEventId ? 'Guardar' : 'Crear'}
                  </button>
                </div>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Popover rápido de tarea */}
      {quickEntry && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Resumen rápido de tarea"
          className="fixed inset-0 z-40 flex items-center justify-center bg-black/35 p-4"
          onClick={() => setQuickEntry(null)}
        >
          <div
            className="w-full max-w-sm rounded-lg border border-border-subtle bg-surface p-4 space-y-3"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-2">
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  {quickEntry.itemKey && (
                    <span className="font-mono text-xs font-semibold text-text-secondary">
                      {quickEntry.itemKey}
                    </span>
                  )}
                  {quickEntry.itemStatus && (
                    <span className="rounded border border-border-subtle bg-app px-2 py-0.5 text-[10px] font-medium text-text-primary">
                      {STATUS_LABELS[quickEntry.itemStatus]}
                    </span>
                  )}
                </div>
                <h3 className="mt-1.5 text-sm font-semibold text-text-primary">
                  {quickEntry.title}
                </h3>
                <p className="mt-1 text-xs text-text-secondary">
                  {quickEntry.allDay
                    ? 'Todo el día (sprint activo)'
                    : `${formatLocalTime(quickEntry.startAt)} — ${formatLocalTime(quickEntry.endAt)}`}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setQuickEntry(null)}
                aria-label="Cerrar resumen"
                className="text-text-secondary hover:text-text-primary cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {quickEntry.isBlocked && (
              <div className="inline-flex items-center gap-1.5 rounded border border-red-200 bg-red-50 px-2 py-1 text-xs text-red-700 dark:border-red-900/70 dark:bg-red-950/40 dark:text-red-300">
                <AlertOctagon className="h-3.5 w-3.5 shrink-0" />
                <span>{quickEntry.blockReason || 'Tarea bloqueada'}</span>
              </div>
            )}

            {quickEntry.hasSuggestedCommits && (
              <div className="inline-flex items-center gap-1.5 rounded border border-amber-200 bg-amber-50 px-2 py-1 text-xs text-amber-800 dark:border-amber-900/70 dark:bg-amber-950/40 dark:text-amber-300">
                <GitCommitHorizontal className="h-3.5 w-3.5 shrink-0" />
                <span>Commit sugerido pendiente de confirmación</span>
              </div>
            )}

            <div className="flex flex-wrap items-center justify-end gap-2 border-t border-border-subtle pt-3">
              {quickEntry.latestCommitUrl && (
                <a
                  href={quickEntry.latestCommitUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-app px-2.5 py-1.5 text-xs font-medium text-text-primary hover:border-accent hover:text-accent"
                >
                  Ver código ↗
                  <ExternalLink className="h-3 w-3 opacity-70" />
                </a>
              )}
              {quickEntry.itemStatus === 'IN_REVIEW' && (() => {
                const canModerate =
                  selectedProject.myRole === 'OWNER' ||
                  selectedProject.myRole === 'PO' ||
                  selectedProject.myRole === 'SM';
                const canApprove =
                  selectedProject.approvalMode === 'PEER_REVIEW'
                    ? !quickEntry.assigneeId || quickEntry.assigneeId !== user?.id
                    : canModerate;
                const canRequestChanges = selectedProject.myRole !== 'PO';
                return (
                  <>
                    {canRequestChanges && (
                      <button
                        type="button"
                        onClick={async () => {
                          const entry = quickEntry;
                          setQuickEntry(null);
                          try {
                            await itemApi.transitionItem(entry.sourceId, { targetStatus: 'IN_PROGRESS' });
                            await loadCalendar();
                            showSuccess('Se solicitaron cambios.');
                          } catch (err) {
                            showError(err, 'No se pudo actualizar la tarea.');
                          }
                        }}
                        className="inline-flex items-center gap-1 rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
                      >
                        <RotateCcw className="h-3 w-3" />
                        Pedir cambios
                      </button>
                    )}
                    {canApprove && (
                      <button
                        type="button"
                        onClick={async () => {
                          const entry = quickEntry;
                          setQuickEntry(null);
                          try {
                            await itemApi.transitionItem(entry.sourceId, { targetStatus: 'DONE' });
                            await loadCalendar();
                            showSuccess('Tarea aprobada.');
                          } catch (err) {
                            showError(err, 'No se pudo aprobar la tarea.');
                          }
                        }}
                        className="inline-flex items-center gap-1 rounded-md bg-accent px-2.5 py-1.5 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
                      >
                        <Check className="h-3 w-3" />
                        Aprobar
                      </button>
                    )}
                  </>
                );
              })()}
              <button
                type="button"
                onClick={() => {
                  const id = quickEntry.sourceId;
                  setQuickEntry(null);
                  setActiveItemId(id);
                }}
                className="rounded-md border border-border-subtle bg-surface px-2.5 py-1.5 text-xs font-medium text-text-primary hover:bg-app cursor-pointer"
              >
                Abrir detalle
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Drawer rápido de tarea (con botones Aprobar/Pedir cambios si IN_REVIEW) */}
      <TaskDetailDrawer
        itemId={activeItemId}
        project={selectedProject}
        members={members}
        onClose={() => setActiveItemId(null)}
        onItemChanged={() => {
          void loadCalendar();
        }}
        onItemDeleted={handleItemDeleted}
        onTransition={handleTransition}
      />

      {/* Modal de suscripción iCal (.ics) */}
      {icalModalOpen && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/45 p-4 backdrop-blur-[1px]"
          onClick={() => setIcalModalOpen(false)}
        >
          <div
            className="w-full max-w-lg rounded-xl border border-border-subtle bg-surface-elevated p-5 shadow-xl space-y-4"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 className="flex items-center gap-2 text-base font-semibold text-text-primary">
                  <Rss className="h-4 w-4 text-accent" />
                  {t('calendar.icalTitle')}
                </h2>
                <p className="mt-1 text-xs text-text-secondary">
                  {t('calendar.icalSubtitle')}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setIcalModalOpen(false)}
                className="rounded-md p-1 text-text-secondary hover:bg-app hover:text-text-primary cursor-pointer"
                aria-label={t('common.close')}
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {icalLoading ? (
              <div className="flex items-center justify-center py-6 text-xs text-text-secondary">
                <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
                {t('calendar.icalGenerating')}
              </div>
            ) : (
              <div className="space-y-3">
                <div className="flex items-center gap-2">
                  <input
                    type="text"
                    readOnly
                    value={icalFeedUrl}
                    className="min-w-0 flex-1 rounded-md border border-border-subtle bg-app px-3 py-2 font-mono text-xs text-text-primary outline-none"
                  />
                  <button
                    type="button"
                    onClick={() => void handleCopyIcalUrl()}
                    className="inline-flex shrink-0 items-center gap-1.5 rounded-md bg-accent px-3 py-2 text-xs font-medium text-white hover:bg-accent-hover cursor-pointer"
                  >
                    {icalCopied ? <Check className="h-3.5 w-3.5" /> : <Copy className="h-3.5 w-3.5" />}
                    {icalCopied ? t('common.copied') : t('common.copy')}
                  </button>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-2 border-t border-border-subtle pt-3">
                  <a
                    href={icalFeedUrl}
                    download="agile-organizer.ics"
                    className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium text-text-primary hover:border-accent"
                  >
                    <Download className="h-3.5 w-3.5" />
                    {t('calendar.icalDownload')}
                  </a>

                  <button
                    type="button"
                    disabled={icalRegenerating}
                    onClick={() => void handleRegenerateIcal()}
                    className="inline-flex items-center gap-1.5 rounded-md border border-red-300 bg-red-50 px-3 py-1.5 text-xs font-medium text-red-700 hover:bg-red-100 disabled:opacity-50 dark:border-red-900/70 dark:bg-red-950/30 dark:text-red-300 cursor-pointer"
                  >
                    {icalRegenerating ? (
                      <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    ) : (
                      <RefreshCw className="h-3.5 w-3.5" />
                    )}
                    {t('calendar.icalRegenerate')}
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
