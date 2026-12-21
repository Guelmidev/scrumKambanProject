# 05 — Especificación de Diseño, Temas y UX

## 1. Principios de diseño (*Fácil de ver, bonito y serio*)

* **Claridad visual:** Espaciado generoso, jerarquía tipográfica limpia (*Inter* o *Geist*) y tarjetas ligeras que muestran únicamente título, estado, responsable, puntos y badges estrictamente necesarios.
* **Sobriedad estructural:** Bordes finos de `1px` en lugar de sombras pesadas, radios de borde consistentes (`rounded-lg` / `rounded-md`) e iconos lineales monocromáticos (*Lucide Icons*).
* **Uso semántico del color:** Base casi monocromática con un único color de acento discreto (**morado/berenjena apagado estilo Odoo**, ej. `#714B67` en Light / `#9B6F8E` en Dark) para acciones primarias y estados activos. El color en tarjetas y calendario solo comunica estado, tipo o bloqueo.
* **100% visual (cero comandos):** Sin `Ctrl+K` ni atajos de teclado obligatorios.

## 2. Dos temas principales (`Light` / `Dark`)

| Token | Tema Claro (`LIGHT`) | Tema Oscuro (`DARK`) |
| --- | --- | --- |
| Fondo app | `#FAFAFA` | `#0F0F11` |
| Superficie / tarjetas | `#FFFFFF` | `#161619` |
| Bordes (`1px`) | `#E5E7EB` | `#27272A` |
| Texto principal | Grafito oscuro (`#18181B`) | Blanco suave (`#F4F4F5`) |
| Texto secundario | `#52525B` | `#A1A1AA` |
| Acento primario (Odoo) | `#714B67` (hover `#5E3E56`) | `#9B6F8E` (hover `#B084A3`) |

* **Selector sobrio:** Botón lineal de **sol / luna** en la esquina derecha de la barra superior (1 clic, sin animaciones estridentes).
* **Persistencia:** Respeta `prefers-color-scheme` en el primer acceso; al cambiar, persiste en `localStorage` y en `User.themePreference` vía `PATCH /api/users/me`.

## 3. Navegación y pantalla inicial (`App Switcher` estilo Odoo)

### 3.1 Barra superior global

Siempre visible en vistas autenticadas:
1. Botón de **cuadrícula (9 puntos)** para volver al Home (`/`) desde cualquier vista.
2. **Selector de equipo / proyecto**.
3. **Barra de búsqueda** directa y visible.
4. **Campanita de notificaciones** (con contador discreto de no leídas).
5. Botón **sol / luna** (tema).
6. **Menú de perfil** (nombre, `githubUsername`, enlace a salir / cerrar sesión).

### 3.2 Home (`/`)

* **Tira superior "Mi Hoy":** Resumen compacto con:
  * Tus tareas en `IN_PROGRESS`.
  * Vencimientos de hoy.
  * Revisiones pendientes (`IN_REVIEW`).
* **Cuadrícula de módulos (`App Switcher`):** Iconos limpios con *badges* dinámicos discretos (ej. `2 en revisión`, `Daily 10:00`):
  1. **Tablero** (Sprint activo / Kanban)
  2. **Calendario** (Vista tipo Google Calendar)
  3. **Backlog** (Lista priorizada y estimación)
  4. **Sprints** (Planificación, cierres y *carry-over*)
  5. **Métricas** (*Burndown*, velocidad, *scope creep* / flujo)
  6. **Equipo** (Miembros, roles e invitaciones)
  7. **Integraciones y Ajustes** (GitHub, WIP, metodología, exportar/importar)
* Los módulos incompatibles con `Project.methodology` se ocultan automáticamente (ej. **Sprints** se oculta en `KANBAN` y `SIMPLE`).

## 4. Especificación de vistas y flujos clave

### 4.1 Login y Registro

* Formulario limpio centrado con email + contraseña.
* Botón de **Continuar con Google** (OAuth2).
* En perfil demo/dev, tarjeta discreta con las credenciales de prueba (`OWNER`/`PO`, `SM`, `DEV`) con relleno en 1 clic opcional.

### 4.2 Creación de Equipo y Proyecto

* Selector visual de metodología (`SCRUM`, `KANBAN`, `SIMPLE`).
* Checkbox **"Iniciar con plantilla básica"** marcado por defecto.
* Al terminar, muestra inmediatamente el **código de invitación del equipo** (ej. `PRJ-4X9K`) con botón de copiar en 1 clic.

### 4.3 Tablero Kanban

* Columnas según metodología y `simpleUseInReview`.
* Encabezado de columna con contador y **límite WIP** visible (ej. `2 / 3`), y botón **`+`** para creación rápida pidiendo **solo el título**.
* Drag-and-drop entre columnas llamando a `PATCH /api/items/{id}/transition`.
  * Si el backend rechaza (ej. `WIP_LIMIT_EXCEEDED` o `INVALID_TRANSITION`), la tarjeta vuelve a su columna original y se muestra el `message` + `actionHint` accionable.
* **Tarjeta ligera:** `item_key`, título, badge tipo (`STORY`/`BUG`/`TASK`), indicador bloqueo (borde/badge rojo suave si `isBlocked`), `storyPoints` (si aplica), avatar/inicial responsable, indicador checklist (`2/5`), botón directo **`Ver código ↗`** (si tiene commit `LINKED`) y badge discreto si tiene commit `SUGGESTED`.
* Botón/toggle para alternar entre **Tablero** y **Vista Lista**.

### 4.4 Vista Lista con edición *inline*

* Tabla limpia con filtros de 1 clic (`Mis tareas`, `Bloqueadas`, por estado, búsqueda).
* Clic directo en una celda (título, estado, responsable, puntos, prioridad) permite editar y guardar *inline* (`PATCH`).

### 4.5 Detalle de tarea (Drawer / Panel lateral)

* Edición de título, descripción, tipo, prioridad, estimación Fibonacci (`1, 2, 3, 5, 8, 13`), responsable, `keywords` (tags), fechas programadas y bloqueo (`isBlocked` + motivo).
* Acciones directas de revisión (`Aprobar` / `Pedir cambios`) si está en `IN_REVIEW`.
* **Checklist:** añadir, marcar/desmarcar ítems.
* **Comentarios tipo *chatter*:** cronología limpia con autor y fecha local.
* **Sección GitHub:**
  * Lista de commits `LINKED` con botón **`Ver código ↗`** (abre `compareUrl` o `commitUrl` en nueva pestaña).
  * Banner para commits `SUGGESTED` con botón **"Confirmar enlace"** (1 clic -> `POST /api/items/{id}/commits/{linkId}/confirm`).
* Botón de eliminar con *toast* **Deshacer (*Undo*)**.

### 4.6 Toast de Deshacer (*Undo*)

* Al eliminar una tarea (`DELETE /api/items/{id}`) o moverla de columna, aparece un *toast* discreto durante **5 segundos** con el botón **Deshacer**.
  * Deshacer eliminación → `POST /api/items/{id}/restore`.
  * Deshacer movimiento → revierte con `PATCH /api/items/{id}/transition` al estado previo.

### 4.7 Calendario automático (estilo Google Calendar)

* Vistas: **Mes**, **Semana** y **Día**.
* Indicador de hora actual, navegación `Hoy / < / >`.
* Filtros de 1 clic: **Mis tareas** / **Todo el equipo**, **Tareas** / **Reuniones** / **Hitos**.
* **Código de colores automático:**
  * `STORY`: azul sobrio
  * `TASK`: gris / pizarra
  * `BUG`: ámbar / naranja suave
  * **Bloqueada:** borde / fondo rojo suave
  * **Reuniones / Ceremonias:** morado acento Odoo
  * **`DONE`:** atenuada y con título tachado
* Clic en un bloque abre el detalle rápido (con **`Ver código ↗`** y botones de aprobación si está en `IN_REVIEW`).
* Arrastrar o redimensionar actualiza fechas al instante (`PATCH /api/events/{id}` o `PATCH /api/items/{id}`).

### 4.8 Sprints y Retrospectiva (`SCRUM`)

* Lista de sprints `PLANNED`, `ACTIVE` y `CLOSED`.
* Acciones: crear sprint, asignar tareas desde backlog, **Iniciar sprint** (muestra `actionHint` si falla `422`), **Cerrar sprint** con modal obligatorio de *carry-over* (`Backlog` o siguiente sprint `PLANNED`).
* Tablero de retrospectiva de 3 columnas: `WENT_WELL`, `TO_IMPROVE`, `ACTION_ITEM`.

### 4.9 Métricas

* En `SCRUM`: gráfica de **Burndown** (línea ideal vs real), tarjeta de **Velocidad media** (y últimos sprints), y badge de **Scope Creep %**.
* En `KANBAN`: tarjetas de **Lead Time**, **Cycle Time** y gráfica de barras de **Throughput** semanal.
* En `SIMPLE`: conteo básico de completadas y progreso simple.

### 4.10 Equipo e Integraciones/Ajustes

* **Equipo:** tabla de miembros con cambio de rol, transferencia de `OWNER`, expulsión/salida; panel de invitaciones por **código** (copiar, regenerar, revocar) y por **email**.
* **Ajustes:** metodología, límites WIP, `simpleUseInReview`, `approvalMode` (`PO_SM` / `PEER_REVIEW`), `autoMoveToReviewOnPush`, URL repo GitHub, secreto de webhook (input password/copia) y **Exportar JSON/CSV / Importar**.
