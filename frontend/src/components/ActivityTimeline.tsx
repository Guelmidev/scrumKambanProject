import { Link } from 'react-router-dom';
import { Activity, ArrowRight, GitCommitHorizontal, Link2, Loader2, Sparkles, UserCheck } from 'lucide-react';
import { Avatar } from './Avatar';
import { formatLocalDateTime, getStatusLabel } from '../utils/methodology';
import type { ActivityLogEntry, ItemStatus } from '../types/api';

interface ActivityTimelineProps {
  entries: ActivityLogEntry[];
  loading?: boolean;
  emptyText?: string;
  showItemLink?: boolean;
}

function formatStatus(val: string | null): string {
  if (!val) return '—';
  const known = ['BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'] as const;
  return known.includes(val as ItemStatus) ? getStatusLabel(val as ItemStatus) : val;
}

function describeEntry(entry: ActivityLogEntry): { label: string; Icon: typeof Activity } {
  switch (entry.field) {
    case 'status':
      if (!entry.oldValue) {
        return {
          label: `creó la tarea en ${formatStatus(entry.newValue)}`,
          Icon: Sparkles,
        };
      }
      return {
        label: `movió de ${formatStatus(entry.oldValue)} a ${formatStatus(entry.newValue)}`,
        Icon: ArrowRight,
      };
    case 'storyPoints':
      return {
        label: `actualizó estimación (${entry.oldValue ?? '—'} → ${entry.newValue ?? '—'} pts)`,
        Icon: Activity,
      };
    case 'assigneeId':
      return {
        label: entry.newValue ? 'cambió la persona responsable' : 'quitó la asignación',
        Icon: UserCheck,
      };
    case 'sprintId':
      return {
        label: entry.newValue ? 'asignó la tarea a un sprint' : 'devolvió la tarea al Backlog',
        Icon: Activity,
      };
    case 'dependency':
      return {
        label: entry.newValue
          ? `añadió dependencia: ${entry.newValue}`
          : `eliminó dependencia: ${entry.oldValue ?? ''}`,
        Icon: Link2,
      };
    case 'githubCommitConfirmed': {
      const val = entry.newValue ?? '';
      if (val.startsWith('LINKED:')) {
        return {
          label: `confirmó commit ${val.slice('LINKED:'.length)}`,
          Icon: GitCommitHorizontal,
        };
      }
      if (val.startsWith('DISMISSED:')) {
        return {
          label: `descartó commit ${val.slice('DISMISSED:'.length)}`,
          Icon: GitCommitHorizontal,
        };
      }
      return {
        label: `actualizó enlace de GitHub${val ? ` (${val})` : ''}`,
        Icon: GitCommitHorizontal,
      };
    }
    default:
      return {
        label: `actualizó ${entry.field}${entry.newValue ? ` → ${entry.newValue}` : ''}`,
        Icon: Activity,
      };
  }
}

export function ActivityTimeline({
  entries,
  loading = false,
  emptyText = 'Sin actividad reciente.',
  showItemLink = true,
}: ActivityTimelineProps) {
  if (loading) {
    return (
      <div className="flex items-center gap-2 py-4 text-xs text-text-secondary">
        <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
        Cargando actividad…
      </div>
    );
  }

  if (entries.length === 0) {
    return <p className="py-2 text-xs text-text-secondary">{emptyText}</p>;
  }

  return (
    <ol className="space-y-2.5">
      {entries.map((entry) => {
        const { label, Icon } = describeEntry(entry);
        return (
          <li key={entry.id} className="flex items-start gap-2.5 text-xs">
            <Avatar name={entry.actorName} src={entry.actorAvatarUrl} size="xs" className="mt-0.5 shrink-0" />
            <div className="min-w-0 flex-1 leading-relaxed">
              <p className="text-text-primary">
                <span className="font-medium">{entry.actorName}</span>{' '}
                <span className="text-text-secondary">{label}</span>
                {showItemLink && entry.itemId && entry.itemKey && (
                  <>
                    {' '}
                    <Link
                      to={entry.projectId ? `/projects/${entry.projectId}/board?item=${entry.itemId}` : `/board?item=${entry.itemId}`}
                      className="inline-flex items-center gap-1 rounded border border-border-subtle bg-app px-1.5 py-0.5 font-mono text-[10px] font-medium text-text-primary hover:border-accent hover:text-accent"
                    >
                      <Icon className="h-2.5 w-2.5" />
                      {entry.itemKey}
                    </Link>
                  </>
                )}
              </p>
              <p className="text-[10px] text-text-secondary">{formatLocalDateTime(entry.createdAt)}</p>
            </div>
          </li>
        );
      })}
    </ol>
  );
}
