# Android Runtime and Minecraft Launch Boundary

## Process runtime

- `AstravaApplication` owns one process-scoped `AstravaRuntime`.
- Runtime initialization is serialized and cached across Activity recreation.
- Native initialization and System API calls run through the Kotlin bridge on an IO dispatcher.
- `system.status` is routed through the live SQLite store and reports its connection and schema version.
- Activities should use the shared runtime instead of constructing their own `SystemApiClient`.
- The runtime does not own presentation state; a separately developed UI can call its typed entry points.

## Resource import pipeline

- The UI must launch Android's document picker; the runtime never scans shared storage.
- The first supported archive type is `.mcpack` only. `.mcaddon` and `.mcworld` are intentionally rejected until their multi-pack/world formats have dedicated handlers.
- `AstravaRuntime.importResource(uri)` accepts a content URI returned by the user's explicit document-picker selection.
- The selected content URI is streamed into ASTRAVA-private storage with a 512 MiB cap.
- The archive is not extracted. Only a root-level `manifest.json` is read, with a 256 KiB cap, and the Rust resource manager performs canonical manifest validation.
- The registered archive remains in ASTRAVA's private `files/resources/imports` directory. An app-private index maps the Rust resource ID to its archive filename.
- Failed registration removes the temporary archive. Failed archive-index persistence attempts to remove the catalog record as well.
- Importing a pack into ASTRAVA does not install it into, or modify, the separate Minecraft application.

## Minecraft launch adapter

`MinecraftLaunchManager` is the Android platform adapter for opening the official
Minecraft Bedrock package (`com.mojang.minecraftpe`).

- Android package visibility is declared through a narrow `<queries>` package entry.
- `AstravaRuntime.isMinecraftInstalled()` reports whether Android can see the package.
- `AstravaRuntime.launchMinecraft()` initializes the runtime and requests launch on the Android main thread.
- Launch is explicit; ASTRAVA never opens Minecraft automatically during startup.
- A `Launched` result means Android accepted the launch request, not that Minecraft finished loading or entered a world.
- Missing package, missing launch activity, and Android launch errors are returned as distinct outcomes.
- The adapter does not read, enumerate, copy, modify, or migrate Minecraft app data.

## UI integration contract

The UI implementation can use:

- `(application as AstravaApplication).runtime.initialize()` to ensure System Core is ready.
- `(application as AstravaApplication).runtime.dispatch(action, payload)` for supported System API actions.
- `(application as AstravaApplication).runtime.isMinecraftInstalled()` to show installation availability.
- `(application as AstravaApplication).runtime.launchMinecraft()` from an explicit user action. Call it in a lifecycle-aware coroutine and handle every `MinecraftLaunchManager.LaunchResult` variant.

The launch adapter is not a Minecraft runtime, renderer, mod loader, or game-process
integration. Entering a world and transferring launcher-managed content require
separate supported capabilities and explicit user actions.


## In-app Game Host status

The Game Host destination is a truthful capability/status surface, not a game
renderer. The current build does not embed Minecraft. Its explicit external
launch action opens the official Minecraft application through Android.

The static runtime test inventories package metadata, APK libraries, assets and
DEX entries. It intentionally does not load Minecraft native libraries or
define Minecraft classes in ASTRA. A passing static inspection does not establish
native compatibility, game startup, rendering, input, or world loading.

Do not label the static inspection as an in-app launch test. A real embedded host
requires a supported and authorized game-host integration and a verified rendering
surface; do not attempt to bypass Android sandboxing or patch protected game code.
