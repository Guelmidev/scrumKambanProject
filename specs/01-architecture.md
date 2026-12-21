# 01 — Arquitectura Técnica y Estructura del Monorepo

## 1. Estructura de carpetas del monorepo

```text
agile-organizer-sdd/
├── README.md
├── docker-compose.yml
├── .env.example
├── specs/
│   ├── 00-constitution.md
│   ├── 01-architecture.md
│   ├── 02-data-model.md
│   ├── 03-api-contract.md
│   ├── 04-domain-rules.md
│   ├── 05-ui-ux-spec.md
│   ├── 06-acceptance-tests.md
│   ├── tasks/
│   └── prompts/
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/agileorganizer/
│       │   │   ├── AgileOrganizerApplication.java
│       │   │   ├── config/          # CORS, Jackson UTC, OpenAPI opcional, DemoSeedRunner
│       │   │   ├── security/        # JwtService, JwtAuthFilter, OAuth2SuccessHandler, SecurityConfig, TeamAccessGuard
│       │   │   ├── exception/       # BusinessException, GlobalExceptionHandler, ErrorResponse
│       │   │   ├── auth/            # controller, service, dto
│       │   │   ├── user/            # entity, repository, controller, service, dto
│       │   │   ├── team/            # entity (Team, TeamMember, TeamInvitation), repo, service, controller, dto
│       │   │   ├── project/         # entity, repo, service, controller, dto, export/import
│       │   │   ├── item/            # entity (BacklogItem, ChecklistItem, TaskComment), repo, service, controller, dto
│       │   │   ├── sprint/          # entity (Sprint, RetrospectiveNote), repo, service, controller, dto
│       │   │   ├── calendar/        # entity (CalendarEvent), repo, service, controller, dto
│       │   │   ├── metrics/         # service, controller, dto (Burndown, Velocity, ScopeCreep, Flow)
│       │   │   ├── audit/           # entity (AuditLog), repo, service
│       │   │   ├── notification/    # entity (Notification), repo, service, controller, dto
│       │   │   └── github/          # entity (GitHubCommitLink), repo, webhook controller, hmac, matcher service, dto
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── application-dev.yml
│       │       ├── application-demo.yml
│       │       └── db/migration/    # Flyway: V1__..., V2__..., V3__...
│       └── test/
│           ├── java/com/agileorganizer/...
│           └── resources/
│               └── application-test.yml
└── frontend/
    ├── package.json
    ├── vite.config.ts
    ├── tsconfig.json
    ├── tailwind.config.js (o CSS v4 @theme)
    └── src/
        ├── main.tsx
        ├── App.tsx
        ├── index.css                # Tokens CSS Light/Dark
        ├── api/                     # client.ts (fetch/axios con credentials: 'include'), error parser
        ├── types/                   # Tipos TS alineados con 03-api-contract.md
        ├── hooks/                   # useAuth, useTheme, useToast, useProjectContext
        ├── components/              # TopBar, ThemeToggle, UndoToast, Badge, Modal, Drawer, EmptyState
        └── features/
            ├── auth/                # Login, Register, OAuthCallback
            ├── home/                # AppSwitcher, MiHoyStrip
            ├── board/               # KanbanBoard, KanbanColumn, TaskCard
            ├── list/                # InlineListView
            ├── item-detail/         # ItemDrawer, ChecklistSection, ChatterSection, GitHubLinksSection
            ├── backlog/             # BacklogView, EstimateSelector
            ├── sprints/             # SprintsView, StartSprintModal, CloseSprintModal, RetroBoard
            ├── calendar/            # CalendarView (Month/Week/Day), EventModal, RecurrenceControls
            ├── metrics/             # ScrumMetricsView, FlowMetricsView
            ├── team/                # TeamView, MembersTable, InvitationsPanel
            ├── settings/            # ProjectSettingsView, GitHubSettingsCard, ImportExportCard
            └── notifications/       # NotificationBell, NotificationDropdown
```

## 2. Arquitectura por capas

### 2.1 Backend (Spring Boot 3+ / Java 21 / Maven)

Se organiza **por módulo de dominio** (paquetes verticales), separando dentro de cada módulo:

* **`controller`:** Solo HTTP, validación de entrada (`@Valid`), extracción de usuario autenticado y delegación al servicio. Cero lógica de negocio.
* **`service`:** Reglas de negocio, `@Transactional`, comprobación RBAC (`TeamAccessGuard`), registro de `AuditLog` y creación de `Notification`.
* **`entity` / `repository`:** Mapeo JPA y consultas Spring Data JPA.
* **`dto`:** Java `record` para requests y responses.
* **`exception`:** `BusinessException` con `(HttpStatus status, String code, String message, String actionHint, Map<String, Object> details)` capturada por `GlobalExceptionHandler`.

### 2.2 Frontend (React + TypeScript + Vite + Tailwind CSS + Lucide Icons)

* **Cliente HTTP único (`src/api/client.ts`):**
  * Base URL por `import.meta.env.VITE_API_URL` (o proxy de Vite `/api` -> `http://localhost:8080`).
  * **Siempre** envía `credentials: 'include'` para transportar la cookie JWT `HttpOnly`.
  * Parsea respuestas de error uniformes `{ code, message, actionHint, details }` en un objeto `ApiError` tipado para que cualquier vista muestre motivo y sugerencia.
* **Estado y caché:** React Context para `auth`, `team/project` activo, `theme` y `toast/undo`. Estado de servidor con hooks ligeros (o `@tanstack/react-query` si se desea cachear/invalidar limpiamente sin boilerplate).
* **Ruteo:** `react-router-dom` con rutas protegidas y redirección a `/login` en `401`.

## 3. Seguridad, autenticación y CORS

### 3.1 JWT en cookie `HttpOnly`

* Emisión al hacer `POST /api/auth/register`, `POST /api/auth/login` y tras callback de Google OAuth2.
* Atributos de cookie:
  * Nombre sugerido: `ao_session`
  * `HttpOnly = true`
  * `SameSite = Lax`
  * `Path = /`
  * `Secure = true` en producción (`false` en local HTTP controlado por `COOKIE_SECURE=false`).
* Algoritmo: `HS256` con clave `JWT_SECRET` (mínimo 256 bits / 32+ bytes en Base64 o UTF-8).
* `JwtAuthFilter` lee la cookie `ao_session` (y opcionalmente no acepta tokens en `localStorage` para prevenir XSS).
* Logout (`POST /api/auth/logout` o equivalente): limpia la cookie con `maxAge = 0`.
* Endpoint `POST /api/webhooks/github/{projectId}` es **público en Spring Security**, pero exige validación estricta de firma HMAC-SHA256 (`X-Hub-Signature-256`).

### 3.2 Google OAuth2

1. Frontend navega a `${API_BASE}/api/auth/oauth2/google` (o el endpoint de autorización configurado en Spring Security mapeado allí).
2. Spring Boot completa el intercambio OAuth2 con Google.
3. En `OAuth2SuccessHandler`:
   * Extrae `email` (verificado), `name` y `picture` (`avatarUrl`).
   * Si el email ya existe en `users`, vincula la sesión a esa cuenta (sin sobrescribir `password_hash` ni perder equipos).
   * Si no existe, crea el usuario con `auth_provider = GOOGLE`, `password_hash = null`, `theme_preference = SYSTEM`.
   * Emite la cookie `HttpOnly` `ao_session`.
   * Redirige a `${FRONTEND_URL}/auth/callback`.

### 3.3 CORS

* Configuración global de CORS en Spring Security:
  * `allowedOrigins`: `[FRONTEND_URL]` (ej. `http://localhost:5173`). **Nunca** `*` cuando `allowCredentials = true`.
  * `allowedMethods`: `GET, POST, PUT, PATCH, DELETE, OPTIONS`.
  * `allowedHeaders`: `*`.
  * `allowCredentials`: `true`.

## 4. Fechas, zonas horarias y concurrencia

### 4.1 UTC estricto

* En Java: configurar `TimeZone.setDefault(TimeZone.getTimeZone("UTC"))` y usar `java.time.Instant` para timestamps (`TIMESTAMPTZ`) y `java.time.LocalDate` para fechas de calendario puras (`DATE`: `start_date`, `end_date`, `recurrence_until`).
* Jackson: `spring.jackson.time-zone: UTC` y `write-dates-as-timestamps: false` (ISO-8601 con `Z`).
* PostgreSQL: columnas timestamp siempre `TIMESTAMPTZ`.
* React: parsea ISO-8601 UTC y renderiza usando la zona horaria local del navegador (`Intl.DateTimeFormat` o utilidades de fecha). Al enviar `scheduledStart`, `scheduledEnd`, `startAt`, `endAt`, envía siempre ISO-8601 UTC (`toISOString()`).

### 4.2 Control de concurrencia (*Optimistic Locking*)

* `backlog_items` incluye `version INT NOT NULL DEFAULT 0` anotado con `@Version`.
* Cuando un cliente llama a `PATCH /api/items/{id}` o `PATCH /api/items/{id}/transition`, acepta opcionalmente `version` en el DTO y valida coincidencia; además Hibernate verifica `@Version` en cada `UPDATE`.
* Si ocurre `ObjectOptimisticLockingFailureException` / `OptimisticLockException` (ej. edición simultánea de usuario y webhook de GitHub), `GlobalExceptionHandler` responde:
  * HTTP `409 Conflict`
  * `code: "CONCURRENT_MODIFICATION"`
  * `actionHint: "Otra actualización modificó esta tarea al mismo tiempo. Recarga la tarjeta e inténtalo de nuevo."`

## 5. Estrategia de compatibilidad PostgreSQL vs H2 (PITFALL CRÍTICO)

Dos características del esquema en `02-data-model.md` son específicas de PostgreSQL y **rompen** H2 en modo por defecto si no se planifican desde Fase 0:

1. **`backlog_items.keywords` (`TEXT[]`):**
   * En PostgreSQL es un array nativo `TEXT[]`.
   * H2 (modo PostgreSQL) no soporta exactamente igual el mapeo Hibernate de `TEXT[]` en todas las versiones ni DDL con `TEXT[]`.
2. **Índice único parcial `uq_one_active_sprint_per_project`:**
   * `CREATE UNIQUE INDEX uq_one_active_sprint_per_project ON sprints(project_id) WHERE status = 'ACTIVE';`
   * H2 **no soporta** índices únicos parciales con cláusula `WHERE`.

### Estrategia obligatoria para evitar bloqueos en `mvn test`

* **Producción / Desarrollo (PostgreSQL):**
  * Flyway ejecuta `classpath:db/migration` (`V1`, `V2`, `V3`) con DDL nativo de PostgreSQL completo, incluyendo `TEXT[]` y el índice único parcial `WHERE status = 'ACTIVE'`.
* **Tests (H2 en memoria, perfil `test`):**
  * Configurar `spring.jpa.hibernate.ddl-auto: create-drop` y `spring.flyway.enabled: false` en `application-test.yml`, con URL `jdbc:h2:mem:testdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH`.
  * En la entidad `BacklogItem`, mapear `keywords` con un `@Converter(autoApply = false)` (`StringListConverter`) que funcione en H2 **o** usar `@JdbcTypeCode(SqlTypes.ARRAY)` solo si se verifica compatibilidad real con la versión exacta de Hibernate + H2 del `pom.xml`. **Opción más segura y portable:** almacenar `keywords` en la entidad usando `@Column(name = "keywords", columnDefinition = "text[]")` junto con Testcontainers **si Docker está disponible**, O bien mapear en Hibernate con `columnDefinition = "VARCHAR(1000)"` (sin `TEXT[]`) solo en test mediante un archivo de mapeo / tipo custom `StringArrayOrCsvType`.
  * **Decisión recomendada por defecto para Fase 0/1:** en `application-test.yml`, usar H2 + `ddl-auto: create-drop` + `spring.flyway.enabled: false` y verificar explícitamente en Fase 1 que `keywords` (`List<String>`) guarda y lee correctamente tanto en H2 como en PostgreSQL (ej. usando Hibernate 6 `List<String>` con `@JdbcTypeCode(SqlTypes.ARRAY)` sobre PostgreSQL y comprobando en `mvn test` en Fase 0/1; si H2 falla con `SqlTypes.ARRAY`, usar un `AttributeConverter<List<String>, String>` serializando JSON en columna `TEXT` en lugar de `TEXT[]`, **documentándolo** como ajuste menor de portabilidad).
  * La invariante "máximo un sprint `ACTIVE` por proyecto" se protege **siempre** doblemente: en BD PostgreSQL (índice único parcial en `V2`) y en `SprintService` (validación transaccional que devuelve `409 Conflict` / `ACTIVE_SPRINT_EXISTS` tanto en PostgreSQL como en H2).

## 6. Infraestructura local y variables de entorno

### 6.1 `docker-compose.yml`

* Levanta PostgreSQL 16 (`postgres:16-alpine`) con:
  * Puerto `5432:5432`
  * Volumen persistente para datos
  * `healthcheck` con `pg_isready`
  * Credenciales leídas desde `.env` (`DB_USER`, `DB_PASS`, nombre de BD `agile_organizer`).

### 6.2 `.env.example`

Variables mínimas obligatorias documentadas:

```dotenv
DB_URL=jdbc:postgresql://localhost:5432/agile_organizer
DB_USER=postgres
DB_PASS=postgres
JWT_SECRET=change-me-to-a-secure-random-base64-secret-at-least-32-bytes
GOOGLE_CLIENT_ID=your-google-client-id.apps.googleusercontent.com
GOOGLE_CLIENT_SECRET=your-google-client-secret
FRONTEND_URL=http://localhost:5173
COOKIE_SECURE=false
```

### 6.3 Pruebas locales de Webhook GitHub

Documentar en el `README.md` raíz del proyecto (al completar Fase 3) el uso de **`smee.io`** o **`ngrok`** para redirigir eventos `push` reales de GitHub hacia:

```text
http://localhost:8080/api/webhooks/github/{projectId}
```
