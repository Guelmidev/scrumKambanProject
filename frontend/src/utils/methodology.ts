import type {
  CalendarEventType,
  ItemStatus,
  ItemType,
  Methodology,
  Priority,
  Project,
  RecurrenceRule,
  RetroCategory,
  SprintStatus,
  TeamRole,
} from '../types/api';
import { getIntlLocale, translate } from '../i18n/I18nContext';

export const FIBONACCI_POINTS = [1, 2, 3, 5, 8, 13] as const;

export const STATUS_LABELS: Record<ItemStatus, string> = {
  BACKLOG: 'Backlog',
  TODO: 'Por hacer',
  IN_PROGRESS: 'En progreso',
  IN_REVIEW: 'En revisión',
  DONE: 'Hecho',
};

export const TYPE_LABELS: Record<ItemType, string> = {
  STORY: 'Historia',
  BUG: 'Bug',
  TASK: 'Tarea',
};

export const PRIORITY_LABELS: Record<Priority, string> = {
  LOW: 'Baja',
  MEDIUM: 'Media',
  HIGH: 'Alta',
  CRITICAL: 'Crítica',
};

export const METHODOLOGY_LABELS: Record<Methodology, string> = {
  SCRUM: 'Scrum',
  KANBAN: 'Kanban',
  SIMPLE: 'Simple',
};

export const ROLE_LABELS: Record<TeamRole, string> = {
  OWNER: 'Owner',
  PO: 'Product Owner',
  SM: 'Scrum Master',
  DEV: 'Developer',
};

export const SPRINT_STATUS_LABELS: Record<SprintStatus, string> = {
  PLANNED: 'Planificado',
  ACTIVE: 'Activo',
  CLOSED: 'Cerrado',
};

export const RETRO_CATEGORY_LABELS: Record<RetroCategory, string> = {
  WENT_WELL: 'Qué salió bien',
  TO_IMPROVE: 'Qué mejorar',
  ACTION_ITEM: 'Acciones',
};

export const EVENT_TYPE_LABELS: Record<CalendarEventType, string> = {
  DAILY: 'Daily Scrum',
  PLANNING: 'Sprint Planning',
  REVIEW: 'Sprint Review',
  RETRO: 'Retrospectiva',
  CUSTOM: 'Reunión',
};

export const RECURRENCE_LABELS: Record<RecurrenceRule, string> = {
  NONE: 'Sin repetición',
  DAILY: 'Diaria',
  WEEKDAYS: 'Lunes a viernes',
  WEEKLY: 'Semanal',
};

export function getStatusLabel(status: ItemStatus): string {
  return translate(`status.${status}`);
}

export function getTypeLabel(type: ItemType): string {
  return translate(`type.${type}`);
}

export function getPriorityLabel(priority: Priority): string {
  return translate(`priority.${priority}`);
}

export function getRoleLabel(role: TeamRole): string {
  return translate(`role.${role}`);
}

export function getSprintStatusLabel(status: SprintStatus): string {
  return translate(`sprintStatus.${status}`);
}

export function getRetroCategoryLabel(category: RetroCategory): string {
  return translate(`retro.${category}`);
}

export function getEventTypeLabel(type: CalendarEventType): string {
  return translate(`eventType.${type}`);
}

export function getRecurrenceLabel(rule: RecurrenceRule): string {
  return translate(`recurrence.${rule}`);
}

export function getBoardColumns(
  methodology: Methodology,
  simpleUseInReview?: boolean | null
): ItemStatus[] {
  if (methodology === 'SIMPLE') {
    return simpleUseInReview
      ? ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE']
      : ['TODO', 'IN_PROGRESS', 'DONE'];
  }
  return ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'];
}

export function isStoryPointsEnabled(methodology: Methodology): boolean {
  return methodology !== 'SIMPLE';
}

export function isWipEnabled(methodology: Methodology): boolean {
  return methodology !== 'SIMPLE';
}

export function getColumnWipLimit(project: Project, status: ItemStatus): number | null {
  if (!isWipEnabled(project.methodology)) {
    return null;
  }
  if (status === 'IN_PROGRESS') {
    return project.wipInProgressLimit ?? null;
  }
  if (status === 'IN_REVIEW') {
    return project.wipReviewLimit ?? null;
  }
  return null;
}

export type AppModuleKey =
  | 'board'
  | 'calendar'
  | 'backlog'
  | 'sprints'
  | 'metrics'
  | 'chat'
  | 'team'
  | 'activity'
  | 'settings';

export interface AppModuleDef {
  key: AppModuleKey;
  label: string;
  description: string;
  path: string;
  phase: 1 | 2 | 3;
}

const ALL_MODULES: AppModuleDef[] = [
  {
    key: 'board',
    label: 'Tablero',
    description: 'Kanban y vista lista inline',
    path: '/board',
    phase: 1,
  },
  {
    key: 'calendar',
    label: 'Calendario',
    description: 'Tareas, reuniones e hitos',
    path: '/calendar',
    phase: 2,
  },
  {
    key: 'backlog',
    label: 'Backlog',
    description: 'Lista priorizada y estimación',
    path: '/backlog',
    phase: 2,
  },
  {
    key: 'sprints',
    label: 'Sprints',
    description: 'Planificación, cierres y retro',
    path: '/sprints',
    phase: 2,
  },
  {
    key: 'metrics',
    label: 'Métricas',
    description: 'Burndown, velocidad y flujo',
    path: '/metrics',
    phase: 2,
  },
  {
    key: 'chat',
    label: 'Chat',
    description: 'Canal del equipo y mensajes privados',
    path: '/chat',
    phase: 2,
  },
  {
    key: 'team',
    label: 'Equipo',
    description: 'Miembros, roles e invitaciones',
    path: '/team',
    phase: 2,
  },
  {
    key: 'activity',
    label: 'Actividad',
    description: 'Auditoría de cambios del proyecto',
    path: '/activity',
    phase: 2,
  },
  {
    key: 'settings',
    label: 'Integraciones y Ajustes',
    description: 'GitHub, WIP y metodología',
    path: '/settings',
    phase: 2,
  },
];

export function getVisibleModules(methodology: Methodology, role?: TeamRole): AppModuleDef[] {
  return ALL_MODULES.filter((mod) => {
    if (mod.key === 'team') {
      return false; // Team lives at Team-level header navigation
    }
    if (mod.key === 'sprints' && methodology !== 'SCRUM') {
      return false;
    }
    if (mod.key === 'activity' && !canManageItems(role)) {
      return false; // Audit log restricted to OWNER / PO / SM
    }
    return true;
  }).map((mod) => ({
    ...mod,
    label: translate(`module.${mod.key}`),
    description: translate(`module.${mod.key}Desc`),
  }));
}

export function getInitials(name: string | null | undefined): string {
  if (!name) return '?';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

export function formatLocalDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat(getIntlLocale(), {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function toDateTimeLocalInput(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

export function isTodayLocal(iso: string | null | undefined): boolean {
  if (!iso) return false;
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return false;
  const now = new Date();
  return (
    date.getFullYear() === now.getFullYear() &&
    date.getMonth() === now.getMonth() &&
    date.getDate() === now.getDate()
  );
}

export function formatLocalTime(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat(getIntlLocale(), {
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

export function formatLocalDate(iso: string | null | undefined): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  return new Intl.DateTimeFormat(getIntlLocale(), {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(date);
}

export function formatDateOnly(ymd: string | null | undefined): string {
  if (!ymd) return '';
  const [y, m, d] = ymd.split('-').map(Number);
  if (!y || !m || !d) return ymd;
  const date = new Date(y, m - 1, d);
  return new Intl.DateTimeFormat(getIntlLocale(), {
    day: '2-digit',
    month: 'short',
    year: 'numeric',
  }).format(date);
}

export function toLocalDateInput(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function canManageItems(role: TeamRole | undefined): boolean {
  return role === 'OWNER' || role === 'PO' || role === 'SM';
}

export function canManageSprints(role: TeamRole | undefined): boolean {
  return role === 'OWNER' || role === 'SM';
}

export function canManageTeam(role: TeamRole | undefined): boolean {
  return role === 'OWNER' || role === 'SM';
}
