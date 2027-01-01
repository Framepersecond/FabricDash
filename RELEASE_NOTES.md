# FabricDash Release Notes

## 5.5.0 - 2027-01-01

Back up your server before updating. Replace the old jar with the new one and restart.

### New: three modules

- **Ranks:** ranks with a prefix, colours and rights, for ever, for some days or only in one world. Search for a right, click it, done. Dash explains why a player may do something, and it can take over ranks and players from a LuckPerms export.
- **Teams:** players found a team, invite friends, and get a team chat, a menu and a home. Members cannot hurt each other.
- **Nicknames and Skins:** another name, a random name or another skin. The team still sees who it is. A nickname never shows the real prefix, rank or team tag, and names of known players are refused.

### Better modules

- **Chat Format:** the prefix can come from a permission, from a rank or from the role in Dash, and it can also be shown above the head and in the player list. For a role in Dash, the account must be linked to the Minecraft name.
- **Sidebar:** several boards for worlds and ranks, moving titles, lines that are only there sometimes, and a live preview while you edit.
- **Custom Commands:** a command can now do something in Dash, such as a backup, a restart or the maintenance mode. It only works for players whose own Dash account may do it.
- **Module builder:** cards and blocks for ranks, name tags, nicknames, skins and actions in Dash.

### Fixed

- Sign-in: password managers such as Bitwarden fill in the 6-digit code. Recovery codes have their own field.
- Phone: the page can be scrolled while a text field is open.
- Custom Commands: `{args}` was empty in the texts of your own commands.

### Good to know

- While LuckPerms is on the server, it keeps deciding about rights. The ranks of Dash start to count when you take it off.
- A nickname hides the name in the normal game. Players with a changed game client may still find out who it is.

## 5.4.0 - 2026-12-29

Back up your server before updating. Replace the old jar with the new one and restart.

### New: build your own modules more easily

- **Trails** shows a module as cards joined by lines. You follow the trail from the start to the result, a check splits into Yes and No, and a click on a card opens its settings in plain words. It works on a phone too.
- **Blocks** shows the same module as blocks to put together, like in Scratch. Switch between Trails, blocks and the file whenever you want. Nothing gets lost.
- **More in the simple builder:** more starts, conditions and actions, still without anything to learn.
- **24 new events**, for example mining, placing, crafting, fishing, eating, picking up, fighting, reaching a level, day and night, or entering an area.
- **New steps:** place blocks, call monsters, boss bars, loops, waiting for later, your own steps, signals between parts of a module and messages to Discord.
- **Examples** you can open and change: treasure hunt, boss fight, chat quiz, king of the hill, wheel of fortune, protected area, elevator and more.
- **Easy to find:** the builder has its own entry in the sidebar, and **Open Trails** is at the top of the modules page.

As before, only the main admin can build modules, and you can try each one alone before everyone gets it. Modules that use the new steps need 5.4 or newer.

### Fixed

- The sidebar marks only the page you are on. On the page of a module, "All modules" was marked as well.
- "What's new" is easy to read on phones. The texts were squeezed into a narrow column.

## 5.3.0 - 2026-12-29

Back up your server before updating. Replace the old jar with the new one and restart.

### New: modules

23 features are now inside Dash. All of them are off until you switch them on, no restart is needed, and you find them at the end of the sidebar.

- **Team:** vanish, freeze, fly and speed, heal, feed and god, staff chat
- **Travel:** spawn, homes, warps, teleport requests, back and random teleport
- **Players:** kits, daily rewards, private messages, AFK, welcome texts
- **Look:** chat format, sidebar, tab list, server menu
- **Money:** economy and a shop to click on
- **More:** your own commands, sleep vote

What you can do with them:

- **Sets** switch on several modules that belong together with one click.
- **Try it alone first:** a module works only for the players you choose until you switch it on for everyone.
- **You decide who may use each command**, and you can change every text players see.
- **Build your own** in the panel, with clicks instead of code, or as a JSON file. The guide is on the modules page. A module can only do what its page shows, and Dash switches it off when it keeps failing.
- **The same on all servers:** money, daily rewards, kits, vanish and private messages can be shared between servers. This needs NeoDash 3.2.0.
- **Commands another mod has too:** they stay with that mod, and players can use `/dash:<command>`. One click gives them to the module, another click gives them back.

### Fixed

- The chat filter no longer takes the English words "title" and "titles" and the Dutch words "negeer" and "negeren" for insults.
- The title of the browser tab was sometimes translated twice.

## 5.2.4 - 2026-12-28

Back up your server before updating. Replace the old jar with the new one and restart.

### Security

Please update if other people have access to your panel. All of these needed a signed-in account.

- The file manager no longer opens Dash's own folder. Its files with accounts, tokens and the bridge secret could be read with the files right alone.
- Only the main admin can change the connection to NeoDash (bridge secret, address, on/off).
- Addresses inside a NeoDash sign-on link are only saved when NeoDash signed them or when they belong to the NeoDash that is already set.
- `/dash` commands in the web console and in scheduled tasks need the main admin. Switching on a stored command task needs the same rights as typing the command.
- A new account cannot use the name of an existing one in different upper and lower case.
- Unknown addresses no longer show the dashboard to accounts without the right to see it.

If somebody you do not fully trust had the files right, change the bridge secret afterwards on the page **Secret rotation**.

### New

- **Server console:** the main admin chooses which Dash actions appear in the Minecraft console (Mod settings, Server console). From now on only security, problems, restarts and updates are shown; everything else can be switched on. The audit log and Discord still receive everything.
- **Setup remembers:** the Setup button in the sidebar skips what is already set up. The Setup button on a page such as Ban appeals only sets up that page.

### Fixed

- **Restarts with NeoDash:** a restart from the panel starts the server again when NeoDash runs it. This needs NeoDash 3.1.1, and the server has to be started once from NeoDash after that update.
- The "What's new" window opens once per version and account, not on every page.
- Switches, sliders, check boxes, chips and numbers in circles line up on every page, on phones too.

## 5.1.3 - 2026-12-27

Back up your server before updating. Replace the old jar with the new one and restart.

### Offsite backups and Google Drive

- Added the required **Branding** step (home page URL, privacy policy URL and matching authorized domain) to the Google Drive setup guide before **Publish app**, plus a note when a project already has a sign-in page.
- Fixed the Google device code box layout so 12-character codes stay cleanly inside the card in narrow and split-screen windows.
- Fixed Offsite page formatting: long headings hyphenate cleanly instead of breaking mid-word, the 4-step protection strip wraps cleanly on narrower cards, and long badges wrap inside Step 2 cards.
- Cleared stale failed restore-test warnings when enabling offsite backups or switching targets, and added automatic page refresh while an upload or restore test is running.
- Fixed German wording on the Offsite hero (`0 hochgeladen`, `Bestanden gerade eben`).

## 5.1.2 - 2026-12-27

Back up your server before updating. Replace the old jar with the new one and restart.

### Dash sets itself up

- New setup assistant: answer a few simple questions and Dash changes the settings itself. It shows the plan first, reports every change and can undo the whole run.
- It leads you through all player pages: the questions and rules of the whitelist application, what the status page shows, how support tickets and ban appeals work, and the name and address of your website. A picture beside the questions shows what players will see.
- Admins can use all of it, not only the main admin. The main admin can reserve it on Status page, Public website.
- It starts by itself after the first registration, opens from the "Setup" button at the top of every page and does not reload the panel. Each part can be set up on its own, as often as you like.

### Sign in with NeoDash as the main admin

- The main admin can link a NeoDash account with their own account on the Security page. Whoever comes in through that NeoDash account is signed in as the main admin; the second account in Dash is deleted. It needs the password and, when set up, the second step, and can be removed at any time.
- Protect that NeoDash account with two-factor login: it then has full control of the server.

### Graphs

- The Graphs page now explains what happened: a short summary, players, lag, restarts, backups and changes on one time line, the quietest hours, and an estimate of how many players the server can take.
- TPS, MSPT, RAM and CPU show the worst moments, not only averages. Gaps in the data stay gaps.

### Offsite backups

- New page and a step-by-step guide for folder, S3 storage and Google Drive. It names every click and checks each step.
- Google Drive now works with a normal Google account, also gmail.com: sign in with a short code and Dash makes its own folder. Service accounts stay available for Google Workspace shared drives.

### Teleport

- The map on the teleport page shows the real ground. A click picks a spot with a safe height. Players on the map are markers and no longer in the way.

### Pages redrawn

- Journal, Learning, Custom rules and Settings on the Intelligence page, and the mod updates page.
- "What's new" at the top of every page shows the changes of the last releases.

### Fixed

- The address in links for players follows when the player pages move to their own port or back.
- A NeoDash sign-in link with a time slightly in the future could be used twice. Used links are now remembered long enough.

## 5.1.1 - 2026-12-26

- Health, hunger and the Attributes tab stay visible when the ender chest of a player is open.
- Switching from Attributes straight to the ender chest opens the ender chest.

## 5.1.0 - 2026-12-26

Dash 5.1 brings Minecraft 26.4, full Spigot and CraftBukkit support, a guided setup and most of what the community asked for since 5.0.

Back up your server before updating. Replace the old jar with the new one and restart.

### Minecraft 26.4 and 26.4.1

- FabricDash and ForgeDash (NeoForge) have native builds for Minecraft 26.4 and 26.4.1; Dash runs on Paper, Purpur, Spigot and CraftBukkit 26.4.1. Requested in Dash issue #10.
- Paper and NeoForge only offer beta builds for 26.4.x so far.

### Spigot and CraftBukkit

- Dash now works fully on plain Spigot and CraftBukkit. In 5.0 the panel started there, but chat moderation and the feature modules did not.
- `/dash` in the game keeps its colours and clickable buttons on both.

### Guided setup and documentation

- New setup guide: a "Set up" button on every page that has one leads you step by step to the real fields. You can repeat it whenever you want.
- Choose the visible pages (Light, Normal, Full) at any time under Settings, Pages.
- New documentation in the [docs folder](https://github.com/Framepersecond/Dash/tree/main/docs): public pages, reverse proxy, tickets, whitelist applications, appeals, chat moderation, backups, two-factor login and more. Requested in Dash issue #9.

### Requested in Dash issue #8

- Players: edit single inventory slots, items with name, lore, enchantments and components, stacks above 64, attributes, health, hunger and saturation.
- Entities: a list of all entities with filters, a map, a cleanup suggestion and removal by radius or type. Named and otherwise protected entities are kept unless you say so.
- Game rules: every rule the server knows, plus your own switches that run one command for on and one for off.
- Navigation in groups that every user can rearrange, hide or sort into own categories, and colour themes.
- `/dash` is a menu with clickable links.
- Plugins can be installed without the trial run, and the page no longer reloads while a trial runs.
- Fixed: settings such as webhooks were not saved; the player viewer showed Steve instead of the real skin.

### Chat moderation

- Word presets for several languages with age levels and strictness, and better detection of spelling tricks without blocking normal sentences.

### More tools

- Sign-in alerts, a security check, console history, actions for several players at once, scheduled announcements, backup comparison and display options.

### Languages

- The interface texts are now translated in all 14 languages.

### Security and fixes

- Updated bundled libraries with known vulnerabilities, stricter single sign-on between NeoDash and Dash, a login limiter and protection against unsafe archive paths.
- The number in the server log at startup now always matches the installed version.

### Good to know

- FabricDash and ForgeDash cannot run a trial in the Shadow Boot Lab, and a restart needs a start script or host that starts the server again.
- CraftBukkit has no restart script: a restart from the panel stops the server and your start script, host or NeoDash has to start it again.
- Quilt on Minecraft 26.4.x cannot load the needed Fabric API yet.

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
