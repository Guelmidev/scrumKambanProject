# Feature Proposals — Agile Organizer

> **Philosophy:** *Minimum effort, maximum result.*
> Visual, Odoo-inspired interface, zero bureaucratic friction, deterministic automation over heavy configuration, and maximum reuse of the existing Spring Boot + React + SSE architecture.

---

## Live Walkthrough Context

All major modules of **Agile Organizer** were tested hands-on at `http://localhost:5173` (authenticated as `owner@demo.local` / `Carlos Ruiz (PO)` inside **Equipo Demo → Plataforma Agile Demo**):

- **Home (`/`)** — `Mi Hoy` widgets, `Módulos del proyecto`, `Actividad reciente`, top bar, notifications bell, global search, and **Daily Standup modal** (`Mi Daily` / `Equipo`).
- **My Work (`/my-work`)** — KPI cards, cross-project task groups, and jump-to-board links.
- **Board (`/board`)** — Kanban (`Tablero`) and `Lista` views, `Salud 68` popover, filters, inline `+` quick create, and **Task Detail Drawer** (Markdown Write/Preview, checklist, `blockedBy` dependencies, attachments/voice/screen capture, `@` mentions, GitHub commit/diff links, activity timeline, Undo delete toast).
- **Backlog (`/backlog`)** — `Solo Backlog` vs `Todo`, bulk actions, priority reorder, inline `Puntos`/`Sprint`/`Responsable` selects.
- **Sprints (`/sprints`)** — Active `Sprint 2`, closed `Sprint 1`, sprint close modal, `Copiar resumen` / `Publicar acta`, and 3-column `Retrospectiva`.
- **Calendar (`/calendar`)** — `Mes`, `Semana`, and `Día` views, filters, `.ics` subscription modal, and `Nuevo evento`.
- **Metrics (`/metrics`)** — `Health Check`, `Tareas más antiguas en curso`, sprint selector, `Burndown del sprint`, and `Histórico de velocidad`.
- **Chat (`/chat`)** — `#general`, project channel, DMs, `@` mention picker, channel creation modal.
- **Projects (`/projects`), Team (`/team`), & Settings (`/settings`)** — Methodology config (Scrum/Kanban/Simple), WIP limits, GitHub webhook + dry-run simulator, Teams/Slack webhook, visual identity media, JSON/CSV import/export, Light/Dark themes, and ES/EN/FR switching.

### Already Shipped (Excluded from Proposals)
To avoid duplicating existing work, the following capabilities are **not** proposed below:
- Multi-team/multi-project RBAC (`OWNER`/`PO`/`SM`/`DEV`), invite codes, and `SCRUM`/`KANBAN`/`SIMPLE` methodologies with WIP limits & `approvalMode`.
- Backlog, Fibonacci points, Sprints (`PLANNED → ACTIVE → CLOSED`), carry-over, retrospectives, and scope creep detection.
- Task dependencies (`blockedBy`/`blocks`), checklists, comments, media attachments/lightbox, Markdown, and activity timeline.
- Real-time multi-channel Chat & DMs via SSE with `@mentions`, typing indicators, and unread counts.
- Daily Standup generator (`me`/`team`) with 1-click chat publish, sprint summary publishing, notifications bell, recurring UTC calendar, JSON/CSV import/export, and GitHub `push` webhook with HMAC verification & dry-run simulator.
- **Wave 1 shipped:** Cross-project **My Work** view, **Sprint/Project Health Check & Aging WIP**, **iCal (`.ics`) feed**, and **trilingual i18n (ES/EN/FR)**.

---

## Summary Matrix

| # | Feature | Category | Impact (1–10) | Effort | Core Problem Solved |
| :-: | --- | --- | :-: | :-: | --- |
| 1 | **GitHub Pull Requests, CI Checks & Auto-Done on Merge** | Integrations | **9.5** | M | Closes the loop after `push`: PR state, CI pass/fail alerts, and automatic `DONE` transition on merge. |
| 2 | **Instant Global Search & Command Dropdown** | UX & Productivity | **9.0** | M | Replaces the silent `/board`-redirect search with live grouped results across tasks, comments, and chat. |
| 3 | **Visual No-Code Automations ("When X → Do Y")** | Core Agile & Workflow | **9.0** | M | Eliminates repetitive status, assignment, blocker, and notification chores without code. |
| 4 | **Backlog Sprint Planning Buckets, Filters & Saved Views** | Planning | **8.5** | M | Makes refining large backlogs effortless with multi-criteria filtering, saved chips, and capacity-aware sprint buckets. |
| 5 | **Task Drawer & My Work Quick-Action Upgrade** | UX & Productivity | **8.5** | S | Fixes live friction: inline status control in drawer, active-sprint quick-create default, and inline actions on `/my-work`. |
| 6 | **Epics / Initiatives & Visual Roadmap Timeline** | Planning | **8.5** | L | Connects day-to-day sprints to bigger product goals with automatic progress bars. |
| 7 | **Actionable Chat: Search, Task Unfurling (`#DEMO-4`), Threads & Edit** | Collaboration | **8.0** | M | Makes team chat searchable, linked to live task cards, and forgiving when typos happen. |
| 8 | **Calendar Drag-to-Reschedule & Overlap/Contrast Polish** | UX & Productivity | **7.5** | S–M | Fixes overlapping slots, hidden multi-day labels, and dark-mode contrast while enabling drag rescheduling. |
| 9 | **Planning Poker (SSE) & Retro-Action → Task Conversion** | Collaboration | **7.5** | M | Removes anchoring bias during Scrum refinement and turns retro takeaways directly into tracked work. |
| 10 | **Recurring Tasks, DoD Task Templates & Project Templates** | Core Agile & Workflow | **7.5** | M | Stops teams from recreating repeating checklists, bugs, and project setups manually. |

> **Effort guide:** **S** = 1–2 days · **M** = 3–5 days · **L** = 1–2 weeks.

---

## Detailed Feature Proposals

### Core Agile & Dev Workflow

#### 1. GitHub Pull Requests, CI Checks & Auto-Done on Merge — **Impact 9.5 · Effort M**
- **What we observed while testing:** The Board card (`Detallada`), Task Detail Drawer, and Settings → GitHub dry-run simulator work smoothly for `push` commits (`Ver código`, `score 0.800 · 3 kw`). However, once a commit moves a task toward review, the rest of the developer workflow (PR opened, review requested, CI checks passing/failing, merged to `main`) stays invisible and requires manual card movement.
- **Proposed feature:**
  - Extend `POST /api/webhooks/github/{projectId}` to handle `pull_request`, `pull_request_review`, and `check_suite` / `workflow_run` events.
  - Display compact visual badges on Kanban cards and inside the Task Drawer: `PR #42 Open`, `Changes Requested`, `CI Passing / Failing`, plus a direct `Ver PR ↗` link.
  - On merge to the default branch, auto-transition the linked task to `DONE` (or surface a 1-click approve suggestion when `approvalMode=PO_SM`) and optionally post a concise notice to the project chat channel.
  - Add a **Test Webhook / Recent Deliveries** panel with a 1-click retry button inside Settings.
- **Why it fits Agile Organizer:** Completes the app's signature differentiator (*zero-bureaucracy GitHub tracking*) end to end.
- **Technical notes:** Reuses `GitHubHmacVerifier`, `CommitMatcherService`, and `X-GitHub-Delivery` idempotency. Add a lightweight `github_pull_requests` table (or link metadata) and new event handlers in `GitHubWebhookService`.

#### 2. Visual No-Code Automations ("When X → Do Y") — **Impact 9.0 · Effort M**
- **What we observed while testing:** Teams currently rely on manual clicks across Home, Board, Backlog, and Chat to keep everyone aligned when statuses change, blockers appear, or checklists reach 100%.
- **Proposed feature:**
  - Add *Settings → Automations* with a 3-dropdown visual builder: **When** `[trigger]` · **If** `[optional condition]` · **Then** `[action]`.
  - Initial triggers: task moved to status, task blocked/unblocked, all dependencies resolved, checklist 100% completed, assignee changed, PR merged.
  - Initial actions: transition status (respecting WIP limits and RBAC), assign user/role, add keyword, post message in the project chat channel, or send an in-app notification.
  - Ship 1-click starter templates (e.g., *"All checklist items done → suggest `IN_REVIEW`"*, *"All blockers resolved → notify assignee"*).
- **Why it fits Agile Organizer:** Adapts the app to each team's workflow visually without complex scripting or external automation tools.
- **Technical notes:** New `project_automation_rules` table + decoupled `AutomationEngine` listening to Spring `ApplicationEventPublisher` domain events with a max chain-depth guard (1 hop) to prevent loops.

#### 3. Recurring Tasks, DoD Task Templates & Project Templates — **Impact 7.5 · Effort M**
- **What we observed while testing:** Creating tasks via `+` or `Nueva tarea` always starts from a blank form. Teams with recurring ceremonies, release checklists, or weekly bug triage have to re-enter type, priority, labels, and checklist items every time.
- **Proposed feature:**
  - **Task / DoD Templates:** Predefined and custom per-project templates (*Feature*, *Bug*, *Release*, *Spike*) that pre-fill item type, priority, keywords, and a base Definition of Done checklist.
  - **Recurring Tasks:** Optional recurrence selector on tasks (`Weekly`, `Monthly`, `On Sprint Start`) that generates a fresh clean instance when completed or due.
  - **Project Templates:** Save any existing project's structure (methodology, WIP limits, keywords, recurring ceremonies, task templates — without private history) as a reusable starter template.
- **Why it fits Agile Organizer:** Cuts repetitive setup time for new tasks and new projects down to seconds.
- **Technical notes:** Reuse existing `RecurrenceRule` logic and `ProjectExportImportService` serialization patterns; add `item_templates` and `project_templates` tables.

---

### UX & Daily Productivity

#### 4. Instant Global Search & Command Dropdown — **Impact 9.0 · Effort M**
- **What we observed while testing:** Typing `DEMO-4` into the top-bar search input (`Buscar tareas por título o clave…`) shows **no instant dropdown** on Home; pressing `Enter` silently navigates to `/board` and filters the board. It also renders **two clear (`×`) icons side by side** (native `<input type="search">` clear button + custom `×`).
- **Proposed feature:**
  - Turn the top-bar search into a live, mouse-first **instant results dropdown** (also optionally triggerable with `Cmd/Ctrl+K` without requiring shortcuts) grouping matches across: **Tasks** (`DEMO-4`, title, description), **Comments**, **Chat messages**, and **Projects**.
  - Respect team isolation and private channel permissions in results.
  - Clicking any result opens the exact task drawer, chat message, or project directly.
  - Fix the duplicate `×` clear icon.
- **Why it fits Agile Organizer:** Keeps navigation effortless as workspaces accumulate hundreds of tasks and messages.
- **Technical notes:** Add `GET /api/search?q=...&scope=...` (using PostgreSQL `pg_trgm` / indexed `LOWER(LIKE)` compatible with H2 tests) and remove the native webkit search clear button CSS.

#### 5. Task Drawer & My Work Quick-Action Upgrade — **Impact 8.5 · Effort S**
- **What we observed while testing:**
  - Inside the **Task Detail Drawer**, the status pill (`En revisión`, `Por hacer`) is static text — users must close the drawer and drag on Kanban or switch to `Lista` view to change status.
  - Quick-creating a task (`DEMO-10`) via `+` in the active `Sprint 2` Board column defaulted its sprint to `Sin sprint (Backlog)` instead of the active sprint.
  - On **My Work (`/my-work`)**, rows only jump to `/board?item=...` instead of offering inline quick actions like Home's `Aprobar` button, and the `Atrasadas / Hoy` KPI showed `0` even though `DEMO-4` (due Dec 24) and `DEMO-6` (due Dec 21) appeared in `Esperando mi revisión` and Home's `Vencimientos de hoy`.
  - Team-level pages (`/my-work`, `/projects`, `/team`, `/chat`) hide the project sub-nav, requiring extra clicks to jump back to Board or Settings.
- **Proposed feature:**
  - Make the Task Drawer header status pill an **inline status dropdown** (respecting allowed transitions & WIP limits).
  - Default Board inline `+` quick-create to the **currently viewed/active sprint** when on a Scrum board.
  - Add inline **Approve / Transition / Unblock** quick actions directly on `/my-work` rows, plus filters by project, priority, and due state, and align the `Atrasadas / Hoy` KPI query with Home.
  - Add a compact "Return to active project" pill / persistent breadcrumb on team-level pages when a project is selected.
- **Why it fits Agile Organizer:** Highest daily payoff for the smallest engineering investment.
- **Technical notes:** Frontend-heavy changes reusing existing `transitionItem`, `unblock`, and query logic in `MyWorkService` / `BacklogItemService`.

#### 6. Calendar Drag-to-Reschedule & Overlap/Contrast Polish — **Impact 7.5 · Effort S–M**
- **What we observed while testing:**
  - In **Dark mode**, completed all-day task pills (`DEMO-8`, `DEMO-7`) in `Día`/`Semana` views render dark text on a dark background with strikethrough, making them nearly unreadable.
  - Multi-day time blocks (`DEMO-4`, Dec 23 10:00 – Dec 24 18:00) render as an empty blue rectangle from 08:00–18:00 on Dec 24 because the title label sits at `00:00` above the visible scroll window.
  - Overlapping events (`Daily Scrum` 11:00–11:30 on top of `DEMO-4`) stack at 100% width instead of side-by-side columns.
- **Proposed feature:**
  - Lay out overlapping events in clean **side-by-side columns**.
  - Render **sticky/repeated labels** on multi-day blocks so every visible day slice shows the task key and title.
  - Fix Dark-mode contrast on completed all-day task chips.
  - Add **drag-to-reschedule and edge-resize** for task time blocks directly in Week/Day views (with Undo toast).
- **Why it fits Agile Organizer:** Makes the built-in calendar feel as natural and reliable as Google Calendar.
- **Technical notes:** Mostly CSS/layout updates in `CalendarPage` plus a lightweight drag handler calling the existing item update endpoint with optimistic UI.

---

### Planning & Collaboration

#### 7. Backlog Sprint Planning Buckets, Filters & Saved Views — **Impact 8.5 · Effort M**
- **What we observed while testing:** On `/backlog`, there are no search/filter controls (type, priority, assignee, unestimated), no sorting, no saved filters, `Prioridad` is static text (unlike Board `Lista` view where it's an inline dropdown), and `Todo (Backlog + Planificados)` does not group items by sprint bucket.
- **Proposed feature:**
  - Add a **multi-criteria filter bar** (search, type, priority, assignee, unestimated, blocked) plus **Saved Views** (1-click team-shared filter chips like *"Unassigned Bugs"*, *"Needs Estimate"*).
  - Make `Prioridad` inline-editable to match Board `Lista` view.
  - Add collapsible **Sprint Planning Buckets** (Active Sprint, Planned Sprint(s), Backlog) with drag-and-drop between buckets and a live **points vs. average velocity capacity indicator**.
- **Why it fits Agile Organizer:** Turns Backlog from a flat table into a fast, visual sprint-planning workspace.
- **Technical notes:** New `saved_filters` table (`project_id`, `user_id`, `name`, `is_shared`, `filter_json`); reuse existing drag-and-drop library and sprint/velocity endpoints.

#### 8. Epics / Initiatives & Visual Roadmap Timeline — **Impact 8.5 · Effort L**
- **What we observed while testing:** The app handles 1–2 week sprints cleanly, and `/projects` gives a card overview, but there is no strategic grouping above sprints to track larger initiatives (e.g., *"Billing V1"*, *"Onboarding Redesign"*) over a month or quarter.
- **Proposed feature:**
  - Optional **Roadmap** module (1 toggle per project).
  - Lightweight **Epics** with title, color, owner, and optional start/target dates.
  - Horizontal **Month / Quarter timeline bars** showing progress **calculated automatically** (`DONE / total` tasks & points), clickable to inspect/add linked items.
- **Why it fits Agile Organizer:** Bridges short-term execution and product-level visibility without heavy Gantt configuration.
- **Technical notes:** New `epics` table + nullable `epic_id` column on `backlog_items` + `/api/projects/{id}/epics` endpoints.

#### 9. Actionable Chat: Search, Task Unfurling (`#DEMO-4`), Threads & Edit — **Impact 8.0 · Effort M**
- **What we observed while testing:** `/chat` already nails real-time channels, DMs, `@` mentions, and sending/deleting messages. However, there is **no in-chat search**, **no message editing** (only delete), and mentioning a task key like `DEMO-4` stays plain text instead of linking to the task.
- **Proposed feature:**
  - **In-chat search** across accessible channels and DMs (filter by keyword, sender, or `#channel`).
  - **Task-key auto-linking & live unfurl cards:** typing `DEMO-4` or `#DEMO-4` renders an interactive pill/preview card showing live status, assignee, and click-to-open drawer.
  - **Message editing** (with subtle `(edited)` label) and **lightweight threaded replies** + emoji reactions.
- **Why it fits Agile Organizer:** Connects conversations directly to execution so decisions in chat never get lost.
- **Technical notes:** Reuse existing SSE `RealtimeHub` events (`chat_message_updated`, reaction events) and `ChatMessage` schema extensions (`edited_at`, optional `parent_message_id`).

#### 10. Planning Poker (SSE) & Retro-Action → Task Conversion — **Impact 7.5 · Effort M**
- **What we observed while testing:** On `/sprints`, the 3-column `Retrospectiva` is cleanly integrated per sprint, and Backlog supports inline Fibonacci points — but there is no real-time collaborative estimation flow for teams, and Retrospective `Acciones` cannot be promoted directly into tracked Backlog/Sprint items.
- **Proposed feature:**
  - **Planning Poker session** launched in 1 click from a `PLANNED` sprint or Backlog: team votes Fibonacci secretly (`1, 2, 3, 5, 8, 13, ?`), moderator clicks **Reveal**, and applies consensus points in 1 click.
  - **1-click "Create task from retro action"** button on each Retrospective action note, pre-filling title and linking back to the closed sprint.
- **Why it fits Agile Organizer:** Reuses the already-built SSE `RealtimeHub` and closes the inspect-and-adapt loop inside Sprints.
- **Technical notes:** Lightweight `estimation_sessions` state + SSE broadcast events; simple endpoint or modal wiring for retro-action promotion.

---

## Quick-Fix UX Bugs & Polish Observed Live

These are small, concrete rough edges noticed directly during the walkthrough that are worth fixing alongside the features above:

1. **`Actividad reciente` raw & untranslated entries (Home):** Shows raw internal strings like `actualizó githubCommitConfirmed → LINKED:f9e8d7c` and stays in Spanish (`movió de Por hacer a En revisión`) when the UI is switched to **EN**. Also leaves clickable links to deleted tasks (`DEMO-10`).
2. **Notifications bell missing unread badge & "Mark all read" UI check:** Double-check popover badge visibility and bulk read control on the bell dropdown (the backend supports bulk read, but it wasn't surfaced cleanly in the tested popover).
3. **Profile avatar upload buried in Settings:** `Subir avatar` lives under `/settings → Identidad visual (Media)` instead of the top-bar `Menú de perfil` alongside `GitHub username`.
4. **Board horizontal clipping at ~1015px viewport:** The `Hecho` column clips off-screen in Kanban view without responsive column shrinking; `Responsable` select wraps to 2 lines in the Task Drawer's 4-column metadata row.
5. **Task Drawer small rough edges:** `Bloqueada por` dropdown includes already-`DONE` tasks (`DEMO-1`, `DEMO-2`, `DEMO-7`, `DEMO-8`); `Marcar como bloqueada` hides/doesn't clearly surface inline editing for the block reason; deleting a task triggers both a native `window.confirm()` *and* a 5s Undo toast.
6. **Backlog minor bugs:** `"1 tareas"` pluralization typo; `Lista` view on `/board` disables closed-sprint tasks (`DEMO-1`, `DEMO-2`) with no tooltip explaining why.
7. **Sprints & Projects visual polish:** Active `Sprint 2` header wraps `8 / 24 pts (33%)` and buttons to a second left-aligned row (unlike `Sprint 1`); assignee avatar stacks (`LG` / `MV`) overlap tightly on `/projects`.
8. **Metrics chart accuracy:**
   - **Burndown** keeps a flat horizontal `Real` line projected into future days (`D4`–`D13`) instead of stopping at today.
   - **Velocity** orders sprints reverse-chronologically (`Sprint 2` on left, `Sprint 1` on right) with truncated labels (`Sprint 2 — Sprints…`).
   - **Health Check** stays locked on `Sprint 2` when switching the sprint selector to `Sprint 1 (Cerrado)`.
   - **`Tareas más antiguas en curso`** rows (`DEMO-6`, `DEMO-5`) should be clickable links to open the task drawer.
   - **Kanban bonus:** Add **Cycle Time / Lead Time** and **Cumulative Flow Diagram (CFD)** charts when using Kanban mode.
9. **Chat navigation aborts:** Switching channels/routes briefly triggers `net::ERR_ABORTED` on in-flight `chat/read`, `chat/typing`, and SSE stream requests (add clean `AbortController` handling).
10. **Team page bonus:** Add per-member **sprint capacity / PTO availability** on `/team` to feed into Sprint Planning buckets.

---

## Recommended Implementation Order

1. **Wave A — Quick Wins (1–2 weeks):**
   - Proposal **#5** (Task Drawer inline status, active-sprint default, My Work quick actions & KPI fix)
   - Quick-Fix UX Bugs list (Burndown/Velocity accuracy, Calendar dark-mode contrast & multi-day labels, `Actividad reciente` formatting/i18n, duplicate search `×`, Profile avatar shortcut)
2. **Wave B — Core Workflow Upgrades (2–4 weeks):**
   - Proposal **#1** (GitHub PRs, CI checks & Auto-Done on merge)
   - Proposal **#2** (Visual No-Code Automations)
   - Proposal **#4** (Instant Global Search dropdown)
   - Proposal **#7** (Backlog Sprint Planning buckets, filters & saved views)
3. **Wave C — Strategic & Collaboration Expansion:**
   - Proposal **#9** (Actionable Chat: search, task unfurling, threads, edit)
   - Proposal **#8** (Calendar drag-to-reschedule)
   - Proposal **#10** (Planning Poker SSE + Retro-action → task)
   - Proposal **#3** (Recurring tasks & templates)
   - Proposal **#6** (Epics & Visual Roadmap Timeline)
