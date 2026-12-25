# ASTRAVA System Architecture

## Product boundary

ASTRAVA is an Android-first launcher and companion ecosystem for a legitimate Minecraft Bedrock installation. It does not include Minecraft proprietary source code or assets.

## Runtime layers

1. **Android host (Kotlin):** lifecycle, permissions, document picker, notifications, overlay/window integration and platform services.
2. **JNI bridge:** narrow, versioned and validated boundary between Kotlin and Rust.
3. **Rust core:** business rules, module metadata, resource metadata, profiles, update policy and orchestration.
4. **SQLite:** offline-first local settings, indexes, metadata and operation state.
5. **Supabase:** account identity, friend relationships, chat metadata, creator profiles, repository metadata and synchronization.
6. **Minecraft adapter:** capability-based integration. Features remain unavailable unless the installed game/platform combination supports them.

## Key constraints

- UI code must call the System API; it must not access Rust internals or SQLite directly.
- Android client builds must never contain Supabase service-role credentials.
- Local launcher features should remain usable offline.
- Do not silently modify or delete user worlds.
- Third-party modules require explicit permissions and a sandbox before execution is enabled.
- Pack Loadout is intentionally out of scope.
- Performance dashboards must report measured values, never fabricated improvements.

## Resource constraints

The design target includes low-memory Android devices. Use lazy initialization, bounded caches, explicit resource release and opt-in background work. A 2 GB device is a compatibility target, not a performance guarantee.
