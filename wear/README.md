# Nuvio One for Wear OS

A remote for Nuvio One on the TV: arrows, what is playing, things to pick, volume, voice search, games, two tiles, a live score for the watch face and a shortcut. Wear OS 3 and up.

- `protocol`: the messages, connecting with a code, and `TvDoor` for the TV's side. Plain Kotlin, shared with the TV and phone apps.
- `app`: the watch app. It uses the phone when it is near, and Wi-Fi straight to the TV when it isn't.
- `faketv`: a pretend TV for trying the watch app on this computer.

## Try it on an emulator

    gradlew :faketv:installDist
    faketv\build\install\faketv\bin\faketv 8230 4826

On the emulator: Use Wi-Fi, then code 4826. The pretend TV answers on this computer only. Commands you can type into it are at the top of `FakeTv.kt`.

`WatchTest` runs on an emulator that is already connected to the pretend TV. Install both APKs with `adb -s <emulator>` and run `am instrument`. Don't use `connectedAndroidTest`: it installs on every connected device, TVs included.

## Release

Signing uses the same `NUVIO_RELEASE_*` names in `local.properties` as the phone app. The key and the app id must be the phone app's, or the two can't talk.
