<div align="center">

<img src="app/src/main/res/mipmap-xhdpi/banner.png" alt="Nuvio Glass" width="520" />

# Nuvio Glass

**Apple TV / Liquid Glass edition of Nuvio One for Google TV, Android TV and Fire TV.**

[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Based on Nuvio One](https://img.shields.io/badge/based%20on-Nuvio%20One-1E293B?style=for-the-badge)](https://github.com/zoga2o3-ops/Nuvio-One)
[![Android TV](https://img.shields.io/badge/platform-Android%20TV-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/edrcole/nuvio_glass)

[What is Nuvio Glass](#what-is-nuvio-glass) · [Liquid Glass UI](#liquid-glass-ui) · [Custom Pages](#custom-pages-add-new-pages) · [Profile Experience](#profile-experience) · [TV Optimizations](#android-tv-optimizations) · [Upstream Sync](#syncing-with-nuvio-one) · [Credits & License](#credits--license)

</div>

---

## What is Nuvio Glass

**Nuvio Glass** is a customized fork built on top of **[Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One)** (and **[Nuvio](https://github.com/NuvioMedia/NuvioTV)**), keeping all core features intact (Stremio/Nuvio addons, Live TV, Sports, Calendar, OneTube, Music, WireGuard VPN, Trakt/Simkl/MDBList sync, Dolby Vision/Atmos playback) while introducing a dedicated **Apple TV / Liquid Glass** interface, custom Home-style sections, and targeted performance tuning for Android TV devices.

Every Glass feature can be toggled individually in **Settings → Appearance → Aspetto Liquid Glass**, allowing you to switch cleanly back to standard Nuvio One styling at any time.

---

## Liquid Glass UI

- **Dual Rendering Engine**:
  - **Android 13+ (API 33+)**: Real-time refraction & lens distortion powered by `AndroidLiquidGlass` AGSL shaders.
  - **Android 12 and below (including Android 10)**: Lightweight translucent glass fallback tuned to preserve the exact Liquid Glass look without overloading older TV GPUs.
- **Navigation & Surfaces**:
  - Translucent Liquid Glass **Left Sidebar** and **Top Bar** with smooth pill selection, quick 2nd-profile switch, and **Accedi** shortcut directly to QR sign-in when logged out.
  - Liquid Glass styling across **Player controls** (play/pause, subtitles, audio, speed, aspect ratio, source/player switcher, watch party), **Detail hero actions**, **Search**, **Discover dropdowns**, **Sports**, and **Long-press context menus**.
- **Customization (`Aspetto Liquid Glass`)**:
  - **Apple TV Poster Cards** with optional border toggle, **Liquid Glass Depth**, **Netflix-style Top 10** rank cards, and **Portrait / Landscape** mode selector.
  - Real-time **Opacity** and **Tint Color** controls with live preview.
  - Independent toggles for **Liquid Glass Sidebar**, **Buttons**, and **Dropdowns**.

---

## Custom Pages (`Add New Pages`)

Create up to **2 custom Home-style sections** directly from **Settings → Menu & Feature → Pages → + Add New Pages**:

- **Content Filtering**:
  - **Category**: `Tutto`, `Film`, or `Serie TV`
  - **Subcategory**: `Tutto`, `Solo animazione`, or `Escludi animazione`
- **Full Customization**: Custom name, description, and a grid of 16 sidebar-matching vector icons.
- **Menu Ordering**: Move custom pages up or down alongside built-in sections using the standard reorder arrows, or toggle/edit them with the pen button.
- **Per-Page Catalog Management (`Add-on`)**:
  - Dedicated **Riordina cataloghi · [Page Name]** screen under **Add-on**.
  - Reorder or enable/disable catalogs independently without modifying the main **Home**.
  - **Svincola dalla Home** switch: keep the page automatically synced with Home updates (default) or freeze its current catalogs to make it completely independent.

---

## Profile Experience

- **Redesigned Profile Selection**: Deep dark background with adaptive top-down theme glow, Liquid Glass profile bubbles, minimal primary star badge, and centered single-row layout supporting up to **6 profiles** cleanly (with `+` automatically moving below from 4 profiles).
- **Dynamic Nuvio Glass Branding**: Adaptive `Nuvio Glass` wordmark and launcher/TV banners across all app themes, plus smooth startup reveal.
- **Quick Profile & QR Access**: Switch between profiles directly from the sidebar pill (with avatar previews) or jump straight to QR sign-in when signed out.

---

## Android TV Optimizations

- **D-Pad Hold Throttling**: Prevents key-repeat queue flooding when holding down directional keys on a remote—scrolling stops the instant you release the button and prevents rapid-scroll crashes.
- **Legacy TV Tuning (`Android < 13`)**:
  - Disables live per-frame blur on repeating small elements, profile/settings pills, and during sidebar expansion animations.
  - Uses fast focus transitions and a `120ms` backdrop debounce while scrolling rapidly on Home.
- **Zero Playback Compromise**: Video/audio decoding, Dolby Vision/Atmos, frame-rate matching, and streaming pipelines remain 100% untouched from Nuvio One.

---

## Syncing with Nuvio One

This repository tracks `zoga2o3-ops/Nuvio-One` as `upstream` and includes `.github/workflows/sync-upstream.yml` to automatically merge upstream updates into `custom` when there are no conflicts.

---

## Credits & License

- **[Nuvio](https://github.com/NuvioMedia/NuvioTV)** by NuvioMedia — original app and core platform
- **[Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One)** by `zoga2o3-ops` — OneTube, Music, VPN, and unified TV fork
- **[NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV)** by `homelessbrian` — Live TV, Sports, Calendar, and On Demand
- **[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)** by Kyant — AGSL Liquid Glass rendering library

Licensed under the **GNU General Public License v3.0** ([LICENSE](LICENSE)).
