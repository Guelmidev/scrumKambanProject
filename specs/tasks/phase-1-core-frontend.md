# Fase 1 — Frontend Core (Temas, App Switcher, Kanban y Lista Inline)

**Objetivo:** Construir la experiencia base limpia estilo Odoo con temas Claro/Oscuro, autenticación, navegación global, *App Switcher*, Tablero Kanban drag-and-drop, Vista Lista con edición *inline*, detalle de tarea y *toast* de Deshacer (*Undo*).

**Specs de referencia:** `03-api-contract.md`, `05-ui-ux-spec.md`.

## Tareas

- [ ] **Base visual y utilidades:**
  - [ ] Tokens Light/Dark exactos (`#FAFAFA`/`#FFFFFF`/`#E5E7EB` y `#0F0F11`/`#161619`/`#27272A`) + acento Odoo morado/berenjena en `src/index.css`.
  - [ ] Hook `useTheme`: respeta `prefers-color-scheme`, persiste en `localStorage` y sincroniza `User.themePreference` (`PATCH /api/users/me`).
  - [ ] `src/api/client.ts`: wrapper `fetch` con `credentials: 'include'`, parseo de `ApiError` (`code`, `message`, `actionHint`, `details`) y redirección a `/login` en `401`.
  - [ ] `src/types/` alineados con DTOs de `03-api-contract.md`.
  - [ ] Componente `UndoToast` (5 segundos con botón **Deshacer** y soporte de errores accionables con `actionHint`).
- [ ] **Autenticación:**
  - [ ] Pantalla **Login** y **Registro** sobrias + botón **Continuar con Google** (`/api/auth/oauth2/google`).
  - [ ] Ruta `/auth/callback` que refresca `GET /api/users/me` y redirige a `/`.
  - [ ] `AuthContext` + rutas protegidas.
- [ ] **Layout global y Home (`/`):**
  - [ ] Barra superior global: botón cuadrícula 9 puntos (`/`), selector equipo/proyecto, barra de búsqueda visible, campanita (placeholder para Fase 2), toggle sol/luna, menú de perfil (con edición de `githubUsername` y cerrar sesión).
  - [ ] **Home (`/`):** tira superior **"Mi Hoy"** (mis tareas en `IN_PROGRESS`, vencimientos de hoy, revisiones en `IN_REVIEW`) y cuadrícula **App Switcher** de 7 módulos con *badges* discretos y ocultación automática por `Project.methodology`.
  - [ ] Modal/flujo de creación de **Equipo** y **Proyecto** (selector `SCRUM`/`KANBAN`/`SIMPLE`, checkbox "Iniciar con plantilla básica", muestra inmediata del código de invitación con botón copiar).
- [ ] **Tablero Kanban y Vista Lista:**
  - [ ] Vista **Tablero** con columnas dinámicas según metodología y `simpleUseInReview`.
  - [ ] Contador y límite WIP visible en encabezado de columna + botón **`+`** de creación rápida pidiendo **solo el título**.
  - [ ] Drag-and-drop entre columnas (`@dnd-kit/core` o HTML5 DnD nativo limpio) llamando a `PATCH /api/items/{id}/transition`; rollback visual + mensaje `actionHint` si falla.
  - [ ] Tarjeta ligera: `item_key`, título, badge tipo, indicador bloqueo rojo suave, `storyPoints` (si aplica), responsable, progreso checklist.
  - [ ] Toggle **Tablero / Vista Lista** y filtros de 1 clic (`Mis tareas`, `Bloqueadas`, estado, búsqueda).
  - [ ] **Vista Lista** con edición *inline* haciendo clic directo en título, estado, responsable, puntos o prioridad.
- [ ] **Detalle de tarea (Drawer lateral):**
  - [ ] Edición completa de campos (`title`, `description`, `type`, `priority`, `storyPoints` Fibonacci, `keywords`, `assigneeId`, `isBlocked` + `blockReason`, fechas programadas).
  - [ ] Botones `Aprobar` / `Pedir cambios` si la tarea está en `IN_REVIEW`.
  - [ ] Sección **Checklist** (añadir, toggle completado).
  - [ ] Sección **Comentarios (*chatter*)** con timestamps en hora local.
  - [ ] Botón eliminar → soft delete + *toast* **Deshacer** 5s (`POST /api/items/{id}/restore`).
- [ ] **Tests ligeros (opcional recomendado):**
  - [ ] Verificar con Vitest que `ApiError` se parsea correctamente y que el helper de columnas/módulos oculta `Sprints` en `KANBAN` y `SIMPLE`.

## Verificación de salida

- [ ] `cd frontend && npm run build` termina limpio sin errores de TypeScript.
- [ ] Flujos de login, cambio Light/Dark, *App Switcher*, Kanban DnD, Lista *inline*, Drawer y Toast *Undo* revisados contra `03-api-contract.md`.
