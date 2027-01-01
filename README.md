<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/banner-light.png">
  <img src="docs/images/banner-dark.png" alt="FabricDash. A calm place to run your Fabric server. A quiet landscape of blocks in spring." width="100%">
</picture>

<p align="center">
<a href="#plant-it">Install</a> &nbsp;·&nbsp;
<a href="https://github.com/Framepersecond/Dash/blob/main/docs/README.md">Guides</a> &nbsp;·&nbsp;
<a href="https://github.com/Framepersecond/Dash/blob/main/docs/features.md">All features</a> &nbsp;·&nbsp;
<a href="https://modrinth.com/plugin/dash-dashboard">Modrinth</a> &nbsp;·&nbsp;
<a href="./RELEASE_NOTES.md">Release notes</a>
</p>

<p align="center">
<img src="https://img.shields.io/badge/version-5.5.0-e6a0ba?style=flat-square&labelColor=1a2a2e" alt="version 5.5.0">
<img src="https://img.shields.io/badge/loader-Fabric-e6a0ba?style=flat-square&labelColor=1a2a2e" alt="loader Fabric">
<img src="https://img.shields.io/badge/Minecraft-1.21%20to%2026.4.1-857f7a?style=flat-square&labelColor=1a2a2e" alt="Minecraft 1.21 to 26.4.1">
<img src="https://img.shields.io/badge/Java-21%20%7C%2025-857f7a?style=flat-square&labelColor=1a2a2e" alt="Java 21 | 25">
</p>

<br>

FabricDash is [Dash](https://github.com/Framepersecond/Dash) for Fabric: a web panel that lives inside your server. Drop in one file, open one link, and console, players, files, backups and mods are in your browser, on the desktop and on the phone, in 14 languages. There is no account with us and no extra program.

![The dashboard with tick health, memory, players and the live console, here on Paper.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/dashboard.png)

<p align="center"><i>Five elements. Each has its place, and nothing is in the way.</i></p>

<br>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/wood-light.svg">
  <img src="docs/images/wood-dark.svg" alt="A small tree on raked sand." width="100%">
</picture>

## Wood: let it grow

**26 modules** live inside Dash: ranks, teams, nicknames, vanish, homes, kits, money, a shop, a sidebar and more. All are off until you want them. One click switches one on, without a restart.

- **Try it alone first.** Test a module with a few players before everyone gets it.
- **Build your own** with clicks instead of code, and share it as a small file. **Trails** shows it as cards and lines, or use blocks like in Scratch.
- **One balance on all your servers**, together with NeoDash.

![Module cards with switches: Vanish, Freeze, Fly and Speed, Staff Chat, Spawn, Homes and Warps.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/modules.png)

<details>
<summary>See how a module is built</summary>
<br>

![Trails: a chat quiz as cards joined by lines, with a green Yes and a red No branch.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/module-trails.png)

![The builder: when a new player joins for the first time, then show a text, give items and send a message.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/module-builder.png)

</details>

[How modules work](https://github.com/Framepersecond/Dash/blob/main/docs/modules.md)

<br>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/fire-light.svg">
  <img src="docs/images/fire-dark.svg" alt="A stone lantern glowing at dusk." width="100%">
</picture>

## Fire: keep people warm

A server is the people on it. Open a player to see their sessions, notes and punishments, and help them on the spot.

- **Players**: edit a single slot, health, hunger or attributes, freeze, teleport, mute and ban
- **Chat moderation** that sees through spelling tricks, in ten languages
- **Public pages** for your status, whitelist applications, support tickets and ban appeals

![The inventory editor of a player with hotbar, armor, health and hunger.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/inventory.png)

<br>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/earth-light.svg">
  <img src="docs/images/earth-dark.svg" alt="Stones stacked with care." width="100%">
</picture>

## Earth: ground to stand on

- **Backups** you can browse, compare and restore, on a schedule
- **Encrypted offsite copies** on S3, Google Drive or a folder, with a weekly restore test if you like
- **Files** in the browser: edit, upload, rename and download
- **Guardian** remembers who changed which block and shows a preview before it rolls anything back

![The entity map of a coastal world with animals, monsters, vehicles and four players.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/entities.png)

<br>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/metal-light.svg">
  <img src="docs/images/metal-dark.svg" alt="A bell hanging in a wooden gate." width="100%">
</picture>

## Metal: a quiet guard

- **Two-factor login and passkeys** for everyone on your team
- **Roles and permissions**, session overview and an alert for new devices
- **IP allow-list** that asks first whether you would lock yourself out
- **Signed audit log**: every entry is chained to the one before it

<br>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/images/water-light.svg">
  <img src="docs/images/water-dark.svg" alt="Rings spreading over still water." width="100%">
</picture>

## Water: let it flow

- **Autopilot** explains errors with evidence and suggests the smallest fix. It changes nothing unless you allow it, and everything can be undone.
- **Planned restarts** with a countdown, and a quiet window that waits until nobody is online
- **Lag detective** for the question "why is it slow right now?"
- **Updates** for plugins and mods with a way back
- **Your own AI assistant**, if you want one, through MCP and a token you control. Dash has no built-in AI, and this is off by default.

![The restart planner with a weekly timeline and the next planned restart.](https://raw.githubusercontent.com/Framepersecond/Dash/main/docs/images/restarts.png)

[Every feature in detail](https://github.com/Framepersecond/Dash/blob/main/docs/features.md)

<br>

## Plant it

1. Take the file for your **exact Minecraft version** from the [releases](https://github.com/Framepersecond/FabricDash/releases), for example `fabricdash-mc26.3-5.5.0.jar`, and put it into the `mods` folder, together with [Fabric API](https://modrinth.com/mod/fabric-api).
2. Restart the server once.
3. Run **`/dash register`** as an operator and open the link.

Configuration is in `config/fabricdash/config.yml`, and the web port is `8080`. Set `panel-url` when the public HTTPS address is a different one.

| Command | What it does |
| :--- | :--- |
| `/dash register` | Creates a short-lived setup or registration code |
| `/dash update` | Prepares the newest verified FabricDash release when updates are enabled |
| `/dash port <port>` | Changes the port of the panel |

<details>
<summary>Which file for which version</summary>
<br>

- Minecraft 1.21 through 1.21.11 with the matching `mc1.21.x` artifact and Java 21.
- Minecraft 26.2 with `fabricdash-mc26.2-5.5.0.jar` and Java 25.
- Minecraft 26.3 with `fabricdash-mc26.3-5.5.0.jar` and Java 25.
- Minecraft 26.4 and 26.4.1 with `fabricdash-mc26.4-5.5.0.jar` or `fabricdash-mc26.4.1-5.5.0.jar`, Fabric API 0.170.1+26.4.1 and Java 25.
- Fabric Loader 0.19.5 or newer.

Build one target with `./gradlew build -Pdash_target=1.21.8`, or build and test the full matrix on Windows with `./build-all-targets.ps1`.

</details>

<details>
<summary>What is different from Paper</summary>
<br>

- An update cannot be tested on a copy of the server first. FabricDash says so and never reports a pass; installing needs your explicit confirmation.
- A restart needs a launcher script or host that starts the server again.
- The hints where to apply or appeal in the message when joining is refused are Paper only.
- Chat moderation has no bypass permission; operators can be exempt. Fabric cannot rewrite a message, so it refuses it and sends the censored text as a system line.
- On Windows the update swap completes only after the server process ends.
</details>

<details>
<summary>Everything in the panel</summary>
<br>

| Area | Capability |
|---|---|
| Live operations | TPS, memory, CPU, uptime, online players, console stream and authorized commands. |
| Players | Profiles, notes, freeze, kick, ban, teleport, whitelist and inventory tools. |
| Guardian | Cases, evidence, block/container history, incidents, scores, rollback previews and import tools. |
| Files | Whole-row navigation, upload and folder upload, edit, rename, download and guarded delete. |
| Backups | Verified backups, schedules, retention, restore points, download and delete. |
| Mods | Installed mod inventory, JAR upload, Modrinth browser, startup scan and update hints. |
| Intelligence | Diagnosis, guarded changes, recovery, player care, supply-chain checks and coordinated response. |
| Staff and delivery | Tickets, notes, Discord delivery tests, notifications, graphs and activity. |
| NeoDash bridge | Signed SSO, approval-aware users, HTTPS-aware return links and fleet restart routing. |

</details>

<details>
<summary>Intelligence Center</summary>
<br>

FabricDash 4.3 adds the same complete 25-feature Intelligence layer as Dash, connected to Fabric's real mod inventory, backup, scheduler and server lifecycle services.

| Workspace | Features |
|---|---|
| Investigate | Shadow Boot Lab, Root Cause Explorer, Performance Regression Radar, Plugin/Mod Resource Attribution, Guided Safe Mode, Dependency and Impact Map. |
| Change | State Time Machine, Backup Content Explorer, Adaptive Maintenance Window, Action Guardrails. |
| Players | Player Journey Replay, Support and Appeals Inbox, Cross-Server Player Identity, Player Experience Score. |
| Policy | Just-in-Time Staff Access, Dual-Control Actions, Retention Center. |
| Supply | Supply Chain Center, Config Schema Assistant, Universal Search. |
| Reliability | World Health Center, Storage Intelligence, Service Level Dashboard. |
| Response | Operator War Room, Public Status Page. |

State recovery is staged outside live configuration, verifies archive boundaries, CRC and SHA-256, creates a safety snapshot and can roll moved originals back if a restore fails. Mod supply-chain views correlate Fabric metadata, hashes, duplicate artifacts and dependency impact.

</details>

<details>
<summary>Security</summary>
<br>

FabricDash enforces authenticated sessions, CSRF checks, server-side permissions, bounded inputs, canonical path handling, protected files, guarded archives, SSRF-resistant downloads and audited high-value actions. Intelligence policies can require reasons, verified backups, quiet hours, temporary rights or dual approval.

Use TLS or a trusted reverse proxy and restrict the panel to staff.

</details>

<details>
<summary>Behind a reverse proxy</summary>
<br>

Set `base-path` when the panel is served below a sub-path, for example `/admin`
for `https://example.org/admin/`. Every link, form target and asset URL is then
emitted with that prefix. Configure the proxy to strip the prefix before
forwarding, for example `proxy_pass http://127.0.0.1:8080/` with the trailing slash in
nginx, or Traefik's `StripPrefix` middleware. When `base-path` is left blank, an
`X-Forwarded-Prefix` header sent by the proxy is honoured instead. Forward
`Host` (or `X-Forwarded-Host`) and `X-Forwarded-Proto` so the same-origin checks
see the browser-facing address.

</details>

<details>
<summary>Languages</summary>
<br>

The whole interface is available in **English, German (Deutsch), Spanish (Español), French (Français), Italian, Portuguese, Dutch, Polish, Turkish, Russian, Japanese, Korean, Simplified Chinese (简体中文) and Traditional Chinese (繁體中文)**.

- Pick a language from the translate button in the top bar (or the drawer on phones), in *Settings → Language*, or choose **Automatic** to follow the browser. The sign-in page follows the browser or the last choice too.
- Every user keeps their own choice; it is saved with the account and a `dash_lang` cookie.
- Translations ship as one dictionary per language (`web/i18n/<code>.json`), served as an immutable, content-hashed asset, so a page only loads the language it needs.
- German, Spanish, French and both Chinese variants are translated by hand end to end; the other languages are hand-translated for all labels and buttons, with long explanatory sentences machine-translated with MADLAD-400 (Apache-2.0) and checked for placeholders. Anything still untranslated falls back to English.

</details>

<details>
<summary>How FabricDash grew</summary>
<br>

- **4.0:** introduced the shared fluid motion layer, paged Guardian, whole-row file interaction, in-place uploads, Fabric update flows and improved NeoDash handoff.
- **4.1:** completed Staff, delivery, profiler and Doctor workflows; hardened backups and path handling; preserved sessions and tested every visible beta selection.
- **4.2:** added persistent maintenance, incident, recovery, drift, compatibility, capacity, permission and automation workflows.
- **4.3:** adds 25 Intelligence features, transactional state recovery, action guardrails, service health publishing, strict validation and smoother page swaps.
- **4.4:** ports FabricDash to the official 26.2 namespace, Java 25, Fabric Loader 0.19.3 and Fabric API 0.158.0; Operations is removed in favor of Intelligence.
- **4.5:** restores native artifacts for every Minecraft 1.21 patch and 26.2, adds Dash AI, and expands English and Spanish across the current interface.
- **4.5.1:** adds a native Minecraft 26.3 artifact (Fabric API 0.160.7+26.3, Loom 1.17.21, Java 25) alongside the existing targets.
- **5.1:** adds native Minecraft 26.4 and 26.4.1 artifacts, the guided setup and the player and entity tools.

</details>

## One family

| Project | For | In the picture |
| :--- | :--- | :--- |
| **[Dash](https://github.com/Framepersecond/Dash)** | Paper, Purpur, Spigot, CraftBukkit | the garden |
| **[FabricDash](https://github.com/Framepersecond/FabricDash)** | Fabric | the same garden in spring |
| **[ForgeDash](https://github.com/Framepersecond/ForgeDash)** | NeoForge | the same garden in autumn |
| **[NeoDash](https://github.com/Framepersecond/NeoDash)** | all your servers from one place | the shore they share |

## Thank you

Dash is partnered with **EmeraldHost**, a Minecraft server host. The code **Frxme10** gives you **10% off** your server.
If Dash saves you time, you can [buy me a coffee](https://buymeacoffee.com/frxme). Thank you!

<p align="center"><sub>FabricDash 5.5.0 · GNU Affero General Public License v3.0 · <a href="https://github.com/Framepersecond/FabricDash/issues">Report an issue</a></sub></p>
