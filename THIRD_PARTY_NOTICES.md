# Third-Party Notices & Attributions

Nuvio Glass (`edrcole/nuvio_glass`) is licensed under the **GNU General Public License v3.0 (GPL-3.0)** ([LICENSE](LICENSE)), inherited from its upstream projects.
Individual third-party libraries, fonts, native engines, and assets retain their own original licenses and copyright notices as listed below. Placing them in this repository does **not** relicense third-party non-GPL components under GPL-3.0 where their own licenses apply.

---

## 1. Upstream Derivation Chain

| Project | Author / Maintainer | License | Repository |
| :--- | :--- | :--- | :--- |
| **NuvioTV** | NuvioMedia (Tapframe & contributors) | GNU GPL-3.0 | `https://github.com/NuvioMedia/NuvioTV` |
| **NuvioPlusIPTV** | homelessbrian & contributors | GNU GPL-3.0 | `https://github.com/homelessbrian/NuvioPlusIPTV` |
| **Nuvio One** | zoga2o3-ops & contributors | GNU GPL-3.0 | `https://github.com/zoga2o3-ops/Nuvio-One` |

---

## 2. UI, Design & Feature Components

| Component | Author / Copyright | License | Official Repository | Version / Path | Modifications / Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **AndroidLiquidGlass (`backdrop`)** | Kyant (`Kyant0`) | Apache-2.0 | `https://github.com/Kyant0/AndroidLiquidGlass` | `io.github.kyant0:backdrop:1.0.6` | Used for Liquid Glass refraction/backdrop effects |
| **Haze** | Chris Banes | Apache-2.0 | `https://github.com/chrisbanes/haze` | `dev.chrisbanes.haze:haze-android:1.7.2` | Used for background blur effects |
| **Jellyfin Doomsday** | tjklint | GNU GPL-3.0 | `https://github.com/tjklint/jellyfin-doomsday` | `app/src/main/java/com/nuvio/tv/franchise/`, `app/src/main/assets/licenses/franchise_roadmaps_NOTICE.md` | Franchise Road Maps adapted in `FranchiseHomeRow.kt` for Liquid Glass / TV UI |
| **SmartTube / MediaServiceCore** | Yurii Liskov (`yuliskov`) | MIT | `https://github.com/yuliskov/SmartTube` | `mediaservicecore/` | Embedded YouTube engine powering OneTube (`LICENSE-MediaServiceCore`, `LICENSE-SharedModules`) |
| **BitChord** | Kushagra Singh (`kushagrasinghx`) | GNU GPL-3.0 | `https://github.com/kushagrasinghx/BitChord` | `app/src/main/java/com/nuvio/tv/music/` | Music section inspiration/logic |
| **SponsorBlock** | Ajay Ramachandran & contributors | CC BY-NC-SA 4.0 (data) | `https://sponsor.ajay.app` | API integration in `youtube/` | Non-commercial data license; attribution in-app |
| **DeArrow** | Ajay Ramachandran & contributors | CC BY-NC-SA 4.0 (data) | `https://dearrow.ajay.app` | API integration in `youtube/` | Non-commercial data license; attribution in-app |
| **Anime4K** | bloc97 | MIT | `https://github.com/bloc97/Anime4K` | `app/src/main/assets/licenses/anime4k_NOTICE.md` | GLSL shaders for mpv upscaling |
| **AutoEq & Spinorama** | Jaakko Pasanen (AutoEq); Pierre Aubert (Spinorama) | MIT / GNU GPL-3.0 | `https://github.com/jaakkopasanen/AutoEq`, `https://github.com/pierreaubert/spinorama` | `app/src/main/assets/licenses/equalizer_NOTICE.md` | Headphone EQ presets |
| **Multiplatform Markdown Renderer** | Mike Penz | Apache-2.0 | `https://github.com/mikepenz/multiplatform-markdown-renderer` | `0.33.0` | In-app markdown rendering |

---

## 3. Media Playback, Native Libraries & Prebuilt AARs (`app/libs/`, `native/`)

| Component | Original Project / Author | License | Official Repository | Version / Path | Notes & Source Availability |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **AndroidX Media3 (ExoPlayer fork)** | Google / AndroidX + NuvioMedia | Apache-2.0 | `https://github.com/androidx/media` | `1.8.0` (`app/libs/lib-{common,datasource,datasource-okhttp,exoplayer,exoplayer-hls,extractor,ui}-release.aar`) | Prebuilt AARs inherited from upstream without internal `NOTICE`; see `app/libs/README.md` |
| **Media3 AV1 / IAMF / MPEG-H Decoders** | Google / AndroidX | Apache-2.0 / BSD-3-Clause | `https://github.com/androidx/media` | `app/libs/lib-decoder-{av1,iamf,mpegh}-release.aar` | Prebuilt JNI decoder AARs (`libgav1JNI.so`, `libiamf.so`, `libmpeghJNI.so`) |
| **Media3 FFmpeg Decoder** | FFmpeg Project / AndroidX Media3 | LGPL-2.1+ / GPL (depends on build flags) | `https://github.com/androidx/media` & `https://ffmpeg.org` | `app/libs/lib-decoder-ffmpeg-release.aar`, `ffmpeg-decoder-downmix/` | See `app/libs/README.md` and `ffmpeg-decoder-downmix/NOTICE.md` |
| **nuvio-engine-android** | NuvioMedia | Inherited from `NuvioTV` (GPL-3.0) | `https://github.com/NuvioMedia` | `app/libs/lib-nuvio-engine-android-0.1.6.aar` | Prebuilt `libnuvio_engine.so` inherited from upstream; exact source commit not documented upstream |
| **nuvio-libass** | NuvioMedia / libass authors | ISC (`libass`) / MIT / FTL | `https://github.com/NuvioMedia/nuvio-libass` | `app/libs/nuvio-libass-release.aar` | Prebuilt `libasskt.so` atlas subtitle renderer |
| **nextlib-mediainfo-local** | Anilbeesetti / FFmpeg / Nuvio | GNU GPL-3.0 | `https://github.com/anilbeesetti/nextlib` | `app/libs/nextlib-mediainfo-local.aar` | Prebuilt `libmediainfo.so` with static FFmpeg |
| **quickjs-kt (nuvio fork)** | dokar3 / Fabrice Bellard | MIT / Apache-2.0 | `https://github.com/dokar3/quickjs-kt` | `app/libs/quickjs-kt-android-1.0.5-nuvio.aar` | Prebuilt `libquickjs.so` JavaScript engine for plugins |
| **mpv-android-lib / libmpv** | abdallahmehiz / mpv-android / mpv | MIT (`mpv-android`) / GPL-2.0+ (`mpv`) | `https://github.com/abdallahmehiz/mpv-android` | `io.github.abdallahmehiz:mpv-android-lib:0.2.1` (Maven); orphan gitlink `libmpv-android` (`f48aa82b`) | Note: `libmpv-android` gitlink has no `.gitmodules` upstream; Maven artifact is used in Gradle |
| **libVLC (`libvlc-all`)** | VideoLAN | LGPL-2.1+ | `https://code.videolan.org/videolan/vlc-android` | `org.videolan.android:libvlc-all:3.7.7` (`vlc-engine/`) | Native libs excluded from main APK and packaged in optional `vlc-engine` add-on |
| **libdovi** | quietvoid | MIT | `https://github.com/quietvoid/dovi_tool` | `app/build.gradle.kts` (`dovi_bridge` / `NUVIO_BUILD_DOVI`) | Dolby Vision metadata processing |
| **sherpa-onnx & Silero VAD v5** | k2-fsa / Silero Team | Apache-2.0 (`sherpa-onnx`), MIT (`Silero VAD`) | `https://github.com/k2-fsa/sherpa-onnx`, `https://github.com/snakers4/silero-vad` | `sherpa-onnx` `1.13.8`, `app/src/main/assets/licenses/audio_sync_NOTICE.md` | SHA-256 verified download at build time |
| **nuvio-usenet-engine** | NuvioMedia & contributors | GNU GPL-3.0 (plus Go/C deps) | `https://github.com/NuvioMedia/nuvio-usenet-engine` | `native/usenet/` (commit `e4b0717ae5`) | Full dependency notices in `native/usenet/licenses/` |
| **Comskip & Argtable3 (DVR)** | Erik Kaashoek / Stewart Heitmann | GNU GPL-3.0 (`Comskip`), BSD-3-Clause (`Argtable3`) | `https://github.com/erikkaashoek/Comskip` | `native/dvr/` | Licenses in `native/dvr/licenses/` |

---

## 4. VPN & Networking (`vpn-android/`, `vpn-core/`)

| Component | Author / Project | License | Official Repository | Version / Commit | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **WireGuard Go & netstack** | Jason A. Donenfeld / WireGuard | MIT | `https://git.zx2c4.com/wireguard-go` | `vpn-android/native/go.mod` (`b3bc704ef0ee`) | Includes `gvisor.dev/gvisor` (Apache-2.0) |
| **OpenVPN 3 Core** | OpenVPN Inc. | AGPL-3.0 | `https://github.com/OpenVPN/openvpn3` | `vpn-android/openvpn/CMakeLists.txt` (`4f3bdef732`) | Built with Asio (BSL-1.0), mbed TLS (Apache-2.0/GPL-2.0), LZ4 (BSD-2-Clause) |
| **OpenVPN 2** | OpenVPN Inc. | GNU GPL-2.0 (with linking exceptions) | `https://github.com/OpenVPN/openvpn` | `vpn-android/openvpn2/` (`2.7.9`) | Built with OpenSSL, LZO, LZ4; corresponding source packaged via `vpn-android/ci/package-openvpn2-sources.py` |
| **OkHttp / Retrofit / Moshi / Ktor / Coil / Hilt / Supabase / Sentry** | Square, JetBrains, Coil, Google, Supabase, Sentry | Apache-2.0 / MIT | Maven Central | See `gradle/libs.versions.toml` | Standard Android/Kotlin dependencies |
| **Conscrypt / BouncyCastle / jCIFS-ng / smbj / NanoHTTPD / ZXing / Jsoup / CloudStream / NiceHttp** | Respective authors | Apache-2.0 / MIT / LGPL-2.1 (`jcifs-ng`) / BSD-3-Clause | Maven Central / GitHub | See `gradle/libs.versions.toml` & `app/build.gradle.kts` | |

---

## 5. Fonts & Graphic / Audio Assets

| Asset | Author / Source | License | Path | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Big Shoulders Display** | Patric King / Xotypeco | SIL OFL 1.1 | `app/src/main/res/font/big_shoulders_display.ttf`, `assets/licenses/OFL-1.1.txt` | Used in Franchise Road Maps |
| **Schibsted Grotesk** | Schibsted-Grotesk Project Authors | SIL OFL 1.1 | `app/src/main/res/font/schibsted_grotesk_*.ttf`, `assets/licenses/schibsted_grotesk_OFL.txt` | UI font |
| **Inter, DM Sans, Open Sans, Sora** | Rasmus Andersson, Colophon Foundry, Steve Matteson, Jonathan Barnbrook et al. | SIL OFL 1.1 / Apache-2.0 (`Open Sans`) | `app/src/main/res/font/` | Bundled UI fonts |
| **Game-icons.net Emblems** | Delapouite, Lorc, Skoll | CC BY 3.0 | `app/src/main/assets/licenses/franchise_emblems_CREDITS.md` | Converted from SVG to WebP; full attribution preserved |
| **Tears of Steel (EQ Sample)** | Blender Foundation (`mango.blender.org`) | CC BY 3.0 | `app/src/main/java/com/nuvio/tv/ui/screens/settings/LicensesAttributionsScreen.kt` | 20-second audio sample |
| **Franchise Brand Logos (9 WebP files)** | Unverified third-party franchise artwork (inherited from `Nuvio-One` / `jellyfin-doomsday`) | **Unverified / Third-party trademarks** | `app/src/main/assets/franchises/logos/*.webp` (`arrowverse`, `dcau`, `dceu`, `harry-potter`, `indiana-jones`, `james-bond`, `mcu`, `middle-earth`, `monsterverse`) | **Notice:** GPL-3.0 does not grant trademark or copyright rights to third-party franchise logos. Retained temporarily as inherited upstream assets pending replacement or external loading. |
| **UI Navigation Sound (`sfx_apple_tock.wav`)** | Inherited from upstream `Nuvio-One` | **Unverified origin** | `app/src/main/res/raw/sfx_apple_tock.wav` (`UiSound.kt`) | Described upstream as *"in the manner of Apple TV"*; origin not documented upstream. |
| **Integration Service Logos** | Plex, Emby, Jellyfin, IMDb, Trakt, Simkl, MDBList | Third-party trademarks | `app/src/main/res/raw/` | Used strictly to identify supported third-party services; Nuvio Glass is not affiliated with or endorsed by them. |

---

## 6. External APIs & Terms of Service Notice

Using open-source code under GPL-3.0 does **not** grant permission to violate third-party API Terms of Service or redistribute commercial data without authorization:
- **TMDB:** *"This product uses the TMDB API but is not endorsed or certified by TMDB."*
- **IMDb Non-Commercial Datasets:** Personal and non-commercial use only under IMDb terms.
- **SponsorBlock & DeArrow:** Community data under **CC BY-NC-SA 4.0** (non-commercial, attribution required).
- **YouTube / Spotify / Trakt / Simkl / MDBList / AniList / ESPN:** Subject to each provider's respective Terms of Service and API limits.
- **Nuvio Upstream Infrastructure:** Default sync/roadmap/login endpoints (`api.nuvio.tv`, `nuvioone-sync.nuviotv-sync.workers.dev`, `nuvioone-roads.zoga2o3.workers.dev`) belong to upstream maintainers and are used only as inherited defaults without affiliation.

---

## 7. Non-Affiliation & Trademarks

Nuvio Glass is an **unofficial, independent community fork** of Nuvio One / NuvioTV. It is **not affiliated with, endorsed by, or sponsored by** Apple Inc. (Apple TV / Liquid Glass), Netflix Inc., Google LLC (Android TV / Google TV / YouTube), Amazon (Fire TV), Spotify, Disney/Marvel, Warner Bros., or any other trademark holder referenced in the app or documentation.

Full license texts are available in [LICENSE](LICENSE) and `app/src/main/assets/licenses/`.
