# FabricDash Release Notes

## 5.0.0 - 2026-10-16

FabricDash 5.0 is the Material 3 Expressive release with complete language support.

- Rebuilt the whole interface on Material 3 Expressive: new shell with rail and drawer, phone layout, shared components, dark and light themes.
- Added full multi-language support: 14 languages with a language switcher in the top bar, per-user preference, an Automatic mode that follows the browser, and a language-aware sign-in page.
- Translations ship as content-hashed dictionaries (`web/i18n/*.json`); the test suite verifies that every language keeps all placeholders intact.
- Stylesheets and scripts use content-hashed paths so updates are never shown with stale cached assets.
- Removed the unused 4.3 stylesheet, Tailwind and Chart.js remnants and replaced placeholder error pages with Material 3 pages.

## 4.5.1 - 2026-09-17

FabricDash 4.5.1 adds Minecraft 26.3 support.

- Added a native Minecraft 26.3 artifact (`fabricdash-mc26.3-4.5.1.jar`) built against Fabric API 0.160.7+26.3, Fabric Loader 0.19.5, Loom 1.17.21 and Java 25.
- Made 26.3 the default build target; every existing 1.21.x and 26.2 artifact is unchanged and still builds.
- Fixed same-origin form actions such as Restart and Stop being rejected as cross-site requests over plain HTTP.
- Added `base-path` so the panel can be served below a sub-path of a reverse proxy.
- Hardened HTML and JavaScript escaping in the file manager and page renderers.
- Routed the remaining SQLite databases through the shared connection helper so they no longer depend on initialisation order for JDBC driver discovery.
- Sessions of a deleted user are now dropped immediately instead of surviving until their TTL.

## 4.5 - 2026-08-31

FabricDash 4.5 adds the consent-first Dash AI workspace and unifies Tickets, Notifications, Graphs, and Guardian with the compact Intelligence design.

- Fixed Test Key blocking dashboard requests by adding a bounded provider check, non-blocking configuration UI, and a dedicated HTTP worker pool.
- Added backend-only Gemini Interactions support, encrypted or environment-provided API keys, owner and operator consent, sanitized selected context, local 30-day chat history, SSE responses, cancellation, retries, and audit-safe action metadata.
- Read tools run automatically; Fabric-native backup, restart, player, mod quarantine, configuration, and Guardian mutations require expiring proposals, current permissions, approval, reasons, typed confirmation where required, and restore points.
- Replaced Doctor navigation with `/ai` and retained deterministic diagnostics in Maintenance.
- Added full-width Tickets and Notifications tabs, live Graph ranges with JSON/CSV exports, and the five-part Guardian workflow: Investigate, Cases, Protection, Recovery, and Retention.
- Standardized compact controls, tables, pagination, loading/error states, transitions, keyboard focus, and reduced-motion behavior.
- Added 13 native Fabric artifacts for Minecraft 1.21 through 1.21.11 and 26.2 with exact Fabric API, Loom, Java and Minecraft metadata.
- Expanded the shared interface language layer: English remains the complete authored default and Spanish now covers Dash AI, Intelligence, Guardian, Tickets, Notifications, Graphs, Maintenance, forms, states and errors.

## 4.3 - 2026-07-13

FabricDash 4.3 adds the full 25-feature Intelligence Center on top of Fabric-native mod, backup, scheduler and lifecycle services.

### Intelligence and recovery

- Added Shadow Boot Lab, Root Cause Explorer, Performance Regression Radar, Mod Resource Attribution, Guided Safe Mode and Dependency and Impact Map.
- Added State Time Machine, Backup Content Explorer, Adaptive Maintenance Window and Action Guardrails.
- Added Player Journey Replay, Support and Appeals Inbox, Cross-Server Player Identity and Player Experience Score.
- Added Just-in-Time Staff Access, Dual-Control Actions, Retention Center, Supply Chain Center, Config Schema Assistant and Universal Search.
- Added World Health Center, Storage Intelligence, Service Level Dashboard, Operator War Room and Public Status Page.
- Made state restore staged, integrity verified, safety-snapshotted and rollback capable.

### Security and workflow completion

- Added generic reason, quiet-hour, backup and approval guardrails to Intelligence mutations.
- Tightened configuration, support, retention, JIT access, war-room, status and performance validation.
- Escaped literal identity searches and rejected unknown select values across every workflow.
- Verified all 23 Intelligence actions, every selection, persistence restart and challenge contract.

### Interface and release

- Removed blank and competing page-entry frames while keeping responsive loading and reduced-motion behavior.
- Replaced the browser-side Tailwind compiler with a minified, immutable local stylesheet for faster and more deterministic first paint.
- Retained whole-row files, in-place uploads, paged Guardian and full-width tools.
- Updated Gradle metadata, download identities and publication documents to `4.3`.

## 4.2 - 2026-07-12

FabricDash 4.2 adds a server-local Operations Center backed by durable SQLite workflows and the real Fabric backup and scheduling services.

- Added Maintenance Planner, Change Preview, verified-backup preflight and Maintenance Calendar.
- Added Incident Mode, Shift Handover and generated Post-Incident Reports.
- Added Restore Drill with full-stream CRC verification, Configuration Drift, Capacity Forecasting and Fabric-aware Compatibility Center.
- Added Smart Alert Bundles, Contextual Quick Actions, Player 360 and Mobile Operations Mode.
- Added Permission Simulator, security evidence export and fingerprint-only bridge-secret visibility.
- Added real automation recipes and a Bearer-authenticated live secret-rotation endpoint for NeoDash 2.2.
- Added cross-variant workflow and interface regression coverage. Deployment Rings remain intentionally excluded.

## 4.1 - 2026-07-12

FabricDash 4.1 completes the 4.x experience with working beta delivery, profiler and Staff workflows while retaining the smoother Fabric dashboard foundation.

### Completed beta workflows

- Replaced inactive notification provider fields with real Discord destination status and test delivery.
- Added Spark profiler launch when the `spark` command is registered; the control stays hidden when unavailable.
- Made Staff persistence atomic, bounded and explicit about errors, with validated priorities and statuses.
- Hardened Dash Doctor crash actions against symlinks.

### Reliability fixes

- Removed unload-triggered logout, so reloads and direct navigation preserve the active session.
- Rebuilt backup creation around verified partial archives and excluded the configured backup root from its own `config` input.
- Made backup create/delete responses wait for and report the actual result instead of claiming that failed work was queued.
- Verified every visible interval, Staff priority and status, Dash Doctor action, notification state and beta gate in a real Fabric server runtime.

### Product introduction and security

- Added an accessible, once-per-version 4.1 introduction.
- Preserved smooth transitions, loading feedback, whole-row file interaction, Guardian paging and reduced-motion support.
- Retained the audited request, session, permission, path, upload, webhook and updater controls.
- Updated Gradle release metadata and downloader identity to `4.1`.

## 4.0 - 2026-07-06

FabricDash 4.0 is the major Fabric release after 3.1. It brings the new Dash motion system, a cleaner Guardian experience, stronger file interactions and clearer GitHub-backed update workflows to Fabric servers.

### Motion and interface polish

- Rebuilt the shared animation layer for smoother page transitions, content swaps, card entrances, row reveals, hover lift, press feedback, status flips and value flashes.
- Removed the bumpy feel when switching pages.
- Preserved reduced-motion support.
- Tuned transitions around transform/opacity patterns for a smoother browser experience.

### Guardian

- Shortened the Guardian activity area with a fixed-height, scrollable table surface.
- Added paging for Timeline, Blocks and Containers.
- Added sticky activity headers for easier scanning.
- Spread Guardian tools across a full-width responsive grid instead of stacking everything in one right-side column.
- Kept cases, notes, rollback, incidents, scores, replay, restore, alert rules, retention, purge and import tools available.

### Files and mods

- File and folder rows now open from the whole bubble, not only the name.
- Upload, edit, rename, download and delete flows keep the operator in context.
- Fabric mod maintenance remains local to FabricDash with installed mod state, jar upload and Modrinth search.

### GitHub and update workflows

- GitHub-backed release checks remain targeted at `Framepersecond/FabricDash`.
- Update scans are rate-limit aware and manual scans can retry when needed.
- Staged updates apply through the Fabric `mods` workflow.

### NeoDash bridge

- Restart from a NeoDash SSO session delegates to NeoDash's configured start path.
- Restart redirects into NeoDash startup-log visibility for Fabric servers.
- Bridge values are stored consistently with Dash and ForgeDash.

### Release metadata

- Gradle `mod_version` updated to `4.0`.
- Fabric metadata now points to the FabricDash GitHub repository.

## 3.1 - Previous Release

FabricDash 3.1 introduced the first premium motion pass, local Fabric maintenance, Modrinth browser support, notifications, staff workflow, graph snapshots, mobile navigation fixes and NeoDash restart handoff.
# 4.4

- Native Minecraft 26.2, Fabric Loader 0.19.3, Fabric API 0.158.0 and Java 25 support.
- Official namespace port for commands, players, worlds, networking and Guardian tracking.
- Operations removed in favor of Intelligence.
