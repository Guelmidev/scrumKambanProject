# Fase 1 — Backend Core (Auth, Equipos, Proyectos, Tablero/Lista)

**Objetivo:** Implementar el núcleo seguro y multi-equipo del backend con migración `V1`, autenticación dual (Local + Google OAuth2 con cookie `HttpOnly`), RBAC, invitaciones, proyectos, tareas, transiciones con WIP, checklist y chatter.

**Specs de referencia:** `01-architecture.md`, `02-data-model.md`, `03-api-contract.md`.

## Tareas

- [ ] **Migración Flyway `V1`:**
  - [ ] Crear `V1__init_core_auth_teams_projects.sql` con: `users`, `teams`, `team_members`, `team_invitations`, `projects`, `backlog_items`, `checklist_items`, `task_comments`, `audit_logs` + todos sus `CHECK`, `UNIQUE` e índices.
  - [ ] Resolver portabilidad de `backlog_items.keywords` entre PostgreSQL (`TEXT[]`) y H2 en perfil `test` (verificar con `mvn test`).
- [ ] **Seguridad y Autenticación:**
  - [ ] `JwtService` (HS256, `JWT_SECRET`, expiración configurable) y `JwtAuthFilter` leyendo cookie `HttpOnly` `ao_session`.
  - [ ] `SecurityConfig`: rutas públicas (`/api/auth/**`, `/api/webhooks/github/**`), CORS explícito con `FRONTEND_URL` y `allowCredentials = true`, manejo `401` con `ErrorResponse` uniforme.
  - [ ] `POST /api/auth/register` (`BCrypt` coste >= 10, resuelve invitaciones `EMAIL` pendientes), `POST /api/auth/login`, `POST /api/auth/logout`.
  - [ ] `GET /api/auth/oauth2/google` + `OAuth2SuccessHandler` (vincula por email si ya existe; crea `GOOGLE` si no existe; emite cookie `HttpOnly`; redirige a `FRONTEND_URL/auth/callback`).
  - [ ] `GET /api/users/me` y `PATCH /api/users/me` (`name`, `githubUsername`, `themePreference`).
- [ ] **Equipos, RBAC e Invitaciones:**
  - [ ] `TeamAccessGuard`: verifica pertenencia al `teamId` del recurso y valida rol (`OWNER`, `PO`, `SM`, `DEV`).
  - [ ] `POST /api/teams`, `GET /api/teams` (incluye rol y proyectos), `DELETE /api/teams/{id}`.
  - [ ] `POST /api/teams/{id}/invitations` (`CODE` y `EMAIL`), `DELETE /api/teams/{id}/invitations/{invId}`, `POST /api/invitations/accept`.
  - [ ] `PATCH /api/teams/{id}/members/{userId}/role` (transferencia `OWNER` solo por `OWNER`).
  - [ ] `DELETE /api/teams/{id}/members/{userId}`: bloquea salida de `OWNER` con otros miembros (`409` / `OWNER_TRANSFER_REQUIRED`); al salir/expulsar desasigna tareas `status != DONE` preservando `audit_logs` y `task_comments`.
- [ ] **Proyectos y ajustes básicos:**
  - [ ] `POST /api/teams/{id}/projects` (genera `project_key`, `methodology`, opción `useBasicTemplate` que deja código de invitación listo; la creación automática de sprint/Daily se completa en Fase 2 si `sprints` va en `V2`).
  - [ ] `GET /api/projects/{id}` y `PATCH /api/projects/{id}/settings`.
- [ ] **BacklogItems, Checklist y Chatter:**
  - [ ] `GET /api/projects/{id}/items` con filtros `status`, `assigneeId`, `blocked`, `q`, `sprintId` (excluye `deleted_at IS NOT NULL`).
  - [ ] `POST /api/projects/{id}/items` (mínimo `title`, genera `item_key` secuencial `PRJ-N`).
  - [ ] `PATCH /api/items/{id}` con validación de permisos por rol y `@Version` (*Optimistic Locking* -> `409` / `CONCURRENT_MODIFICATION`).
  - [ ] `DELETE /api/items/{id}` (soft delete `deleted_at = now()`) y `POST /api/items/{id}/restore` (*Undo*).
  - [ ] `PATCH /api/items/{id}/transition`: flujo `SCRUM`/`KANBAN` vs `SIMPLE`, WIP (`409` / `WIP_LIMIT_EXCEEDED`), `approvalMode` (`PO_SM` vs `PEER_REVIEW`), `startedAt`/`completedAt`, `AuditLog`.
  - [ ] `POST /api/items/{id}/checklist`, `PATCH /api/checklist/{checkId}`, `POST /api/items/{id}/comments`.
- [ ] **Tests obligatorios de Fase 1:**
  - [ ] Auth local register/login/me/401 y aislamiento entre equipos (`NOT_TEAM_MEMBER`).
  - [ ] **CA-02** (`WIP_LIMIT_EXCEEDED`).
  - [ ] **CA-03** (`INVALID_TRANSITION`).
  - [ ] **CA-07** (salida/expulsión de miembro y `OWNER_TRANSFER_REQUIRED`).
  - [ ] Test `approvalMode = PEER_REVIEW` y flujo `SIMPLE`.

## Verificación de salida

- [ ] `cd backend && mvn test` termina en verde con `CA-02`, `CA-03` y `CA-07` pasando.
