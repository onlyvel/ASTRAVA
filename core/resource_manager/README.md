# ASTRAVA Resource Manager Core

This crate provides local metadata management and Bedrock `manifest.json` validation. It does not open archive files or extract them.

## Responsibilities

- Validate JSON structure, header UUID/name/version, module UUID/type/version, and dependency records.
- Infer broad pack kind from manifest module types.
- Persist resource metadata in the application's private SQLite database.
- List, enable/disable, remove, and check registered dependencies.
- Enforce a 256 KiB manifest limit, 2,000-record catalog limit, UUID validation, and duplicate header UUID detection.

## System API actions

| Action | Payload | Result |
|---|---|---|
| `resource.validate` | `manifest_json` | Validation result and issues |
| `resource.import` | `manifest_json`, optional `source_uri` | Registered metadata record |
| `resource.list` | empty object | Resource records |
| `resource.enable` | `id` | Updated record |
| `resource.disable` | `id` | Updated record |
| `resource.remove` | `id` | Removal result |
| `resource.dependencies` | `id` | Missing dependency warnings |

## Android host responsibilities

The Android host must use the Storage Access Framework (SAF) to let the user select a file and obtain a persisted read permission where supported. It must inspect the archive entry paths, reject traversal/absolute paths and unreasonable expansion sizes, extract into an app-private staging directory, and read the pack's `manifest.json`. Only after archive inspection and manifest validation should the host register metadata.

The current `resource.import` action registers validated manifest metadata and an optional `content://` URI. It does **not** copy, extract, or activate a `.mcpack`, `.mcaddon`, or `.mcworld` archive. The host adapter and archive safety checks are a separate implementation stage.

## Safety and compatibility

- Never trust filenames or paths supplied by an archive.
- Never extract into shared storage or overwrite a user's existing pack silently.
- Do not modify world data as a side effect of resource import.
- A registered resource is not necessarily enabled in Minecraft; activation requires a supported platform/game integration.
- Dependency checking is metadata-based and reports missing exact UUID/version matches. It does not guarantee runtime compatibility.
