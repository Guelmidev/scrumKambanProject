# 02 — Modelo de Datos Relacional (PostgreSQL) y Plan Flyway

Todas las claves primarias son `UUID` y todas las marcas de tiempo son `TIMESTAMPTZ` almacenadas estrictamente en **UTC**.

## 1. Diagrama de entidades principales

```text
users ──< team_members >── teams ──< projects ──< sprints
  │                          │          │            │
  │                          ▼          ├──< backlog_items ──< checklist_items
  │                   team_invitations  │          ├──< task_comments
  │                                     │          ├──< github_commit_links
  │                                     ├──< calendar_events
  │                                     ├──< audit_logs
  │                                     └──< notifications
  └──< retrospective_notes >───────────────┘ (FK sprint_id)
```

## 2. Tablas, columnas, restricciones e índices (14 tablas)

### 2.1 `users` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `name` | `VARCHAR(120)` | `NOT NULL` |
| `email` | `VARCHAR(255)` | `UNIQUE NOT NULL` |
| `password_hash` | `VARCHAR(255)` | `NULL` (nulo para usuarios Google) |
| `auth_provider` | `VARCHAR(20)` | `NOT NULL`, `CHECK (auth_provider IN ('LOCAL', 'GOOGLE'))` |
| `github_username` | `VARCHAR(100)` | `NULL` |
| `avatar_url` | `TEXT` | `NULL` |
| `theme_preference` | `VARCHAR(20)` | `NOT NULL DEFAULT 'SYSTEM'`, `CHECK (theme_preference IN ('LIGHT', 'DARK', 'SYSTEM'))` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

* **Índices:** `CREATE INDEX idx_users_github_username ON users (LOWER(github_username));`

### 2.2 `teams` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `name` | `VARCHAR(120)` | `NOT NULL` |
| `slug` | `VARCHAR(140)` | `UNIQUE NOT NULL` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

### 2.3 `team_members` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `team_id` | `UUID` | `NOT NULL FK -> teams(id) ON DELETE CASCADE` |
| `user_id` | `UUID` | `NOT NULL FK -> users(id) ON DELETE CASCADE` |
| `role` | `VARCHAR(20)` | `NOT NULL`, `CHECK (role IN ('OWNER', 'PO', 'SM', 'DEV'))` |
| `joined_at` | `TIMESTAMPTZ` | `NOT NULL` |

* **Restricciones:** `UNIQUE (team_id, user_id)`

### 2.4 `team_invitations` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `team_id` | `UUID` | `NOT NULL FK -> teams(id) ON DELETE CASCADE` |
| `type` | `VARCHAR(20)` | `NOT NULL`, `CHECK (type IN ('CODE', 'EMAIL'))` |
| `code` | `VARCHAR(20)` | `UNIQUE NULL` (ej. `PRJ-4X9K`) |
| `target_email` | `VARCHAR(255)` | `NULL` |
| `role` | `VARCHAR(20)` | `NOT NULL`, `CHECK (role IN ('PO', 'SM', 'DEV'))` |
| `expires_at` | `TIMESTAMPTZ` | `NULL` |
| `max_uses` | `INT` | `NULL` |
| `used_count` | `INT` | `NOT NULL DEFAULT 0` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `CHECK (status IN ('ACTIVE', 'ACCEPTED', 'REVOKED', 'EXPIRED'))` |
| `created_by` | `UUID` | `NOT NULL FK -> users(id)` |

### 2.5 `projects` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `team_id` | `UUID` | `NOT NULL FK -> teams(id) ON DELETE CASCADE` |
| `name` | `VARCHAR(120)` | `NOT NULL` |
| `project_key` | `VARCHAR(10)` | `NOT NULL` |
| `methodology` | `VARCHAR(20)` | `NOT NULL`, `CHECK (methodology IN ('SCRUM', 'KANBAN', 'SIMPLE'))` |
| `wip_in_progress_limit` | `INT` | `NOT NULL DEFAULT 3` |
| `wip_review_limit` | `INT` | `NOT NULL DEFAULT 3` |
| `auto_move_to_review_on_push` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` |
| `simple_use_in_review` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` *(columna `IN_REVIEW` opcional en `SIMPLE`)* |
| `approval_mode` | `VARCHAR(20)` | `NOT NULL DEFAULT 'PO_SM'`, `CHECK (approval_mode IN ('PO_SM', 'PEER_REVIEW'))` |
| `github_repo_url` | `VARCHAR(255)` | `NULL` |
| `github_webhook_secret` | `VARCHAR(255)` | `NULL` |
| `item_sequence` | `INT` | `NOT NULL DEFAULT 0` *(contador para generar `item_key` como `PRJ-12`)* |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

> **Nota sobre campos auxiliares:** `simple_use_in_review` e `item_sequence` materializan de forma limpia los requisitos de la spec (`IN_REVIEW` opcional en `SIMPLE` y generación atómica de `item_key`).

### 2.6 `sprints` (Migración `V1` o `V2` — se crea en `V1` como tabla nullable o se añade FK `sprint_id` en `V2`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `project_id` | `UUID` | `NOT NULL FK -> projects(id) ON DELETE CASCADE` |
| `name` | `VARCHAR(120)` | `NOT NULL` |
| `goal` | `TEXT` | `NULL` *(obligatorio no vacío al iniciar sprint)* |
| `start_date` | `DATE` | `NOT NULL` |
| `end_date` | `DATE` | `NOT NULL` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `CHECK (status IN ('PLANNED', 'ACTIVE', 'CLOSED'))` |
| `initial_committed_points` | `INT` | `NOT NULL DEFAULT 0` |
| `started_at` | `TIMESTAMPTZ` | `NULL` |
| `closed_at` | `TIMESTAMPTZ` | `NULL` |

* **Índice único parcial (PostgreSQL):**
  ```sql
  CREATE UNIQUE INDEX uq_one_active_sprint_per_project
    ON sprints(project_id)
    WHERE status = 'ACTIVE';
  ```

### 2.7 `backlog_items` (Migración `V1`, FK `sprint_id` activa desde `V2` o `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `project_id` | `UUID` | `NOT NULL FK -> projects(id) ON DELETE CASCADE` |
| `sprint_id` | `UUID` | `NULL FK -> sprints(id) ON DELETE SET NULL` |
| `item_key` | `VARCHAR(20)` | `NOT NULL` (ej. `PRJ-12`) |
| `title` | `VARCHAR(200)` | `NOT NULL` |
| `description` | `TEXT` | `NULL` |
| `type` | `VARCHAR(20)` | `NOT NULL DEFAULT 'TASK'`, `CHECK (type IN ('STORY', 'BUG', 'TASK'))` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `CHECK (status IN ('BACKLOG', 'TODO', 'IN_PROGRESS', 'IN_REVIEW', 'DONE'))` |
| `story_points` | `INT` | `NULL`, `CHECK (story_points IS NULL OR story_points IN (1, 2, 3, 5, 8, 13))` |
| `keywords` | `TEXT[]` | `NULL` *(ver nota de portabilidad H2 en `01-architecture.md`)* |
| `priority` | `VARCHAR(20)` | `NOT NULL DEFAULT 'MEDIUM'`, `CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL'))` |
| `assignee_id` | `UUID` | `NULL FK -> users(id) ON DELETE SET NULL` |
| `position` | `INT` | `NOT NULL DEFAULT 0` *(orden visual en columna / backlog)* |
| `is_blocked` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `block_reason` | `VARCHAR(255)` | `NULL` |
| `added_after_sprint_start` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `scheduled_start` | `TIMESTAMPTZ` | `NULL` |
| `scheduled_end` | `TIMESTAMPTZ` | `NULL` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |
| `started_at` | `TIMESTAMPTZ` | `NULL` |
| `completed_at` | `TIMESTAMPTZ` | `NULL` |
| `deleted_at` | `TIMESTAMPTZ` | `NULL` *(soft delete para Deshacer / Undo)* |
| `version` | `INT` | `NOT NULL DEFAULT 0` *(`@Version` Optimistic Locking)* |

* **Índices:**
  * `(project_id, status)`
  * `(project_id, assignee_id, status)`
  * `UNIQUE (project_id, item_key)`

> **Nota sobre `created_at`:** Requerido por la fórmula de **Lead Time** (`completedAt - createdAt`) definida en `04-domain-rules.md`.

### 2.8 `checklist_items` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `item_id` | `UUID` | `NOT NULL FK -> backlog_items(id) ON DELETE CASCADE` |
| `text` | `VARCHAR(255)` | `NOT NULL` |
| `is_completed` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `position` | `INT` | `NOT NULL DEFAULT 0` |

### 2.9 `task_comments` (Migración `V1`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `item_id` | `UUID` | `NOT NULL FK -> backlog_items(id) ON DELETE CASCADE` |
| `author_id` | `UUID` | `NOT NULL FK -> users(id)` |
| `content` | `TEXT` | `NOT NULL` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

### 2.10 `github_commit_links` (Migración `V3`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `item_id` | `UUID` | `NOT NULL FK -> backlog_items(id)` |
| `delivery_id` | `VARCHAR(100)` | `UNIQUE NOT NULL` |
| `commit_sha` | `VARCHAR(40)` | `NOT NULL` |
| `commit_message` | `TEXT` | `NOT NULL` |
| `branch` | `VARCHAR(150)` | `NOT NULL` |
| `author_username` | `VARCHAR(100)` | `NULL` |
| `author_email` | `VARCHAR(255)` | `NULL` |
| `commit_url` | `TEXT` | `NOT NULL` |
| `compare_url` | `TEXT` | `NULL` |
| `match_score` | `NUMERIC(4,3)` | `NOT NULL` |
| `status` | `VARCHAR(20)` | `NOT NULL`, `CHECK (status IN ('LINKED', 'SUGGESTED', 'IGNORED'))` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

* **Nota de idempotencia:** En un push con múltiples commits, si el mismo `delivery_id` se reenvía, se ignora devolviendo `200 OK`. Si un push genera múltiples candidatos `SUGGESTED` en el futuro o se persiste 1 enlace principal por `delivery_id`, mantener `delivery_id UNIQUE NOT NULL` según el contrato.

### 2.11 `calendar_events` (Migración `V2`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `project_id` | `UUID` | `NOT NULL FK -> projects(id) ON DELETE CASCADE` |
| `sprint_id` | `UUID` | `NULL FK -> sprints(id) ON DELETE SET NULL` |
| `title` | `VARCHAR(150)` | `NOT NULL` |
| `type` | `VARCHAR(20)` | `NOT NULL`, `CHECK (type IN ('DAILY', 'PLANNING', 'REVIEW', 'RETRO', 'CUSTOM'))` |
| `start_at` | `TIMESTAMPTZ` | `NOT NULL` |
| `end_at` | `TIMESTAMPTZ` | `NOT NULL` |
| `recurrence_rule` | `VARCHAR(20)` | `NOT NULL DEFAULT 'NONE'`, `CHECK (recurrence_rule IN ('NONE', 'DAILY', 'WEEKDAYS', 'WEEKLY'))` |
| `recurrence_until` | `DATE` | `NULL` |
| `color` | `VARCHAR(20)` | `NOT NULL` |
| `created_by` | `UUID` | `NOT NULL FK -> users(id)` |

### 2.12 `audit_logs` (Migración `V1` o `V2` — recomendado en `V1` para registrar cambios desde el inicio)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `project_id` | `UUID` | `NOT NULL FK -> projects(id) ON DELETE CASCADE` |
| `item_id` | `UUID` | `NULL FK -> backlog_items(id) ON DELETE SET NULL` |
| `sprint_id` | `UUID` | `NULL FK -> sprints(id) ON DELETE SET NULL` |
| `actor_id` | `UUID` | `NULL FK -> users(id) ON DELETE SET NULL` |
| `field` | `VARCHAR(60)` | `NOT NULL` |
| `old_value` | `TEXT` | `NULL` |
| `new_value` | `TEXT` | `NULL` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

* **Nota:** Usar `ON DELETE SET NULL` en `actor_id` para preservar el historial al salir/expulsar miembros (CA-07).

### 2.13 `notifications` (Migración `V2`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `user_id` | `UUID` | `NOT NULL FK -> users(id) ON DELETE CASCADE` |
| `project_id` | `UUID` | `NULL FK -> projects(id) ON DELETE CASCADE` |
| `type` | `VARCHAR(30)` | `NOT NULL`, `CHECK (type IN ('ASSIGNED', 'REVIEW_REQUESTED', 'CHANGES_REQUESTED', 'INVITATION'))` |
| `message` | `VARCHAR(255)` | `NOT NULL` |
| `target_url` | `VARCHAR(255)` | `NOT NULL` |
| `is_read` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

### 2.14 `retrospective_notes` (Migración `V2`)

| Columna | Tipo | Restricciones |
| --- | --- | --- |
| `id` | `UUID` | `PRIMARY KEY` |
| `sprint_id` | `UUID` | `NOT NULL FK -> sprints(id) ON DELETE CASCADE` |
| `category` | `VARCHAR(20)` | `NOT NULL`, `CHECK (category IN ('WENT_WELL', 'TO_IMPROVE', 'ACTION_ITEM'))` |
| `content` | `TEXT` | `NOT NULL` |
| `owner_id` | `UUID` | `NOT NULL FK -> users(id)` |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` |

## 3. Plan de migraciones Flyway

| Versión | Archivo | Contenido |
| --- | --- | --- |
| **V1** | `V1__init_core_auth_teams_projects.sql` | `users`, `teams`, `team_members`, `team_invitations`, `projects`, `backlog_items` (con `sprint_id UUID NULL` sin FK aún o con `sprints` ya creada), `checklist_items`, `task_comments`, `audit_logs` + índices. |
| **V2** | `V2__sprints_calendar_audit_notifications.sql` | `sprints` (con `uq_one_active_sprint_per_project`), FK `backlog_items.sprint_id -> sprints(id)`, `calendar_events`, `notifications`, `retrospective_notes` + índices. |
| **V3** | `V3__github_commit_links.sql` | `github_commit_links` + índices. |
