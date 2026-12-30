# Nuvio Glass Privacy Policy

**Last updated:** December 30, 2026

Nuvio Glass (`edrcole/nuvio_glass`, package ID `com.nuvio.glass.tv`) is an unofficial, open-source community fork of **Nuvio One** (`zoga2o3-ops/Nuvio-One`) and **NuvioTV** (`NuvioMedia/NuvioTV`).

This Privacy Policy explains how Nuvio Glass handles your information and which external or upstream services the application may contact.

---

## 1. Who Maintains Nuvio Glass

- **Maintainer:** `edrcole` (`https://github.com/edrcole/nuvio_glass`)
- **Privacy contact:** `edrcole1@gmail.com`

Nuvio Glass does **not** operate proprietary analytics servers, advertising networks, or user-tracking databases controlled by `edrcole`.

---

## 2. Data Stored Locally on Your Device

Most configuration and playback state is stored locally on your Android TV / Google TV / Fire TV device (via Android DataStore and Android Keystore), including:
- UI preferences, custom pages, theme/Liquid Glass settings, and addon URLs.
- Playback history, library bookmarks, and downloaded media (when saved locally).
- **VPN profiles (`vpn-android`):** WireGuard and OpenVPN profiles (and optional service credentials) are encrypted locally using the **Android Keystore**.

---

## 3. Upstream & Third-Party Services (Optional / Feature-Triggered)

Because Nuvio Glass is a fork of Nuvio One and NuvioTV, certain optional features connect to upstream infrastructure or third-party services when you choose to use them:

### A. Nuvio Account & Supabase Sync (`api.nuvio.tv`)
- If you sign in with a Nuvio account, authentication and profile sync use the upstream Nuvio Supabase backend (`api.nuvio.tv`), which is operated by the upstream NuvioTV maintainers—not by `edrcole`.

### B. Setup Sync & Franchise Road Maps (Cloudflare Workers)
- **Live TV Setup Sync:** By default (`LIVETV_SYNC_URL`), Setup Sync uses the upstream Cloudflare Worker (`nuvioone-sync.nuviotv-sync.workers.dev` / Cloudflare D1) to transfer settings, addons, and encrypted VPN profile envelopes between devices when you initiate a sync.
- **Franchise Road Maps Sharing:** By default (`ROAD_MAPS_URL`), sharing or importing custom road maps uses the upstream Cloudflare Worker (`nuvioone-roads.zoga2o3.workers.dev`).

### C. Google Drive (Optional Backup & Music Upload)
- If you connect Google Drive (`MusicDriveUploader` or backup), the app uses Google's OAuth 2.0 device flow (`oauth2.googleapis.com`) with scope `openid email https://www.googleapis.com/auth/drive.file`, granting access only to files created or opened by the app in your Drive. Tokens are stored locally on your device and can be revoked at any time from your Google Account or inside app settings.

### D. Crash Reporting & Diagnostics (Sentry — Optional)
- Crash reporting via Sentry (`SentryInitializer`) is controlled by the in-app diagnostics setting (`SentrySettingsDataStore`) and is only active if a Sentry DSN is configured in the build.
- When active, Nuvio Glass disables default PII (`isSendDefaultPii = false`), disables screenshots (`isAttachScreenshot = false`), disables view hierarchy (`isAttachViewHierarchy = false`), disables performance tracing (`tracesSampleRate = 0.0`), and strips `request` and `user` objects before sending technical error reports (`application_id`, `flavor`, `build_type`, `version`).

### E. Metadata, Tracking, Music, YouTube & Updates
Depending on the features you enable or open, the app makes direct requests from your device to:
- **Catalog & Ratings:** TMDB, IMDb non-commercial datasets, IntroDB, Seekr.
- **Trackers (opt-in login):** Trakt, Simkl, MDBList, AniList.
- **YouTube / OneTube & Music:** YouTube (via `MediaServiceCore`), SponsorBlock (`sponsor.ajay.app`), DeArrow (`dearrow.ajay.app`), Spotify (OAuth PKCE / web client).
- **Live TV & Sports:** Public sports scoreboard feeds (ESPN, `sporting-events.org`, and upstream `zoga2o3-ops/nuvioone-sports-data`) and user-configured IPTV/EPG playlists.
- **In-App Updater:** Checks GitHub Releases on `https://github.com/edrcole/nuvio_glass` to notify you of new Nuvio Glass versions.

Each third-party service is governed by its own privacy policy and terms of service.

---

## 4. Data Retention & Deletion

- **Local data:** You can clear app data or uninstall Nuvio Glass at any time from Android TV settings to remove all locally stored preferences, cache, and Keystore-encrypted VPN profiles.
- **Third-party accounts:** You can sign out or revoke OAuth access directly in each provider's settings (Google, Trakt, Simkl, Spotify, AniList).
- **Upstream Nuvio accounts:** Account deletion requests for `api.nuvio.tv` are governed by the upstream NuvioTV service.

---

## 5. Contact

For privacy questions specific to the **Nuvio Glass** fork (`edrcole/nuvio_glass`), contact: **edrcole1@gmail.com**.
