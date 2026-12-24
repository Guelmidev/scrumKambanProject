# 07 — Brainstorming y Estudio de Impacto V2

> **Filosofía:** *Mínimo esfuerzo, máximo resultado.*
> Interfaz 100% visual (estilo Odoo), cero fricción burocrática, automatización determinista antes que configuración compleja y máxima reutilización de la arquitectura ya construida.

---

## 1. Punto de partida (qué ya existe en el repositorio)

Para evitar proponer funcionalidades duplicadas, estas capacidades **ya están implementadas** en el código actual:

- **Workspaces multi-equipo y multi-proyecto** con RBAC (`OWNER`, `PO`, `SM`, `DEV`) e invitaciones flexibles.
- **Motor multi-metodología** (`SCRUM`, `KANBAN`, `SIMPLE`) con límites WIP, `approvalMode` y control de transiciones.
- **Gestión ágil completa:** Backlog, estimación Fibonacci, Sprints (`PLANNED → ACTIVE → CLOSED`), *carry-over*, retrospectiva y detección de *scope creep*.
- **Dependencias entre tareas** (`blockedBy` / `blocks`, prevención de ciclos), **checklist**, **comentarios**, **adjuntos multimedia** con vista previa/lightbox y **timeline de actividad** (`AuditLog`).
- **Chat multicanal en tiempo real** (canal del proyecto, canales públicos/privados y DMs) con **SSE**, menciones `@usuario`, indicadores de *typing* y contador de no leídos.
- **Daily Standup** (`me` / `team`), **resumen de sprint**, **notificaciones**, **calendario recurrente** UTC, **métricas** automáticas e **importar/exportar** JSON/CSV.
- **Integración GitHub (push)** con validación HMAC-SHA256, idempotencia, matching por palabras clave, *dry-run*, confirmación en 1 clic y enlace `Ver código ↗`.

---

## 2. Rúbrica del Estudio de Impacto (0–10)

Cada propuesta se puntúa en tres ejes:

| Criterio | Escala | Significado |
| --- | --- | --- |
| **Importancia** | `0–10` | Valor estratégico y capacidad de cerrar un hueco real en el flujo ágil del producto. |
| **Utilidad** | `0–10` | Frecuencia de uso diario y cantidad de fricción/trabajo manual que elimina. |
| **Impacto Global** | `0–10` | Media aritmética: `(Importancia + Utilidad) / 2`. |
| **Esfuerzo** | `S / M / L` | **S:** 1–2 días · **M:** 3–5 días · **L:** 1–2 semanas. |

---

## 3. Ranking General de Features (ordenado por Impacto Global)

| # | Feature | Categoría | Importancia | Utilidad | Impacto (0–10) | Esfuerzo |
| --- | --- | --- | :---: | :---: | :---: | :---: |
| 1 | **GitHub PRs, Checks CI y Auto-Done en Merge** | Integración | 10 | 9 | **9.5** | M |
| 2 | **Automatizaciones Visuales "Si pasa X → haz Y"** | Automatización | 9 | 9 | **9.0** | M |
| 3 | **Vista "Mi Trabajo" (Inbox unificado cross-proyecto)** | Productividad | 9 | 9 | **9.0** | S |
| 4 | **Épicas / Iniciativas + Roadmap Visual (Timeline)** | Planificación | 9 | 8 | **8.5** | L |
| 5 | **Health Check del Sprint & Aging WIP (Cuellos de botella)** | Métricas / Agile | 8 | 8 | **8.0** | S |
| 6 | **Búsqueda Global Unificada y Filtros Guardados** | UX / Navegación | 8 | 8 | **8.0** | M |
| 7 | **Tareas Recurrentes y Plantillas de Proyecto** | Productividad | 8 | 8 | **8.0** | M |
| 8 | **Planning Poker en Tiempo Real (SSE) + Checklist → Tarea** | Colaboración | 7 | 8 | **7.5** | M |
| 9 | **Asistente IA Opcional (Checklist, Release Notes y Retro)** | IA / Valor añadido | 8 | 7 | **7.5** | M |
| 10 | **Feed de Calendario iCal (`.ics`) Suscribible** | Integración | 7 | 7 | **7.0** | S |
| 11 | **Portal Público de Roadmap (Solo lectura para stakeholders)** | Visibilidad | 7 | 7 | **7.0** | M |
| 12 | **PWA Instalable + Notificaciones Web Push** | Experiencia / Móvil | 6 | 7 | **6.5** | M |

---

## 4. Brainstorming Detallado

### 1. GitHub PRs, Checks CI y Auto-Done en Merge — **9.5 / 10** (`Imp: 10 · Util: 9 · Esfuerzo: M`)
* **Qué problema resuelve:** Actualmente el webhook solo escucha `push` (paso a `IN_REVIEW`). El ciclo real de un equipo termina cuando se abre la Pull Request, pasan los checks de CI y se hace *merge* a `main`. Hoy ese cierre sigue siendo manual.
* **Cómo funcionaría:**
  * El mismo endpoint de webhook acepta `pull_request` y `check_suite` / `workflow_run`.
  * En la tarjeta Kanban y el detalle se muestra una insignia visual compacta: `PR #42 abierta`, `CI verde/rojo`, y botón directo `Ver PR ↗`.
  * Al hacer *merge* a la rama principal (y respetando `approvalMode`), la tarea puede pasar automáticamente a `DONE` (o sugerir cierre en 1 clic si `approvalMode=PO_SM`) y publicar un aviso en el canal de chat del proyecto.
  * Si el CI falla, la tarjeta muestra una alerta discreta para que el equipo no apruebe un cambio roto.
* **Por qué esta puntuación:** Completa de extremo a extremo el gran diferenciador del proyecto (*cero burocracia con GitHub*) con un salto enorme de valor percibido y uso diario.
* **Notas técnicas:** Reutiliza `GitHubHmacVerifier`, `CommitMatcherService` y la idempotencia por `X-GitHub-Delivery`. Una nueva tabla ligera `github_pull_requests` (o columnas opcionales + `event_type`) y nuevos handlers en `GitHubWebhookService`.

---

### 2. Automatizaciones Visuales "Si pasa X → haz Y" — **9.0 / 10** (`Imp: 9 · Util: 9 · Esfuerzo: M`)
* **Qué problema resuelve:** Cada equipo repite micro-acciones todos los días (asignar al SM al entrar en `IN_REVIEW`, avisar en chat si se marca un bloqueo, limpiar fecha o etiquetar al reabrir un ítem).
* **Cómo funcionaría:**
  * Constructor visual sin código dentro de *Ajustes → Automatizaciones* con 3 desplegables: **Cuando** `[evento]` · **Si** `[condición opcional]` · **Entonces** `[acción]`.
  * **Eventos iniciales:** tarea movida a estado, tarea bloqueada/desbloqueada, dependencia resuelta, checklist 100% completada, tarea asignada, PR mergeada.
  * **Acciones iniciales:** mover estado (respetando WIP y permisos), asignar usuario/rol, añadir keyword, publicar mensaje en canal de chat del proyecto, enviar notificación.
  * Plantillas de 1 clic listas para activar (ej. *"Cuando todas las subtareas estén completas → sugerir pasar a IN_REVIEW"*, *"Cuando se desbloqueen todas las dependencias → notificar al asignado"*).
* **Por qué esta puntuación:** Multiplica la filosofía *"mínimo esfuerzo, máximo resultado"* permitiendo adaptar la app al flujo real de cualquier equipo sin tocar código.
* **Notas técnicas:** Tabla `project_automation_rules` (`project_id`, `enabled`, `trigger_type`, `conditions_json`, `action_type`, `action_config_json`, `created_by`). Un `AutomationEngine` desacoplado ejecutado con eventos de dominio internos (`ApplicationEventPublisher`), con límite de profundidad anti-bucle (máx. 1 salto en cadena).

---

### 3. Vista "Mi Trabajo" (Inbox unificado cross-proyecto) — **9.0 / 10** (`Imp: 9 · Util: 9 · Esfuerzo: S`)
* **Qué problema resuelve:** Cuando un usuario participa en varios equipos o proyectos, hoy tiene que ir saltando de tablero en tablero para saber qué tiene asignado, qué bloqueos dependen de él y qué vence hoy.
* **Cómo funcionaría:**
  * Nueva entrada principal en el *App Switcher* / barra lateral: **Mi Trabajo**.
  * Agrupación visual en 4 secciones claras:
    1. **Vence hoy / Atrasadas**
    2. **En progreso** (con botón rápido de transición / abrir drawer)
    3. **Esperando mi revisión / bloqueadas por mí**
    4. **Menciones y notificaciones accionables recientes**
  * Filtros de 1 clic por equipo o proyecto, sin abandonar la pantalla.
* **Por qué esta puntuación:** Altísima utilidad diaria con esfuerzo muy bajo porque todos los datos ya existen en backend; transforma la app en el punto de entrada matutino del equipo.
* **Notas técnicas:** Un único endpoint `GET /api/users/me/work` que consulta ítems asignados no completados, ítems en `IN_REVIEW` (si el usuario es `PO`/`SM`/`OWNER`) y dependencias donde el usuario es dueño del bloqueador.

---

### 4. Épicas / Iniciativas + Roadmap Visual (Timeline) — **8.5 / 10** (`Imp: 9 · Util: 8 · Esfuerzo: L`)
* **Qué problema resuelve:** Scrum/Kanban gestiona bien el corto plazo (1–2 semanas), pero falta una capa superior para agrupar 10–30 tareas en objetivos grandes (*"Lanzamiento Billing V1"*, *"Rediseño Onboarding"*) y ver el progreso global en el tiempo.
* **Cómo funcionaría:**
  * Nuevo módulo visual **Roadmap** (opcional según proyecto, activable con 1 interruptor).
  * Barras horizontales por Épica en vista Trimestre/Mes con porcentaje de progreso **calculado automáticamente** (tareas `DONE / total` y puntos `DONE / total`).
  * Clic en una épica abre sus tareas asociadas y permite añadir existentes o crear nuevas con 1 clic.
  * Sin diagramas Gantt rígidos llenos de configuraciones: solo título, color, fechas opcionales y responsable.
* **Por qué esta puntuación:** Es el salto natural de una herramienta operativa de equipo a una herramienta de planificación estratégica de producto.
* **Notas técnicas:** Tabla `epics` (`id`, `project_id`, `title`, `description`, `color`, `status`, `start_date`, `target_date`, `owner_id`) + columna nullable `epic_id` en `backlog_items`. Endpoints REST bajo `/api/projects/{id}/epics`.

---

### 5. Health Check del Sprint & Aging WIP (Cuellos de botella) — **8.0 / 10** (`Imp: 8 · Util: 8 · Esfuerzo: S`)
* **Qué problema resuelve:** Los gráficos de burndown dicen *si* vas tarde, pero no *por qué* ni *qué tarjeta concreta* está frenando al equipo ahora mismo.
* **Cómo funcionaría:**
  * En la cabecera del tablero Kanban/Scrum y en *Métricas*, un indicador visual discreto de **Aging WIP**: cada tarjeta en `IN_PROGRESS` o `IN_REVIEW` que supere el umbral (ej. 3 días sin cambiar de estado) muestra un badge ámbar/rojo (`5d en revisión`).
  * Tarjeta resumen **"Salud del Sprint"** con semáforo (`Verde / Ámbar / Rojo`) y máximo 3 señales accionables en lenguaje humano:
    * *"2 tareas llevan >4 días sin movimiento en IN_REVIEW"*
    * *"1 bloqueador afecta a 3 tareas pendientes"*
    * *"Scope creep: +8 pts añadidos tras iniciar el sprint"*
  * Botón directo *"Publicar en chat"* reutilizando el resumen existente.
* **Por qué esta puntuación:** Esfuerzo muy bajo (ya existen `statusChangedAt`, `AuditLog` y `openBlockerCount`) y aporta inteligencia operativa real sin necesidad de IA ni configuración.
* **Notas técnicas:** Lógica pura en `MetricsService` + endpoint `GET /api/projects/{id}/health` y badges CSS ligeros en `KanbanCard.tsx`.

---

### 6. Búsqueda Global Unificada y Filtros Guardados — **8.0 / 10** (`Imp: 8 · Util: 8 · Esfuerzo: M`)
* **Qué problema resuelve:** A medida que crecen los proyectos, buscar una conversación antigua, una decisión en comentarios, una tarea archivada o un commit concreto obliga a navegar módulo por módulo.
* **Cómo funcionaría:**
  * Barra de búsqueda visual en la cabecera (100% utilizable con ratón, sin exigir atajos de teclado) que busca a la vez en **tareas**, **comentarios**, **mensajes de chat**, **commits** y **notas de retro** del usuario (respetando aislamiento por equipo y canales privados).
  * **Filtros guardados ("Vistas rápidas")** en Backlog/Tablero: chips de 1 clic como *"Bugs sin asignar"*, *"Solo bloqueadas"*, *"Alta prioridad Sprint actual"* que el usuario puede guardar y compartir con su equipo.
* **Por qué esta puntuación:** Ahorra tiempo constantemente en equipos con historial largo y mejora muchísimo la sensación de solidez del producto.
* **Notas técnicas:** Endpoint `GET /api/search?q=...&scope=...` (usando índices `pg_trgm` / `LOWER(LIKE)` en H2 para compatibilidad de tests) y tabla `saved_filters` (`project_id`, `user_id`, `name`, `is_shared`, `filter_json`).

---

### 7. Tareas Recurrentes y Plantillas de Proyecto — **8.0 / 10** (`Imp: 8 · Util: 8 · Esfuerzo: M`)
* **Qué problema resuelve:** Muchas tareas se repiten periódicamente (*"Revisión de dependencias semanal"*, *"Backup check mensual"*, *"Checklist de release"*) y crear proyectos similares desde cero obliga a rehacer estados, checklist, keywords y ceremonias.
* **Cómo funcionaría:**
  * **Tareas recurrentes:** Al crear/editar una tarea, un selector visual opcional de recurrencia (`Semanal`, `Mensual`, `Al iniciar sprint`). Al completarse o llegar la fecha, se genera automáticamente la siguiente instancia limpia con su checklist reiniciado.
  * **Plantillas de proyecto:** Guardar un proyecto actual como plantilla (sin datos sensibles ni historial) o elegir plantillas predefinidas: *SaaS Fullstack*, *API / Microservicio*, *Marketing / Contenido*, *Bug Triage*.
* **Por qué esta puntuación:** Elimina trabajo repetitivo puro y reduce el tiempo de arranque de un proyecto nuevo a menos de 10 segundos.
* **Notas técnicas:** Reutiliza `RecurrenceRule` para calcular la próxima instancia; tablas `item_templates` y `project_templates` (reutilizando parte de la lógica de serialización de `ProjectExportImportService`).

---

### 8. Planning Poker en Tiempo Real (SSE) + Checklist → Tarea — **7.5 / 10** (`Imp: 7 · Util: 8 · Esfuerzo: M`)
* **Qué problema resuelve:** Durante el refinamiento en Scrum, estimar en voz alta genera sesgo de anclaje (*el primero que habla condiciona al resto*). Además, cuando un ítem de checklist crece demasiado, hoy hay que copiar/pegar para convertirlo en una tarjeta independiente.
* **Cómo funcionaría:**
  * **Planning Poker visual:** Desde un Sprint `PLANNED` o el Backlog, el SM/PO abre una sesión con 1 clic. Los participantes ven la tarea y votan Fibonacci en secreto (`1, 2, 3, 5, 8, 13, ?`). Cuando el moderador pulsa *"Revelar"*, se muestran los votos, el consenso sugerido y el botón *"Aplicar estimación"*.
  * **Promover checklist a tarea:** En `TaskDetailDrawer`, cada línea de checklist tiene un icono pequeño *"Convertir en tarea"* que crea un `BacklogItem` heredando sprint/épica/proyecto y deja el vínculo.
* **Por qué esta puntuación:** Muy útil en equipos Scrum reales y visualmente muy atractivo; aprovecha directamente el `RealtimeHub` (SSE) que ya está funcionando.
* **Notas técnicas:** Estado efímero o tabla ligera `estimation_sessions` + eventos SSE en `RealtimeHub`. Para promover checklist: endpoint `POST /api/checklist/{checkId}/promote`.

---

### 9. Asistente IA Opcional (Checklist, Release Notes y Retro) — **7.5 / 10** (`Imp: 8 · Util: 7 · Esfuerzo: M`)
* **Qué problema resuelve:** Redactar criterios de aceptación, desglosar tareas grandes, escribir notas de versión para usuarios o agrupar decenas de notas de retrospectiva consume tiempo de coordinación.
* **Cómo funcionaría:**
  * **100% opcional (BYOK o flag desactivado por defecto)** para no añadir costes ni dependencias obligatorias.
  * Tres botones concretos y acotados (nada de chatbot invasivo genérico):
    1. **Desglosar tarea:** propone 3–6 pasos de checklist a partir del título y descripción.
    2. **Generar Release Notes:** redacta en Markdown el resumen de un sprint cerrado agrupado por *Novedades / Mejoras / Correcciones* usando títulos + PRs/commits.
    3. **Resumir Retro:** agrupa las notas de retrospectiva en temas y propone 2–3 acciones concretas.
  * El usuario siempre revisa y acepta antes de guardar.
* **Por qué esta puntuación:** Aporta un factor diferencial moderno muy alto, pero se mantiene en 7.5 porque debe seguir siendo opcional para respetar el minimalismo y la filosofía de bajo coste del proyecto.
* **Notas técnicas:** Interfaz `AiAssistantProvider` con implementación configurable por variable de entorno (endpoint OpenAI-compatible o Gemini API) y respuesta JSON estructurada.

---

### 10. Feed de Calendario iCal (`.ics`) Suscribible — **7.0 / 10** (`Imp: 7 · Util: 7 · Esfuerzo: S`)
* **Qué problema resuelve:** Aunque el calendario interno ya proyecta tareas y ceremonias recurrentes, la mayoría de las personas miran su día en Google Calendar, Outlook o Apple Calendar.
* **Cómo funcionaría:**
  * En *Ajustes / Calendario*, un botón *"Suscribirse en Google/Apple Calendar"* genera un enlace privado revocable (`/api/calendar/ical/{token}.ics`).
  * Exporta sprints, ceremonias recurrentes y tareas con fecha asignada al usuario (o del proyecto).
  * Si el enlace se filtra, se puede regenerar en 1 clic invalidando el token anterior.
* **Por qué esta puntuación:** Esfuerzo muy pequeño y comodidad enorme en el día a día; evita tener dos calendarios desincronizados.
* **Notas técnicas:** Tabla o columna `calendar_feed_token` en `users` (o `project_members`), reutilizando `CalendarRecurrenceExpander` para generar RFC 5545 en texto plano (`text/calendar`).

---

### 11. Portal Público de Roadmap (Solo lectura para stakeholders) — **7.0 / 10** (`Imp: 7 · Util: 7 · Esfuerzo: M`)
* **Qué problema resuelve:** Clientes, profesores, directivos o usuarios finales preguntan *"¿qué va a salir pronto?"* y no deberían necesitar una cuenta ni acceso interno a chat/comentarios/código.
* **Cómo funcionaría:**
  * En *Ajustes → Compartir*, el `OWNER` puede activar un enlace público revocable (`/public/roadmap/{slug-token}`) protegido opcionalmente con contraseña o fecha de expiración.
  * Muestra una vista limpia y de solo lectura con columnas simplificadas (*Próximamente / En marcha / Completado*), sin exponer emails, chat, commits privados ni notas internas.
  * Opcionalmente, un botón de *"+1 voto / sugerencia"* (moderada por PO) para proyectos orientados a producto.
* **Por qué esta puntuación:** Muy valioso en equipos con clientes o stakeholders externos (o entregas académicas/demos), aunque no todos los equipos lo necesitan a diario.
* **Notas técnicas:** Tabla `public_share_links` (`project_id`, `token_hash`, `enabled`, `expires_at`, `show_metrics`) y flag explícito `isPublic` en los ítems/épicas que el equipo decida mostrar.

---

### 12. PWA Instalable + Notificaciones Web Push — **6.5 / 10** (`Imp: 6 · Util: 7 · Esfuerzo: M`)
* **Qué problema resuelve:** Aunque la web sea *responsive*, para recibir menciones `@usuario`, alertas de bloqueo o cambios de estado importantes hay que tener la pestaña abierta.
* **Cómo funcionaría:**
  * `manifest.json` + *Service Worker* ligero para poder instalar la app en escritorio/móvil como aplicación independiente.
  * Notificaciones Web Push nativas (con preferencias granulares: solo menciones, bloqueos y asignaciones) para no saturar.
* **Por qué esta puntuación:** Respeta el principio de *no crear app móvil nativa* y mejora la reactividad en tiempo real, pero es secundaria frente a las automatizaciones, GitHub PRs y la vista *Mi Trabajo*.
* **Notas técnicas:** Plugin `vite-plugin-pwa` o service worker manual mínimo + tabla `push_subscriptions` y librería VAPID ligera en backend.

---

## 5. Hoja de Ruta Recomendada (V2 en 3 olas)

```mermaid
flowchart LR
    A["Ola 1: Quick Wins V2.0\n(Alto retorno, bajo riesgo)"] --> B["Ola 2: Core V2.1\n(Automatización y escala)"]
    B --> C["Ola 3: Diferenciadores V2.2\n(Visibilidad e inteligencia)"]

    A1["#3 Vista Mi Trabajo (9.0 · S)"] --> A
    A2["#5 Health Check y Aging WIP (8.0 · S)"] --> A
    A3["#10 Feed iCal .ics (7.0 · S)"] --> A

    B1["#1 GitHub PRs + CI + Auto-Done (9.5 · M)"] --> B
    B2["#2 Automatizaciones Visuales (9.0 · M)"] --> B
    B3["#6 Búsqueda Global + Filtros (8.0 · M)"] --> B
    B4["#7 Recurrencia + Plantillas (8.0 · M)"] --> B

    C1["#4 Épicas y Roadmap Visual (8.5 · L)"] --> C
    C2["#8 Planning Poker SSE (7.5 · M)"] --> C
    C3["#9 Asistente IA Opcional (7.5 · M)"] --> C
    C4["#11 Portal Público Roadmap (7.0 · M)"] --> C
    C5["#12 PWA + Web Push (6.5 · M)"] --> C
```

### Recomendación para empezar
Si quieres el **máximo impacto en el menor tiempo posible**, el orden ideal de implementación sería:
1. **#3 Vista "Mi Trabajo"** *(S · 9.0)* — mejora instantánea en el día a día.
2. **#5 Health Check del Sprint & Aging WIP** *(S · 8.0)* — visibilidad real de bloqueos reutilizando datos ya guardados.
3. **#1 GitHub PRs, Checks CI y Auto-Done** *(M · 9.5)* — la feature estrella de la V2.
4. **#2 Automatizaciones Visuales** *(M · 9.0)* — flexibiliza la plataforma para cualquier equipo.
