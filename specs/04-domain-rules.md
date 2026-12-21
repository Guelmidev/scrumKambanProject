# 04 — Reglas de Dominio, Máquinas de Estado, Algoritmos y Fórmulas

## 1. Motor multi-metodología (`Project.methodology`)

Todos los proyectos comparten el mismo motor de tareas y estados, aplicando reglas distintas según `methodology`:

| Aspecto | `SCRUM` (Por defecto) | `KANBAN` | `SIMPLE` |
| --- | --- | --- | --- |
| **Módulo Sprints** | Activo (`PLANNED -> ACTIVE -> CLOSED`) | Oculto | Oculto |
| **Columnas del Tablero** | `TODO`, `IN_PROGRESS`, `IN_REVIEW`, `DONE` | `TODO`, `IN_PROGRESS`, `IN_REVIEW`, `DONE` | `TODO`, `IN_PROGRESS`, `DONE` (`IN_REVIEW` opcional vía `simpleUseInReview`) |
| **Estimación Fibonacci** | Obligatoria para iniciar sprint (`1,2,3,5,8,13`) | Opcional | Desactivada |
| **Límites WIP** | Activos (`IN_PROGRESS`, `IN_REVIEW`) | Activos y configurables | Desactivados |
| **Calendario automático** | Tareas + Hitos + Ceremonias (`Planning`, `Daily`, `Review`, `Retro`) | Tareas + Reuniones manuales | Tareas + Reuniones manuales |
| **Métricas** | Burndown, Velocidad media, Scope Creep | Lead Time, Cycle Time, Throughput | Conteo básico de completadas |
| **GitHub por palabras clave** | Activo | Activo | Activo |

### Plantilla básica al crear proyecto (`useBasicTemplate = true`)

* Deja las columnas listas según la metodología.
* Si `methodology == SCRUM`: crea un primer sprint borrador (`PLANNED`) y una reunión **Daily** recurrente (`WEEKDAYS`, 10:00).
* Si no existe un código de invitación activo en el equipo, genera uno automáticamente y lo devuelve en la respuesta para copiar y compartir de inmediato.

## 2. Ciclo de vida de equipos, invitaciones y salida de miembros

* **Invitación por código (`CODE`):** Código alfanumérico corto (ej. `PRJ-4X9K`), con soporte para `expiresAt`, `maxUses`, `usedCount`, regeneración y revocación inmediata (`REVOKED`).
* **Invitación por email (`EMAIL`):** Crea un registro pendiente y una notificación `INVITATION` visible en la campanita del destinatario (si ya existe) o se resuelve automáticamente al registrarse con ese email.
* **Invariante de salida del `OWNER`:** Un `OWNER` **no puede** abandonar el equipo si hay otros miembros; debe transferir primero el rol `OWNER` (`409 Conflict` / `OWNER_TRANSFER_REQUIRED`).
* **Salida o expulsión de miembro:**
  * Todas sus tareas activas (`status != DONE`) pasan automáticamente a `assignee_id = null`.
  * Sus registros en `audit_logs`, `task_comments` y `github_commit_links` permanecen intactos.

## 3. Máquinas de estado e invariantes de negocio

### 3.1 Ciclo de vida de Sprint (`SCRUM`)

* **`PLANNED -> ACTIVE`:**
  * Validaciones:
    1. No existe otro sprint `ACTIVE` en el proyecto (`409 Conflict` / `ACTIVE_SPRINT_EXISTS`).
    2. `goal` no vacío (`422 Unprocessable Entity` / `SPRINT_INVALID_START`).
    3. `endDate > startDate` (`422`).
    4. Al menos 1 item asignado al sprint (excluyendo `deleted_at IS NOT NULL`) (`422`).
    5. Todos los items del sprint tienen `storyPoints` válido en `{1, 2, 3, 5, 8, 13}` (`422`).
  * Efectos:
    * Congela `initialCommittedPoints = SUM(storyPoints)` de los items del sprint.
    * Marca `startedAt = Instant.now()` y `status = ACTIVE`.
    * Registra evento en `audit_logs`.
    * Genera automáticamente en `calendar_events` las ceremonias del sprint: `PLANNING`, `DAILY` (recurrente `WEEKDAYS`), `REVIEW` y `RETRO`.
* **`ACTIVE -> CLOSED`:**
  * Requiere especificar destino de *carry-over* para todo item con `status != DONE`:
    * `BACKLOG`: pone `sprint_id = null` y `status = BACKLOG`.
    * `SPRINT`: exige `nextSprintId` perteneciente al mismo proyecto y en estado `PLANNED`; mueve esos items a ese sprint (y si estaban en `TODO`/`IN_PROGRESS`/`IN_REVIEW`, pueden mantenerse o normalizarse a `TODO` sin perder trazabilidad en `audit_logs`).
  * Marca `closedAt = Instant.now()` y `status = CLOSED`.
  * **Inmutabilidad:** Un sprint `CLOSED` no puede reabrirse (`409 Conflict` / `SPRINT_CLOSED_IMMUTABLE`).

### 3.2 Transiciones de `BacklogItem`

* **Flujo estándar (`SCRUM` / `KANBAN`):**
  * `BACKLOG -> TODO`
  * `TODO -> IN_PROGRESS` (valida límite `wipInProgressLimit`; si `startedAt == null`, fija `startedAt = Instant.now()`)
  * `IN_PROGRESS -> IN_REVIEW` (valida límite `wipReviewLimit`; crea notificación `REVIEW_REQUESTED` a revisores)
  * `IN_PROGRESS -> TODO`
  * `IN_REVIEW -> DONE` (valida rol según `Project.approvalMode`: `PO_SM` o `PEER_REVIEW` con `userId != item.assigneeId`; fija `completedAt = Instant.now()`)
  * `IN_REVIEW -> IN_PROGRESS` (petición de cambios; crea notificación `CHANGES_REQUESTED` al asignado)
  * `DONE -> IN_PROGRESS` (solo `OWNER`/`PO`/`SM`; limpia `completedAt = null` y registra en `audit_logs`)
  * **Prohibido:** `TODO -> DONE` o `IN_PROGRESS -> DONE` sin pasar por `IN_REVIEW` (`400 Bad Request` / `INVALID_TRANSITION`).
* **Flujo `SIMPLE`:**
  * Permite `TODO <-> IN_PROGRESS <-> DONE` directamente.
  * Si `project.simpleUseInReview == true`, también habilita `IN_REVIEW` en el flujo.
  * En `SIMPLE` no se aplican límites WIP.
* **Conteo de WIP:** Cuenta únicamente tareas del mismo proyecto (y del sprint `ACTIVE` si es `SCRUM`) con `deleted_at IS NULL` en la columna destino.
* **Trazabilidad:** Todo cambio de `status`, `storyPoints`, `sprintId` o `assigneeId` escribe una fila en `audit_logs`.

## 4. Motor determinista de integración con GitHub

### 4.1 Seguridad e idempotencia

1. **Verificación HMAC-SHA256:**
   * Calcular `sha256=<hex>` sobre el **body crudo (raw bytes)** usando `project.githubWebhookSecret`.
   * Comparar en tiempo constante (`MessageDigest.isEqual`) con el header `X-Hub-Signature-256`.
   * Si falta el secreto, falta el header o no coincide → `401 Unauthorized` (`INVALID_WEBHOOK_SIGNATURE`).
2. **Idempotencia:**
   * Comprobar `X-GitHub-Delivery` en `github_commit_links.delivery_id`.
   * Si ya existe → `200 OK` sin duplicar enlaces, transiciones ni historial.

### 4.2 Resolución de autor (cero fricción)

1. Buscar `User` perteneciente al equipo del proyecto por `LOWER(github_username) == LOWER(pusher.username || commit.author.username)`.
2. Si no hay coincidencia, *fallback* automático por `LOWER(user.email) == LOWER(commit.author.email)`.
3. Si el autor no pertenece al equipo → ignorar el evento devolviendo `200 OK`.

### 4.3 Algoritmo de *matching* por palabras clave

1. **Fallback explícito opcional:**
   * Si el mensaje contiene una clave de tarea exacta (`item_key`, ej. `PRJ-12`), se asigna directamente con `score = 1.0`.
   * Si esa tarea está en `DONE`, se guarda como referencia histórica (`LINKED`) sin reabrirla.
2. **Acotación de candidatos:**
   * Seleccionar únicamente tareas del proyecto (no eliminadas) con `assignee_id == author.id` y `status IN ('TODO', 'IN_PROGRESS', 'IN_REVIEW')`.
3. **Pipeline de normalización de texto $N(t)$:**
   * Pasar a minúsculas y eliminar tildes/diacríticos (normalización Unicode NFD + strip marcas combinadas).
   * Eliminar prefijos de *Conventional Commits*: `feat:`, `fix:`, `refactor:`, `chore:`, `docs:`, `test:`, `style:` con o sin ámbito `(...)` (ej. `fix(auth): `).
   * Tokenizar por caracteres alfanuméricos, descartar tokens de longitud `< 3` y eliminar *stopwords* en español e inglés (`el, la, los, las, de, del, para, con, por, en, un, una, the, and, for, with, from, this, that, into, sobre, desde, hasta...`).
4. **Cálculo de puntuación (`score`):**
   * Sea $C$ el conjunto de tokens normalizados del mensaje del commit, $T_i$ los tokens del título de la tarea y $K_i$ los tokens de `item.keywords`:
     $$
     \text{score}(C, i) = \frac{|C \cap T_i| + 2 \cdot |C \cap K_i|}{|T_i| + 2 \cdot |K_i|}
     $$
   * Si $|T_i| + 2 \cdot |K_i| = 0$, entonces $\text{score}(C, i) = 0$.
5. **Regla de decisión:**
   * Sea $i_1$ la tarea con mayor puntuación ($s_1$) e $i_2$ la segunda ($s_2$, o $0$ si no hay segunda).
   * **Confianza alta (`LINKED`):**
     * Condición: ($s_1 \ge 0.40$ **o** al menos 2 tokens clave coincidentes) **y** margen de desempate $s_1 - s_2 \ge 0.15$.
     * Si `project.autoMoveToReviewOnPush == true` y la tarea está en `TODO` o `IN_PROGRESS`: intentar mover a `IN_REVIEW`.
       * Si el límite WIP de `IN_REVIEW` está lleno: **enlazar el commit igualmente**, **no mover la tarjeta**, registrar aviso en `audit_logs` y en `notifications`.
     * Si ya está en `IN_REVIEW`: añadir commit al historial y actualizar el enlace principal **`Ver código ↗`** al último diff.
   * **Ambigüedad o confianza media (`SUGGESTED`):**
     * Condición: $0.20 \le s_1 < 0.40$ **o** empate ($s_1 - s_2 < 0.15$, con $s_1 \ge 0.20$).
     * No mueve ninguna tarea; crea `GitHubCommitLink` con `status = SUGGESTED` para confirmación en **1 clic** desde la tarjeta.
   * **Sin coincidencia suficiente ($s_1 < 0.20$):** ignorar el commit (`200 OK`).
6. **Enlace directo al código:**
   * Si el push tiene 1 commit: guardar `commit.url`.
   * Si tiene varios commits: guardar también `payload.compare` en `compare_url` para abrir el *diff* combinado desde **`Ver código ↗`**.

### 4.4 Confirmación en 1 clic (`POST /api/items/{id}/commits/{linkId}/confirm`)

* Cambia `status` de `SUGGESTED` a `LINKED`.
* Si `autoMoveToReviewOnPush == true` y la tarea está en `TODO` o `IN_PROGRESS`, intenta pasar a `IN_REVIEW` respetando WIP (si WIP está lleno, mantiene el enlace como `LINKED` y devuelve aviso claro).

## 5. Calendario automático (estilo Google Calendar)

* **`GET /api/projects/{id}/calendar?from=...&to=...`:**
  * Devuelve la unión de:
    1. `calendar_events` expandiendo recurrencias (`NONE`, `DAILY`, `WEEKDAYS`, `WEEKLY`) dentro de `[from, to]` respetando `recurrence_until`.
    2. `backlog_items` visibles (excluyendo `deleted_at IS NOT NULL`):
       * Si el item tiene `scheduledStart` / `scheduledEnd`, se proyecta en esas fechas.
       * Si no tiene fechas propias pero pertenece al sprint `ACTIVE`, hereda el rango del sprint (`startDate`..`endDate`) como evento de "todo el día".
* **Cálculo en UTC:** La expansión de `WEEKDAYS` / `DAILY` / `WEEKLY` se realiza preservando la hora UTC original del evento base; el frontend la presenta en la zona horaria local del navegador.

## 6. Métricas y fórmulas matemáticas

### 6.1 Métricas de Scrum (`GET /api/sprints/{id}/metrics`)

* **Velocidad del sprint ($V_s$):**
  $$
  V_s = \sum_{i \in \text{DONE}(s)} \text{storyPoints}_i
  $$
* **Velocidad media histórica ($\bar{V}$):** Promedio de los últimos $N = 3$ sprints `CLOSED` (o menos si hay `< 3`):
  $$
  \bar{V} = \frac{1}{N} \sum_{k=1}^{N} V_k
  $$
* **Burndown ideal (día $d \in [0, D]$):**
  $$
  B_{\text{ideal}}(d) = P_0 \cdot \left(1 - \frac{d}{D}\right)
  $$
  donde $P_0$ = `initialCommittedPoints` y $D$ = duración total en días del sprint (`ChronoUnit.DAYS.between(startDate, endDate)`).
* **Burndown real (día $d$):** Reconstruido desde `audit_logs` al cierre de cada día $d$ (UTC):
  $$
  B_{\text{real}}(d) = P_{\text{total}}(d) - P_{\text{done}}(d)
  $$
* **Ratio de *Scope Creep* ($SC\%$):**
  $$
  SC\% = \left(\frac{P_{\text{added}} + \Delta P_{\text{estimates}}}{P_0}\right) \times 100
  $$
  *(Si $P_0 = 0$, devolver `0.0` para evitar división por cero.)*

### 6.2 Métricas de Kanban (`GET /api/projects/{id}/flow-metrics`)

* **Lead Time:** promedio de `completedAt - createdAt` (en horas/días) de tareas `DONE`.
* **Cycle Time:** promedio de `completedAt - startedAt` (en horas/días) de tareas `DONE` con `startedAt != null`.
* **Throughput:** número de tareas pasadas a `DONE` agrupadas por semana ISO.

## 7. Modo Demo (*Seed* automático en perfiles `dev` / `demo`)

Un `CommandLineRunner` **idempotente** (verifica si ya existe el equipo/usuarios demo antes de insertar) crea:

* **1 equipo de demostración** con **3 usuarios**:
  * `OWNER`/`PO` (ej. `owner@demo.local` / `demo1234`)
  * `SM` (ej. `sm@demo.local` / `demo1234`)
  * `DEV` (ej. `dev@demo.local` / `demo1234`, con `github_username` configurado)
  * Credenciales visibles en la pantalla de Login en modo demo.
* **1 proyecto `SCRUM`** con:
  * **1 sprint `CLOSED`** previo (para velocidad media e histórico reales).
  * **1 sprint `ACTIVE`** a mitad de su duración, con registros en `audit_logs` diarios simulados para dibujar un **Burndown Chart** realista.
  * Tareas distribuidas en todas las columnas (`BACKLOG`, `TODO`, `IN_PROGRESS`, `IN_REVIEW`, `DONE`), incluyendo:
    * 1 tarea bloqueada (`isBlocked = true`) con `blockReason`.
    * 1 tarea en `IN_REVIEW` con un `GitHubCommitLink` (`LINKED`, enlace **`Ver código ↗`**).
    * 1 commit `SUGGESTED` pendiente de confirmación en 1 clic.
    * 1 checklist a medias.
  * Eventos en el calendario incluyendo una **Daily** recurrente (`WEEKDAYS` a las 10:00).
