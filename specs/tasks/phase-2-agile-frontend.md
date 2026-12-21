# Fase 2 — Frontend Ágil (Backlog, Sprints, Calendario, Métricas y Equipo)

**Objetivo:** Completar todos los módulos funcionales de planificación, calendario tipo Google Calendar, métricas visuales, gestión de equipo, ajustes con export/import y campanita de notificaciones.

**Specs de referencia:** `03-api-contract.md`, `05-ui-ux-spec.md`.

## Tareas

- [ ] **Módulo Backlog (`/projects/:id/backlog`):**
  - [ ] Lista priorizada de items en `BACKLOG` / sprints `PLANNED`.
  - [ ] Selector rápido de estimación Fibonacci (`1, 2, 3, 5, 8, 13`), asignación a sprint y creación rápida (`+`).
- [ ] **Módulo Sprints y Retrospectiva (`/projects/:id/sprints` — visible solo en `SCRUM`):**
  - [ ] Listado de sprints `PLANNED`, `ACTIVE` y `CLOSED` con progreso en puntos.
  - [ ] Crear sprint, **Iniciar sprint** (muestra `actionHint` claro ante `422`/`409`), **Cerrar sprint** con modal obligatorio de *carry-over* (`Backlog` o siguiente sprint `PLANNED`).
  - [ ] Tablero de **Retrospectiva** de 3 columnas (`WENT_WELL`, `TO_IMPROVE`, `ACTION_ITEM`).
- [ ] **Calendario automático (`/projects/:id/calendar`):**
  - [ ] Vistas **Mes**, **Semana** y **Día** con indicador de hora actual y navegación `Hoy / < / >`.
  - [ ] Filtros de 1 clic: **Mis tareas** / **Todo el equipo** y **Tareas** / **Reuniones** / **Hitos**.
  - [ ] Colores semánticos automáticos (`STORY` azul, `TASK` pizarra, `BUG` ámbar, bloqueada rojo suave, reuniones morado Odoo, `DONE` atenuada/tachada).
  - [ ] Conversión correcta de timestamps UTC del API a zona horaria local del navegador.
  - [ ] Modal para crear/editar/eliminar evento con recurrencia (`NONE`, `DAILY`, `WEEKDAYS`, `WEEKLY`, `recurrenceUntil`).
  - [ ] Clic en bloque abre detalle rápido (con botones de aprobación si está en `IN_REVIEW`).
  - [ ] Drag / resize de bloques llamando a `PATCH /api/events/{id}` o `PATCH /api/items/{id}`.
- [ ] **Módulo Métricas (`/projects/:id/metrics`):**
  - [ ] Instalar librería ligera de gráficas (ej. `recharts`).
  - [ ] `SCRUM`: gráfica **Burndown** (ideal vs real), tarjeta **Velocidad media** + histórico, badge **Scope Creep %**.
  - [ ] `KANBAN`: tarjetas **Lead Time**, **Cycle Time** y gráfica de barras **Throughput**.
  - [ ] `SIMPLE`: resumen básico de tareas completadas y progreso.
- [ ] **Módulo Equipo (`/projects/:id/team`):**
  - [ ] Tabla de miembros con cambio de rol, transferencia `OWNER` y expulsión/salida (mostrando `actionHint` si `OWNER_TRANSFER_REQUIRED`).
  - [ ] Panel de invitaciones por **código** (generar, copiar, regenerar, revocar) y por **email**.
- [ ] **Integraciones y Ajustes (`/projects/:id/settings`):**
  - [ ] Edición de metodología, límites WIP, `simpleUseInReview`, `approvalMode`, `autoMoveToReviewOnPush`, `githubRepoUrl`, `githubWebhookSecret`.
  - [ ] Botones **Exportar JSON / CSV** e **Importar**.
- [ ] **Notificaciones y Login Demo:**
  - [ ] Campanita en la barra superior con contador de no leídas, dropdown y marcado como leída (`PATCH /api/notifications/{id}/read`), incluyendo aceptación rápida de invitaciones `EMAIL`.
  - [ ] Tarjeta discreta de credenciales demo en pantalla de Login (solo en entorno demo/dev o visible con toggle discreto).
  - [ ] Actualizar *badges* dinámicos en **App Switcher** y tira **"Mi Hoy"** en Home.

## Verificación de salida

- [ ] `cd frontend && npm run build` termina limpio sin errores de TypeScript.
- [ ] Navegación entre los 7 módulos funciona ocultando **Sprints** fuera de `SCRUM`.
