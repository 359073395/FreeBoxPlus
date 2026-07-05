# FreeBox Plus

FreeBox Plus is an unofficial GPL-3.0 fork of [kknifer7/FreeBox](https://github.com/kknifer7/FreeBox). It keeps the original JavaFX desktop player foundation and focuses on a safer, clearer bridge workflow for TVBox Android Spider sources.

## What This Fork Adds

- Detects TVBox/CatVod configs before importing them as PC-direct sources.
- Saves Android Spider configs as bridge profiles when their Spider jar is missing, unavailable, or contains `classes.dex`.
- Shows a bridge guide with the source URL, local IP, and WebSocket port so users can pair TV-K or a compatible Android client.
- Keeps the existing KebSocket pairing protocol unchanged.
- Uses a separate local data directory (`FreeBoxPlus`) so it does not mix data with upstream FreeBox.

## What It Does Not Do

- It does not bundle, provide, recommend, or maintain any third-party media source.
- It does not make a PC JVM execute Android dex Spider jars.
- It does not fork or modify TV-K in v1.
- It is not an official FreeBox release.

Users are responsible for ensuring any configured content source is legal and authorized in their jurisdiction.

## Source Compatibility

When importing a TVBox/CatVod config:

- PC-compatible Java/JS Spider configs are saved as PC-direct sources.
- Android dex Spider configs are saved as Android bridge profiles.
- Invalid configs are rejected with diagnostics.

For Android bridge profiles, configure the source in TV-K or a compatible Android client, then pair that Android client with FreeBox Plus. Playback, search, detail lookup, history, and collection flows continue through the existing paired-client protocol.

## Build Locally

Requirements:

- JDK 17
- Windows 10+ for the v1 target package

Run:

```powershell
.\gradlew test
.\gradlew run
```

Build a Windows package:

```powershell
.\gradlew jpackage
```

## License And Attribution

This project is based on FreeBox and remains licensed under GPL-3.0. Keep the original copyright and license notices when modifying or redistributing this fork.

Upstream:

- FreeBox: <https://github.com/kknifer7/FreeBox>
- TV-K: <https://github.com/kknifer7/TV-K>
