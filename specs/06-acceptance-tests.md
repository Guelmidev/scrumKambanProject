# 06 — Criterios de Aceptación y Estrategia de Pruebas

## 1. Estrategia de testing

* **Backend (JUnit 5 + Spring Boot Test + MockMvc + Mockito):**
  * Tests unitarios para lógica determinista (motor de matching GitHub, normalización $N(t)$, cálculo de métricas, expansión de recurrencias).
  * Tests de integración con `@SpringBootTest` + `@AutoConfigureMockMvc` sobre perfil `test` (H2 en modo PostgreSQL, sin depender de servicios externos ni Google real).
* **Frontend (Vitest + React Testing Library — ligero):**
  * Tests focalizados en utilidades críticas (parser de `ApiError`, conversión de fechas UTC/local, render de badges/columnas según metodología) y verificación de build `npm run build`.

## 2. Matriz de criterios de aceptación (Given-When-Then)

| ID | Título | Fase | Clase de test sugerida |
| --- | --- | :---: | --- |
| **CA-01** | Inicio de sprint inválido | Fase 2 | `SprintLifecycleIntegrationTest` |
| **CA-02** | Límite WIP estricto | Fase 1 | `ItemTransitionIntegrationTest` |
| **CA-03** | Transición prohibida | Fase 1 | `ItemTransitionIntegrationTest` |
| **CA-04** | GitHub matching por palabras clave (`LINKED`) | Fase 3 | `GitHubWebhookIntegrationTest` / `CommitMatcherUnitTest` |
| **CA-05** | GitHub ambiguo (`SUGGESTED`) | Fase 3 | `GitHubWebhookIntegrationTest` / `CommitMatcherUnitTest` |
| **CA-06** | Idempotencia de webhook | Fase 3 | `GitHubWebhookIntegrationTest` |
| **CA-07** | Salida o expulsión de miembro | Fase 1 | `TeamMembershipIntegrationTest` |
| **CA-08** | Calendario automático recurrente | Fase 2 | `CalendarProjectionIntegrationTest` |

### Detalle exacto de cada criterio

#### CA-01 — Inicio de sprint inválido
* **Dado** un sprint `PLANNED` sin `goal` **o** con al menos un item sin `storyPoints`,
* **cuando** el `SM` llama a `POST /api/sprints/{id}/start`,
* **entonces** la API devuelve `422 Unprocessable Entity` con `code = SPRINT_INVALID_START` y `actionHint`, y el sprint permanece en estado `PLANNED`.
* *(Adicional)* Si ya existe un sprint `ACTIVE` en el mismo proyecto → `409 Conflict` (`ACTIVE_SPRINT_EXISTS`).

#### CA-02 — Límite WIP estricto
* **Dado** `wipInProgressLimit = 3` con 3 tareas en `IN_PROGRESS`,
* **cuando** un `DEV` intenta mover una cuarta tarea a `IN_PROGRESS` (`PATCH /api/items/{id}/transition`),
* **entonces** la API responde `409 Conflict` con `code = WIP_LIMIT_EXCEEDED`, `actionHint` y `details = { column: "IN_PROGRESS", current: 3, limit: 3 }`.

#### CA-03 — Transición prohibida
* **Dado** un proyecto `SCRUM`,
* **cuando** un usuario intenta mover una tarea de `IN_PROGRESS` directamente a `DONE` (o `TODO` a `DONE`),
* **entonces** la API responde `400 Bad Request` con `code = INVALID_TRANSITION` y la tarea mantiene su estado original.

#### CA-04 — GitHub matching por palabras clave
* **Dado** un push con firma HMAC válida (`X-Hub-Signature-256`) y mensaje `"fix: validacion en formulario de login"` cuyo autor tiene asignada una única tarea activa `"Implementar login con Google"`,
* **cuando** llega `POST /api/webhooks/github/{projectId}`,
* **entonces** se crea `GitHubCommitLink` con `status = LINKED`, se guarda `commitUrl` y la tarea pasa automáticamente a `IN_REVIEW` (si `autoMoveToReviewOnPush = true` y hay cupo WIP).

#### CA-05 — GitHub ambiguo
* **Dado** un push cuyo mensaje coincide de forma similar con dos tareas activas del autor ($s_1 - s_2 < 0.15$),
* **cuando** llega el webhook,
* **entonces** ninguna tarea cambia de estado y el commit queda guardado como `SUGGESTED` para confirmar en 1 clic (`POST /api/items/{id}/commits/{linkId}/confirm`).

#### CA-06 — Idempotencia de webhook
* **Dado** un header `X-GitHub-Delivery` ya procesado previamente,
* **cuando** GitHub reenvía el mismo webhook,
* **entonces** la API responde `200 OK` sin duplicar enlaces, sin crear nuevas notificaciones ni repetir registros en `audit_logs`.

#### CA-07 — Salida de miembro
* **Dado** un `DEV` con 2 tareas en `IN_PROGRESS` y entradas previas en `audit_logs`,
* **cuando** es expulsado o abandona el equipo (`DELETE /api/teams/{id}/members/{userId}`),
* **entonces** ambas tareas pasan a `assigneeId = null` y su historial en `audit_logs` (y `task_comments` / `github_commit_links`) permanece intacto.
* *(Adicional)* Si el usuario que intenta salir es `OWNER` y hay otros miembros en el equipo → `409 Conflict` (`OWNER_TRANSFER_REQUIRED`).

#### CA-08 — Calendario automático
* **Dado** un sprint `ACTIVE` con una *Daily* recurrente (`WEEKDAYS`) y una tarea asignada con fechas programadas,
* **cuando** el usuario consulta `GET /api/projects/{id}/calendar?from=...&to=...`,
* **entonces** ambos aparecen proyectados automáticamente en las fechas correctas del rango con sus colores semánticos.

## 3. Casos borde adicionales recomendados en tests

* **Firma HMAC inválida o ausente** → `401 Unauthorized` (`INVALID_WEBHOOK_SIGNATURE`).
* **Autor de commit ajeno al equipo** → `200 OK`, no crea enlaces.
* **WIP lleno en `IN_REVIEW` durante push `LINKED`** → enlaza el commit pero **no mueve** la tarjeta; crea aviso en `audit_logs` y `notifications`.
* **Edición concurrente `@Version`** → `409 Conflict` (`CONCURRENT_MODIFICATION`).
* **`approvalMode = PEER_REVIEW`** → `DEV` asignado no puede aprobar su propia tarea (`403`), otro `DEV` sí puede.
* **Flujo `SIMPLE`** → permite `TODO -> IN_PROGRESS -> DONE` sin `IN_REVIEW` y sin límites WIP.
* **Burndown / Scope Creep** → cálculo correcto y sin división por cero cuando `P_0 = 0`.
