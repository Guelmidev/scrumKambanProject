import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { toPng } from 'html-to-image';
import {
  BarChart3,
  CheckCircle2,
  ClipboardCopy,
  Clock,
  Download,
  Loader2,
  Printer,
  TrendingUp,
} from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { itemApi, metricsApi, sprintApi } from '../api/endpoints';
import { useWorkspace } from '../context/WorkspaceContext';
import { useTheme } from '../hooks/useTheme';
import { useToast } from '../components/ToastProvider';
import { useI18n } from '../i18n/I18nContext';
import { ProjectHealthBanner } from '../components/ProjectHealthBanner';
import {
  METHODOLOGY_LABELS,
  SPRINT_STATUS_LABELS,
  STATUS_LABELS,
} from '../utils/methodology';
import type {
  BacklogItem,
  FlowMetrics,
  ItemStatus,
  Sprint,
  SprintMetrics,
} from '../types/api';

export function MetricsPage() {
  const { selectedTeam, selectedProject, loadingProject, openModal } = useWorkspace();
  const { isDark } = useTheme();
  const { showError, showSuccess } = useToast();
  const { t } = useI18n();
  const exportRef = useRef<HTMLDivElement>(null);
  const [exportingPng, setExportingPng] = useState(false);

  const [loading, setLoading] = useState(false);
  const [sprints, setSprints] = useState<Sprint[]>([]);
  const [selectedSprintId, setSelectedSprintId] = useState<string>('');
  const [sprintMetrics, setSprintMetrics] = useState<SprintMetrics | null>(null);
  const [velocityHistory, setVelocityHistory] = useState<{ name: string; velocity: number; committed: number }[]>([]);
  const [flowMetrics, setFlowMetrics] = useState<FlowMetrics | null>(null);
  const [simpleItems, setSimpleItems] = useState<BacklogItem[]>([]);

  const loadReqIdRef = useRef(0);

  useEffect(() => {
    setSprints([]);
    setSelectedSprintId('');
    setSprintMetrics(null);
    setVelocityHistory([]);
    setFlowMetrics(null);
    setSimpleItems([]);
  }, [selectedProject?.id, selectedProject?.methodology]);

  const loadMetrics = useCallback(async () => {
    const reqId = ++loadReqIdRef.current;
    if (!selectedProject?.id) {
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      if (selectedProject.methodology === 'SCRUM') {
        const sprintList = await sprintApi.listSprints(selectedProject.id);
        if (reqId !== loadReqIdRef.current) return;
        setSprints(sprintList);

        const defaultSprint =
          sprintList.find((s) => s.status === 'ACTIVE') ??
          sprintList.find((s) => s.status === 'CLOSED') ??
          sprintList[0];

        if (defaultSprint) {
          setSelectedSprintId((prev) =>
            prev && sprintList.some((s) => s.id === prev) ? prev : defaultSprint.id
          );
        } else {
          setSelectedSprintId('');
          setSprintMetrics(null);
        }

        // Histórico de velocidad (sprints cerrados + activo)
        const relevant = sprintList
          .filter((s) => s.status === 'CLOSED' || s.status === 'ACTIVE')
          .slice(-6);
        const histResults = await Promise.allSettled(
          relevant.map(async (s) => {
            const m = await metricsApi.getSprintMetrics(s.id);
            return {
              name: s.name.length > 18 ? `${s.name.slice(0, 18)}…` : s.name,
              velocity: m.velocity,
              committed: m.initialCommittedPoints,
            };
          })
        );
        if (reqId !== loadReqIdRef.current) return;
        setVelocityHistory(
          histResults
            .filter((r): r is PromiseFulfilledResult<{ name: string; velocity: number; committed: number }> => r.status === 'fulfilled')
            .map((r) => r.value)
        );
      } else if (selectedProject.methodology === 'KANBAN') {
        const fm = await metricsApi.getFlowMetrics(selectedProject.id);
        if (reqId !== loadReqIdRef.current) return;
        setFlowMetrics(fm);
      } else {
        const [fm, items] = await Promise.all([
          metricsApi.getFlowMetrics(selectedProject.id),
          itemApi.listItems(selectedProject.id),
        ]);
        if (reqId !== loadReqIdRef.current) return;
        setFlowMetrics(fm);
        setSimpleItems(items);
      }
    } catch (err) {
      if (reqId !== loadReqIdRef.current) return;
      showError(err, 'No se pudieron cargar las métricas.');
    } finally {
      if (reqId === loadReqIdRef.current) {
        setLoading(false);
      }
    }
  }, [selectedProject?.id, selectedProject?.methodology, showError]);

  useEffect(() => {
    void loadMetrics();
  }, [loadMetrics]);

  useEffect(() => {
    if (!selectedSprintId || selectedProject?.methodology !== 'SCRUM') return;
    let active = true;
    metricsApi
      .getSprintMetrics(selectedSprintId)
      .then((data) => {
        if (active) setSprintMetrics(data);
      })
      .catch((err) => {
        if (active) showError(err, 'No se pudieron cargar las métricas del sprint.');
      });
    return () => {
      active = false;
    };
  }, [selectedSprintId, selectedProject?.methodology, showError]);

  const burndownData = useMemo(() => {
    if (!sprintMetrics) return [];
    const byDay = new Map<number, { day: string; date: string; ideal?: number; real?: number }>();
    for (const p of sprintMetrics.burndownIdeal) {
      byDay.set(p.day, { day: `D${p.day}`, date: p.date, ideal: Number(p.value.toFixed(1)) });
    }
    for (const p of sprintMetrics.burndownReal) {
      const existing = byDay.get(p.day) ?? { day: `D${p.day}`, date: p.date };
      existing.real = Number(p.value.toFixed(1));
      byDay.set(p.day, existing);
    }
    return Array.from(byDay.entries())
      .sort((a, b) => a[0] - b[0])
      .map(([, v]) => v);
  }, [sprintMetrics]);

  const simpleStats = useMemo(() => {
    const total = simpleItems.length;
    const completed = simpleItems.filter((it) => it.status === 'DONE').length;
    const pending = total - completed;
    const pct = total > 0 ? Math.round((completed / total) * 100) : 0;
    const byStatus: Record<ItemStatus, number> = {
      BACKLOG: 0,
      TODO: 0,
      IN_PROGRESS: 0,
      IN_REVIEW: 0,
      DONE: 0,
    };
    for (const it of simpleItems) byStatus[it.status] += 1;
    return { total, completed, pending, pct, byStatus };
  }, [simpleItems]);

  const axisColor = isDark ? '#A1A1AA' : '#52525B';
  const gridColor = isDark ? '#27272A' : '#E5E7EB';
  const accentColor = isDark ? '#9B6F8E' : '#714B67';
  const tooltipStyle = {
    backgroundColor: isDark ? '#161619' : '#FFFFFF',
    border: `1px solid ${gridColor}`,
    borderRadius: '6px',
    fontSize: '12px',
    color: isDark ? '#F4F4F5' : '#18181B',
  };

  const handleExportPng = async () => {
    if (!exportRef.current || !selectedProject) return;
    setExportingPng(true);
    try {
      const dataUrl = await toPng(exportRef.current, {
        cacheBust: true,
        backgroundColor: isDark ? '#0F0F11' : '#FAFAFA',
      });
      const link = document.createElement('a');
      link.download = `metricas-${selectedProject.projectKey.toLowerCase()}.png`;
      link.href = dataUrl;
      link.click();
      showSuccess('Imagen PNG exportada.');
    } catch (err) {
      showError(err, 'No se pudo exportar la imagen PNG.');
    } finally {
      setExportingPng(false);
    }
  };

  const handleCopySummary = async () => {
    if (!selectedProject) return;
    let text = `## Métricas — ${selectedProject.name} (${METHODOLOGY_LABELS[selectedProject.methodology]})\n`;
    if (selectedProject.methodology === 'SCRUM' && sprintMetrics) {
      const sp = sprints.find((s) => s.id === selectedSprintId);
      text += `\n- **Sprint:** ${sp?.name ?? selectedSprintId}`;
      text += `\n- **Comprometidos:** ${sprintMetrics.initialCommittedPoints} pts`;
      text += `\n- **Velocidad:** ${sprintMetrics.velocity} pts (media ${sprintMetrics.averageVelocity.toFixed(1)} pts/sprint)`;
      text += `\n- **Scope Creep:** ${sprintMetrics.scopeCreepPercent.toFixed(1)}%`;
    } else if (selectedProject.methodology === 'KANBAN' && flowMetrics) {
      text += `\n- **Lead Time medio:** ${flowMetrics.leadTimeHours.toFixed(1)} h`;
      text += `\n- **Cycle Time medio:** ${flowMetrics.cycleTimeHours.toFixed(1)} h`;
      text += `\n- **Completadas:** ${flowMetrics.completedCount}`;
    } else {
      text += `\n- **Completadas:** ${simpleStats.completed} / ${simpleStats.total} (${simpleStats.pct}%)`;
      text += `\n- **Pendientes:** ${simpleStats.pending}`;
    }
    try {
      await navigator.clipboard.writeText(text);
      showSuccess('Resumen de métricas copiado.');
    } catch {
      showError(new Error('No se pudo copiar al portapapeles.'));
    }
  };

  if (loadingProject) {
    return (
      <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6 animate-pulse">
        <div className="h-10 w-56 rounded-md bg-border-subtle/70" />
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-4">
          {[0, 1, 2, 3].map((i) => (
            <div key={i} className="h-24 rounded-lg border border-border-subtle bg-surface" />
          ))}
        </div>
        <div className="h-72 rounded-lg border border-border-subtle bg-surface" />
      </div>
    );
  }

  if (!selectedProject) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-lg border border-border-subtle bg-surface p-6 text-center">
          <h1 className="text-base font-semibold">Selecciona o crea un proyecto</h1>
          <p className="mt-2 text-sm text-text-secondary">
            Necesitas un proyecto activo para consultar sus métricas.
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

  return (
    <div className="mx-auto w-full max-w-6xl px-5 py-6 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <BarChart3 className="h-5 w-5 text-accent" />
            <h1 className="text-lg font-semibold tracking-tight">{t('metrics.title')}</h1>
            <span className="rounded border border-border-subtle bg-surface px-2 py-0.5 text-[11px] font-medium text-text-secondary">
              {METHODOLOGY_LABELS[selectedProject.methodology]}
            </span>
          </div>
          <p className="mt-1 text-xs text-text-secondary">
            {selectedProject.methodology === 'SCRUM'
              ? t('metrics.subtitleScrum')
              : selectedProject.methodology === 'KANBAN'
              ? t('metrics.subtitleKanban')
              : t('metrics.subtitleSimple')}
          </p>
        </div>

        <div className="no-print flex flex-wrap items-center gap-2">
          {selectedProject.methodology === 'SCRUM' && sprints.length > 0 && (
            <select
              value={selectedSprintId}
              onChange={(e) => setSelectedSprintId(e.target.value)}
              aria-label={t('metrics.selectSprint')}
              className="rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs text-text-primary outline-none focus:border-accent cursor-pointer"
            >
              {sprints.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name} ({SPRINT_STATUS_LABELS[s.status]})
                </option>
              ))}
            </select>
          )}
          <button
            type="button"
            onClick={() => void handleCopySummary()}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:border-accent cursor-pointer"
          >
            <ClipboardCopy className="h-3.5 w-3.5" />
            {t('metrics.copySummary')}
          </button>
          <button
            type="button"
            disabled={exportingPng}
            onClick={() => void handleExportPng()}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:border-accent disabled:opacity-50 cursor-pointer"
          >
            {exportingPng ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Download className="h-3.5 w-3.5" />}
            {t('metrics.exportPng')}
          </button>
          <button
            type="button"
            onClick={() => window.print()}
            className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface px-3 py-2 text-xs font-medium text-text-primary hover:border-accent cursor-pointer"
          >
            <Printer className="h-3.5 w-3.5" />
            {t('metrics.printPdf')}
          </button>
        </div>
      </div>

      <div ref={exportRef} className="space-y-6">
        <ProjectHealthBanner projectId={selectedProject.id} />
      {loading ? (
        <div className="space-y-4 animate-pulse">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3 lg:grid-cols-4">
            {[0, 1, 2, 3].map((i) => (
              <div key={i} className="h-24 rounded-lg border border-border-subtle bg-surface" />
            ))}
          </div>
          <div className="h-72 rounded-lg border border-border-subtle bg-surface" />
        </div>
      ) : selectedProject.methodology === 'SCRUM' ? (
        sprints.length === 0 ? (
          <div className="rounded-lg border border-border-subtle bg-surface p-10 text-center">
            <p className="text-sm font-medium text-text-primary">{t('metrics.noSprintsTitle')}</p>
            <p className="mt-1 text-xs text-text-secondary">
              {t('metrics.noSprintsSubtitle')}
            </p>
            <Link
              to={`/projects/${selectedProject.id}/sprints`}
              className="mt-4 inline-block rounded-md bg-accent px-3.5 py-2 text-xs font-medium text-white hover:bg-accent-hover"
            >
              {t('metrics.goToSprints')}
            </Link>
          </div>
        ) : (
          <div className="space-y-6">
            {/* Tarjetas KPI Scrum */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <div className="rounded-lg border border-border-subtle bg-surface p-4">
                <p className="text-xs font-medium text-text-secondary">Comprometidos</p>
                <p className="mt-2 text-2xl font-semibold tabular-nums">
                  {sprintMetrics?.initialCommittedPoints ?? 0} <span className="text-xs font-normal text-text-secondary">pts</span>
                </p>
              </div>
              <div className="rounded-lg border border-border-subtle bg-surface p-4">
                <p className="text-xs font-medium text-text-secondary">Velocidad del sprint</p>
                <p className="mt-2 text-2xl font-semibold tabular-nums">
                  {sprintMetrics?.velocity ?? 0} <span className="text-xs font-normal text-text-secondary">pts</span>
                </p>
              </div>
              <div className="rounded-lg border border-border-subtle bg-surface p-4">
                <div className="flex items-center justify-between">
                  <p className="text-xs font-medium text-text-secondary">Velocidad media</p>
                  <TrendingUp className="h-4 w-4 text-accent" />
                </div>
                <p className="mt-2 text-2xl font-semibold tabular-nums">
                  {(sprintMetrics?.averageVelocity ?? 0).toFixed(1)}{' '}
                  <span className="text-xs font-normal text-text-secondary">pts/sprint</span>
                </p>
              </div>
              <div className="rounded-lg border border-border-subtle bg-surface p-4">
                <p className="text-xs font-medium text-text-secondary">Scope Creep</p>
                <div className="mt-2 flex items-center gap-2">
                  <span className="text-2xl font-semibold tabular-nums">
                    {(sprintMetrics?.scopeCreepPercent ?? 0).toFixed(1)}%
                  </span>
                  <span
                    className={`rounded border px-1.5 py-0.5 text-[10px] font-medium ${
                      (sprintMetrics?.scopeCreepPercent ?? 0) > 15
                        ? 'border-red-300 bg-red-50 text-red-700 dark:border-red-900/70 dark:bg-red-950/40 dark:text-red-300'
                        : (sprintMetrics?.scopeCreepPercent ?? 0) > 0
                        ? 'border-amber-200 bg-amber-50 text-amber-800 dark:border-amber-900/70 dark:bg-amber-950/40 dark:text-amber-300'
                        : 'border-emerald-200 bg-emerald-50 text-emerald-700 dark:border-emerald-900/70 dark:bg-emerald-950/40 dark:text-emerald-300'
                    }`}
                  >
                    {(sprintMetrics?.scopeCreepPercent ?? 0) > 15
                      ? 'Alto'
                      : (sprintMetrics?.scopeCreepPercent ?? 0) > 0
                      ? 'Moderado'
                      : 'Estable'}
                  </span>
                </div>
              </div>
            </div>

            {/* Gráfica Burndown */}
            <div className="rounded-lg border border-border-subtle bg-surface p-5">
              <h2 className="text-sm font-semibold text-text-primary">Burndown del sprint</h2>
              <p className="mt-0.5 text-xs text-text-secondary">
                Comparativa entre el progreso ideal (discontinua) y los puntos restantes reales.
              </p>
              <div className="mt-4 h-72 w-full">
                {burndownData.length === 0 ? (
                  <div className="flex h-full items-center justify-center text-xs text-text-secondary">
                    Sin datos de burndown para este sprint.
                  </div>
                ) : (
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={burndownData} margin={{ top: 8, right: 16, left: -12, bottom: 0 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke={gridColor} />
                      <XAxis dataKey="day" tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                      <YAxis tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                      <Tooltip contentStyle={tooltipStyle} />
                      <Legend wrapperStyle={{ fontSize: '12px' }} />
                      <Line
                        type="monotone"
                        dataKey="ideal"
                        name="Ideal"
                        stroke={axisColor}
                        strokeDasharray="5 5"
                        strokeWidth={2}
                        dot={false}
                      />
                      <Line
                        type="monotone"
                        dataKey="real"
                        name="Real"
                        stroke={accentColor}
                        strokeWidth={2.5}
                        dot={{ r: 3, fill: accentColor }}
                      />
                    </LineChart>
                  </ResponsiveContainer>
                )}
              </div>
            </div>

            {/* Histórico de velocidad */}
            {velocityHistory.length > 0 && (
              <div className="rounded-lg border border-border-subtle bg-surface p-5">
                <h2 className="text-sm font-semibold text-text-primary">Histórico de velocidad</h2>
                <p className="mt-0.5 text-xs text-text-secondary">
                  Puntos comprometidos vs completados en los últimos sprints.
                </p>
                <div className="mt-4 h-64 w-full">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={velocityHistory} margin={{ top: 8, right: 16, left: -12, bottom: 0 }}>
                      <CartesianGrid strokeDasharray="3 3" stroke={gridColor} />
                      <XAxis dataKey="name" tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                      <YAxis tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                      <Tooltip contentStyle={tooltipStyle} />
                      <Legend wrapperStyle={{ fontSize: '12px' }} />
                      <Bar dataKey="committed" name="Comprometido" fill={isDark ? '#3F3F46' : '#CBD5E1'} radius={[4, 4, 0, 0]} />
                      <Bar dataKey="velocity" name="Completado" fill={accentColor} radius={[4, 4, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              </div>
            )}
          </div>
        )
      ) : selectedProject.methodology === 'KANBAN' ? (
        <div className="space-y-6">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <div className="flex items-center justify-between">
                <p className="text-xs font-medium text-text-secondary">Lead Time medio</p>
                <Clock className="h-4 w-4 text-text-secondary" />
              </div>
              <p className="mt-2 text-2xl font-semibold tabular-nums">
                {(flowMetrics?.leadTimeHours ?? 0).toFixed(1)}{' '}
                <span className="text-xs font-normal text-text-secondary">horas</span>
              </p>
            </div>
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <div className="flex items-center justify-between">
                <p className="text-xs font-medium text-text-secondary">Cycle Time medio</p>
                <TrendingUp className="h-4 w-4 text-accent" />
              </div>
              <p className="mt-2 text-2xl font-semibold tabular-nums">
                {(flowMetrics?.cycleTimeHours ?? 0).toFixed(1)}{' '}
                <span className="text-xs font-normal text-text-secondary">horas</span>
              </p>
            </div>
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <div className="flex items-center justify-between">
                <p className="text-xs font-medium text-text-secondary">Tareas completadas</p>
                <CheckCircle2 className="h-4 w-4 text-emerald-600 dark:text-emerald-400" />
              </div>
              <p className="mt-2 text-2xl font-semibold tabular-nums">
                {flowMetrics?.completedCount ?? 0}
              </p>
            </div>
          </div>

          <div className="rounded-lg border border-border-subtle bg-surface p-5">
            <h2 className="text-sm font-semibold text-text-primary">Throughput semanal</h2>
            <p className="mt-0.5 text-xs text-text-secondary">
              Número de tareas cerradas por semana ISO.
            </p>
            <div className="mt-4 h-72 w-full">
              {!flowMetrics || flowMetrics.throughputByWeek.length === 0 ? (
                <div className="flex h-full items-center justify-center text-xs text-text-secondary">
                  Aún no hay tareas completadas para graficar throughput.
                </div>
              ) : (
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart
                    data={flowMetrics.throughputByWeek}
                    margin={{ top: 8, right: 16, left: -12, bottom: 0 }}
                  >
                    <CartesianGrid strokeDasharray="3 3" stroke={gridColor} />
                    <XAxis dataKey="week" tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: axisColor }} stroke={gridColor} />
                    <Tooltip contentStyle={tooltipStyle} />
                    <Bar
                      dataKey="completedCount"
                      name="Completadas"
                      fill={accentColor}
                      radius={[4, 4, 0, 0]}
                    />
                  </BarChart>
                </ResponsiveContainer>
              )}
            </div>
          </div>
        </div>
      ) : (
        <div className="space-y-6">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <p className="text-xs font-medium text-text-secondary">Completadas</p>
              <p className="mt-2 text-2xl font-semibold tabular-nums text-text-primary">
                {simpleStats.completed}
              </p>
            </div>
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <p className="text-xs font-medium text-text-secondary">Pendientes</p>
              <p className="mt-2 text-2xl font-semibold tabular-nums text-text-primary">
                {simpleStats.pending}
              </p>
            </div>
            <div className="rounded-lg border border-border-subtle bg-surface p-4">
              <p className="text-xs font-medium text-text-secondary">Progreso global</p>
              <p className="mt-2 text-2xl font-semibold tabular-nums text-accent">
                {simpleStats.pct}%
              </p>
            </div>
          </div>

          <div className="rounded-lg border border-border-subtle bg-surface p-5 space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-text-primary">Avance del proyecto</h2>
              <p className="mt-0.5 text-xs text-text-secondary">
                {simpleStats.completed} de {simpleStats.total} tareas completadas.
              </p>
            </div>
            <div className="h-2.5 w-full overflow-hidden rounded-full bg-app">
              <div
                className="h-full rounded-full bg-accent transition-[width] duration-300"
                style={{ width: `${simpleStats.pct}%` }}
              />
            </div>

            <div className="grid grid-cols-2 gap-3 pt-2 sm:grid-cols-4">
              {(['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'] as ItemStatus[]).map((st) => (
                <div key={st} className="rounded-md border border-border-subtle bg-app p-3">
                  <p className="text-[11px] font-medium text-text-secondary">{STATUS_LABELS[st]}</p>
                  <p className="mt-1 text-lg font-semibold tabular-nums text-text-primary">
                    {simpleStats.byStatus[st]}
                  </p>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
      </div>
    </div>
  );
}
