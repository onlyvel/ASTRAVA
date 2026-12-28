# ASTRAVA Resource Manager Core

This crate provides local metadata management and Bedrock `manifest.json` validation. It does not open archive files or extract them.

## Responsibilities

- Validate JSON structure, header UUID/name/version, module UUID/type/version, and dependency records.
- Infer broad pack kind from manifest module types.
- Persist resource metadata in the application's private SQLite database.
- List, enable/disable, remove, and check registered dependencies.
- Replace a pack when a newer version with the same header UUID is imported.
- Compare `min_engine_version` with a game version.
- Accept comments, trailing commas, a byte order mark and script `module_name` dependencies.
- Enforce a 256 KiB manifest limit, 2,000-record catalog limit and UUID validation.

The catalog's `enabled` flag is ASTRA metadata only; it does not enable anything in Minecraft, and the app does not show it.

## System API actions

| Action | Payload | Result |
|---|---|---|
| `resource.validate` | `manifest_json` | Validation result and issues |
| `resource.import` | `manifest_json`, optional `source_uri`, `display_name`, `display_description`, `size_bytes` | `resource` and `replaced` |
| `resource.list` | empty object | Resource records |
| `resource.compatibility` | optional `game_version` | Status and missing dependencies per pack |
| `resource.enable` | `id` | Updated record |
| `resource.disable` | `id` | Updated record |
| `resource.remove` | `id` | Removal result |
| `resource.dependencies` | `id` | Missing dependency warnings |

## Android host responsibilities

The host lets the user pick a file, inspects the archive (rejecting unsafe paths and unreasonable expansion), and passes each pack's `manifest.json` here. It owns the archive files; see `docs/architecture/ANDROID-RUNTIME.md`.

## Safety and compatibility

- Never trust filenames or paths supplied by an archive.
- Never extract into shared storage.
- Do not modify world data as a side effect of resource import.
- A registered resource is not necessarily enabled in Minecraft; activation requires a supported platform/game integration.
- Compatibility and dependency checks are metadata-based and do not guarantee runtime behaviour.
