# Fase 3 — Automatización GitHub (Backend + Frontend)

**Objetivo:** Implementar el webhook `push` de GitHub con verificación HMAC-SHA256, idempotencia, motor determinista de *matching* por palabras clave, auto-transición a `IN_REVIEW` respetando WIP, confirmación en 1 clic y botón directo **`Ver código ↗`** en la UI.

**Specs de referencia:** `02-data-model.md`, `03-api-contract.md`, `04-domain-rules.md`, `05-ui-ux-spec.md`.

## Tareas Backend

- [ ] **Migración Flyway `V3`:**
  - [ ] Crear `V3__github_commit_links.sql` con tabla `github_commit_links` (`delivery_id UNIQUE NOT NULL`, `match_score NUMERIC(4,3)`, `status CHECK IN ('LINKED', 'SUGGESTED', 'IGNORED')`, etc.).
- [ ] **Verificación HMAC e idempotencia:**
  - [ ] `GitHubHmacVerifier`: calcula HMAC-SHA256 sobre el **body crudo (bytes)** usando `project.githubWebhookSecret` y compara en tiempo constante con `X-Hub-Signature-256` (`401` / `INVALID_WEBHOOK_SIGNATURE` si falla).
  - [ ] Verificar `X-GitHub-Delivery` en `github_commit_links.delivery_id`; si ya existe → `200 OK` sin efectos secundarios.
- [ ] **Resolución de autor y motor de *matching*:**
  - [ ] Resolución por `LOWER(github_username)` con fallback a `LOWER(email)` dentro del equipo del proyecto; si no pertenece → `200 OK` ignorando.
  - [ ] `CommitMatcherService`:
    - [ ] Fallback explícito opcional por `item_key` (`score = 1.0`; si está en `DONE`, enlazar sin reabrir).
    - [ ] Normalización $N(t)$: minúsculas, Unicode NFD sin diacríticos, eliminación de prefijos *Conventional Commits* (`feat:`, `fix(scope):`, etc.), tokenización alfanumérica, longitud >= 3, *stopwords* ES/EN.
    - [ ] Fórmula exacta `score(C, i) = (|C ∩ T_i| + 2·|C ∩ K_i|) / (|T_i| + 2·|K_i|)` (`0` si denominador `0`).
    - [ ] Regla `LINKED` ($s_1 \ge 0.40$ o >= 2 tokens clave y $s_1 - s_2 \ge 0.15$): si `autoMoveToReviewOnPush` y estado `TODO`/`IN_PROGRESS`, intentar pasar a `IN_REVIEW` respetando WIP (si WIP lleno: enlaza sin mover y crea aviso en `audit_logs` + `notifications`).
    - [ ] Regla `SUGGESTED` ($0.20 \le s_1 < 0.40$ o empate $s_1 - s_2 < 0.15$): no mueve la tarea.
    - [ ] Guardar `commitUrl` y `compareUrl` (si push trae múltiples commits).
  - [ ] Manejar colisión `@Version` devolviendo/registrando conflicto limpio sin sobrescrituras silenciosas.
- [ ] **Endpoint de confirmación y exposición en DTOs:**
  - [ ] `POST /api/webhooks/github/{projectId}` (público en Spring Security, protegido por HMAC).
  - [ ] `POST /api/items/{id}/commits/{linkId}/confirm`: cambia `SUGGESTED -> LINKED` y aplica auto-movimiento a `IN_REVIEW` respetando WIP.
  - [ ] Enriquecer DTOs de `BacklogItem` y `Calendar` con `latestCommitUrl` (priorizando `compareUrl` si existe), `commitLinks` y flag `hasSuggestedCommits`.
  - [ ] Completar `DemoSeedRunner` para incluir: 1 tarea en `IN_REVIEW` con `GitHubCommitLink(LINKED)` y 1 commit `SUGGESTED` pendiente de confirmación.
- [ ] **Documentación local de webhook:**
  - [ ] Añadir sección en el `README.md` raíz del proyecto explicando pruebas locales con `smee.io` o `ngrok` apuntando a `http://localhost:8080/api/webhooks/github/{projectId}`.
- [ ] **Tests obligatorios de Fase 3:**
  - [ ] Tests unitarios de `CommitMatcherService` (normalización NFD, *Conventional Commits*, *stopwords*, fórmula score, `item_key` explícito, empates).
  - [ ] **CA-04** (`LINKED` + auto-transición a `IN_REVIEW`).
  - [ ] **CA-05** (`SUGGESTED` por ambigüedad, sin cambio de estado).
  - [ ] **CA-06** (idempotencia por `X-GitHub-Delivery`).
  - [ ] Firma HMAC inválida → `401`, autor externo → `200`, WIP lleno en `IN_REVIEW` → enlaza sin mover y notifica.

## Tareas Frontend

- [ ] **Botón `Ver código ↗`:** visible en tarjetas Kanban, detalle de tarea y popover de detalle del calendario cuando exista un commit `LINKED` (abre `compareUrl || commitUrl` en nueva pestaña).
- [ ] **Confirmación en 1 clic (`SUGGESTED`):**
  - [ ] Badge discreto en tarjeta Kanban cuando haya commit sugerido.
  - [ ] Banner en sección GitHub del detalle de tarea con mensaje de commit, `matchScore` y botón **"Confirmar enlace"** (`POST /api/items/{id}/commits/{linkId}/confirm`).
- [ ] **Configuración webhook en Ajustes:**
  - [ ] Mostrar URL exacta del webhook (`{API_URL}/api/webhooks/github/{projectId}`) con botón copiar.

## Verificación de salida

- [ ] `cd backend && mvn test` termina en verde con `CA-04`, `CA-05` y `CA-06` pasando.
- [ ] `cd frontend && npm run build` termina limpio sin errores de TypeScript.
