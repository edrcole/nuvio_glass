# Local Prebuilt AAR Dependencies (`app/libs/`)

This directory contains prebuilt Android Archive (`.aar`) libraries inherited from upstream (`NuvioTV` / `Nuvio-One`).
Below is the inventory of all 15 `.aar` files, their upstream origin, license, and build notes. See [THIRD_PARTY_NOTICES.md](../../THIRD_PARTY_NOTICES.md) for full legal notices.

## 1. Media3 / ExoPlayer Fork (`1.8.0`)

- `lib-common-release.aar`
- `lib-datasource-release.aar`
- `lib-datasource-okhttp-release.aar`
- `lib-exoplayer-release.aar` (contains `libmedia3_exoplayer_jni.so`)
- `lib-exoplayer-hls-release.aar`
- `lib-extractor-release.aar`
- `lib-ui-release.aar`
- `lib-decoder-av1-release.aar` (contains `libgav1JNI.so`)
- `lib-decoder-iamf-release.aar` (contains `libiamf.so`, `libiamfJNI.so`)
- `lib-decoder-mpegh-release.aar` (contains `libmpeghJNI.so`)

- **Origin:** Forked from [androidx/media](https://github.com/androidx/media) (`1.8.0`).
- **License:** Apache License 2.0 (decoders also include BSD-3-Clause `libgav1` / `libiamf` / `mpegh`).

## 2. Media3 FFmpeg Decoder

- `lib-decoder-ffmpeg-release.aar` (contains `libffmpegJNI.so`)
- **Origin:** Built from [androidx/media decoder_ffmpeg](https://github.com/androidx/media/blob/release/libraries/decoder_ffmpeg/README.md) (see also `:ffmpeg-decoder-downmix` in `ffmpeg-decoder-downmix/`).
- **License:** LGPL-2.1+ / GPL depending on enabled FFmpeg decoders.
- **Enabled decoders (upstream configuration):**
  ```
  ENABLED_DECODERS=(vorbis opus flac alac pcm_mulaw pcm_alaw mp3 amrnb amrwb aac ac3 eac3 dca mlp truehd)
  ```
- **Assemble `.aar`:**
  ```sh
  ./gradlew :extension-ffmpeg:bundleReleaseAar
  ```

## 3. Other Native / Engine AARs

| File | Native Binary | Origin | License | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `lib-nuvio-engine-android-0.1.6.aar` | `libnuvio_engine.so` | `NuvioMedia` (upstream) | GPL-3.0 (inherited from `NuvioTV`) | Exact upstream source commit not published inside AAR |
| `nextlib-mediainfo-local.aar` | `libmediainfo.so` | `anilbeesetti/nextlib` fork (static FFmpeg) | GNU GPL-3.0 | Local fork AAR inherited from upstream |
| `nuvio-libass-release.aar` | `libasskt.so` | `NuvioMedia/nuvio-libass` | ISC (`libass`) / MIT / FTL | Atlas-based ASS/SSA subtitle renderer |
| `quickjs-kt-android-1.0.5-nuvio.aar` | `libquickjs.so` | `dokar3/quickjs-kt` (`1.0.5` fork) + QuickJS | MIT / Apache-2.0 | Embedded JS runtime for local plugins |
