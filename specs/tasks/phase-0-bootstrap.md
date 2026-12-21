# Fase 0 — Bootstrap del Monorepo

**Objetivo:** Dejar la estructura base del monorepo compilando y con infraestructura lista para empezar Fase 1 sin fricción.

**Specs de referencia:** `00-constitution.md`, `01-architecture.md`.

## Tareas

- [ ] **Infraestructura raíz:**
  - [ ] Crear `docker-compose.yml` con PostgreSQL 16 (`postgres:16-alpine`), puerto `5432:5432`, volumen persistente, `healthcheck` con `pg_isready` y credenciales desde `.env`.
  - [ ] Crear `.env.example` con `DB_URL`, `DB_USER`, `DB_PASS`, `JWT_SECRET`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `FRONTEND_URL`, `COOKIE_SECURE`.
  - [ ] Crear `.gitignore` raíz cubriendo `target/`, `node_modules/`, `dist/`, `.env`, archivos de IDE.
- [ ] **Backend (`backend/` — Spring Boot 3+, Java 21, Maven):**
  - [ ] Crear `pom.xml` con: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-oauth2-client`, `spring-boot-starter-validation`, `flyway-core`, `flyway-database-postgresql`, driver `postgresql`, `jjwt` (o Nimbus JOSE para HS256), `h2` (scope `test`), `spring-boot-starter-test`, `spring-security-test`.
  - [ ] Configurar `AgileOrganizerApplication.java` fijando `TimeZone.setDefault(UTC)`.
  - [ ] Crear `application.yml`, `application-dev.yml`, `application-demo.yml` y `application-test.yml` (H2 en `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`, `ddl-auto: create-drop`, `flyway.enabled: false`).
  - [ ] Crear estructura de paquetes base (`config`, `security`, `exception`, etc.) y `GlobalExceptionHandler` + `BusinessException` + `ErrorResponse` (`code`, `message`, `actionHint`, `details`).
  - [ ] Crear `HealthCheck` o smoke test `@SpringBootTest` que levante el contexto bajo perfil `test`.
- [ ] **Frontend (`frontend/` — Vite + React + TypeScript + Tailwind CSS + Lucide Icons, `npm`):**
  - [ ] Inicializar proyecto Vite React TS con `npm`.
  - [ ] Instalar `tailwindcss`, `lucide-react`, `react-router-dom`.
  - [ ] Configurar proxy de Vite `/api` -> `http://localhost:8080` en `vite.config.ts`.
  - [ ] Configurar tokens CSS base Light/Dark en `src/index.css` según `05-ui-ux-spec.md`.
  - [ ] Crear `App.tsx` mínimo verificando carga limpia.

## Verificación de salida

- [ ] `cd backend && mvn test` termina en verde.
- [ ] `cd frontend && npm run build` termina sin errores ni warnings de TypeScript.
- [ ] `docker-compose.yml` y `.env.example` presentes y válidos.
