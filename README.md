<div align="center">

<img src="app/src/main/res/mipmap-xhdpi/banner.png" alt="Nuvio Glass" width="520" />

# Nuvio Glass

**An unofficial Nuvio One fork featuring a custom glass-inspired interface for Android TV, Google TV and Fire TV.**

[![Latest release](https://img.shields.io/github/v/release/edrcole/nuvio_glass?label=latest&style=for-the-badge)](https://github.com/edrcole/nuvio_glass/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/edrcole/nuvio_glass/total?style=for-the-badge)](https://github.com/edrcole/nuvio_glass/releases)
[![Based on Nuvio One](https://img.shields.io/badge/based%20on-Nuvio%20One-1E293B?style=for-the-badge)](https://github.com/zoga2o3-ops/Nuvio-One)
[![Android TV](https://img.shields.io/badge/platform-Android%20TV-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/edrcole/nuvio_glass)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Overview](#what-is-nuvio-glass) · [Liquid Glass UI](#liquid-glass-ui) · [Custom Pages](#custom-pages-add-new-pages) · [Profiles](#profile-experience) · [Performance](#performance--tv-optimizations) · [Install](#installation) · [Quick Setup](#quick-setup) · [Updates](#automatic-updates--upstream-sync) · [Bugs](#reporting-bugs-and-feature-requests) · [FAQ](#faq) · [Credits & Legal](#credits)

</div>

---

## What is Nuvio Glass

**Nuvio Glass** is a customized Android TV fork built on top of **[Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One)** (and **[Nuvio](https://github.com/NuvioMedia/NuvioTV)**). It keeps the entire Nuvio One ecosystem intact while introducing a **custom glass-inspired interface (Liquid Glass)**, customizable Home-style sections (**Add New Pages**), a redesigned profile experience, and targeted anti-lag optimizations for Android TV remotes and older devices.

### Built-in Ecosystem (Inherited from [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One))
Everything you already get in Nuvio One works out of the box—check the [Nuvio One repository](https://github.com/zoga2o3-ops/Nuvio-One) for full documentation on each module:
- **Nuvio Core**: Home catalogs, Stremio/Nuvio addons, Trakt, Simkl, MDBList, Premiumize, Drive backup, and Dolby Vision / Atmos playback.
- **OneTube**: Built-in ad-free YouTube experience with SponsorBlock, DeArrow, QR sign-in, and channel/feed filters.
- **Music**: Ad-free YouTube Music, Spotify public playlist import, Navidrome/WebDAV servers, local playback, downloads, and synced lyrics.
- **Live TV, Sports & Calendar**: TiviMate-style EPG guide, M3U/Xtream Codes, catch-up, multiview, SMB/local recordings, 160+ sports leagues, and motorsport/event calendars.
- **VPN & Media Servers**: Built-in WireGuard protection (`Off`, `HTTP`, `HTTP + HTTPS`, `Full app`) with phone QR import, plus Plex, Silo, Jellyfin, and Emby support.

---

## Liquid Glass UI

Every Glass element can be toggled individually in **Settings → Appearance → Aspetto Liquid Glass**, so you can customize the look or revert cleanly to standard Nuvio One styling at any time.

- **Dual Rendering Engine**:
  - **Android 13+ (API 33+)**: Real-time refraction, blur, and lens distortion powered by `AndroidLiquidGlass` AGSL shaders.
  - **Android 12 and below (including Android 10)**: Lightweight translucent glass fallback tuned to preserve the Liquid Glass look without overloading older TV GPUs.
- **Surfaces & Navigation**:
  - Translucent **Left Sidebar** and **Top Bar** with smooth pill selection, quick 2nd-profile switcher, and an **Accedi** shortcut directly to QR sign-in when logged out.
  - Liquid Glass styling across **Player controls** (play/pause, subtitles, audio, speed, aspect ratio, source/player switcher, watch party), **Detail hero actions**, **Search**, **Discover dropdowns**, **Sports**, and **Long-press context menus**.
- **Visual Customization**:
  - **Apple TV Poster Cards** with optional border toggle, **Liquid Glass Depth**, **Netflix-style Top 10** rank cards, and **Portrait / Landscape** mode selector.
  - Live **Opacity** and **Tint Color** sliders with real-time preview.
  - Independent toggles for **Liquid Glass Sidebar**, **Buttons**, and **Dropdowns**.

---

## Custom Pages (`Add New Pages`)

Create up to **2 custom Home-style sections** directly from **Settings → Menu & Feature → Pages → + Add New Pages**:

- **Content Filters**:
  - **Category**: `Tutto`, `Film`, or `Serie TV`
  - **Subcategory**: `Tutto`, `Solo animazione`, or `Escludi animazione`
- **Personalization**: Custom title, description, and a grid of 16 sidebar-matching vector icons.
- **Menu Ordering**: Reorder custom pages alongside built-in sections with the standard up/down arrows, or edit/toggle them via the pen button.
- **Per-Page Catalog Management (`Add-on`)**:
  - Dedicated **Riordina cataloghi · [Page Name]** screen under **Add-on**.
  - Reorder, enable, or disable catalogs independently without altering the main **Home**.
  - **Svincola dalla Home** toggle: keep the page synced automatically with Home catalog updates (default), or unlink it to freeze and customize its own catalog list independently.

---

## Profile Experience

- **Redesigned Profile Selection**: Deep dark canvas with adaptive top-down theme glow, Liquid Glass profile bubbles, minimal primary star badge, and a centered single-row layout supporting up to **6 profiles** cleanly (moving `+` below automatically from 4+ profiles).
- **Dynamic Nuvio Glass Branding**: Adaptive `Nuvio Glass` wordmark, launcher icons, and TV banners across all app themes, plus a smooth startup reveal.
- **Quick Profile & QR Access**: Switch profiles directly from the sidebar pill (with avatar previews) or jump straight to QR sign-in when signed out.

---

## Performance & TV Optimizations

- **D-Pad Hold Throttling**: Prevents key-repeat queue flooding when holding directional keys on a TV remote—scrolling stops the instant you release the button and prevents rapid-scroll crashes.
- **Legacy TV Tuning (`Android < 13`)**:
  - Disables heavy per-frame live blur on repeating small elements, profile/settings pills, and during sidebar expansion animations.
  - Uses fast focus transitions and a `120ms` backdrop debounce while scrolling rapidly on Home.
- **Baseline Profile & Background Init**: Ships with an ART baseline profile and offloads heavy Live TV/Sports start-up work to background threads.
- **Zero Playback Compromise**: Video/audio decoding, Dolby Vision/Atmos, frame-rate matching, and streaming pipelines remain 100% untouched from Nuvio One.
- **Optional ADB Speed Compile**: For sideloaded installs, you can force full AOT compilation on your TV:
  ```sh
  adb shell cmd package compile -m speed -f com.nuvio.glass.tv
  ```
  *(See `scripts/adb-speed-compile.sh` and [docs/PERFORMANCE.md](docs/PERFORMANCE.md) for details.)*

---

## Installation

1. Open the **[latest release](https://github.com/edrcole/nuvio_glass/releases/latest)**.
2. Download the APK matching your TV hardware:

   | Device | APK |
   |---|---|
   | Most modern Google TV & Android TV boxes | `nuvio-glass-<VERSION>-arm64-v8a.apk` |
   | Fire TV sticks, older or 32-bit Android TV boxes | `nuvio-glass-<VERSION>-armeabi-v7a.apk` |
   | Not sure (works on all devices, larger file) | `nuvio-glass-<VERSION>-universal.apk` |

   *(Historical releases `v1.0.0`–`v1.1.0` used `app-full-*-release.apk` and `v1.1.1`–`v1.1.3` used `nuvioone-*`.)*

3. Install it using a file manager or an app like **Downloader**, allowing installs from unknown sources when prompted.
4. Requires **Android 7.0+** (Fire OS 6 or newer). Installs under its own package (`com.nuvio.glass.tv`), so it can coexist alongside official Nuvio or Nuvio One.

---

## Quick Setup

1. **Sign in**: Open Nuvio Glass and sign in with your Nuvio account via QR code (or skip and configure addons manually).
2. **Tune Liquid Glass**: Go to **Settings → Appearance → Aspetto Liquid Glass** to adjust opacity, tint color, Apple TV cards, Top 10 cards, and sidebar/button blur.
3. **Create Custom Pages**: Go to **Settings → Menu & Feature → Pages → + Add New Pages** to add dedicated *Movies*, *Series*, or *Animation* sections, then fine-tune their catalogs under **Add-on**.
4. **Set up Nuvio One modules**: Open **OneTube**, **Music**, **Settings → Live TV** (M3U / Xtream / EPG), or **Settings → VPN** (WireGuard `.conf` or phone QR import). For button shortcuts, check [CONTROLS.md](CONTROLS.md).

---

## Automatic Updates & Upstream Sync

- **Upstream Code Sync**: This repository tracks `zoga2o3-ops/Nuvio-One` (`main`) and runs [sync-upstream.yml](.github/workflows/sync-upstream.yml) every **hour** (and manually via **Actions → Sync with Nuvio One**).
- **Safe Branding Protection**: During automatic syncs, only app code updates are merged from Nuvio One—Nuvio Glass's `README.md`, `.github/workflows/`, icons, banners, and app branding are always preserved. If a real conflict ever occurs in app code, the workflow safely aborts without overwriting anything.
- **Updating the App on Your TV**: Whenever a new APK version is published under **[Releases](https://github.com/edrcole/nuvio_glass/releases)**, download and install the new APK over your existing installation to keep all settings, profiles, and data.

---

## Reporting Bugs and Feature Requests

- Before opening a new report, check [existing issues](https://github.com/edrcole/nuvio_glass/issues) to see if it has already been reported.
- Open a **[New Issue](https://github.com/edrcole/nuvio_glass/issues/new)** and include:
  - Your device model and Android/Fire OS version
  - Clear steps to reproduce the issue (and whether it happens with **Liquid Glass** on or off)
  - For crashes, scan the crash screen QR code and paste the details
- Issues unrelated to Nuvio Glass UI/custom pages that also occur in upstream Nuvio One or official Nuvio should be reported to [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One/issues) or [Nuvio](https://github.com/NuvioMedia/NuvioTV/issues).

---

## FAQ

<details>
<summary><b>Does Nuvio Glass come with any movies, channels, or playlists?</b></summary>

No. It is a player only and ships with no media, channels, or content sources. You add your own addons, debrid services, M3U/Xtream playlists, and guides (plus YouTube via OneTube).
</details>

<details>
<summary><b>Does Liquid Glass affect video playback quality or Dolby Vision / Atmos?</b></summary>

No. All Liquid Glass shaders and UI customizations apply strictly to interface surfaces. Video decoding, Dolby Vision/Atmos passthrough, frame-rate matching, and playback pipelines are untouched.
</details>

<details>
<summary><b>Will Liquid Glass lag on older Android TVs (Android 10 / 11 / 12)?</b></summary>

Devices below Android 13 automatically use a lightweight translucent glass fallback instead of heavy per-frame AGSL shaders, combined with D-pad hold throttling and backdrop debounce. You can also toggle individual Glass effects off at any time in **Settings → Appearance → Aspetto Liquid Glass**.
</details>

<details>
<summary><b>How do Custom Pages stay in sync with Home?</b></summary>

By default, custom pages mirror and filter your Home catalogs automatically. Under **Add-on → Riordina cataloghi · [Page Name]**, you can reorder/toggle catalogs for that page or turn on **Svincola dalla Home** to freeze and manage them independently.
</details>

<details>
<summary><b>Will it replace my official Nuvio or Nuvio One app?</b></summary>

No. Nuvio Glass uses its own package ID (`com.nuvio.glass.tv`), so it installs cleanly alongside official Nuvio and Nuvio One without replacing them.
</details>

<details>
<summary><b>Does YouTube appear on Home or share sign-ins with Music?</b></summary>

No by default—OneTube stays in its own section (unless you enable **Continue Watching - OneTube** in **Settings → YouTube**), and OneTube and Music keep separate YouTube logins.
</details>

<details>
<summary><b>Can I record Live TV to a NAS, or use a WireGuard VPN?</b></summary>

Yes. Recordings support local storage, USB drives, and SMB2/3 network shares, and **Settings → VPN** supports importing WireGuard `.conf` files or scanning a QR from your phone with per-profile rules.
</details>

---

## Building from Source

You need **JDK 17** and the **Android SDK**:
1. Copy `local.example.properties` to `local.properties` and configure your API/service keys if needed.
2. Build the full debug or release APK:
   ```sh
   ./gradlew :app:assembleFullDebug
   ```

---

## Credits

- **[Nuvio](https://github.com/NuvioMedia/NuvioTV)** by the NuvioMedia team (Tapframe & contributors) — original app and core platform (GPL-3.0).
- **[NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV)** by `homelessbrian` and contributors — TiviMate-inspired Live TV guide, Sports hub, Calendar, recordings, and On Demand (GPL-3.0).
- **[Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One)** by `zoga2o3-ops` and contributors — OneTube, Music, VPN, Franchise Road Maps integration, and unified Android TV fork that Nuvio Glass is built upon (GPL-3.0).
- **[Jellyfin Doomsday](https://github.com/tjklint/jellyfin-doomsday)** by `tjklint` — Franchise Road Maps data and layout concept (GPL-3.0).
- **[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)** (`backdrop`) by Kyant (`Apache-2.0`) and **[Haze](https://github.com/chrisbanes/haze)** by Chris Banes (`Apache-2.0`) — glass refraction and background blur effects.
- **[SmartTube](https://github.com/yuliskov/SmartTube) / [MediaServiceCore](https://github.com/yuliskov/MediaServiceCore)** by Yurii Liskov (`MIT`) — YouTube playback engine in `mediaservicecore/`.
- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by Kushagra Singh (`GPL-3.0`) — YouTube Music catalog client and Music UI design.
- **[SponsorBlock](https://sponsor.ajay.app)** and **[DeArrow](https://dearrow.ajay.app)** by Ajay Ramachandran and contributors (`CC BY-NC-SA 4.0`).
- **[Game-icons.net](https://game-icons.net)** (`CC BY 3.0`) — Franchise emblem icons by **Delapouite**, **Lorc**, and **Skoll** (see [franchise_emblems_CREDITS.md](app/src/main/assets/licenses/franchise_emblems_CREDITS.md)).
- **Fonts**: **Big Shoulders Display** (`xotypeco/big_shoulders`, `SIL OFL 1.1`), **Schibsted Grotesk** (`SIL OFL 1.1`), **Inter**, **DM Sans**, **Sora** (`SIL OFL 1.1`), and **Open Sans** (`Apache-2.0`).
- **Playback, VPN & Native Engines**: AndroidX Media3 / ExoPlayer (`Apache-2.0`), FFmpeg (`LGPL-2.1+`/`GPL`), `libmpv` / `mpv-android` (`MIT`/`GPL-2.0+`), `libVLC` (`LGPL-2.1+`), `nuvio-libass` (`ISC`/`MIT`), `libdovi` (`MIT`), `nextlib-mediainfo` (`GPL-3.0`), `quickjs-kt` (`MIT`/`Apache-2.0`), `Anime4K` (`MIT`), `AutoEq` (`MIT`) & `Spinorama` (`GPL-3.0`), `sherpa-onnx` (`Apache-2.0`) & `Silero VAD` (`MIT`), `nuvio-usenet-engine` (`GPL-3.0`), `Comskip` (`GPL-3.0`), **WireGuard** (`MIT`), **OpenVPN 2** (`GPL-2.0`) & **OpenVPN 3 Core** (`AGPL-3.0`), **Supabase**, and **Sentry**.
- Sports scores and schedules from ESPN, [TheSportsDB](https://www.thesportsdb.com), [FotMob](https://www.fotmob.com), [WWE.com](https://www.wwe.com), [All Elite Wrestling](https://www.allelitewrestling.com), [TNA Wrestling](https://tnawrestling.com), [Box.live](https://box.live), [BoxingScene](https://www.boxingscene.com), and sporting-events.org.

See **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)** for the full inventory of libraries, licenses, and asset attributions, and **[MODIFICATIONS.md](MODIFICATIONS.md)** for a dated summary of changes in this fork.

> **Non-Affiliation Disclaimer:** This is an **unofficial, independent community fork**. It is **not affiliated with, endorsed by, or sponsored by Apple Inc. (Apple TV / Liquid Glass), Netflix Inc., Google LLC (Android TV / Google TV / YouTube), Amazon (Fire TV), Spotify, NuvioMedia, Nuvio One, NuvioPlusIPTV, SmartTube, SponsorBlock, DeArrow, TiviMate, Plex, Silo, Jellyfin, Emby, or WireGuard**. Please report Nuvio Glass issues here rather than to upstream projects.

---

## Legal

This application is a **client-side media player only**. It does not host, store, index, or distribute any media, and it ships with no TV channels, playlists, or content sources. Users are solely responsible for ensuring they own or are authorized to access any sources they configure. See Nuvio's [legal and DMCA notice](https://github.com/NuvioMedia/NuvioTV#legal--dmca), which applies here as well.

- **License:** Licensed under the **GNU General Public License v3.0** ([LICENSE](LICENSE)). If you distribute modified builds, you must also make their corresponding source code available under GPL-3.0.
- **Privacy:** See [PRIVACY.md](PRIVACY.md).
- **Modifications & Third-Party Notices:** See [MODIFICATIONS.md](MODIFICATIONS.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
