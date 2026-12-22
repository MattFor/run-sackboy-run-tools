# Details

Run Sackboy! Run! (`com.playstation.runsackboyrun`) has one engine library, `libRSBR.so`, for 32-bit ARM. [KLM-corporation/run-sackboy-run-arm64](https://github.com/KLM-corporation/run-sackboy-run-arm64) runs it on a 64-bit phone: it translates the ARM code with Dynarmic and passes the graphics and sound calls to Android. The recipe adds to that project; it is not a native port.

## Original files

`run-sackboy-run-build` reads these files and stops when the library or an OBB file is a different one.

| File                                         | Size              | SHA-256                                                            |
|----------------------------------------------|-------------------|--------------------------------------------------------------------|
| `com.playstation.runsackboyrun_1.0.4.apk`    | 20,868,591 bytes  | `3d7baa54c1457b1d905dae9559423dfb743a99678b484be83c6f346b8f4921a4` |
| `main.25.com.playstation.runsackboyrun.obb`  | 255,469,712 bytes | `4882c0c9efa012cf0789a80e0dd6e670ef9f09fef6d594890f75f05db2478ce9` |
| `patch.42.com.playstation.runsackboyrun.obb` | 29,929,420 bytes  | `e4dea65cd94e35ee74056d6cba9807bfd0972a7dcafced791a572fc7ad774783` |

## Options

| Variable           | Default                          | Use                                                  |
|--------------------|----------------------------------|------------------------------------------------------|
| `ANDROID_HOME`     | none                             | the Android SDK                                      |
| `ANDROID_NDK_HOME` | newest 27.* in the SDK           | the Android NDK                                      |
| `WORK`             | `~/.cache/run-sackboy-run-tools` | the build folder, about 1 GB                         |
| `JOBS`             | one for each processor           | compiler jobs                                        |
| `KEYSTORE`         | made on first use                | the signing key; `none` leaves the APK unsigned      |
| `KEY_ALIAS`        | `rsbr64`                         | the name of the key in the keystore                  |
| `KEY_PASS_FILE`    | none                             | a file with the password of your keystore            |
| `EDITION_VERSION`  | newest release                   | the version after `MattFor Edition` in the game      |
| `APP_ID`           | the name of the original app     | a different package name, to install beside the game |

The key is in `~/.local/share/run-sackboy-run-tools/key.jks`. Keep it: Android installs an update only when it has the same signature. Without the key you must remove the app, and that deletes its progress.

An original copy from Google Play has the signature of Sony. Remove it before the first installation.

## What the recipe changes

- `android/runtime.patch` and `android/runtime/` make the runtime read the two OBB files inside the APK and change some functions of the game in memory.
- `android/java/` replaces the Java part of the game: start, store, music, sign-in and the player name. The original Java part does not go into the new APK.
- The store grants an item at once and asks no server.
- The Facebook button now opens the player name. The analytics switch shows `MattFor Edition` and its version.
- The app asks for no network permission. The statistics and the PlayStation sign-in are gone.
- `android/save-kit/` adds the save backup. The file that it writes goes to a folder that you choose.

## Run the build in a sandbox

The build compiles the source of another project. To run it in a sandbox, make the repository, the game files and `WORK` visible there, and set `KEYSTORE=none`. Then sign the APK outside with `apksigner`.

## Licences

The recipe is MIT. `android/runtime.patch` changes files of run-sackboy-run-arm64, which is also MIT; its notice is in [android/LICENSE](../android/LICENSE). The APK holds the licence texts of the runtime, Dynarmic and Boost in `assets/licenses`.
