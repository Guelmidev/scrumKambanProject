# Fase 2 — Backend Ágil (Sprints, Calendario, Métricas y Modo Demo)

**Objetivo:** Completar el motor Scrum/Kanban con migración `V2`, ciclo de vida de Sprints, retrospectiva, calendario automático con recurrencia en UTC, métricas matemáticas desde `AuditLog`, notificaciones, export/import y *seed* de Modo Demo.

**Specs de referencia:** `02-data-model.md`, `03-api-contract.md`, `04-domain-rules.md`.

## Tareas

- [ ] **Migración Flyway `V2`:**
  - [ ] Crear `V2__sprints_calendar_audit_notifications.sql` con: `sprints` (incluyendo índice único parcial `uq_one_active_sprint_per_project`), FK `backlog_items.sprint_id -> sprints(id)`, `calendar_events`, `notifications`, `retrospective_notes`.
- [ ] **Sprints y Retrospectiva:**
  - [ ] `GET /api/projects/{id}/sprints`, `POST /api/projects/{id}/sprints` (`OWNER`, `SM`).
  - [ ] `POST /api/sprints/{id}/start`: valida sprint activo único (`409` / `ACTIVE_SPRINT_EXISTS`), `goal`, `endDate > startDate`, >= 1 item y todos con `storyPoints` (`422` / `SPRINT_INVALID_START`); congela `initialCommittedPoints`; marca `startedAt`; genera ceremonias automáticas en `calendar_events` (`PLANNING`, `DAILY` recurrente `WEEKDAYS`, `REVIEW`, `RETRO`); registra en `audit_logs`.
  - [ ] `POST /api/sprints/{id}/close`: exige destino válido de *carry-over* (`BACKLOG` o `nextSprintId` `PLANNED`) para items `status != DONE`; marca `closedAt` y `CLOSED` (inmutable -> `409` / `SPRINT_CLOSED_IMMUTABLE`).
  - [ ] Actualizar `POST /api/projects/{id}/items` y `PATCH /api/items/{id}` para marcar `addedAfterSprintStart = true` si se añade un item a un sprint `ACTIVE`.
  - [ ] Completar `useBasicTemplate = true` al crear proyecto `SCRUM` (sprint borrador `PLANNED` + Daily recurrente `WEEKDAYS` 10:00).
  - [ ] `GET /api/sprints/{id}/retro` y `POST /api/sprints/{id}/retro`.
- [ ] **Calendario automático (UTC estricto):**
  - [ ] `GET /api/projects/{id}/calendar?from=...&to=...`: expande `calendar_events` (`NONE`, `DAILY`, `WEEKDAYS`, `WEEKLY` respetando `recurrence_until`) y une `backlog_items` visibles (fechas propias o rango del sprint `ACTIVE` como "todo el día").
  - [ ] `POST /api/projects/{id}/events`, `PATCH /api/events/{id}`, `DELETE /api/events/{id}`.
- [ ] **Métricas (Scrum y Kanban):**
  - [ ] `GET /api/sprints/{id}/metrics`: velocidad del sprint ($V_s$), velocidad media últimos 3 sprints cerrados ($\bar{V}$), `burndownIdeal`, `burndownReal` reconstruido desde `audit_logs` al cierre de cada día UTC, y `scopeCreepPercent` (sin división por cero si $P_0 = 0$).
  - [ ] `GET /api/projects/{id}/flow-metrics`: `leadTimeHours`, `cycleTimeHours`, `throughputByWeek`.
- [ ] **Notificaciones y Export/Import:**
  - [ ] Emisión de notificaciones en asignación (`ASSIGNED`), paso a revisión (`REVIEW_REQUESTED`), petición de cambios (`CHANGES_REQUESTED`) e invitaciones `EMAIL` (`INVITATION`).
  - [ ] `GET /api/notifications` y `PATCH /api/notifications/{id}/read`.
  - [ ] `GET /api/projects/{id}/export?format=json|csv` y `POST /api/projects/{id}/import`.
- [ ] **Modo Demo (*Seed* idempotente):**
  - [ ] `CommandLineRunner` activo únicamente en perfiles `dev` y `demo`.
  - [ ] Poblar 1 equipo demo, 3 usuarios (`OWNER`/`PO`, `SM`, `DEV` con `github_username`), 1 proyecto `SCRUM`, 1 sprint `CLOSED`, 1 sprint `ACTIVE` a mitad con `audit_logs` diarios para Burndown realista, tareas en todas las columnas (incluyendo 1 bloqueada con motivo y 1 checklist a medias), y Daily recurrente `WEEKDAYS` 10:00. *(El seed de commits GitHub se añade en Fase 3 si `github_commit_links` va en `V3`.)*
- [ ] **Tests obligatorios de Fase 2:**
  - [ ] **CA-01** (`SPRINT_INVALID_START` + `ACTIVE_SPRINT_EXISTS`).
  - [ ] **CA-08** (proyección calendario con Daily recurrente `WEEKDAYS` y tarea con fechas).
  - [ ] Tests de cierre/carry-over, inmutabilidad de sprint `CLOSED`, fórmulas de Burndown/Scope Creep y Flow Metrics.

## Verificación de salida

- [ ] `cd backend && mvn test` termina en verde con `CA-01` y `CA-08` pasando.
