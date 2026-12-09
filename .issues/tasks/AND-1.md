id: AND-1
title: toolchain check and builder Android lane
status: doing
priority: P2
assignee: skate-android
deps: TLG-55
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) empty :android app builds through a new build.sh android lane (compile/test/assemble/device, design §5 'Builder: the Android lane'; AGP 8.13, compileSdk 37); the emulator reports its GL ES version; physics AARs load via System.loadLibrary in NativeLibraryLoader (PHY reviews). SDK at C:\Users\as00p\AppData\Local\Android\Sdk has NDK 30, CMake 4.1.2, platform 37.
- Done when: build.sh android assemble produces the app; build.sh android device reports GL ES 3.2 from the emulator; tests green.
- From PHY-62: DeviceToolchainTest loads natives through NativeLibraryLoader(spec = BULLET/JOLT).loadNativeLibrary() and JoltRuntime.ensureLoaded(), not System.loadLibrary directly; package the snaploader jar in the APK.
- Human 2026-12-08: minSdk = 36 (Android 16). No support for older Android versions anywhere; no SDK_INT branches.
