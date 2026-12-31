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

### Updated upstream compatibility review (2026-12-28)

A fresh review of the upstream Android project confirms the architecture and adds the following constraints:

- The Android repository is currently licensed Apache-2.0 (repository metadata and its root LICENSE). This permits reuse of code covered by that license when its notice, attribution, and modification requirements are followed; it does not license the game binary or every dependency.
- The latest published upstream Android release inspected is v1.7.8. Its Android guide requires ARM64 and a Google Play Minecraft installation at version 1.21.80 or later. Upstream release notes explicitly mention Minecraft 26.70 support in v1.7.3; this is not proof of compatibility with ASTRA's observed Minecraft 1.26.71.1 build.
- The in-launcher Activity is not a generic wrapper around the installed app. Upstream `MinecraftActivity` subclasses the project's `com.mojang.minecraftpe.MainActivity`, which subclasses AndroidX Games `GameActivity`. The Activity is backed by a dedicated `:minecraft` Android library module and a runtime-preparation pipeline.
- The preparation pipeline resolves a selected game version, prepares a launcher-owned package workspace, sets up the runtime dependency graph, performs native setup, configures preloader rules, loads native libraries, and then enters the game Activity. It is not equivalent to calling `System.loadLibrary("minecraftpe")` from ASTRA.
- Upstream currently uses Android Gradle Plugin 8.13.2, Java 21, compile SDK 36, NDK 28.2.13676358, and AndroidX Games Activity 4.4.2. ASTRA's existing Android build configuration must be compared and deliberately reconciled before any module is integrated.
- The upstream repository includes `preloader-android` as a Git submodule. Its repository metadata currently declares no SPDX license. The submodule must remain excluded until its maintainers provide reuse permission or a clearly applicable license is published and reviewed. The Microsoft libHttpClient submodule and all bundled components also require their own notices and license review.
- The upstream `:minecraft` module and manifest contain substantial platform compatibility code, permissions, authentication callbacks, services, and Mojang-namespaced classes. It cannot safely be copied as a standalone Activity; its manifest merge, dependencies, application lifecycle, and package preparation must be audited as a whole.

**Integration decision:** the Apache-2.0 launcher code is a potentially reusable architectural/code reference, not a ready-to-drop-in Minecraft runtime dependency. ASTRA may proceed with a clean-room adapter or a carefully attributed subset of clearly licensed launcher code only after dependency and manifest review. No proprietary Minecraft APK, native library, asset, or source is to be committed into ASTRA. Any game package preparation must be user-authorized and stay inside ASTRA's own storage; ASTRA must not read Minecraft's private app data.

**Compatibility remains unproven:** the latest upstream release's general minimum version requirement does not guarantee the user's exact Minecraft build, device, Android 14 process environment, or ASTRA integration will work. The first valid proof must be a separately packaged test host using the authorized installed game package, followed by an on-device cold launch, renderer/input/audio check, world entry, pause/resume, and clean exit. Static APK inventory and CI success do not satisfy this gate.


### Runtime preparation deep dive (2026-12-28)

A second source-level pass inspected upstream `MinecraftRuntimePreparer`, `GamePackageManager`, `NativeBridgeHelper`, `MinecraftLauncher`, and `:minecraft/build.gradle.kts`. This makes the boundary more concrete:

- `MinecraftLauncher` starts the launcher-owned `MinecraftLoadingActivity`, passing a selected version and explicit storage-path extras. It does not simply forward an ACTION_MAIN intent to the installed Minecraft package.
- `MinecraftRuntimePreparer` builds a `GamePackageManager`, prepares a launch intent, validates the package workspace, orders package mods, configures XAL telemetry/preloader integration, and prepares native libraries before returning a prepared runtime to `MinecraftActivity`.
- `GamePackageManager` obtains a package context for `com.mojang.minecraftpe`, reads its public package metadata and APK/split paths, and builds a launcher-managed native-library cache. It also creates an `AssetManager` with the game APK resource paths. This is a much broader integration than ASTRA's current package-visibility and launch-intent adapter.
- For installed-game mode, upstream uses `createPackageContext(..., CONTEXT_IGNORE_SECURITY)` and the package manager's public `ApplicationInfo` paths. For separately managed versions it creates a synthetic `ApplicationInfo` from launcher-owned APK paths. This does not mean ASTRA can access the official app's private data directory; ASTRA must continue to respect Android's sandbox and must not copy private app data.
- The native path is mediated by upstream's own `gxcore` bridge: `NativeBridgeHelper.loadMinecraftRuntime(...)` calls a native `nativeLoadMinecraftRuntime` entry point before the later library-loading stage. The source also conditionally initializes a bundled malloc-redirect path for newer game versions. The exact native implementation and its dependency provenance must be audited before any reuse can be considered.
- `MinecraftRuntimePreparer.loadMinecraftLibraries` has version-dependent dependency ordering and exclusions. It handles dependencies such as C++ runtime, HttpClient, PlayFab, telemetry, FMOD, media decoders, MallocRedirect, `minecraftpe`, and `gxcore`. This ordering is a compatibility contract, not a list of libraries that ASTRA can safely load in arbitrary order.
- Upstream's `:minecraft` module targets Java 21 and compile SDK 36 and depends on AndroidX Games Activity plus a large collection of Android, auth, database, networking, Firebase, billing, and crypto libraries. ASTRA currently targets Java 17 and compile SDK 35. Integrating the module would therefore require an intentional toolchain/dependency/manifest review, not a quick source copy.

**Important consequence for ASTRA's earlier crash:** the failed ASTRA experiment attempted to load the game's native library without reproducing this complete preparation and native-bridge sequence. The upstream code confirms that a plain `System.loadLibrary` or direct `dlopen` is not an equivalent test. It does not establish that copying upstream's native bridge would be safe, legal, or compatible with the user's exact installed build.

**Next implementation gate:** inspect the native `gxcore` source and its license/provenance, all submodule and bundled-library notices, the exact upstream version-support mapping, and the manifest/application integration. Do not add a native bridge or game library to ASTRA until those checks pass. No runtime code should be changed on the basis of this source inspection alone.


### Native bridge and binary provenance review (2026-12-28)

The native dependency review found an important limitation:

- The upstream repository's `app/src/main/cpp/CMakeLists.txt` builds the visible `preloader`, `libHttpClient`, and `worldtools` subprojects. It does not build `gxcore` from source in that CMake project.
- The repository tracks `libgxcore.so` as a prebuilt ARM64 native library (about 11 MB in the inspected tree), alongside prebuilt `libPlayFabMultiplayer.so` and `libinbuiltmods.so`. The corresponding source/build provenance for `gxcore` was not found in the public repository tree during this review.
- `GxCoreLibraryBundle.kt` treats `libgxcore.so` as a ZIP-like bundle and extracts named runtime components from it. This confirms that the visible Kotlin helper is only a bundle reader; it does not provide the native implementation or its source license.
- `NativeBridgeHelper.loadMinecraftRuntime()` calls an external JNI symbol implemented by that opaque binary. Without source provenance, build inputs, and a clear redistribution/reuse license, ASTRA cannot safely adopt or reproduce this bridge.
- The preloader is a Git submodule pinned to commit `cc08b40a31471d3e2dedb267f5f17b28da2b0604`. Its public repository metadata still has no declared license and its inspected root tree did not expose a LICENSE/NOTICE file. The libHttpClient submodule is separately pinned and also needs a complete license/notice audit before reuse.
- The upstream app's checked-in native binary directory currently exposes only `arm64-v8a` in the inspected tree. That aligns with the upstream ARM64 requirement but is not a ready-made multi-ABI solution for ASTRA's current ABI filters.

**Decision:** do not copy or redistribute `libgxcore.so`, `libPlayFabMultiplayer.so`, or other prebuilt game/runtime binaries into ASTRA. Do not attempt to reconstruct the missing JNI bridge by guessing its ABI. Keep the current ASTRA runtime boundary unchanged while seeking documented permission/provenance or an independently implementable, legally reusable path.

**Remaining research items:** obtain the `gxcore` source and license from its maintainers, audit the exact libHttpClient submodule commit and its notices, and establish an explicit compatibility statement for Minecraft 1.26.71.1. Until then, LeviLauncher remains a valuable architectural reference but not a dependency ASTRA can integrate.


### Submodule license clarification

The pinned `libHttpClient` submodule commit `f8ae1d9cf931d9d55542865eee395adca5bdbe41` contains an MIT `LICENSE.md` and a `NOTICE.txt` / third-party notices in its upstream tree. This is a clearer baseline than the preloader submodule, but it is not blanket clearance for every nested or bundled dependency: ASTRA would still need to preserve the MIT notice and audit the pinned commit's third-party notices and build outputs before reuse. The preloader remains without a declared license in the inspected public repository. Neither submodule is being added to ASTRA.


### Current launch-path audit (2026-12-28)

A direct audit of the current ASTRA call chain confirms why the existing launch button leaves ASTRA:

- `MainActivity.onLaunchAction()` checks the installed package and calls `launchMinecraft()` when Minecraft is installed.
- `launchMinecraft()` delegates to `AstravaRuntime.launchMinecraft()`.
- The runtime delegates to `MinecraftLaunchManager.launch()`.
- `MinecraftLaunchManager.launch()` calls `PackageManager.getLaunchIntentForPackage("com.mojang.minecraftpe")` and starts that intent with `FLAG_ACTIVITY_NEW_TASK`.

This path explicitly asks Android to start the official Minecraft application. It cannot display Minecraft inside ASTRA's Activity, regardless of UI state or launch-button styling.

The current `GameHostService` is declared in the `:gamehost` process and runs `GameRuntimeProbe`; it is not a game Activity and does not create a rendering surface. The probe only inventories public package metadata, APK libraries, assets, and DEX entries. Its passing result must not be presented as an in-app launch.

**Implementation consequence:** do not wire the current external launch adapter to any UI state labelled “in-app”. A real in-app route requires a separately validated runtime-preparation and GameActivity implementation, including a legally reusable native bridge and version-compatible dependencies. Until that exists, the external launch path and the experimental host diagnostic must remain clearly distinct. The primary in-app launch acceptance test remains: cold-start Minecraft into an Activity owned by ASTRA, render the game, accept touch input, enter a world, survive pause/resume, and exit cleanly on the target Android device.


### Integration feasibility audit (2026-12-29)

A deeper read-only inspection of LeviLauncher v1.7.8's public source confirms that its in-app host is a complete runtime integration, not a reusable Activity wrapper.

#### What the upstream launch pipeline actually does

1. `MinecraftLauncher.launchMinecraftActivity()` starts its own `MinecraftLoadingActivity`, not the Minecraft package launch intent.
2. `MinecraftLoadingActivity` runs `MinecraftRuntimePreparer.prepare()` on a background executor and only transitions to the game Activity after preparation succeeds.
3. `MinecraftRuntimePreparer` resolves a concrete `GameVersion`, creates a `GamePackageManager`, prepares isolated runtime/storage paths and a synthetic `ApplicationInfo` for launcher-managed instances, checks package workspace consistency, and configures authentication/telemetry.
4. For versions requiring the malloc redirect path, it calls `NativeBridgeHelper.loadMinecraftRuntime()` before loading the remaining libraries.
5. It loads version-dependent native dependencies, configures preloader state, and only then returns a prepared runtime.
6. `MinecraftActivity` extends the upstream `com.mojang.minecraftpe.MainActivity`, and that class is supplied by LeviLauncher's separate `:minecraft` Android library module. It is not an AndroidX GameActivity subclass that ASTRA can simply instantiate by adding one dependency.

#### Binary and source boundary

- `libgxcore.so` is a bundled native binary. `GxCoreLibraryBundle` extracts embedded runtime entries from it; the presence of this extractor does not provide the native implementation's source or a redistribution license.
- `NativeBridgeHelper` exposes JNI entry points including `nativeLoadMinecraftRuntime`; these depend on the native binary and its exact ABI/runtime assumptions.
- The upstream `:minecraft` module contains a large set of Mojang/Microsoft-namespaced compatibility classes and manifest registrations. The root repository's Apache-2.0 license must not be treated as blanket permission to copy third-party or proprietary game/platform code.
- ASTRA currently has no `:minecraft` module, no AndroidX Games Activity dependency, no Minecraft compatibility class set, no runtime package manager, and no equivalent native bridge. Its current Gradle setup targets Java 17 / compile SDK 35, unlike the inspected upstream toolchain.

#### Device/version compatibility gate

The user's target is Minecraft 1.26.71.1 on Android 14 / ARM64. Upstream release notes mentioning 26.70 are not proof that 26.71.1 works. Before any host implementation is marked compatible, the exact game build must pass a device test covering cold launch, native initialization, first rendered frame, touch/input, world entry, pause/resume, and clean exit.

#### Engineering decision

Do not add a fake `MinecraftActivity`, a bare AndroidX GameActivity dependency, or another `dlopen(libminecraftpe.so)` experiment: none recreates the required package/class/native runtime. Do not vendor `libgxcore.so`, proprietary Minecraft libraries, or unlicensed compatibility code. The next legitimate implementation route is to obtain a clear upstream integration/redistribution permission and a reproducible source/dependency set, or develop a clean-room adapter against documented, legally usable interfaces. Until then, ASTRA's external launcher remains explicitly external and the in-app host remains unavailable.


### Final native-source audit (2026-12-29)

A further inspection of the upstream native tree and its end-to-end test documentation resolves several remaining ambiguities:

- Upstream `e2e/README.md` explicitly identifies `libgxcore.so` as a **closed prebuilt**. The E2E test uses a placeholder app installed as `com.mojang.minecraftpe`, not a real Minecraft installation. It verifies the launcher's own preparation, Activity, native loading, EGL surface, input, and lifecycle against that placeholder. It does not prove a real Minecraft build can launch, and it does not make the closed native bridge source available.
- Upstream `app/build.gradle` expects the packed `libgxcore.so` to be supplied externally through `levi.gxcoreBundle` / `LEVI_GXCORE_BUNDLE`. The public source tree does not contain a reproducible build target for that binary. The Kotlin ZIP-bundle extractor only extracts embedded libraries; it is not the implementation of the runtime loader.
- The visible `:minecraft` `MainActivity` is a launcher-maintained compatibility class extending AndroidX Games `GameActivity`. It declares a broad Mojang-compatible Java/JNI contract used by the native game. It is not the Minecraft game implementation and cannot render the real game without the corresponding authorized native game libraries and complete preparation pipeline.
- The public `preloader-android` tree contains C++ source for mod lifecycle, signature rules, game hooks, input and mod bridges. Its CMake target links a prebuilt `libGlossHook.a` for ARM64/ARM. This is a mod/preloader subsystem, not the missing `gxcore` runtime dependency-graph loader. The repository has no declared SPDX license, no visible root README or LICENSE in the inspected tree, and the static GlossHook archive's provenance/license is also unresolved.
- The upstream E2E README confirms that the preloader hooks find nothing in the placeholder game and the test continues. That is further evidence that a green placeholder E2E run is not a real-game compatibility result.

**Final source-audit conclusion:** the public LeviLauncher source is useful for understanding the Activity contract, preparation sequence, and mod preloader, but it does not provide a complete, source-buildable, clearly licensed native runtime bridge. There is no safe code-only change ASTRA can make to turn its current external launch into an internal Minecraft session. Do not copy `libgxcore.so`, `libGlossHook.a`, or proprietary game binaries; do not substitute a guessed JNI implementation or a direct native loader.

**Next valid input needed:** a maintainer-provided source/build recipe and explicit reuse license for the runtime bridge and its dependencies, or a separately documented integration interface with clear permission. If that cannot be obtained, ASTRA must keep the internal host marked unavailable rather than claim completion. The existing private-storage separation and explicit user-consent rules remain unchanged.


### Instance architecture study (2026-12-31)

A source-level review of the current LeviLauncher Android tree identifies the instance model more precisely:

- `GameVersion` is the version/instance descriptor. It carries a stable directory name, game version code, display name, launcher-owned version directory, installed-versus-custom origin, package identity, ABI metadata, repair flags, and a version-isolation setting.
- `VersionManager` is the central owner of installed and custom version collections and the selected version. It persists the selected version identity and discovers the installed game plus launcher-managed version directories.
- `InstancesActivity` is a UI over those collections: it combines installed/custom entries, supports selecting an active version, filtering, sorting, searching, and opening per-instance settings.
- `InstanceContent` derives an instance-specific content directory only when version isolation is enabled. The source explicitly treats the official installed instance differently from launcher-managed custom instances.
- `MinecraftRuntimePreparer` resolves the selected version descriptor first, then prepares a package workspace and runtime paths from that descriptor. The selected instance is therefore an input to runtime preparation, not merely a visual profile label.

#### ASTRA implementation boundary

ASTRA will implement its own clean-room instance metadata and storage manager in Kotlin. The initial instance layer will be independent of Minecraft runtime loading and will not claim that multiple metadata entries are multiple runnable game installations.

Planned model:

- `InstanceRecord`: immutable ID, display name, source kind, version label, ABI label, creation/update timestamps, and lifecycle state.
- `InstanceStorageLayout`: ASTRA-owned root, per-instance files, cache, configuration, and content directories. Every resolved path must be canonicalized and verified to remain below the ASTRA instance root.
- `InstanceRepository`: durable metadata persistence and migration/versioning.
- `InstanceManager`: list, create, select, rename, and delete operations, with serialized mutations and a protected default instance.
- `InstanceSource`: distinguishes metadata-only placeholders, the currently installed-game reference, and user-imported APK packages. An installed-game reference stores public package/version metadata only; it does not copy the official app's private data.
- `InstanceLaunchReadiness`: reports metadata/storage readiness separately from native runtime compatibility. No instance may be marked launchable internally until a real compatible host exists and passes device validation.

#### Storage and safety invariants

- All ASTRA-managed instance data remains under ASTRA's private app storage. Do not request broad storage access.
- Creating, selecting, renaming, or deleting an ASTRA instance must never read, alter, or delete the official Minecraft app's private data.
- Imported APKs must be selected by the user through Android's document picker. Validate package identity, APK structure, ABI and version metadata before accepting them; do not download proprietary game packages from unofficial mirrors or bundle them in ASTRA.
- The installed Minecraft entry is a reference to the Android-installed package, not a copy or an ASTRA-owned installation.
- Each instance receives separate ASTRA content/config/cache roots. Existing pack/world import storage remains separate unless a future explicit, user-consented ASTRA-internal assignment flow is implemented.
- Deleting an instance may delete only files inside that instance's canonical ASTRA-owned directory. Reject symlinks/path traversal and protect the default instance.
- Instance selection is not proof of runtime support. The current external launch adapter remains external until the native host integration gate above is satisfied.

#### Implementation sequence

1. Add the Kotlin instance domain model, repository, and private storage layout with unit tests for path containment, persistence, duplicate IDs, rename/select/delete, and migration.
2. Add an installed Minecraft reference by reading only public PackageManager metadata.
3. Add explicit APK import through Storage Access Framework and read-only APK metadata validation. Do not extract or execute game libraries at this stage.
4. Add version/ABI compatibility reporting as informational metadata only.
5. Connect the selected instance to a future runtime-preparation interface only after a lawful, reproducible, version-compatible host implementation is available.

This study is an architecture decision and does not yet add runtime execution, native library loading, APK redistribution, or a UI. The public LeviLauncher repository metadata declares Apache-2.0 for covered repository code; preserve required notices for any future reuse and audit every submodule/binary separately. ASTRA's implementation should remain independently authored unless a specific source file and its complete dependencies are cleared for reuse.
