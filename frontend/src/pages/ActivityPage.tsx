import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Lock, RefreshCw, Search, ShieldCheck, X } from 'lucide-react';
import { projectApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useI18n } from '../i18n/I18nContext';
import { useToast } from '../components/ToastProvider';
import { ActivityTimeline } from '../components/ActivityTimeline';
import { ModuleLogo } from '../components/ModuleLogo';
import { canManageItems } from '../utils/methodology';
import type { ActivityLogEntry } from '../types/api';

type ActionFilter = 'ALL' | 'status' | 'storyPoints' | 'assigneeId' | 'sprintId' | 'dependency' | 'other';

const KNOWN_FIELDS = new Set(['status', 'storyPoints', 'assigneeId', 'sprintId', 'dependency']);

export function ActivityPage() {
  const { selectedTeam, selectedProject } = useWorkspace();
  const { t } = useI18n();
  const { showError } = useToast();

  const isAllowed = canManageItems(selectedTeam?.myRole);

  const [entries, setEntries] = useState<ActivityLogEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [search, setSearch] = useState('');
  const [actorFilter, setActorFilter] = useState<string>('ALL');
  const [actionFilter, setActionFilter] = useState<ActionFilter>('ALL');

  const fetchActivity = useCallback(async () => {
    if (!selectedProject?.id || !isAllowed) {
      setEntries([]);
      return;
    }
    setLoading(true);
    try {
      const data = await projectApi.listActivity(selectedProject.id, 100);
      setEntries(data);
    } catch (err) {
      showError(err, t('activity.loadError'));
    } finally {
      setLoading(false);
    }
  }, [selectedProject?.id, isAllowed, showError, t]);

  useEffect(() => {
    void fetchActivity();
  }, [fetchActivity]);

  const actors = useMemo(() => {
    const names = new Set<string>();
    for (const entry of entries) {
      if (entry.actorName) names.add(entry.actorName);
    }
    return Array.from(names).sort((a, b) => a.localeCompare(b));
  }, [entries]);

  const filteredEntries = useMemo(() => {
    const q = search.trim().toLowerCase();
    return entries.filter((entry) => {
      if (actorFilter !== 'ALL' && entry.actorName !== actorFilter) {
        return false;
      }
      if (actionFilter === 'other') {
        if (KNOWN_FIELDS.has(entry.field)) return false;
      } else if (actionFilter !== 'ALL' && entry.field !== actionFilter) {
        return false;
      }
      if (!q) return true;
      return (
        entry.actorName.toLowerCase().includes(q) ||
        (entry.itemKey ?? '').toLowerCase().includes(q) ||
        (entry.itemTitle ?? '').toLowerCase().includes(q) ||
        entry.field.toLowerCase().includes(q) ||
        (entry.oldValue ?? '').toLowerCase().includes(q) ||
        (entry.newValue ?? '').toLowerCase().includes(q)
      );
    });
  }, [entries, search, actorFilter, actionFilter]);

  if (!selectedProject) {
    return (
      <div className="mx-auto flex w-full max-w-4xl flex-1 items-center justify-center p-6">
        <p className="text-sm text-text-secondary">{t('shell.noProjects')}</p>
      </div>
    );
  }

  if (!isAllowed) {
    return (
      <div className="mx-auto flex w-full max-w-lg flex-1 items-center justify-center p-6">
        <div className="w-full rounded-xl border border-border-subtle bg-surface p-8 text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-xl border border-fuchsia-300/60 bg-fuchsia-500/10 text-fuchsia-700 dark:border-fuchsia-400/25 dark:text-fuchsia-300">
            <Lock className="h-5 w-5" />
          </div>
          <h1 className="mt-4 text-lg font-semibold tracking-tight text-text-primary">
            {t('activity.restrictedTitle')}
          </h1>
          <p className="mt-2 text-sm leading-relaxed text-text-secondary">
            {t('activity.restrictedDesc')}
          </p>
          <Link
            to={`/projects/${selectedProject.id}/board`}
            className="mt-6 inline-flex items-center justify-center rounded-md bg-accent px-4 py-2 text-xs font-medium text-white transition-opacity hover:opacity-90"
          >
            {t('activity.backToBoard')}
          </Link>
        </div>
      </div>
    );
  }

  const hasFilters = Boolean(search.trim()) || actorFilter !== 'ALL' || actionFilter !== 'ALL';

  return (
    <div className="mx-auto w-full max-w-5xl space-y-6 px-6 py-8">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="flex items-start gap-3.5">
          <ModuleLogo name="activity" variant="tile" size="md" className="mt-0.5" />
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-xl font-semibold tracking-tight text-text-primary">
                {t('activity.title')}
              </h1>
              <span className="inline-flex items-center gap-1 rounded-md border border-fuchsia-300/60 bg-fuchsia-500/10 px-2 py-0.5 text-[11px] font-medium text-fuchsia-700 dark:border-fuchsia-400/25 dark:text-fuchsia-300">
                <ShieldCheck className="h-3 w-3" />
                {t('activity.badge')}
              </span>
            </div>
            <p className="mt-1 text-xs text-text-secondary">{t('activity.subtitle')}</p>
          </div>
        </div>

        <button
          type="button"
          disabled={loading}
          onClick={() => void fetchActivity()}
          className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium text-text-primary transition-colors hover:border-accent hover:text-accent disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          {t('activity.refresh')}
        </button>
      </div>

      {/* Filters */}
      <div className="flex flex-wrap items-center gap-2.5 rounded-lg border border-border-subtle bg-surface p-3">
        <div className="relative min-w-[220px] flex-1">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-text-secondary" />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder={t('activity.searchPlaceholder')}
            className="h-8 w-full rounded-md border border-border-subtle bg-app pl-8 pr-7 text-xs text-text-primary outline-none focus:border-accent"
          />
          {search && (
            <button
              type="button"
              onClick={() => setSearch('')}
              className="absolute right-2 top-1/2 -translate-y-1/2 text-text-secondary hover:text-text-primary cursor-pointer"
              aria-label={t('shell.clearSearch')}
            >
              <X className="h-3 w-3" />
            </button>
          )}
        </div>

        <select
          value={actorFilter}
          onChange={(e) => setActorFilter(e.target.value)}
          className="h-8 rounded-md border border-border-subtle bg-app px-2.5 text-xs text-text-primary outline-none focus:border-accent"
        >
          <option value="ALL">{t('activity.allMembers')}</option>
          {actors.map((name) => (
            <option key={name} value={name}>
              {name}
            </option>
          ))}
        </select>

        <select
          value={actionFilter}
          onChange={(e) => setActionFilter(e.target.value as ActionFilter)}
          className="h-8 rounded-md border border-border-subtle bg-app px-2.5 text-xs text-text-primary outline-none focus:border-accent"
        >
          <option value="ALL">{t('activity.allActions')}</option>
          <option value="status">{t('activity.actionStatus')}</option>
          <option value="storyPoints">{t('activity.actionStoryPoints')}</option>
          <option value="assigneeId">{t('activity.actionAssignee')}</option>
          <option value="sprintId">{t('activity.actionSprint')}</option>
          <option value="dependency">{t('activity.actionDependency')}</option>
          <option value="other">{t('activity.actionOther')}</option>
        </select>

        <span className="ml-auto rounded border border-border-subtle bg-app px-2 py-1 text-[11px] font-medium tabular-nums text-text-secondary">
          {t('activity.count', { shown: filteredEntries.length, total: entries.length })}
        </span>
      </div>

      {/* Audit Timeline */}
      <div className="rounded-lg border border-border-subtle bg-surface p-5">
        <ActivityTimeline
          entries={filteredEntries}
          loading={loading}
          emptyText={hasFilters ? t('activity.empty') : t('home.noActivity')}
        />
      </div>
    </div>
  );
}
