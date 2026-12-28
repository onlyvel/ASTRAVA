# Android Runtime and Minecraft Launch Boundary

## Process runtime

- `AstravaApplication` owns one process-scoped `AstravaRuntime`.
- Runtime initialization is serialized and cached across Activity recreation.
- Native initialization and System API calls run through the Kotlin bridge on an IO dispatcher.
- `system.status` is routed through the live SQLite store and reports its connection and schema version.
- Activities should use the shared runtime instead of constructing their own `SystemApiClient`.
- The runtime does not own presentation state; a separately developed UI can call its typed entry points.

## Content import pipeline

`ContentLibrary` (`runtime.content`) is the only way files enter ASTRA.

- The UI launches Android's document picker; ASTRA never scans shared storage.
- Accepted: `.mcpack`, `.mcaddon`, `.mcworld`, `.mctemplate` and `.zip`. The content, not the extension, decides what each one is.
- The document is copied into `files/staging` (1 GiB limit, free space checked first), then inspected by `ArchiveInspector`.
- A pack's `manifest.json` may be at the root or inside folders. Add-ons may hold several pack folders or nested `.mcpack` files. Packs and worlds found inside folders are re-zipped into files ASTRA names itself; nothing is unpacked under a path taken from the archive.
- Archives with traversal or absolute paths, more than 30,000 files, or that unpack past the size budget are refused.
- Rust validates each manifest (comments, trailing commas, a byte order mark and script module dependencies are accepted). A newer version of a pack already in the library replaces it; the same or an older one is skipped.
- Worlds are recognised by `level.dat`. Its name, game mode, last-played time and game version are shown; an unreadable `level.dat` leaves those unknown.
- Packs are stored as `files/resources/imports/<id>.mcpack` (or `.mctemplate`), worlds as `files/worlds/<id>.mcworld`. Removing an item deletes the record and ASTRA's copy.
- Staging and `.part` leftovers are cleared at startup.
- Importing into ASTRA does not install anything into, or modify, the separate Minecraft application.

## Compatibility

`resource.compatibility` compares each pack's `min_engine_version` with the installed Minecraft version name and lists dependencies that are absent or too old. It says nothing about whether the pack's content works.

## Diagnostics

`AstraLog` keeps a rolling log (two files of about 128 KiB) in `files/logs`, including uncaught crash traces. It is shown under Settings and never uploaded.

## Minecraft launch adapter

`MinecraftLaunchManager` is the Android platform adapter for opening the official Minecraft Bedrock package (`com.mojang.minecraftpe`).

- Android package visibility is declared through a narrow `<queries>` package entry.
- `MinecraftIntegration.inspect()` reports whether Android can see the package, its version and whether it accepts pack files.
- `AstravaRuntime.launchMinecraft()` initializes the runtime and requests launch on the Android main thread.
- Launch is explicit; ASTRA never opens Minecraft automatically during startup.
- A `Launched` result means Android accepted the launch request, not that Minecraft finished loading or entered a world.
- Missing package, missing launch activity, and Android launch errors are returned as distinct outcomes.
- The adapter does not read, enumerate, copy, modify, or migrate Minecraft app data.

## UI integration contract

The UI implementation can use:

- `(application as AstravaApplication).runtime.initialize()` to ensure System Core is ready.
- `(application as AstravaApplication).runtime.dispatch(action, payload)` for supported System API actions.
- `MinecraftIntegration.inspect(context)` to show installation availability.
- `(application as AstravaApplication).runtime.launchMinecraft()` from an explicit user action. Call it in a lifecycle-aware coroutine and handle every `MinecraftLaunchManager.LaunchResult` variant.

The launch adapter is not a Minecraft runtime, renderer, mod loader, or game-process integration. Entering a world and transferring launcher-managed content require separate supported capabilities and explicit user actions.

## In-app Game Host status

The Game Host destination is a truthful capability/status surface, not a game renderer. The current build does not embed Minecraft. Its external launch action opens the official Minecraft application through Android.

The static runtime test inventories package metadata, APK libraries, assets and DEX entries. It intentionally does not load Minecraft native libraries or define Minecraft classes in ASTRA. A passing static inspection does not establish native compatibility, game startup, rendering, input, or world loading.

### LeviLauncher architecture findings

LeviLauncher is useful as an architectural reference, but it is not an Activity-embedding recipe:

- Its launch path enters launcher-owned loading and game Activities, rather than starting the official Minecraft launch Activity.
- Its game Activity is backed by an Android GameActivity implementation in a dedicated Minecraft module.
- Its runtime preparation, preloader integration, native build configuration, resources and class/native loading are part of a coordinated runtime. Copying only its Activity declaration or calling `System.loadLibrary` cannot reproduce that environment.
- The public LeviLauncher Android repository declares Apache-2.0. That license applies to that repository's licensed code, not automatically to Minecraft binaries, Mojang assets, third-party submodules, or separately licensed components.
- The referenced `preloader-android` repository does not declare a repository license in its GitHub metadata. ASTRA must not vendor or redistribute it until the maintainers provide clear reuse permission and the dependency's complete licensing is reviewed.
- ASTRA must not copy, package, patch, or redistribute proprietary Minecraft code/assets. A user-installed Minecraft APK does not itself grant ASTRA permission to repackage its runtime.

### Required gate before implementation

A real host implementation can proceed only after identifying a legally reusable, version-compatible runtime integration path and its complete dependency/licensing requirements. It must also define how the user-authorized game installation is prepared without bypassing Android's app sandbox. Then the host Activity, rendering surface, input, audio, lifecycle, and process ownership can be implemented and tested as one system.

Do not use arbitrary class-loader tricks, hidden APIs, private app-data access, privileged permission workarounds, native allocator changes, or patched game binaries to bridge the gap. The earlier native-load crashes are evidence that loading a foreign `.so` is not a supported substitute for the game's own process setup.

Do not label static inspection as an in-app launch test. Until the required gate is met and gameplay is demonstrated on-device, the in-app host remains unimplemented.
