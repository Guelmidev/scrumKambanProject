# 00 — Constitución del Proyecto y Principios Innegociables

Este documento define las reglas fundacionales del **Organizador de Proyectos Ágiles (Scrum / Kanban / Simple) — V1**. Cualquier decisión técnica o de diseño en fases posteriores debe cumplirlo sin excepciones.

## 1. Visión y filosofía de producto

* **Filosofía:** *Mínimo esfuerzo, máximo resultado.*
* Aplicación web modular inspirada en la claridad de **Odoo** y la sobriedad de herramientas profesionales modernas, orientada a equipos de desarrollo y proyectos personales que necesitan aplicar metodologías ágiles reales sin configuraciones interminables.
* **Cero fricción:**
  * Sin códigos de tarea obligatorios en los mensajes de commit (matching determinista por palabras clave).
  * Enlace directo al *diff* de GitHub (`Ver código ↗`).
  * Aparición automática de tareas y ceremonias en el calendario.
  * Métricas calculadas automáticamente desde `AuditLog`.
  * Interfaz 100% visual: sin atajos de teclado ni comandos que memorizar.

## 2. Stack técnico fijado (Monorepo)

| Aspecto | Decisión fija |
| --- | --- |
| **Estructura** | Monorepo: `backend/`, `frontend/`, `specs/` |
| **Backend** | Spring Boot 3+ (Java 21), **Maven**, Spring Security, OAuth2 Client, JPA/Hibernate |
| **Migraciones BD** | **Flyway** (`V1`, `V2`, `V3` alineados con las fases) |
| **Base de datos** | PostgreSQL (Docker) en dev/prod · H2 en memoria para tests (ver estrategia de compatibilidad en `01-architecture.md`) |
| **Frontend** | React + TypeScript + Vite + Tailwind CSS + Lucide Icons, gestor **`npm`** |
| **Integración externa** | GitHub Webhooks (`push`) con verificación HMAC-SHA256 (`X-Hub-Signature-256`) |

## 3. Alcance V1 (In Scope)

1. **Autenticación y cuentas:** Registro/login con email + contraseña (`BCrypt`, coste >= 10) y OAuth2 con Google (vinculación automática por email verificado).
2. **Multi-equipo (Workspaces) y RBAC:** Roles por equipo (`OWNER`, `PO`, `SM`, `DEV`) con aislamiento estricto por `teamId`.
3. **Invitaciones flexibles:** Código corto reutilizable/revocable (principal) e invitación por correo electrónico (opcional).
4. **Motor multi-metodología:** `SCRUM`, `KANBAN`, `SIMPLE` que adapta módulos visibles, columnas, calendario y métricas.
5. **Gestión ágil real:** Backlog con estimación Fibonacci, Sprints (`PLANNED -> ACTIVE -> CLOSED`), límites WIP estrictos, control de transiciones, *carry-over*, retrospectiva y detección de *scope creep*.
6. **Vistas de trabajo:** Home tipo *App Switcher* de Odoo, Tablero Kanban (drag-and-drop), Vista Lista con edición *inline*, Detalle de tarea con checklist y comentarios tipo *chatter*, y Calendario automático tipo Google Calendar con reuniones recurrentes.
7. **Integración GitHub:** Webhook `push` validado por HMAC, idempotencia, motor determinista por palabras clave, paso automático a `IN_REVIEW` respetando WIP, confirmación en 1 clic para casos ambiguos y botón **`Ver código ↗`**.
8. **UX diaria:** Creación rápida visual (`+` solo pidiendo título), barra de búsqueda directa, filtros de 1 clic, campanita de notificaciones, *toast* de 5s con **Deshacer (*Undo*)**, importar/exportar JSON/CSV y **Modo Demo (*Seed*)**.

## 4. Fuera de alcance estricto (Out of Scope — V1)

Queda prohibido implementar cualquiera de estos elementos en V1:

* Chat en tiempo real o mensajería privada entre usuarios.
* Subida y almacenamiento de archivos adjuntos pesados.
* Aplicación móvil nativa (se cubre con diseño web *responsive*).
* Imputación de horas, presupuestos o facturación.
* Paletas de comandos (`Ctrl + K`) o atajos de teclado obligatorios.
* Envío de correos transaccionales complejos más allá del flujo básico de invitación (en V1 la invitación por email se gestiona en BD y en la campanita de notificaciones).

## 5. Principios de ingeniería y calidad

1. **Backend es la fuente de verdad:** Todas las reglas RBAC, transiciones de estado, límites WIP, validaciones de Sprint y cálculos de métricas se validan y ejecutan en el backend. El frontend nunca sustituye una validación de servidor.
2. **DTOs separados de entidades:** Ningún endpoint REST expone entidades JPA directamente. Usar DTOs (`record` en Java 21) para request y response.
3. **Aislamiento multi-equipo estricto:** Todo endpoint de negocio verifica que el usuario autenticado pertenece al `teamId` del recurso solicitado y posee el rol requerido.
4. **UTC estricto:** Backend y PostgreSQL persisten todas las marcas de tiempo en UTC (`Instant` / `TIMESTAMPTZ`). El frontend convierte a la zona horaria local del navegador únicamente al renderizar.
5. **Errores accionables uniformes:** Toda denegación de regla de negocio devuelve JSON con `{ code, message, actionHint, details }`.
6. **Concurrencia segura:** `backlog_items` usa `@Version` (*Optimistic Locking*) para evitar sobrescrituras silenciosas entre usuario y webhook GitHub (`409 Conflict` / `CONCURRENT_MODIFICATION`).
7. **Minimalismo en dependencias:** No añadir librerías pesadas si la funcionalidad se resuelve limpiamente con el stack fijado o paquetes pequeños bien mantenidos.
8. **Seguridad por defecto:** JWT en cookie `HttpOnly`, `SameSite=Lax` (`Secure` en prod), CORS restringido a `FRONTEND_URL` con `allowCredentials = true`, secretos exclusivamente por variables de entorno (`.env`).

## 6. Definition of Done (DoD) por fase

Una fase solo se considera terminada cuando:

* Todas las tareas de su archivo `specs/tasks/phase-*.md` están completadas.
* Backend compila y pasa tests sin errores (`mvn test`).
* Frontend compila sin errores de TypeScript ni Vite (`npm run build` y `npm test` cuando aplique).
* Las migraciones Flyway de la fase se ejecutan limpiamente desde cero.
* Los criterios de aceptación (`CA-*`) asignados a la fase están cubiertos por tests automatizados verdes.
* No se ha introducido código ni dependencias fuera de alcance.
