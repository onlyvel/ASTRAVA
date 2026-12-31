# ASTRA Native Core Migration: Rust to C++ / Kotlin / Java

Status: migration specification; implementation is intentionally staged.

Target branch: `feature/astrava-ui`

## Decision

ASTRA will no longer use Rust in its target architecture. Existing Rust code remains in the repository temporarily as the behavioral reference until each replacement has been implemented, built, and tested. Do not delete or disconnect the Rust workspace before parity gates pass.

## Target language ownership

- Kotlin: Android application, lifecycle, runtime preparation, host Activity, storage/platform adapters, coroutine orchestration.
- Java: Java-facing compatibility contracts where required by Android or the Minecraft runtime host.
- C++17: ASTRA System Core, domain services, SQLite access, JSON System API dispatcher, JNI implementation, and Native Runtime Bridge.
- CMake: native build configuration and ABI packaging.

## Existing Rust surface to replace

The current Cargo workspace contains these core crates:

1. `launcher_core`: System API envelope and dispatcher.
2. `module_system`: module metadata and module lifecycle model.
3. `resource_manager`: resource manifest validation, import catalog, dependency and compatibility checks.
4. `storage_core`: SQLite schema, key/value store, validation and transactions.
5. `security_core`: trust and integrity policy types.
6. `profile_system`: profile records and operations.
7. `project_system`: project catalog and creator-project publishing records.
8. `world_system`: ASTRA-owned world archive catalog. It must never access Minecraft's private world directory.
9. `android/native-bridge`: Rust JNI shared library, to be replaced by C++ JNI.

The Android Kotlin `NativeBridge` currently loads `astrava_core` and calls three JNI methods. Preserve this public JNI contract during the first migration so Kotlin callers do not need a simultaneous rewrite.

## Required native layout

Create a CMake-built native library with a stable name `astrava_core`, with source organized by responsibility:

- `android/app/src/main/cpp/CMakeLists.txt`
- `android/app/src/main/cpp/include/astrava/`
- `android/app/src/main/cpp/src/api/`
- `android/app/src/main/cpp/src/storage/`
- `android/app/src/main/cpp/src/modules/`
- `android/app/src/main/cpp/src/resources/`
- `android/app/src/main/cpp/src/security/`
- `android/app/src/main/cpp/src/profiles/`
- `android/app/src/main/cpp/src/projects/`
- `android/app/src/main/cpp/src/worlds/`
- `android/app/src/main/cpp/src/jni/`

Use C++17 and Android NDK. Prefer Android platform SQLite (or a vetted SQLite dependency) and a vetted JSON library. Do not introduce Rust/Cargo or download opaque prebuilt binaries.

## Compatibility contract

The JSON System API remains version 1 initially:

- Request: `request_id`, `api_major`, `action`, `payload`.
- Response: `request_id`, `api_major`, `status`, and either `data` or `error`.
- Preserve action names, JSON field names, limits, validation behavior, error codes, database schema version, and transaction semantics.
- Enforce the existing 1 MiB request limit and 2 MiB response limit.
- JNI methods remain `nativeGetApiVersion()`, `nativeInitialize(String databasePath)`, and `nativeDispatch(String requestJson)`.

## Migration order and gates

### Phase 0 — Inventory and freeze
- Record every exported System API action and its payload/response contract.
- Record SQLite schema and migration behavior.
- Capture tests and fixtures from each Rust crate.
- Keep Rust CI active as the reference implementation.

### Phase 1 — C++ foundation and JNI
- Add CMake and C++17 build.
- Implement JNI exports with defensive input handling and exception containment.
- Build `libastrava_core.so` for arm64-v8a, armeabi-v7a and x86_64.
- Verify JNI API version and initialization on Android before porting feature actions.

### Phase 2 — Storage and security
- Port SQLite initialization, schema checks, key/value operations, batch transactions and size limits.
- Port trust/integrity types and validation.
- Verify database compatibility against existing ASTRA databases; never reset or overwrite user data.

### Phase 3 — Domain services
- Port module, resource, profile, project, creator-project and world catalog behavior.
- Keep world records limited to archives explicitly imported into ASTRA. Never enumerate or modify official Minecraft worlds, packs, or settings.
- Port validation and error behavior, not just data structures.

### Phase 4 — Dispatcher and Android integration
- Port all dispatcher actions and response envelopes.
- Keep the Kotlin API client stable and run contract parity tests against the Rust reference.
- Switch Android builds to CMake only after all required actions pass.

### Phase 5 — Removal
- Remove Cargo manifests, Rust source, Rust JNI build steps and Rust CI only after:
  1. C++ builds for all supported ABIs;
  2. native unit/contract tests pass;
  3. Android unit tests pass;
  4. APK assembles and installs;
  5. existing database opens without migration loss;
  6. every previously implemented System API action has parity evidence.

## Minecraft runtime boundary

The Rust-to-C++ migration does not itself make Minecraft loadable inside ASTRA. Runtime Preparation, the Java/Kotlin Activity contract, and the native runtime bridge are separate work. Do not call `dlopen` on the installed game's `libminecraftpe.so` as a substitute for a compatible runtime. Do not bundle proprietary Minecraft binaries or unlicensed LeviLauncher native components. Only enable in-app launch after the runtime bridge's provenance, compatibility and device-level behavior are verified.

## Safety and storage invariants

- All ASTRA database files remain under ASTRA's private application storage.
- No access to Minecraft's private app data or bypass of Android sandbox/SELinux.
- No automatic import, copy, migration, or exposure of official Minecraft worlds, packs, or settings.
- Explicit user-selected SAF transfers remain the only cross-app file transfer path.
- No external-app launch fallback is added to satisfy the in-app launch requirement.

## Current implementation status

This document records the target and gates. It is not evidence that the C++ port or Minecraft runtime is complete. The Rust implementation remains the reference until replacement tests demonstrate parity.
