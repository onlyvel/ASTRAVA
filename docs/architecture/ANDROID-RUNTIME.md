# Android Runtime and Minecraft Launch Boundary

## Process runtime

- `AstravaApplication` owns one process-scoped `AstravaRuntime`.
- Runtime initialization is serialized and cached across Activity recreation.
- Native initialization and System API calls run through the Kotlin bridge on an IO dispatcher.
- Activities should use the shared runtime instead of constructing their own `SystemApiClient`.
- The runtime does not own presentation state; a separately developed UI can call its typed entry points.

## Minecraft launch adapter

`MinecraftLaunchManager` is the Android platform adapter for opening the official
Minecraft Bedrock package (`com.mojang.minecraftpe`).

- It checks package visibility and obtains Android's launch intent.
- Launch is an explicit user-triggered operation; the adapter does not auto-launch Minecraft.
- A successful result means Android accepted the launch request, not that Minecraft finished loading or entered a world.
- Missing package, missing launch activity, and Android launch errors are returned as distinct outcomes.
- The adapter does not read, enumerate, copy, modify, or migrate Minecraft app data.

## UI integration contract

A future UI can call:

- `(application as AstravaApplication).runtime.initialize()` to ensure System Core is ready.
- `(application as AstravaApplication).runtime.dispatch(action, payload)` for supported System API actions.
- `MinecraftLaunchManager.isInstalled(context)` to check whether the official app is visible to Android.
- `MinecraftLaunchManager.launch(context)` only in response to a user action.

The launch adapter is not a Minecraft runtime, renderer, mod loader, or game-process
integration. Entering a world and transferring launcher-managed content require
separate supported capabilities and explicit user actions.
