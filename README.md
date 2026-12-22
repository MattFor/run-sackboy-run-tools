# Run Sackboy Run Tools

[![CI](https://github.com/MattFor/run-sackboy-run-tools/actions/workflows/ci.yml/badge.svg)](https://github.com/MattFor/run-sackboy-run-tools/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Linux build and Android installer for the ARM64 port of Run Sackboy! Run!.

![Run Sackboy! Run! on a 64-bit Android phone: the title screen, a run through the garden, a run into Avalonia, and the shop](docs/images/showcase.png)

## Features

- Build `Sackboy_Run_arm64.apk` on Linux from [KLM-corporation/run-sackboy-run-arm64](https://github.com/KLM-corporation/run-sackboy-run-arm64) (upstream ships Windows scripts only).
- Compile `libRSBR.so` for `arm64-v8a` with 16 KB page alignment (`-Wl,-z,max-page-size=16384`), strip it, apply manifest and `TelephonyManager.getDeviceId()` fixes, align, and sign.
- Keep one signing key in `~/.local/share/run-sackboy-run-tools/key.jks` so later builds update in place without losing progress.
- Verify both original OBB files by SHA-256 and install the APK and OBBs to user 0 with `run-sackboy-run-install`.
- The repository holds no game files.

## Requirements

- Linux with `bash`, `python3`, `unzip`, `cmake`, Android NDK, JDK (`keytool`), Android build-tools (`zipalign`, `apksigner`), and `adb`
- A clone of [KLM-corporation/run-sackboy-run-arm64](https://github.com/KLM-corporation/run-sackboy-run-arm64)
- Your own Sony-signed copy of `com.playstation.runsackboyrun` v1.0.4 (`42`) and its two OBB files (`main.25` and `patch.42`)

## Install

```sh
git clone https://github.com/MattFor/run-sackboy-run-tools
cd run-sackboy-run-tools
./install
```

`./install` links `run-sackboy-run-build` and `run-sackboy-run-install` into `~/.local/bin`. Keep the clone: the links point into it.

## Usage

```sh
run-sackboy-run-build --repo ./run-sackboy-run-arm64 --game ./com.playstation.runsackboyrun_1.0.4.apk --out ./Sackboy_Run_arm64.apk
run-sackboy-run-install ./Sackboy_Run_arm64.apk ./main.25.com.playstation.runsackboyrun.obb ./patch.42.com.playstation.runsackboyrun.obb
```

[docs/details.md](docs/details.md) lists the verified file digests, manifest and DEX patches, and offline behaviour.

## Removal

```sh
./install --remove
```

This removes the links. The signing key stays in `~/.local/share/run-sackboy-run-tools`.

## License

MIT, see [LICENSE](LICENSE). By [MattFor](https://github.com/MattFor).
