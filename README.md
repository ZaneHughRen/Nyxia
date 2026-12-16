<img src="app/src/main/res/drawable-xxxhdpi/nyxia_mark.png" width="88" alt="Nyxia">

# Nyxia (匿匣)

Nyxia is an Android app-virtualization sandbox: installed apps live in an isolated guest space that is invisible to the host system, with per-app permission toggles (location, camera, microphone, storage, notifications, clipboard) and clipboard isolation.

It is an Apache-2.0 fork of [Blacks-BlackBox](https://github.com/Black00Z/Blacks-BlackBox) by Black00Z, which itself builds on [NewBlackbox](https://github.com/ALEX5402/NewBlackbox) and the [VirtualApp](https://github.com/asLody/VirtualApp) lineage. See [LICENSE](LICENSE) for the full attribution.

## Features

- Modern Android compatibility: Android 14+ / Android 16 hardening via additional system-service hooks (Credential Manager, IME, telephony registry)
- Work-profile / multi-user support
- Freeze and auto-freeze running apps
- Device spoofing (model, manufacturer, Android ID)
- In-sandbox gallery with media sharing to virtualized apps
- Split-APK (`.apks`) install support
- Per-app permission toggles and clipboard isolation
- Optional VPN network mode, Flag Secure unlock, dark mode

## Requirements

- Android 8.0+ (minSdk 21), arm64-v8a or armeabi-v7a device
- JDK 21 to build

## Build

```bash
./gradlew :app:assembleDebug      # debug build
./gradlew :app:assembleRelease    # release build
```

Gradle 8.13 / AGP 8.13.2 are used via the wrapper. APKs are emitted per-ABI as `Nyxia_<version>_<abi>.apk`.

## Project structure

| Module | Purpose |
|---|---|
| `app` | Host launcher UI and settings |
| `Bcore` | Virtualization engine (frozen; prebuilt `libblackbox.so`) |
| `black-reflection` | Reflection helpers |
| `compiler` | Build-time code generation |

## Credits

- [Black00Z](https://github.com/Black00Z) - Blacks-BlackBox (direct upstream)
- [ALEX5402](https://github.com/ALEX5402/NewBlackbox) - NewBlackbox
- [asLody](https://github.com/asLody/VirtualApp) - VirtualApp
- [didi](https://github.com/didi/VirtualAPK) - VirtualAPK
- [jmpews](https://github.com/jmpews/Dobby) - Dobby
- [hexhacking](https://github.com/hexhacking/xDL) - xDL
- [CodingGay](https://github.com/CodingGay/BlackReflection) - BlackReflection
- [tiann](https://github.com/tiann/FreeReflection) - FreeReflection

## License

Licensed under the [Apache License 2.0](LICENSE). Copyright 2026 Zane (ZaneHughRen).

Made with Legacy Code and AI.
