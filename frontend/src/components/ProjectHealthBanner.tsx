import { useEffect, useState } from 'react';
import {
  Activity,
  AlertOctagon,
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Clock,
  Info,
} from 'lucide-react';
import { metricsApi } from '../api/endpoints';
import { useI18n } from '../i18n/I18nContext';
import { getStatusLabel } from '../utils/methodology';
import type { ProjectHealth } from '../types/api';

interface ProjectHealthBannerProps {
  projectId: string;
  compact?: boolean;
  onSelectItem?: (itemId: string) => void;
  refreshKey?: number;
}

const STATUS_STYLE: Record<ProjectHealth['status'], { label: string; pill: string; bar: string; icon: typeof CheckCircle2 }> = {
  HEALTHY: {
    label: 'Saludable',
    pill: 'border-emerald-300 bg-emerald-50 text-emerald-800 dark:border-emerald-800/70 dark:bg-emerald-950/40 dark:text-emerald-300',
    bar: 'bg-emerald-500',
    icon: CheckCircle2,
  },
  AT_RISK: {
    label: 'En riesgo',
    pill: 'border-amber-300 bg-amber-50 text-amber-800 dark:border-amber-800/70 dark:bg-amber-950/40 dark:text-amber-300',
    bar: 'bg-amber-500',
    icon: AlertTriangle,
  },
  CRITICAL: {
    label: 'Crítico',
    pill: 'border-red-300 bg-red-50 text-red-800 dark:border-red-800/70 dark:bg-red-950/40 dark:text-red-300',
    bar: 'bg-red-500',
    icon: AlertOctagon,
  },
};

export function ProjectHealthBanner({
  projectId,
  compact = false,
  onSelectItem,
  refreshKey = 0,
}: ProjectHealthBannerProps) {
  const { t, locale } = useI18n();
  const [health, setHealth] = useState<ProjectHealth | null>(null);
  const [expanded, setExpanded] = useState(false);

  useEffect(() => {
    let active = true;
    metricsApi
      .getProjectHealth(projectId)
      .then((res) => {
        if (active) setHealth(res);
      })
      .catch(() => {
        if (active) setHealth(null);
      });
    return () => {
      active = false;
    };
  }, [projectId, refreshKey, locale]);

  if (!health) return null;

  const style = STATUS_STYLE[health.status];
  const StatusIcon = style.icon;
  const statusLabel = t(`health.${health.status}`);

  if (compact) {
    return (
      <div className="relative">
        <button
          type="button"
          onClick={() => setExpanded((prev) => !prev)}
          className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium transition-colors cursor-pointer tabular-nums ${style.pill}`}
          title={t('health.pillTitle')}
        >
          <StatusIcon className="h-3 w-3" />
          <span>{t('health.pill', { score: health.score })}</span>
          {expanded ? <ChevronUp className="h-3 w-3" /> : <ChevronDown className="h-3 w-3" />}
        </button>

        {expanded && (
          <div className="ao-popover absolute left-0 z-30 mt-1.5 w-80 rounded-lg border border-border-subtle bg-surface-elevated p-3.5 text-xs shadow-lg ring-1 ring-black/5 dark:ring-white/5 space-y-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-1.5 font-semibold text-text-primary">
                <Activity className="h-3.5 w-3.5 text-accent" />
                {t('health.popoverTitle', { status: statusLabel })}
              </div>
              <span className="font-semibold tabular-nums text-text-primary">{health.score}/100</span>
            </div>

            {health.signals.length === 0 ? (
              <p className="text-[11px] text-emerald-700 dark:text-emerald-300">
                {t('health.popoverEmpty')}
              </p>
            ) : (
              <ul className="space-y-1.5">
                {health.signals.map((sig) => (
                  <li
                    key={sig.code}
                    className="rounded-md border border-border-subtle bg-app p-2 space-y-0.5"
                  >
                    <div className="font-medium text-text-primary">{sig.title}</div>
                    <div className="text-[11px] text-text-secondary">{sig.detail}</div>
                  </li>
                ))}
              </ul>
            )}

            {health.agingItems.length > 0 && (
              <div className="space-y-1.5 border-t border-border-subtle pt-2">
                <div className="flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wide text-text-secondary">
                  <Clock className="h-3 w-3" />
                  {t('health.agingWipTitle')}
                </div>
                <ul className="max-h-36 space-y-1 overflow-y-auto">
                  {health.agingItems.map((it) => (
                    <li key={it.itemId}>
                      <button
                        type="button"
                        onClick={() => {
                          setExpanded(false);
                          onSelectItem?.(it.itemId);
                        }}
                        className="flex w-full items-center justify-between gap-2 rounded px-1.5 py-1 text-left hover:bg-app cursor-pointer"
                      >
                        <span className="truncate text-text-primary">
                          <span className="mr-1 font-mono text-[10px] text-accent">{it.itemKey}</span>
                          {it.title}
                        </span>
                        <span className="shrink-0 rounded bg-amber-500/15 px-1.5 py-0.5 text-[10px] font-semibold text-amber-800 dark:text-amber-300 tabular-nums">
                          {it.ageDays}d
                        </span>
                      </button>
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        )}
      </div>
    );
  }

  return (
    <section className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Activity className="h-4 w-4 text-accent" />
          <h2 className="text-sm font-semibold text-text-primary">
            {t('health.cardTitle')} {health.activeSprintName ? `· ${health.activeSprintName}` : ''}
          </h2>
          <span className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${style.pill}`}>
            <StatusIcon className="h-3 w-3" />
            {statusLabel}
          </span>
        </div>

        <div className="flex items-center gap-3">
          <div className="h-2 w-28 overflow-hidden rounded-full bg-app">
            <div className={`h-full transition-all ${style.bar}`} style={{ width: `${health.score}%` }} />
          </div>
          <span className="text-lg font-semibold tabular-nums text-text-primary">
            {health.score}<span className="text-xs font-normal text-text-secondary">/100</span>
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <div className="rounded-md border border-border-subtle bg-app p-3">
          <div className="text-[11px] text-text-secondary">{t('health.agingWip')}</div>
          <div className="mt-0.5 text-xl font-semibold tabular-nums text-text-primary">
            {health.agingWipCount}
          </div>
        </div>
        <div className="rounded-md border border-border-subtle bg-app p-3">
          <div className="text-[11px] text-text-secondary">{t('health.blockedTasks')}</div>
          <div className="mt-0.5 text-xl font-semibold tabular-nums text-text-primary">
            {health.blockedCount}
          </div>
        </div>
        <div className="rounded-md border border-border-subtle bg-app p-3">
          <div className="text-[11px] text-text-secondary">{t('health.scopeCreep')}</div>
          <div className="mt-0.5 text-xl font-semibold tabular-nums text-text-primary">
            +{health.scopeCreepPoints}
          </div>
        </div>
      </div>

      {health.signals.length === 0 ? (
        <p className="flex items-center gap-1.5 text-xs text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          {t('health.healthyEmpty')}
        </p>
      ) : (
        <div className="grid grid-cols-1 gap-2 md:grid-cols-2">
          {health.signals.map((sig) => (
            <div
              key={sig.code}
              className="flex items-start gap-2.5 rounded-md border border-border-subtle bg-app px-3 py-2.5 text-xs"
            >
              {sig.severity === 'CRITICAL' ? (
                <AlertOctagon className="mt-0.5 h-4 w-4 shrink-0 text-red-500" />
              ) : sig.severity === 'WARN' ? (
                <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-500" />
              ) : (
                <Info className="mt-0.5 h-4 w-4 shrink-0 text-sky-500" />
              )}
              <div>
                <div className="font-semibold text-text-primary">{sig.title}</div>
                <div className="text-[11px] text-text-secondary">{sig.detail}</div>
              </div>
            </div>
          ))}
        </div>
      )}

      {health.agingItems.length > 0 && (
        <div className="space-y-2 border-t border-border-subtle pt-3">
          <h3 className="flex items-center gap-1.5 text-xs font-semibold text-text-secondary">
            <Clock className="h-3.5 w-3.5" />
            {t('health.oldestTasks')}
          </h3>
          <div className="divide-y divide-border-subtle rounded-md border border-border-subtle">
            {health.agingItems.slice(0, 5).map((it) => (
              <div key={it.itemId} className="flex items-center justify-between gap-3 px-3 py-2 text-xs">
                <div className="min-w-0 flex-1 truncate">
                  <span className="mr-2 font-mono text-[11px] font-semibold text-accent">{it.itemKey}</span>
                  <span className="text-text-primary">{it.title}</span>
                </div>
                <div className="flex shrink-0 items-center gap-2 text-[11px] text-text-secondary">
                  <span>{getStatusLabel(it.status)}</span>
                  {it.assigneeName && <span className="hidden sm:inline">· {it.assigneeName}</span>}
                  <span className="rounded bg-amber-500/15 px-1.5 py-0.5 font-semibold text-amber-800 dark:text-amber-300 tabular-nums">
                    {it.ageDays}d
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}
    </section>
  );
}
