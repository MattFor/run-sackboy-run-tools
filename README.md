# Run Sackboy Run Tools

[![CI](https://github.com/MattFor/run-sackboy-run-tools/actions/workflows/ci.yml/badge.svg)](https://github.com/MattFor/run-sackboy-run-tools/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Rebuild Run Sackboy! Run! from your own copy as one app for 64-bit Android phones.

![Four views of the game at the shape of a phone screen: the title page, a run, the sticker album and the shop](docs/images/showcase.png)

The game is by Firesprite and PlayStation Mobile. It left Google Play and has only 32-bit code, which new phones do not run. This recipe builds on [run-sackboy-run-arm64](https://github.com/KLM-corporation/run-sackboy-run-arm64) by KLM-corporation, which runs that code on a 64-bit phone.

## Features

- One APK holds the game and its data. There are no OBB files to copy.
- The picture fills the whole screen, also beside the camera.
- The store works offline and costs nothing, because the publisher closed it.
- Choose the player name that the game shows.
- Hold the icon of the game for **Back up save** and **Restore save**.
- A new build installs over the old one and keeps your progress.

## Requirements

- Your own `com.playstation.runsackboyrun` 1.0.4 and its two OBB files
- An ARM64 phone with Android 12 or newer
- Linux with `git`, `unzip`, `python3` and JDK 17
- Android SDK: platform 35, build-tools 36.0.0, CMake 3.22.1 and NDK r27

## Install

```sh
git clone https://github.com/MattFor/run-sackboy-run-tools
cd run-sackboy-run-tools
./install
```

`./install` links `run-sackboy-run-build` into `~/.local/bin`. Keep the clone: the link points into it.

## Usage

```sh
export ANDROID_HOME=~/Android/Sdk
run-sackboy-run-build com.playstation.runsackboyrun_1.0.4.apk obb-folder run-sackboy-run.apk
adb install -r run-sackboy-run.apk
```

The APK holds the game, so keep it for yourself. [docs/details.md](docs/details.md) has the checksums of the original files, the options and what the recipe changes.

## Removal

```sh
./install --remove
```

This removes the link. The signing key stays in `~/.local/share/run-sackboy-run-tools`, and the build folder in `~/.cache/run-sackboy-run-tools`.

## License

MIT, see [LICENSE](LICENSE). By [MattFor](https://github.com/MattFor).
