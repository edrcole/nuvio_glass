# Modifications Notice (`edrcole/nuvio_glass`)

In accordance with **Section 5(a) of the GNU General Public License, version 3 (GPL-3.0)**, this document provides prominent notice that this software has been modified from its upstream works, together with relevant dates and a summary of changes.

- **Repository:** `https://github.com/edrcole/nuvio_glass`
- **Active branch:** `custom`
- **Fork creation date:** `2026-12-28` (initial commit `172e7630e`, `"Nuvio Glass: Liquid Glass UI, branding, custom pages and TV optimizations"`)
- **Maintainer of this fork:** `edrcole`
- **License:** GNU General Public License v3.0 ([LICENSE](LICENSE))

> **Attribution & Non-Exclusivity Notice:** `edrcole` does **not** claim exclusive ownership of the codebase. Most of the core application, media engines, Live TV, IPTV, VPN, Usenet, DVR, and plugin systems originate from the upstream GPL-3.0 projects listed below and their respective contributors.

---

## Upstream Derivation Chain

1. **NuvioTV** — `NuvioMedia/NuvioTV` (GNU GPL-3.0)
2. **NuvioPlusIPTV** — `homelessbrian/NuvioPlusIPTV` (GNU GPL-3.0)
3. **Nuvio One** — `zoga2o3-ops/Nuvio-One` (GNU GPL-3.0)
4. **Nuvio Glass** — `edrcole/nuvio_glass` (GNU GPL-3.0, this fork)

---

## Upstream Versions Imported

| Date | Commit / Tag | Upstream Version / Event |
| :--- | :--- | :--- |
| `2026-12-28` | `172e7630e` | Initial Nuvio Glass fork branched from `zoga2o3-ops/Nuvio-One` |
| `2026-12-28` | `c08f270e7` | Upstream sync with `zoga2o3-ops/Nuvio-One` (preserving Nuvio Glass branding) |
| `2026-12-29` | `b5c3ed57b` | Merged `zoga2o3-ops/Nuvio-One` `1.2.0-beta.8.2` preserving Nuvio Glass features and branding |
| `2027-01-01` | `upstream-beta91` | Merged `zoga2o3-ops/Nuvio-One` `1.2.0-beta.9.1` (Launcher, Wear OS/Phone remote, Kids profile, My Files, DirectMux, Even Out Volume & Boost, OneTube/Music/Sports updates) preserving Nuvio Glass UI, Search, Calendar, Library, Custom Pages, and default layout |

---

## Summary of Original Modifications by `edrcole`

The following areas were added or modified in `edrcole/nuvio_glass`:

- **Liquid Glass UI & Visual Redesign (`2026-12-28` – `2026-12-30`):**
  - Custom glass-inspired sidebar, top pill navigation, and Android 14+ / legacy refractive glass controls built using `Kyant0/AndroidLiquidGlass` (`backdrop`) and `Haze`.
  - Apple-TV-inspired card styling option for Home, Franchise Road Maps, Library, and Search carousels.
  - Redesigned Search screen (Netflix-inspired layout with Curio suggested searches and smooth Explore transition) and pinned Search toggle in Menu & Features.
  - Redesigned Library (Saved / Downloads / Cloud top switcher, Liquid Glass filter/sort overlays, download drawer transition) and Calendar (Lista / Week / Month views, full-bleed hero artwork, Liquid Glass controls).
  - Animated Nuvio Glass startup splash screen (`StartupSplashScreen.kt`) with theme-aware glow.
  - Background inactivity auto-refresh behavior (5-minute timeout).
- **Application Identity, Packaging & Updater (`2026-12-29` – `2026-12-30`):**
  - Independent Android `applicationId` (`com.nuvio.glass.tv` for release, `com.nuvio.glass.tv.test` for test builds).
  - Nuvio Glass icons, TV banners, wordmarks, and strings.
  - In-app GitHub Releases updater configured to track `edrcole/nuvio_glass`.
  - Automated upstream sync and release workflows in `.github/workflows/`.
- **Compliance & Legal Documentation (`2026-12-30`):**
  - Added `MODIFICATIONS.md`, `THIRD_PARTY_NOTICES.md`, updated `PRIVACY.md`, `CONTRIBUTING.md`, `README.md`, `LicensesAttributionsScreen.kt` (with offline license viewer), and upstream sync protection rules.

---

## Inherited Upstream Features (Preserved)

All core features inherited from `NuvioTV`, `NuvioPlusIPTV`, and `Nuvio One` remain intact, including:
- Addon / Stremio-compatible & plugin streaming engine (`NuvioTV`)
- Live TV, EPG, Sports scores/standings, and DVR/Comskip (`NuvioPlusIPTV` / `Nuvio One`)
- OneTube (`SmartTube` / `MediaServiceCore`), Music & Spotify/Drive integrations (`Nuvio One`)
- Franchise Road Maps (`Jellyfin Doomsday` / `Nuvio One`)
- Custom Pages, Curio recommendations, Audio Sync (`sherpa-onnx` / `Silero VAD`), Usenet (`nuvio-usenet-engine`), and Playback VPN (`WireGuard` / `OpenVPN`)

---

## Release History (`edrcole/nuvio_glass`)

| Version | Date | Commit | Notes |
| :--- | :--- | :--- | :--- |
| `v1.0.0` | `2026-12-28` | `05b3cb2` | Initial Nuvio Glass release |
| `v1.0.1` | `2026-12-29` | `507ff27` | Point in-app updater to `edrcole/nuvio_glass` |
| `v1.0.2` | `2026-12-29` | `96cfd4b` | Unique `com.nuvio.glass.tv` applicationId |
| `v1.1.0` | `2026-12-29` | `0d611e5` | Merged `Nuvio-One` `1.2.0-beta.8.2` + Nuvio Glass features |
| `v1.1.1` | `2026-12-29` | `dd52718` | Restored Nuvio Glass icons/wordmark, persistent Liquid Glass sidebar, custom page reorder fix |
| `v1.1.2` | `2026-12-30` | `8adc2b4` | Player & Library Liquid Glass, Apple TV franchise cards, Calendar segmented bars |
| `v1.1.3` | `2026-12-30` | `630f80c` | Netflix-style Search + Curio, Pin Search, Library & Calendar Liquid Glass redesign, Franchise inset |

| `v1.1.4` | `2026-12-30` | `27718af` | Unified Liquid Glass UI components, Netflix+Curio Search with Mic/Explore, Custom Page keyboard & catalog reorder fixes, Library & Calendar refinements |
| `v1.1.5` | `2026-12-31` | `340bb50` | Crystal-clear Liquid Glass, centered pill buttons, Liquid Glass Rate & choices, fixed Netflix Search + vertical Curio posters, Calendar LayerBackdrop + Filtri + expandable List rows |
| `v1.1.6` | `2027-01-01` | — | Merged `zoga2o3-ops/Nuvio-One` `1.2.0-beta.9.1` (Launcher, Phone/Wear OS remote, Kids profile, My Files, DirectMux, Volume Boost, OneTube/Music/Sports updates) while keeping Nuvio Glass UI & default layout |
