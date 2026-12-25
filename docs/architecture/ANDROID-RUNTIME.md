# Android Runtime and Minecraft Launch Boundary

## Process runtime

- `AstravaApplication` owns one process-scoped `AstravaRuntime`.
- Runtime initialization is serialized and cached across Activity recreation.
- Native initialization and System API calls run through the Kotlin bridge on an IO dispatcher.
- `system.status` is routed through the live SQLite store and reports its connection and schema version.
- Activities should use the shared runtime instead of constructing their own `SystemApiClient`.
- The runtime does not own presentation state; a separately developed UI can call its typed entry points.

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
