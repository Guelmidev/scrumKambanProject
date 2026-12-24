import { useState } from 'react';
import { AlertOctagon, ExternalLink } from 'lucide-react';
import {
  canManageItems,
  FIBONACCI_POINTS,
  getBoardColumns,
  isStoryPointsEnabled,
  PRIORITY_LABELS,
  STATUS_LABELS,
} from '../utils/methodology';
import type {
  BacklogItem,
  ItemStatus,
  Priority,
  Project,
  TeamMember,
  UpdateItemRequest,
} from '../types/api';

interface TaskListViewProps {
  project: Project;
  items: BacklogItem[];
  members: TeamMember[];
  closedSprintIds?: Set<string>;
  activeSprintIds?: Set<string>;
  onInlineUpdate: (item: BacklogItem, patch: UpdateItemRequest) => Promise<void>;
  onTransition: (item: BacklogItem, targetStatus: ItemStatus) => Promise<void>;
  onOpenItem: (itemId: string) => void;
}

const PRIORITIES: Priority[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

export function TaskListView({
  project,
  items,
  members,
  closedSprintIds,
  activeSprintIds,
  onInlineUpdate,
  onTransition,
  onOpenItem,
}: TaskListViewProps) {
  const showStoryPoints = isStoryPointsEnabled(project.methodology);
  const canEdit = canManageItems(project.myRole);
  const statuses: ItemStatus[] = ['BACKLOG', ...getBoardColumns(project.methodology, project.simpleUseInReview)];

  const [editingTitleId, setEditingTitleId] = useState<string | null>(null);
  const [titleDraft, setTitleDraft] = useState('');

  const commitTitle = async (item: BacklogItem) => {
    const trimmed = titleDraft.trim();
    setEditingTitleId(null);
    if (!trimmed || trimmed === item.title) return;
    await onInlineUpdate(item, { title: trimmed });
  };

  return (
    <div className="overflow-x-auto rounded-lg border border-border-subtle bg-surface">
      <table className="w-full border-collapse text-left text-sm">
        <thead>
          <tr className="sticky top-0 z-10 border-b border-border-subtle bg-app text-xs font-medium text-text-secondary">
            <th className="w-24 px-3 py-2.5">Clave</th>
            <th className="min-w-[240px] px-3 py-2.5">Título</th>
            <th className="w-40 px-3 py-2.5">Estado</th>
            <th className="w-48 px-3 py-2.5">Responsable</th>
            {showStoryPoints && <th className="w-24 px-3 py-2.5">Puntos</th>}
            <th className="w-32 px-3 py-2.5">Prioridad</th>
            <th className="w-12 px-3 py-2.5" aria-label="Abrir detalle" />
          </tr>
        </thead>
        <tbody className="divide-y divide-border-subtle">
          {items.length === 0 ? (
            <tr>
              <td
                colSpan={showStoryPoints ? 7 : 6}
                className="px-4 py-10 text-center text-sm text-text-secondary"
              >
                No hay tareas que coincidan con los filtros seleccionados.
              </td>
            </tr>
          ) : (
            items.map((item) => {
              const isClosedSprint = Boolean(item.sprintId && closedSprintIds?.has(item.sprintId));
              const isActiveSprint = Boolean(item.sprintId && activeSprintIds?.has(item.sprintId));
              const canEditFields = canEdit && !isClosedSprint;
              const canEditPoints = !isClosedSprint && (canEdit || !isActiveSprint);
              return (
              <tr key={item.id} className="transition-colors hover:bg-app/60">
                <td className="px-3 py-2 font-mono text-xs text-text-secondary">
                  <div className="flex items-center gap-1.5">
                    {item.isBlocked && (
                      <AlertOctagon
                        className="h-3.5 w-3.5 shrink-0 text-rose-600 dark:text-rose-400"
                        aria-label="Bloqueada"
                      />
                    )}
                    <span>{item.itemKey}</span>
                  </div>
                </td>

                <td className="px-3 py-2">
                  {editingTitleId === item.id && canEditFields ? (
                    <input
                      type="text"
                      autoFocus
                      value={titleDraft}
                      onChange={(e) => setTitleDraft(e.target.value)}
                      onBlur={() => void commitTitle(item)}
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') {
                          void commitTitle(item);
                        } else if (e.key === 'Escape') {
                          setEditingTitleId(null);
                        }
                      }}
                      className="w-full rounded border border-accent bg-app px-2 py-1 text-sm text-text-primary outline-none"
                    />
                  ) : canEditFields ? (
                    <button
                      type="button"
                      onClick={() => {
                        setEditingTitleId(item.id);
                        setTitleDraft(item.title);
                      }}
                      className={`w-full rounded px-1 py-0.5 text-left text-sm transition-colors hover:bg-app cursor-text ${
                        item.status === 'DONE'
                          ? 'text-text-secondary line-through'
                          : 'font-medium text-text-primary'
                      }`}
                    >
                      {item.title}
                    </button>
                  ) : (
                    <button
                      type="button"
                      onClick={() => onOpenItem(item.id)}
                      className={`w-full rounded px-1 py-0.5 text-left text-sm transition-colors hover:text-accent cursor-pointer ${
                        item.status === 'DONE'
                          ? 'text-text-secondary line-through'
                          : 'font-medium text-text-primary'
                      }`}
                    >
                      {item.title}
                    </button>
                  )}
                </td>

                <td className="px-3 py-2">
                  <select
                    value={item.status}
                    disabled={isClosedSprint}
                    onChange={(e) => {
                      const next = e.target.value as ItemStatus;
                      if (next !== item.status) {
                        void onTransition(item, next);
                      }
                    }}
                    aria-label={`Estado de ${item.itemKey}`}
                    className="w-full rounded-md border border-transparent bg-transparent px-1.5 py-1 text-xs font-medium text-text-primary outline-none transition-colors hover:border-border-subtle hover:bg-app/80 focus:border-accent focus:bg-app cursor-pointer disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {statuses.map((st) => (
                      <option key={st} value={st}>
                        {STATUS_LABELS[st]}
                      </option>
                    ))}
                  </select>
                </td>

                <td className="px-3 py-2">
                  <select
                    value={item.assigneeId ?? ''}
                    disabled={!canEditFields}
                    onChange={(e) => {
                      const val = e.target.value;
                      if (!val) {
                        void onInlineUpdate(item, { unassign: true });
                      } else {
                        void onInlineUpdate(item, { assigneeId: val });
                      }
                    }}
                    aria-label={`Responsable de ${item.itemKey}`}
                    className="w-full rounded-md border border-transparent bg-transparent px-1.5 py-1 text-xs text-text-primary outline-none transition-colors hover:border-border-subtle hover:bg-app/80 focus:border-accent focus:bg-app cursor-pointer disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    <option value="">Sin asignar</option>
                    {members.map((member) => (
                      <option key={member.userId} value={member.userId}>
                        {member.name}
                      </option>
                    ))}
                  </select>
                </td>

                {showStoryPoints && (
                  <td className="px-3 py-2">
                    <select
                      value={item.storyPoints ?? ''}
                      disabled={!canEditPoints}
                      onChange={(e) => {
                        const raw = e.target.value;
                        if (!raw) {
                          if (item.storyPoints !== null && item.storyPoints !== undefined) {
                            void onInlineUpdate(item, { clearStoryPoints: true });
                          }
                          return;
                        }
                        void onInlineUpdate(item, { storyPoints: Number(raw) });
                      }}
                      aria-label={`Puntos de ${item.itemKey}`}
                      className="w-full rounded-md border border-transparent bg-transparent px-1.5 py-1 text-xs tabular-nums text-text-primary outline-none transition-colors hover:border-border-subtle focus:border-accent focus:bg-app cursor-pointer disabled:cursor-not-allowed disabled:opacity-60"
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

                <td className="px-3 py-2">
                  <select
                    value={item.priority}
                    disabled={!canEditFields}
                    onChange={(e) =>
                      void onInlineUpdate(item, { priority: e.target.value as Priority })
                    }
                    aria-label={`Prioridad de ${item.itemKey}`}
                    className="w-full rounded-md border border-transparent bg-transparent px-1.5 py-1 text-xs text-text-primary outline-none transition-colors hover:border-border-subtle hover:bg-app/80 focus:border-accent focus:bg-app cursor-pointer disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {PRIORITIES.map((p) => (
                      <option key={p} value={p}>
                        {PRIORITY_LABELS[p]}
                      </option>
                    ))}
                  </select>
                </td>

                <td className="px-3 py-2 text-right">
                  <button
                    type="button"
                    onClick={() => onOpenItem(item.id)}
                    aria-label={`Abrir detalle de ${item.itemKey}`}
                    title="Abrir detalle"
                    className="inline-flex h-7 w-7 items-center justify-center rounded-md text-text-secondary transition-colors hover:bg-app hover:text-accent cursor-pointer"
                  >
                    <ExternalLink className="h-3.5 w-3.5" />
                  </button>
                </td>
              </tr>
              );
            })
          )}
        </tbody>
      </table>
    </div>
  );
}
