# Prompts de Traspaso para Antigravity (Optimización de Coste y Contexto)

## Estrategia para gastar menos tokens y obtener mejor código

1. **Una conversación limpia por bloque:** Nunca hagas todo el proyecto en un solo chat. Al terminar un bloque y pasar sus tests/build, abre una conversación nueva.
2. **Contexto quirúrgico con `@`:** Adjunta **solo** los archivos listados en cada prompt (no adjuntes `specs/` entero ni archivos de otras fases).
3. **Workspace activo:** Abre la carpeta `C:\Users\halad\Downloads\agile-organizer-sdd` como workspace en Antigravity antes de lanzar el Prompt 0.
4. **Modelo recomendado por fase** (para optimizar coste/calidad):
   * **Bajo coste (rápido / económico):** Fase 0 (Bootstrap) y ajustes mecánicos pequeños.
   * **Equilibrado (medio):** Fase 1 Backend, Fase 1 Frontend, Fase 2 Frontend y QA Final.
   * **Razonamiento fuerte (solo donde más rinde):** Fase 2 Backend (fórmulas Burndown desde `AuditLog`, recurrencia UTC, *carry-over*) y Fase 3 GitHub (HMAC raw body, concurrencia `@Version`, algoritmo de *matching*).
5. **Control de longitud:** Si una conversación se alarga mucho durante depuración, usa `/compact` o abre una nueva adjuntando solo el archivo de tareas pendiente.

---

## Prompt 0 — Bootstrap del Monorepo

* **Modelo sugerido:** Rápido / económico (o Medio)
* **Adjuntar con `@`:**
  * `@specs/00-constitution.md`
  * `@specs/01-architecture.md`
  * `@specs/tasks/phase-0-bootstrap.md`

```text
Actúa siguiendo SDD estricto. Implementa únicamente la Fase 0 definida en @specs/tasks/phase-0-bootstrap.md respetando @specs/00-constitution.md y @specs/01-architecture.md.

Reglas de ejecución:
- No implementes lógica de negocio ni endpoints de Fase 1 todavía.
- Respeta exactamente el stack: Monorepo (backend/ + frontend/), Spring Boot 3+ (Java 21, Maven, Flyway, PostgreSQL + H2 en perfil test) y Vite + React + TypeScript + Tailwind CSS + Lucide Icons con npm.
- Al terminar, ejecuta `mvn test` en `backend/` y `npm run build` en `frontend/`, y muéstrame el resultado exacto junto con los archivos creados.
```

---

## Prompt 1A — Fase 1: Backend Core

* **Modelo sugerido:** Medio
* **Adjuntar con `@`:**
  * `@specs/01-architecture.md`
  * `@specs/02-data-model.md`
  * `@specs/03-api-contract.md`
  * `@specs/tasks/phase-1-core-backend.md`

```text
Implementa únicamente el Backend de la Fase 1 definido en @specs/tasks/phase-1-core-backend.md, cumpliendo estrictamente @specs/01-architecture.md, @specs/02-data-model.md y @specs/03-api-contract.md.

Reglas clave:
- Migración Flyway `V1__init_core_auth_teams_projects.sql` con las tablas y restricciones indicadas.
- Verifica compatibilidad de `backlog_items.keywords` tanto para PostgreSQL como para H2 en perfil `test`.
- Auth con JWT en cookie `HttpOnly` (`ao_session`), Google OAuth2 con vinculación por email y redirección a `FRONTEND_URL/auth/callback`.
- RBAC estricto (`TeamAccessGuard`), errores accionables `{ code, message, actionHint, details }`, soft-delete/restore para Undo y `@Version` en `backlog_items`.
- Escribe y ejecuta los tests automatizados de Fase 1 (incluyendo CA-02, CA-03 y CA-07).
- No implementes Fase 2 ni Fase 3 ni toques `frontend/`.
- Termina ejecutando `mvn test` en `backend/` y reporta el resultado exacto.
```

---

## Prompt 1B — Fase 1: Frontend Core

* **Modelo sugerido:** Medio
* **Adjuntar con `@`:**
  * `@specs/03-api-contract.md`
  * `@specs/05-ui-ux-spec.md`
  * `@specs/tasks/phase-1-core-frontend.md`

```text
Implementa únicamente el Frontend de la Fase 1 definido en @specs/tasks/phase-1-core-frontend.md, siguiendo @specs/05-ui-ux-spec.md y conectando con el contrato REST de @specs/03-api-contract.md.

Reglas clave:
- Tokens exactos Light/Dark y botón sol/luna en la esquina superior derecha (persistencia en `localStorage` y `PATCH /api/users/me`).
- Cliente HTTP único con `credentials: 'include'` y manejo de errores accionables (`message` + `actionHint`).
- Home `/` con tira "Mi Hoy" y cuadrícula *App Switcher* ocultando módulos según `Project.methodology`.
- Tablero Kanban con drag-and-drop y rollback ante error del backend, Vista Lista con edición inline, Drawer de detalle (checklist + chatter) y Toast Undo de 5s.
- Prohibido añadir paletas de comandos (`Ctrl+K`) o atajos obligatorios.
- No implementes pantallas de Fase 2 ni Fase 3 ni modifiques `backend/`.
- Termina ejecutando `npm run build` en `frontend/` y reporta cualquier pendiente.
```

---

## Prompt 2A — Fase 2: Backend Ágil (Sprints, Calendario, Métricas y Demo)

* **Modelo sugerido:** Fuerte / Razonamiento (por Burndown, recurrencias UTC y *carry-over*)
* **Adjuntar con `@`:**
  * `@specs/02-data-model.md`
  * `@specs/03-api-contract.md`
  * `@specs/04-domain-rules.md`
  * `@specs/tasks/phase-2-agile-backend.md`

```text
Implementa únicamente el Backend de la Fase 2 definido en @specs/tasks/phase-2-agile-backend.md, siguiendo exactamente @specs/02-data-model.md, @specs/03-api-contract.md y @specs/04-domain-rules.md.

Reglas clave:
- Migración Flyway `V2__sprints_calendar_audit_notifications.sql` incluyendo el índice único parcial `uq_one_active_sprint_per_project`.
- Sprints (`PLANNED -> ACTIVE -> CLOSED`) con validaciones exactas (`409` / `422`), congelación de `initialCommittedPoints`, *carry-over* obligatorio y generación automática de ceremonias.
- Expansión de recurrencias (`NONE`, `DAILY`, `WEEKDAYS`, `WEEKLY`) y proyección automática de tareas en UTC en `GET /api/projects/{id}/calendar`.
- Fórmulas exactas de Velocidad, Velocidad media (últimos 3 cerrados), Burndown ideal/real (reconstruido desde `audit_logs`), Scope Creep % (sin división por cero si P0=0), Lead Time, Cycle Time y Throughput.
- `CommandLineRunner` idempotente de Modo Demo solo en perfiles `dev` / `demo`.
- Escribe y ejecuta los tests (incluyendo CA-01 y CA-08).
- No implementes integración GitHub (Fase 3) ni toques `frontend/`.
- Termina ejecutando `mvn test` en `backend/`.
```

---

## Prompt 2B — Fase 2: Frontend Ágil

* **Modelo sugerido:** Medio
* **Adjuntar con `@`:**
  * `@specs/03-api-contract.md`
  * `@specs/05-ui-ux-spec.md`
  * `@specs/tasks/phase-2-agile-frontend.md`

```text
Implementa únicamente el Frontend de la Fase 2 definido en @specs/tasks/phase-2-agile-frontend.md, siguiendo @specs/05-ui-ux-spec.md y @specs/03-api-contract.md.

Reglas clave:
- Módulos: Backlog (Fibonacci), Sprints (modal de cierre con *carry-over* obligatorio + Retrospectiva), Calendario tipo Google Calendar (Mes/Semana/Día, filtros 1 clic, colores semánticos, UTC -> local, drag/resize), Métricas (Burndown, Velocidad, Scope Creep / Flow), Equipo (miembros, roles e invitaciones), Ajustes (con Export/Import JSON/CSV) y Campanita de notificaciones.
- Credenciales demo visibles en la pantalla de Login en modo demo.
- Reutiliza el diseño sobrio estilo Odoo, tokens Light/Dark y cliente HTTP existentes.
- No implementes Fase 3 ni modifiques `backend/`.
- Termina ejecutando `npm run build` en `frontend/`.
```

---

## Prompt 3 — Fase 3: Automatización GitHub (Backend + Frontend)

* **Modelo sugerido:** Fuerte / Razonamiento (HMAC raw body, concurrencia `@Version`, *matching* determinista)
* **Adjuntar con `@`:**
  * `@specs/02-data-model.md`
  * `@specs/03-api-contract.md`
  * `@specs/04-domain-rules.md`
  * `@specs/05-ui-ux-spec.md`
  * `@specs/tasks/phase-3-github.md`

```text
Implementa la Fase 3 (Backend + Frontend) definida en @specs/tasks/phase-3-github.md, cumpliendo exactamente @specs/02-data-model.md, @specs/03-api-contract.md, @specs/04-domain-rules.md y @specs/05-ui-ux-spec.md.

Reglas clave:
- Migración Flyway `V3__github_commit_links.sql`.
- Endpoint público `POST /api/webhooks/github/{projectId}` con verificación HMAC-SHA256 en tiempo constante sobre el body crudo (`401` si falla) e idempotencia por `X-GitHub-Delivery` (`200`).
- Motor determinista `CommitMatcherService` con normalización Unicode NFD, eliminación de prefijos Conventional Commits, stopwords ES/EN, fórmula exacta de score, fallback por `item_key`, reglas `LINKED` / `SUGGESTED`, respeto de WIP de `IN_REVIEW` y `@Version`.
- Confirmación en 1 clic (`POST /api/items/{id}/commits/{linkId}/confirm`).
- UI: botón `Ver código ↗` (en tarjeta, detalle y calendario), banner de confirmación de commits `SUGGESTED` y URL de webhook copiable en Ajustes.
- Documenta en el `README.md` raíz el uso de `smee.io` / `ngrok` para pruebas locales.
- Completa el seed demo con 1 commit `LINKED` y 1 commit `SUGGESTED`.
- Ejecuta `mvn test` en `backend/` (incluyendo CA-04, CA-05 y CA-06) y `npm run build` en `frontend/`.
```

---

## Prompt 4 (Opcional) — Auditoría QA Final

* **Modelo sugerido:** Medio
* **Adjuntar con `@`:**
  * `@specs/06-acceptance-tests.md`
  * `@specs/00-constitution.md`
  * `@specs/03-api-contract.md`

```text
Realiza una auditoría final del proyecto contra @specs/06-acceptance-tests.md y @specs/00-constitution.md.

Tareas:
1. Comprueba que CA-01 a CA-08 tienen tests automatizados reales y pasan.
2. Verifica que ningún endpoint exponga entidades JPA ni carezca de comprobación RBAC (`TeamAccessGuard`).
3. Verifica que no existan elementos fuera de alcance (chat en tiempo real, adjuntos pesados, `Ctrl+K`, imputación de horas).
4. Ejecuta `mvn test` en `backend/` y `npm run build` en `frontend/`.
5. Entrega un informe breve con hallazgos y correcciones aplicadas (si las hubo).
```
