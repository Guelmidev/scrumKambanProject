# Roadmap V2 — Ideas y Próximas Mejoras

> **Punto de partida:** Tras completar las fases V1 (`V1–V3`) y las ampliaciones actuales hasta `V7` (Scrum/Kanban/Simple, webhook GitHub `push`, adjuntos + Markdown, SSE en tiempo real, chat multicanal/DMs con no leídos y *typing*, `@menciones`, dependencias entre tareas, timeline de actividad y publicación de resumen de sprint).

Este documento recoge las mejoras propuestas organizadas por bloque, con prioridad orientativa (*Impacto / Esfuerzo*) y notas técnicas breves para decidir qué abordar primero.

---

## 1. Funcionalidades de producto con más impacto

- [ ] **GitHub Pull Requests (`pull_request` + `pull_request_review`)** — *Impacto: Alto · Esfuerzo: Medio*
  - Ampliar el webhook `POST /api/webhooks/github/{projectId}` (actualmente centrado en `push`) para procesar eventos `pull_request` y `pull_request_review`.
  - Vincular PRs a tareas reutilizando la lógica determinista de `CommitMatcherService` (y fallback por `item_key` en título/rama).
  - Mostrar estado del PR (`Open`, `Draft`, `Changes Requested`, `Merged`) en tarjetas Kanban, detalle de tarea y calendario, y notificar/transicionar a `IN_REVIEW` o `DONE` según configuración del proyecto.

- [ ] **Épicas + vista Roadmap / Timeline visual** — *Impacto: Alto · Esfuerzo: Medio-Alto*
  - Añadir entidad/agrupación de **Épica** para organizar tareas e historias de usuario en objetivos de mayor nivel.
  - Aprovechar los sprints, fechas programadas (`scheduledStart` / `scheduledEnd`) y dependencias (`V7`) para renderizar una línea de tiempo horizontal con barras, progreso por épica y flechas de dependencia.

- [x] **Generador de *Daily Standup* en 1 clic hacia el Chat** — *Impacto: Alto · Esfuerzo: Bajo*
  - Implementado: `GET /api/projects/{projectId}/daily-standup?scope=me|team` (`DailyStandupService`), modal editable con métricas (*Ayer / Hoy / Bloqueos*), copia Markdown y publicación en 1 clic en `#{proyecto}` desde `HomePage` (*Mi Hoy*).

- [ ] **Vista "Mi Trabajo" multi-proyecto** — *Impacto: Medio-Alto · Esfuerzo: Bajo-Medio*
  - Crear una vista unificada que agrupe todas tus tareas asignadas, revisiones pendientes (`IN_REVIEW`), bloqueos y `@menciones` a través de **todos** tus equipos y proyectos.
  - Útil para no tener que cambiar constantemente de proyecto en el selector superior.

- [ ] **Feed `.ics` (iCal) del calendario** — *Impacto: Medio · Esfuerzo: Bajo-Medio*
  - Exponer un endpoint suscribible (protegido por token revocable por usuario/proyecto) que devuelva las *Dailies*, ceremonias, hitos de sprint y tareas programadas en formato iCalendar (RFC 5545).
  - Permite sincronizarlo directamente en Google Calendar, Outlook o Apple Calendar.

---

## 2. Mejoras de flujo diario

- [ ] **Búsqueda global unificada** — *Impacto: Medio-Alto · Esfuerzo: Medio*
  - Ampliar la barra de búsqueda superior para consultar a la vez tareas (`item_key`, título, descripción), comentarios, mensajes de chat y proyectos accesibles para el usuario.
  - Agrupar resultados por tipo con navegación directa al elemento encontrado.

- [ ] **Plantillas de tareas y checklists (Definition of Done)** — *Impacto: Medio · Esfuerzo: Bajo*
  - Permitir crear tareas desde plantillas predefinidas (ej. *Feature*, *Bug*, *Release*) que precarguen tipo, prioridad, etiquetas y una checklist base de *DoD*.
  - Opción de gestionar plantillas personalizadas por proyecto en Ajustes.

- [ ] **Centro de notificaciones mejorado** — *Impacto: Medio · Esfuerzo: Bajo*
  - [x] Acción atómica **"Marcar todas como leídas"** (`PATCH /api/notifications/read-all`) en la campanita de notificaciones.
  - [ ] Añadir preferencias por usuario para silenciar tipos concretos de notificación o activar notificaciones/sonido del navegador.

---

## 3. Producción y robustez

- [x] **Stack completo en Docker + Maven Wrapper** — *Impacto: Alto · Esfuerzo: Bajo-Medio*
  - Implementado: `backend/Dockerfile`, `frontend/Dockerfile`, `frontend/nginx.conf` (proxy `/api` con SSE sin buffering), `docker-compose.yml` completo (`postgres` + `backend` + `frontend`) y Maven Wrapper (`backend/mvnw`, `backend/mvnw.cmd`).

- [ ] **Tests de Frontend (Vitest) + E2E (Playwright)** — *Impacto: Alto · Esfuerzo: Medio*
  - El backend cuenta con 12 suites de test, pero `frontend/package.json` aún no dispone de runner de pruebas.
  - Añadir **Vitest + React Testing Library** para utilidades críticas (parser de errores, fechas UTC/local, reglas de metodología y componentes clave).
  - Añadir un conjunto mínimo de tests **E2E con Playwright** (login demo, mover tarea en Kanban, confirmar commit sugerido, chat en tiempo real).

- [x] **CI con GitHub Actions** — *Impacto: Alto · Esfuerzo: Bajo*
  - Implementado: `.github/workflows/ci.yml` con `./mvnw test`, verificación de migraciones Flyway `V1..V7` sobre `postgres:16-alpine` y `npm run build`.

---

## 4. Higiene y rendimiento rápido

- [x] **Code splitting en el frontend (`React.lazy`)** — *Impacto: Medio · Esfuerzo: Bajo*
  - Implementado: carga bajo demanda con `React.lazy` + `Suspense` en `frontend/src/App.tsx` para todas las vistas de módulo.

- [ ] **Limpieza y sincronización de documentación** — *Impacto: Bajo-Medio · Esfuerzo: Bajo*
  - [x] Eliminado `frontend/src/pages/ModulePlaceholderPage.tsx` (código muerto).
  - [ ] Actualizar `specs/00-constitution.md`..`05-ui-ux-spec.md` (o crear un anexo V2) para reflejar fielmente las migraciones y módulos `V4–V7` ya implementados.

---

## Orden recomendado si buscas máximo retorno rápido

1. **Docker completo + `mvnw` + GitHub Actions CI** (asegura despliegue reproducible y migraciones en Postgres real).
2. **Code splitting (`React.lazy`) + limpieza** (ganancia inmediata de rendimiento y mantenibilidad).
3. **Generador de *Daily Standup* + "Marcar todas como leídas"** (muy alto valor de UX con poco código).
4. **GitHub Pull Requests (`pull_request` / `pull_request_review`)** (cierra el ciclo completo de automatización con GitHub).
5. **Tests frontend (Vitest) + E2E (Playwright)** y **Épicas / Roadmap**.
