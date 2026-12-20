# Details

Run Sackboy! Run! (`com.playstation.runsackboyrun`, Firesprite / PlayStation Mobile) ships a 32-bit `armeabi-v7a` C++ engine (`libRSBR.so`) targeting Android API 19. [KLM-corporation/run-sackboy-run-arm64](https://github.com/KLM-corporation/run-sackboy-run-arm64) wraps `libRSBR.so` in an ARM64 Dynarmic runtime with Android NDK/GLESv2/OpenSLES HLE and a 60 fps frame cap.

## What `run-sackboy-run-build` does

1. Runs upstream `tools/import_game.py` to verify your v1.0.4 APK and extract `libRSBR_arm32.so`.
2. Cross-compiles `libRSBR.so` (`arm64-v8a`, `android-29`, 16 KB `LOAD` alignment) via CMake and Android NDK, then strips it with `llvm-strip`.
3. Applies upstream `tools/patch_manifest.py` (`targetSdkVersion` `19 -> 24`, `android.max_aspect=3.0`, extended `configChanges`) and `tools/patch_dex.py` (`TelephonyManager.getDeviceId()` -> `getNetworkOperatorName()` to avoid an Android 10+ `SecurityException`).
4. Repacks via `tools/repack.py`, aligns with `zipalign -P 16 4`, and signs with a persistent keystore in `~/.local/share/run-sackboy-run-tools/key.jks`.

## Expected original files

When both OBBs match their exact byte sizes, `SampleDownloaderActivity` skips Google Play Licensing and launches the game offline.

| File                                         | Size              | SHA-256                                                            |
|----------------------------------------------|-------------------|--------------------------------------------------------------------|
| `com.playstation.runsackboyrun_1.0.4.apk`    | 20,868,591 bytes  | `3d7baa54c1457b1d905dae9559423dfb743a99678b484be83c6f346b8f4921a4` |
| `main.25.com.playstation.runsackboyrun.obb`  | 255,469,712 bytes | `4882c0c9efa012cf0789a80e0dd6e670ef9f09fef6d594890f75f05db2478ce9` |
| `patch.42.com.playstation.runsackboyrun.obb` | 29,929,420 bytes  | `e4dea65cd94e35ee74056d6cba9807bfd0972a7dcafced791a572fc7ad774783` |
