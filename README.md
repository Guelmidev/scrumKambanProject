# Organizador de Proyectos Ágiles — V1 (Documentación SDD)

> **Filosofía del producto:** *Mínimo esfuerzo, máximo resultado.*
> Eliminar toda la fricción burocrática de la gestión de proyectos: cero códigos obligatorios en commits, enlace directo al *diff* de GitHub, aparición automática de tareas y ceremonias en el calendario, métricas calculadas solas y una interfaz 100% visual (sin atajos de teclado ni comandos que memorizar).

Este repositorio contiene la documentación **SDD (Spec-Driven Development)** completa y modular para construir el proyecto en fases independientes usando conversaciones limpias en Antigravity, minimizando contexto y coste de tokens.

---

## Cómo iniciar el proyecto

### Inicio rápido (1 comando en Windows PowerShell)

Desde la raíz del proyecto, ejecuta:

```powershell
.\start.ps1
```

El script se encarga automáticamente de:
1. Comprobar/iniciar **Docker Desktop**.
2. Levantar **PostgreSQL 16** (`docker compose up -d`) y esperar a que esté `healthy`.
3. Arrancar el **Backend** (Spring Boot con perfiles `dev,demo`, migraciones Flyway y datos demo) en una ventana nueva.
4. Arrancar el **Frontend** (Vite, instalando `node_modules` si falta) en otra ventana nueva.
5. Esperar a `/api/health` y abrir **`http://localhost:5173`** en el navegador.

> **Credenciales demo** (contraseña para todas: `demo1234`):
> - **OWNER / PO:** `owner@demo.local`
> - **SM:** `sm@demo.local`
> - **DEV:** `dev@demo.local` (GitHub: `lucia-dev`)
> - Código de invitación al equipo demo: `DEMO-2026`

### Inicio manual

1. **Base de datos:** `docker compose up -d`
2. **Backend:** `cd backend` y `mvn spring-boot:run "-Dspring-boot.run.profiles=dev,demo"`
3. **Frontend:** `cd frontend`, `npm install` (la primera vez) y `npm run dev`

---

## Recomendación de Workspace

Al comenzar a implementar, abre la carpeta **`C:\Users\halad\Downloads\agile-organizer-sdd`** como **workspace activo** en Antigravity (o tu editor). El código se generará en `backend/` y `frontend/` junto a `specs/`.

---

## Mapa de archivos SDD

| Archivo | Propósito |
| --- | --- |
| [`specs/00-constitution.md`](specs/00-constitution.md) | Principios innegociables, stack fijado, alcance / fuera de alcance y Definition of Done (DoD). |
| [`specs/01-architecture.md`](specs/01-architecture.md) | Estructura del monorepo, capas backend/frontend, seguridad JWT/OAuth2, UTC, `@Version`, Docker y estrategia PostgreSQL vs H2. |
| [`specs/02-data-model.md`](specs/02-data-model.md) | Esquema relacional exacto de las 14 tablas PostgreSQL, restricciones, índices y plan de migraciones Flyway (`V1`, `V2`, `V3`). |
| [`specs/03-api-contract.md`](specs/03-api-contract.md) | Contrato REST completo (31 endpoints), matriz RBAC (`OWNER`/`PO`/`SM`/`DEV`), `approvalMode` y catálogo de errores accionables. |
| [`specs/04-domain-rules.md`](specs/04-domain-rules.md) | Motor multi-metodología, máquinas de estado (Sprint / BacklogItem), motor GitHub determinista, calendario, fórmulas de métricas y Modo Demo. |
| [`specs/05-ui-ux-spec.md`](specs/05-ui-ux-spec.md) | Principios visuales estilo Odoo, paleta Light/Dark, *App Switcher*, Kanban DnD, Vista Lista *inline*, Calendario Google-like y Toast *Undo*. |
| [`specs/06-acceptance-tests.md`](specs/06-acceptance-tests.md) | Criterios de aceptación `CA-01` a `CA-08` (Given-When-Then) mapeados a tests automatizados concretos. |
| [`specs/tasks/phase-0-bootstrap.md`](specs/tasks/phase-0-bootstrap.md) | Checklist atómico para inicializar el monorepo (`docker-compose.yml`, `.env.example`, Spring Boot + Maven, Vite + React + npm). |
| [`specs/tasks/phase-1-core-backend.md`](specs/tasks/phase-1-core-backend.md) | Checklist backend Fase 1: `V1`, Auth, OAuth2, Equipos, Invitaciones, Proyectos, BacklogItems, WIP, Checklist y Chatter. |
| [`specs/tasks/phase-1-core-frontend.md`](specs/tasks/phase-1-core-frontend.md) | Checklist frontend Fase 1: Temas Light/Dark, Auth, *App Switcher*, Kanban DnD, Vista Lista *inline*, Detalle y Toast *Undo*. |
| [`specs/tasks/phase-2-agile-backend.md`](specs/tasks/phase-2-agile-backend.md) | Checklist backend Fase 2: `V2`, Sprints, Retro, `AuditLog`, Calendario recurrente UTC, Métricas, Notificaciones, Export/Import y Modo Demo. |
| [`specs/tasks/phase-2-agile-frontend.md`](specs/tasks/phase-2-agile-frontend.md) | Checklist frontend Fase 2: Backlog, Sprints/Retro, Calendario Mes/Semana/Día, Métricas, Equipo, Ajustes, Notificaciones y Login Demo. |
| [`specs/tasks/phase-3-github.md`](specs/tasks/phase-3-github.md) | Checklist Fase 3 (Backend + Frontend): `V3`, Webhook HMAC, idempotencia, *matching* por palabras clave, `Ver código ↗` y confirmación en 1 clic. |
| [`specs/prompts/agy-handoff-prompts.md`](specs/prompts/agy-handoff-prompts.md) | Guía de ahorro de tokens + prompts exactos listos para copiar y pegar en nuevas conversaciones de Antigravity. |

---

## Flujo de ejecución recomendado (bajo coste y alta precisión)

No cargues todos los archivos `.md` en una misma conversación. Abre **una conversación nueva por fase** y adjunta únicamente los archivos que se indican abajo:

| Orden | Conversación | Archivos a adjuntar con `@` |
| --- | --- | --- |
| 0 | **Fase 0 — Bootstrap** | `00-constitution.md`, `01-architecture.md`, `tasks/phase-0-bootstrap.md` |
| 1 | **Fase 1 — Backend Core** | `01-architecture.md`, `02-data-model.md`, `03-api-contract.md`, `tasks/phase-1-core-backend.md` |
| 2 | **Fase 1 — Frontend Core** | `03-api-contract.md`, `05-ui-ux-spec.md`, `tasks/phase-1-core-frontend.md` |
| 3 | **Fase 2 — Backend Ágil** | `02-data-model.md`, `03-api-contract.md`, `04-domain-rules.md`, `tasks/phase-2-agile-backend.md` |
| 4 | **Fase 2 — Frontend Ágil** | `03-api-contract.md`, `05-ui-ux-spec.md`, `tasks/phase-2-agile-frontend.md` |
| 5 | **Fase 3 — Integración GitHub** | `02-data-model.md`, `03-api-contract.md`, `04-domain-rules.md`, `05-ui-ux-spec.md`, `tasks/phase-3-github.md` |
| 6 | **QA Final (opcional)** | `06-acceptance-tests.md`, `03-api-contract.md`, `04-domain-rules.md` |

Los prompts exactos para copiar y pegar están en [`specs/prompts/agy-handoff-prompts.md`](specs/prompts/agy-handoff-prompts.md).

---

## Arranque con Docker (Stack completo)

El proyecto incluye `Dockerfile` multi-stage para `backend/` y `frontend/` (Nginx con soporte para SSE y proxy `/api`) junto a PostgreSQL 16 en [`docker-compose.yml`](docker-compose.yml).

```bash
# Solo PostgreSQL (desarrollo local / .\start.ps1)
docker compose up -d

# Stack completo en contenedores (postgres + backend + frontend)
docker compose --profile full up --build
```

Servicios disponibles:
- **Frontend:** `http://localhost:3000` (configurable con `FRONTEND_PORT`)
- **Backend API:** `http://localhost:8080` (`/api/health`)
- **PostgreSQL 16:** `localhost:5432`

> Por defecto el backend arranca con `SPRING_PROFILES_ACTIVE=demo` ejecutando las migraciones Flyway `V1..V7` y el seed de demostración. En producción define `JWT_SECRET`, `DB_PASS`, `FRONTEND_URL` y `COOKIE_SECURE=true` mediante variables de entorno.

---

## Pruebas locales del Webhook de GitHub (`smee.io` / `ngrok`)

El endpoint público del webhook es:

```text
POST http://localhost:8080/api/webhooks/github/{projectId}
```

### Opción A — `smee.io` (recomendado por GitHub)

1. Crea un canal en [https://smee.io](https://smee.io) y copia la URL del canal (ej. `https://smee.io/tu-canal`).
2. Reenvía los eventos a tu backend local:
   ```bash
   npx smee-client -u https://smee.io/tu-canal -t http://localhost:8080/api/webhooks/github/{projectId}
   ```
3. En tu repositorio de GitHub → **Settings → Webhooks → Add webhook**:
   - **Payload URL:** `https://smee.io/tu-canal`
   - **Content type:** `application/json`
   - **Secret:** el mismo valor guardado en *Integraciones y Ajustes* del proyecto (en modo demo: `demo-webhook-secret`).
   - **Which events:** *Just the push event*.

### Opción B — `ngrok`

1. Expón el puerto `8080` del backend:
   ```bash
   ngrok http 8080
   ```
2. Copia la URL HTTPS pública generada por `ngrok` (ej. `https://abc123.ngrok-free.app`).
3. En **Settings → Webhooks → Add webhook** configura:
   - **Payload URL:** `https://abc123.ngrok-free.app/api/webhooks/github/{projectId}`
   - **Content type:** `application/json`
   - **Secret:** el mismo secreto HMAC-SHA256 configurado en *Integraciones y Ajustes*.
   - **Which events:** *Just the push event*.

### Headers requeridos por el backend

- `X-Hub-Signature-256`: firma `sha256=<hex>` calculada sobre el **body crudo** con HMAC-SHA256 (devuelve `401 INVALID_WEBHOOK_SIGNATURE` si falta o no coincide).
- `X-GitHub-Delivery`: UUID de entrega usado para garantizar idempotencia (un reenvío devuelve `200 OK` sin efectos secundarios).
- `X-GitHub-Event`: `push` (o `ping`).
