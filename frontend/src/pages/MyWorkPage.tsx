import { useCallback, useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  AlertOctagon,
  ArrowRight,
  Bell,
  CalendarClock,
  CheckCircle2,
  Eye,
  Inbox,
  Link2,
  ListTodo,
  Loader2,
  PlayCircle,
  RefreshCw,
} from 'lucide-react';
import { userApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { getPriorityLabel, getStatusLabel, formatDateOnly } from '../utils/methodology';
import type { MyWorkItemSummary, MyWorkResponse } from '../types/api';

const PRIORITY_COLORS: Record<string, string> = {
  CRITICAL: 'bg-red-500/15 text-red-700 border-red-300 dark:text-red-300 dark:border-red-900/70',
  HIGH: 'bg-amber-500/15 text-amber-800 border-amber-300 dark:text-amber-300 dark:border-amber-900/70',
  MEDIUM: 'bg-sky-500/10 text-sky-700 border-sky-200 dark:text-sky-300 dark:border-sky-900/60',
  LOW: 'bg-app text-text-secondary border-border-subtle',
};

export function MyWorkPage() {
  const { selectProject } = useWorkspace();
  const { showError } = useToast();
  const { t } = useI18n();
  const navigate = useNavigate();

  const [data, setData] = useState<MyWorkResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [selectedProjectFilter, setSelectedProjectFilter] = useState<string>('ALL');

  const loadWork = useCallback(async () => {
    setLoading(true);
    try {
      const res = await userApi.getMyWork();
      setData(res);
    } catch (err) {
      showError(err, t('myWork.loadError'));
    } finally {
      setLoading(false);
    }
  }, [showError]);

  useEffect(() => {
    void loadWork();
  }, [loadWork]);

  const projectOptions = useMemo(() => {
    if (!data) return [];
    const map = new Map<string, { id: string; name: string; projectKey: string; teamName: string }>();
    const all = [
      ...data.overdueAndDueToday,
      ...data.inProgress,
      ...data.awaitingMyReview,
      ...data.blockingOthers,
      ...data.assignedUpNext,
    ];
    for (const item of all) {
      if (!map.has(item.projectId)) {
        map.set(item.projectId, {
          id: item.projectId,
          name: item.projectName,
          projectKey: item.projectKey,
          teamName: item.teamName,
        });
      }
    }
    return Array.from(map.values()).sort((a, b) => a.name.localeCompare(b.name));
  }, [data]);

  const filterList = useCallback(
    (items: MyWorkItemSummary[]) => {
      if (selectedProjectFilter === 'ALL') return items;
      return items.filter((i) => i.projectId === selectedProjectFilter);
    },
    [selectedProjectFilter]
  );

  const overdue = useMemo(() => filterList(data?.overdueAndDueToday ?? []), [data, filterList]);
  const inProgress = useMemo(() => filterList(data?.inProgress ?? []), [data, filterList]);
  const awaitingReview = useMemo(() => filterList(data?.awaitingMyReview ?? []), [data, filterList]);
  const blockingOthers = useMemo(() => filterList(data?.blockingOthers ?? []), [data, filterList]);
  const upNext = useMemo(() => filterList(data?.assignedUpNext ?? []), [data, filterList]);

  const totalOpen = overdue.length + inProgress.length + awaitingReview.length + upNext.length;

  const handleOpenItem = (item: MyWorkItemSummary) => {
    selectProject(item.projectId);
    navigate(`/projects/${item.projectId}/board?item=${item.id}`);
  };

  const renderSection = (
    title: string,
    description: string,
    items: MyWorkItemSummary[],
    icon: typeof Inbox,
    accentClass: string,
    emptyText: string
  ) => {
    const Icon = icon;
    return (
      <section className="rounded-lg border border-border-subtle bg-surface">
        <div className="flex items-center justify-between gap-2 border-b border-border-subtle px-4 py-3">
          <div className="flex items-center gap-2 min-w-0">
            <Icon className={`h-4 w-4 shrink-0 ${accentClass}`} />
            <h2 className="text-sm font-semibold text-text-primary">{title}</h2>
            <span className="rounded bg-app px-1.5 py-0.5 text-[11px] font-semibold text-text-secondary tabular-nums">
              {items.length}
            </span>
          </div>
          <span className="hidden text-[11px] text-text-secondary sm:inline">{description}</span>
        </div>

        {items.length === 0 ? (
          <p className="px-4 py-4 text-xs text-text-secondary">{emptyText}</p>
        ) : (
          <ul className="divide-y divide-border-subtle">
            {items.map((item) => (
              <li key={`${title}-${item.id}`}>
                <button
                  type="button"
                  onClick={() => handleOpenItem(item)}
                  className="group flex w-full items-center justify-between gap-3 px-4 py-3 text-left transition-colors hover:bg-app cursor-pointer"
                >
                  <div className="min-w-0 flex-1 space-y-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="font-mono text-[11px] font-semibold text-accent">
                        {item.itemKey}
                      </span>
                      <span className="rounded border border-border-subtle bg-app px-1.5 py-0.5 text-[10px] font-medium text-text-secondary">
                        {item.teamName} · {item.projectName}
                      </span>
                      <span className="rounded border border-border-subtle bg-surface px-1.5 py-0.5 text-[10px] font-medium text-text-secondary">
                        {getStatusLabel(item.status)}
                      </span>
                      <span
                        className={`rounded border px-1.5 py-0.5 text-[10px] font-medium ${PRIORITY_COLORS[item.priority] ?? PRIORITY_COLORS.MEDIUM}`}
                      >
                        {getPriorityLabel(item.priority)}
                      </span>
                      {item.isBlocked && (
                        <span className="ao-badge-danger inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium">
                          <AlertOctagon className="h-3 w-3" />
                          {t('myWork.blockedBadge')}
                        </span>
                      )}
                      {item.blockingCount > 0 && (
                        <span className="ao-badge-warn inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium tabular-nums">
                          <Link2 className="h-3 w-3" />
                          {t('myWork.blockingBadge', { count: item.blockingCount })}
                        </span>
                      )}
                    </div>
                    <p className="truncate text-sm font-medium text-text-primary group-hover:text-accent">
                      {item.title}
                    </p>
                  </div>

                  <div className="flex shrink-0 items-center gap-3 text-[11px] text-text-secondary">
                    {item.scheduledEnd && (
                      <span className="hidden tabular-nums sm:inline">
                        {formatDateOnly(item.scheduledEnd.slice(0, 10))}
                      </span>
                    )}
                    {item.storyPoints !== null && (
                      <span className="rounded bg-app px-1.5 py-0.5 font-semibold tabular-nums">
                        {item.storyPoints} pt
                      </span>
                    )}
                    <ArrowRight className="h-4 w-4 text-text-secondary transition-transform group-hover:translate-x-0.5 group-hover:text-accent" />
                  </div>
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    );
  };

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <Inbox className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('myWork.title')}</h1>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {t('myWork.subtitle')}
          </p>
        </div>

        <button
          type="button"
          onClick={() => void loadWork()}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:border-accent disabled:opacity-60 cursor-pointer"
        >
          {loading ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <RefreshCw className="h-3.5 w-3.5" />}
          {t('common.refresh')}
        </button>
      </div>

      {/* KPIs */}
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
        <div className="rounded-lg border border-border-subtle bg-surface p-3.5">
          <div className="text-[11px] font-medium text-text-secondary">{t('myWork.kpiOverdue')}</div>
          <div className={`mt-1 text-2xl font-semibold tabular-nums ${overdue.length > 0 ? 'text-red-600 dark:text-red-400' : 'text-text-primary'}`}>
            {overdue.length}
          </div>
        </div>
        <div className="rounded-lg border border-border-subtle bg-surface p-3.5">
          <div className="text-[11px] font-medium text-text-secondary">{t('myWork.kpiInProgress')}</div>
          <div className="mt-1 text-2xl font-semibold tabular-nums text-accent">
            {inProgress.length}
          </div>
        </div>
        <div className="rounded-lg border border-border-subtle bg-surface p-3.5">
          <div className="text-[11px] font-medium text-text-secondary">{t('myWork.kpiReview')}</div>
          <div className="mt-1 text-2xl font-semibold tabular-nums text-amber-600 dark:text-amber-400">
            {awaitingReview.length}
          </div>
        </div>
        <div className="rounded-lg border border-border-subtle bg-surface p-3.5">
          <div className="text-[11px] font-medium text-text-secondary">{t('myWork.kpiBlocking')}</div>
          <div className="mt-1 text-2xl font-semibold tabular-nums text-text-primary">
            {blockingOthers.length}
          </div>
        </div>
        <div className="col-span-2 rounded-lg border border-border-subtle bg-surface p-3.5 sm:col-span-1">
          <div className="flex items-center gap-1 text-[11px] font-medium text-text-secondary">
            <Bell className="h-3.5 w-3.5" />
            {t('myWork.kpiUnread')}
          </div>
          <div className="mt-1 text-2xl font-semibold tabular-nums text-text-primary">
            {data?.unreadNotificationsCount ?? 0}
          </div>
        </div>
      </div>

      {/* Filtros por proyecto */}
      {projectOptions.length > 1 && (
        <div className="flex flex-wrap items-center gap-1.5">
          <button
            type="button"
            onClick={() => setSelectedProjectFilter('ALL')}
            className={`rounded-full border px-3 py-1 text-xs font-medium transition-colors cursor-pointer ${
              selectedProjectFilter === 'ALL'
                ? 'border-accent bg-accent text-white'
                : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
            }`}
          >
            {t('myWork.allProjects')}
          </button>
          {projectOptions.map((proj) => (
            <button
              key={proj.id}
              type="button"
              onClick={() => setSelectedProjectFilter(proj.id)}
              className={`rounded-full border px-3 py-1 text-xs font-medium transition-colors cursor-pointer ${
                selectedProjectFilter === proj.id
                  ? 'border-accent bg-accent text-white'
                  : 'border-border-subtle bg-surface text-text-secondary hover:text-text-primary'
              }`}
            >
              {proj.projectKey} · {proj.name}
            </button>
          ))}
        </div>
      )}

      {loading && !data ? (
        <div className="flex items-center justify-center py-12 text-sm text-text-secondary">
          <Loader2 className="mr-2 h-4 w-4 animate-spin text-accent" />
          {t('myWork.loading')}
        </div>
      ) : totalOpen === 0 && blockingOthers.length === 0 ? (
        <div className="rounded-lg border border-border-subtle bg-surface p-10 text-center">
          <CheckCircle2 className="mx-auto h-8 w-8 text-emerald-500" />
          <p className="mt-3 text-sm font-semibold text-text-primary">{t('myWork.allClearTitle')}</p>
          <p className="mt-1 text-xs text-text-secondary">
            {t('myWork.allClearSubtitle')}
          </p>
        </div>
      ) : (
        <div className="space-y-4">
          {(overdue.length > 0 || selectedProjectFilter !== 'ALL') &&
            renderSection(
              t('myWork.sectionOverdue'),
              t('myWork.sectionOverdueDesc'),
              overdue,
              CalendarClock,
              'text-red-500',
              t('myWork.sectionOverdueEmpty')
            )}

          {renderSection(
            t('myWork.sectionInProgress'),
            t('myWork.sectionInProgressDesc'),
            inProgress,
            PlayCircle,
            'text-accent',
            t('myWork.sectionInProgressEmpty')
          )}

          {renderSection(
            t('myWork.sectionReview'),
            t('myWork.sectionReviewDesc'),
            awaitingReview,
            Eye,
            'text-amber-500',
            t('myWork.sectionReviewEmpty')
          )}

          {blockingOthers.length > 0 &&
            renderSection(
              t('myWork.sectionBlocking'),
              t('myWork.sectionBlockingDesc'),
              blockingOthers,
              Link2,
              'text-orange-500',
              t('myWork.sectionBlockingEmpty')
            )}

          {renderSection(
            t('myWork.sectionUpNext'),
            t('myWork.sectionUpNextDesc'),
            upNext,
            ListTodo,
            'text-sky-500',
            t('myWork.sectionUpNextEmpty')
          )}
        </div>
      )}
    </div>
  );
}
