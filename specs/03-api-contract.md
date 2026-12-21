# 03 — Contrato de API REST, Matriz RBAC y Errores Accionables

Base URL: `/api`. Todas las peticiones protegidas requieren la cookie `HttpOnly` de sesión (`ao_session`). Las fechas en requests y responses usan ISO-8601 UTC (`Z`).

## 1. Matriz de permisos RBAC por equipo (`TeamMember.role`)

Un usuario puede pertenecer a múltiples equipos con roles distintos. Todo endpoint verifica pertenencia al `teamId` del recurso solicitado.

| Acción | `OWNER` | `PO` | `SM` | `DEV` |
| --- | :---: | :---: | :---: | :---: |
| Eliminar equipo / transferir `OWNER` | Sí | No | No | No |
| Gestionar invitaciones, expulsar y cambiar roles | Sí | No | Sí | No |
| Editar ajustes del proyecto (metodología, WIP, GitHub) | Sí | Sí | Sí | No |
| Crear, editar y priorizar items del backlog | Sí | Sí | Sí | No |
| Editar estimación (`storyPoints`) en backlog o sprint `PLANNED` | Sí | Sí | Sí | Sí |
| Crear, iniciar y cerrar sprints | Sí | No | Sí | No |
| Mover tareas (`TODO <-> IN_PROGRESS <-> IN_REVIEW`) | Sí | No | Sí | Sí |
| Aprobar revisión (`IN_REVIEW -> DONE`) \* | Sí | Sí | Sí | Según ajuste |
| Reabrir tarea desde `DONE -> IN_PROGRESS` | Sí | Sí | Sí | No |
| Marcar/desmarcar bloqueo (`isBlocked`) y motivo | Sí | Sí | Sí | Sí |
| Comentar, gestionar checklist y notas de retrospectiva | Sí | Sí | Sí | Sí |

*\*Modo de aprobación (`Project.approvalMode`):*
* `PO_SM` (por defecto): solo `OWNER`, `PO` o `SM`.
* `PEER_REVIEW`: cualquier miembro del equipo cuyo `userId != item.assigneeId`.

## 2. Contrato uniforme de errores accionables

Toda denegación por regla de negocio o seguridad responde JSON uniforme:

```json
{
  "code": "WIP_LIMIT_EXCEEDED",
  "message": "Límite WIP alcanzado en In Progress (3/3).",
  "actionHint": "Mueve una tarea a In Review o pide al SM ampliar el límite en Ajustes.",
  "details": { "column": "IN_PROGRESS", "current": 3, "limit": 3 }
}
```

### Catálogo de códigos de error

| HTTP | `code` | Cuándo ocurre |
| :---: | --- | --- |
| `400` | `INVALID_TRANSITION` | Transición de estado prohibida (ej. `TODO -> DONE` o `IN_PROGRESS -> DONE` en `SCRUM`/`KANBAN`). |
| `400` | `VALIDATION_ERROR` | Campos obligatorios faltantes o formato inválido (`@Valid`). |
| `400` | `INVALID_CARRY_OVER` | Al cerrar sprint faltan destinos válidos para items con `status != DONE`. |
| `401` | `UNAUTHORIZED` | Sin sesión válida o cookie expirada. |
| `401` | `INVALID_WEBHOOK_SIGNATURE` | Firma `X-Hub-Signature-256` ausente o inválida en webhook GitHub. |
| `403` | `FORBIDDEN_ROLE` | El usuario pertenece al equipo pero su rol no permite la acción (o viola `approvalMode`). |
| `403` | `NOT_TEAM_MEMBER` | El usuario no pertenece al equipo del recurso solicitado. |
| `404` | `RESOURCE_NOT_FOUND` | Entidad inexistente o eliminada. |
| `409` | `WIP_LIMIT_EXCEEDED` | Se supera `wipInProgressLimit` o `wipReviewLimit`. |
| `409` | `ACTIVE_SPRINT_EXISTS` | Ya existe un sprint `ACTIVE` en el proyecto. |
| `409` | `OWNER_TRANSFER_REQUIRED` | El `OWNER` intenta abandonar el equipo habiendo otros miembros. |
| `409` | `SPRINT_CLOSED_IMMUTABLE` | Intento de reabrir o modificar un sprint `CLOSED`. |
| `409` | `CONCURRENT_MODIFICATION` | Colisión `@Version` (*Optimistic Locking*) en `backlog_items`. |
| `422` | `SPRINT_INVALID_START` | Sprint sin `goal`, `endDate <= startDate`, sin items, o con items sin `storyPoints`. |
| `422` | `INVITATION_INVALID` | Código expirado, revocado o que alcanzó `maxUses`. |

## 3. Listado completo de endpoints REST

### 3.1 Auth & Perfil

| Método | Ruta | Descripción / Notas | Códigos |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Registro local (`name`, `email`, `password`). Hashea con `BCrypt`, emite cookie `HttpOnly` y resuelve invitaciones `EMAIL` pendientes para ese email. | `201`, `400`, `409` |
| `POST` | `/api/auth/login` | Login local (`email`, `password`). Emite cookie `HttpOnly`. | `200`, `401` |
| `GET` | `/api/auth/oauth2/google` | Inicia flujo Google OAuth2. Tras callback, backend emite cookie y redirige a `FRONTEND_URL/auth/callback`. | `302` |
| `POST` | `/api/auth/logout` | *(Utilidad de cierre)* Limpia cookie de sesión (`maxAge=0`). | `204` |
| `GET` | `/api/users/me` | Devuelve perfil del usuario actual (`id`, `name`, `email`, `authProvider`, `githubUsername`, `avatarUrl`, `themePreference`). | `200`, `401` |
| `PATCH` | `/api/users/me` | Actualiza `name`, `githubUsername`, `themePreference`. | `200`, `400` |

### 3.2 Equipos e Invitaciones

| Método | Ruta | Descripción / RBAC | Códigos |
| --- | --- | --- | --- |
| `POST` | `/api/teams` | Crea equipo; el creador queda como `OWNER`. | `201` |
| `GET` | `/api/teams` | Lista equipos del usuario con su rol y proyectos. | `200` |
| `DELETE` | `/api/teams/{id}` | Elimina equipo (`OWNER`). | `204`, `403` |
| `POST` | `/api/teams/{id}/invitations` | Crea invitación `CODE` (`expiresAt`, `maxUses`, `role`) o `EMAIL` (`targetEmail`, `role`) (`OWNER`, `SM`). | `201`, `403` |
| `DELETE` | `/api/teams/{id}/invitations/{invId}` | Revoca invitación (`OWNER`, `SM`). | `204`, `403` |
| `POST` | `/api/invitations/accept` | Acepta por `code` o `invitationId`. Añade al usuario a `team_members`. | `200`, `422` |
| `PATCH` | `/api/teams/{id}/members/{userId}/role` | Cambia rol o transfiere `OWNER` (`OWNER`/`SM`; transferir `OWNER` solo `OWNER`). | `200`, `403` |
| `DELETE` | `/api/teams/{id}/members/{userId}` | Expulsa miembro (`OWNER`/`SM`) o salida propia. Si es `OWNER` con otros miembros → `409`. Desasigna tareas `status != DONE` preservando `AuditLog`, `TaskComment` y `GitHubCommitLink`. | `204`, `403`, `409` |

*(Nota: para poblar la pantalla de Equipo y mostrar badges, los DTOs de `GET /api/teams` o rutas de lectura asociadas pueden incluir la lista de miembros e invitaciones activas.)*

### 3.3 Proyectos y Ajustes

| Método | Ruta | Descripción / RBAC | Códigos |
| --- | --- | --- | --- |
| `POST` | `/api/teams/{id}/projects` | Crea proyecto (`name`, `projectKey`, `methodology`, `useBasicTemplate`). Si `useBasicTemplate = true`, genera sprint borrador en Scrum y Daily recurrente, y devuelve código de invitación del equipo. | `201`, `403` |
| `GET` | `/api/projects/{id}` | Detalle de proyecto, ajustes y resumen ligero de badges. | `200`, `403` |
| `PATCH` | `/api/projects/{id}/settings` | Edita `methodology`, `wipInProgressLimit`, `wipReviewLimit`, `autoMoveToReviewOnPush`, `simpleUseInReview`, `approvalMode`, `githubRepoUrl`, `githubWebhookSecret` (`OWNER`, `PO`, `SM`). | `200`, `403` |
| `GET` | `/api/projects/{id}/export` | Query param `format=json|csv`. Exporta items del proyecto. | `200`, `403` |
| `POST` | `/api/projects/{id}/import` | Importa items en JSON o CSV (`OWNER`, `PO`, `SM`). | `200`, `400`, `403` |

### 3.4 Tareas, Checklist y Chatter

| Método | Ruta | Descripción / RBAC | Códigos |
| --- | --- | --- | --- |
| `GET` | `/api/projects/{id}/items` | Query params opcionales: `status`, `assigneeId`, `blocked`, `q`, `sprintId`. Excluye `deleted_at IS NOT NULL`. Incluye conteo de checklist, último commit `LINKED` y flag si tiene `SUGGESTED`. | `200`, `403` |
| `POST` | `/api/projects/{id}/items` | Crea item (mínimo `title`). Genera `item_key` (`PRJ-N`). Si hay sprint `ACTIVE` y `sprintId` coincide, marca `addedAfterSprintStart = true`. | `201`, `403` |
| `PATCH` | `/api/items/{id}` | Edita campos (`title`, `description`, `type`, `priority`, `storyPoints`, `keywords`, `assigneeId`, `isBlocked`, `blockReason`, `scheduledStart`, `scheduledEnd`, `sprintId`, `position`, `version`). `DEV` solo puede editar `storyPoints` (backlog o sprint `PLANNED`) e `isBlocked`/`blockReason`. | `200`, `403`, `409` |
| `DELETE` | `/api/items/{id}` | Soft delete (`deleted_at = now()`) para soportar **Deshacer (*Undo*)**. | `204`, `403` |
| `POST` | `/api/items/{id}/restore` | Restaura item soft-deleted (`deleted_at = null`). | `200`, `403` |
| `PATCH` | `/api/items/{id}/transition` | Body: `{ targetStatus, version? }`. Valida transiciones, WIP, `approvalMode`, registra `AuditLog`, fija `startedAt`/`completedAt` y emite notificaciones. | `200`, `400`, `403`, `409` |
| `POST` | `/api/items/{id}/commits/{linkId}/confirm` | Confirma un commit `SUGGESTED` en 1 clic (`LINKED`), intenta auto-mover a `IN_REVIEW` respetando WIP. | `200`, `403`, `409` |
| `POST` | `/api/items/{id}/checklist` | Añade ítem de checklist (`text`). | `201`, `403` |
| `PATCH` | `/api/checklist/{checkId}` | Actualiza `text`, `isCompleted`, `position`. | `200`, `403` |
| `POST` | `/api/items/{id}/comments` | Añade comentario tipo *chatter* (`content`). | `201`, `403` |

### 3.5 Sprints, Retrospectiva y Métricas

| Método | Ruta | Descripción / RBAC | Códigos |
| --- | --- | --- | --- |
| `POST` | `/api/projects/{id}/sprints` | Crea sprint `PLANNED` (`name`, `goal`, `startDate`, `endDate`) (`OWNER`, `SM`). | `201`, `403` |
| `POST` | `/api/sprints/{id}/start` | Valida reglas de inicio (`409` si ya hay activo, `422` si inválido), congela `initialCommittedPoints`, genera ceremonias en `calendar_events` (`OWNER`, `SM`). | `200`, `409`, `422` |
| `POST` | `/api/sprints/{id}/close` | Cierra sprint `ACTIVE`. Body: `{ carryOverTarget: "BACKLOG" | "SPRINT", nextSprintId?: UUID }` (`OWNER`, `SM`). | `200`, `400`, `409` |
| `GET` | `/api/sprints/{id}/metrics` | Velocidad del sprint, velocidad media últimos 3 cerrados, serie `burndownIdeal`, serie `burndownReal` y `scopeCreepPercent`. | `200`, `403` |
| `GET` | `/api/projects/{id}/flow-metrics` | `leadTimeHours`, `cycleTimeHours` y `throughputByWeek`. | `200`, `403` |
| `POST` | `/api/sprints/{id}/retro` | Añade nota de retrospectiva (`category`, `content`). | `201`, `403` |

*(Lectura de sprints y notas de retrospectiva: exponer `GET /api/projects/{id}/sprints` y `GET /api/sprints/{id}/retro` como soporte natural para la vista Sprints/Retro.)*

### 3.6 Calendario y Notificaciones

| Método | Ruta | Descripción / RBAC | Códigos |
| --- | --- | --- | --- |
| `GET` | `/api/projects/{id}/calendar` | Query params: `from`, `to` (ISO-8601 UTC). Devuelve unión de `calendar_events` (con recurrencias expandidas) y `backlog_items` visibles (fechas propias o rango del sprint `ACTIVE`). | `200`, `403` |
| `POST` | `/api/projects/{id}/events` | Crea evento/reunión (`title`, `type`, `startAt`, `endAt`, `recurrenceRule`, `recurrenceUntil`, `color`). | `201`, `403` |
| `PATCH` | `/api/events/{id}` | Actualiza evento (incluye drag/resize desde calendario). | `200`, `403` |
| `DELETE` | `/api/events/{id}` | Elimina evento. | `204`, `403` |
| `GET` | `/api/notifications` | Lista notificaciones del usuario autenticado (más recientes primero). | `200` |
| `PATCH` | `/api/notifications/{id}/read` | Marca notificación como leída. | `200`, `404` |

### 3.7 Webhook GitHub

| Método | Ruta | Descripción | Códigos |
| --- | --- | --- | --- |
| `POST` | `/api/webhooks/github/{projectId}` | Público en Spring Security. Headers: `X-Hub-Signature-256`, `X-GitHub-Delivery`, `X-GitHub-Event`. Verifica HMAC, idempotencia, resolución de autor y motor de matching. | `200`, `401` |
