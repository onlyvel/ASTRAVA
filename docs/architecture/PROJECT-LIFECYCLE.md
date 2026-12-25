# Project and Session Lifecycle

## Ownership and isolation

- Project metadata is stored in ASTRAVA's private SQLite database.
- Project records do not import, reference, or enumerate Minecraft worlds or Minecraft app-owned files.
- Project file directories and world editing are separate capabilities and are not implied by creating a metadata record.
- Deleting a project removes only its ASTRAVA metadata record. It never deletes Minecraft data.

## System API

All requests use the existing versioned System API envelope and an object payload.

| Action | Payload | Result |
|---|---|---|
| `project.list` | `{}` | `data.projects[]` |
| `project.create` | `{ "name": "...", "description": "..." }` | `data.project` |
| `project.get` | `{ "id": "uuid" }` | `data.project` |
| `project.rename` | `{ "id": "uuid", "name": "..." }` | `data.project` |
| `project.open` | `{ "id": "uuid" }` | `data.session` |
| `project.active` | `{}` | `data.session` or null |
| `project.close` | `{}` | `data.session` |
| `project.delete` | `{ "id": "uuid" }` | `data.deleted` |

## Lifecycle rules

- Names contain 1–80 trimmed Unicode characters.
- Descriptions are limited to 500 Unicode characters.
- Maximum catalog size is 500 projects.
- Only one project session may be active in this app process/database at a time.
- Opening updates the last-opened timestamp; closing clears the active session marker.
- An active project cannot be deleted.
- Project creation, opening, closing, and deletion update related metadata through a single SQLite transaction.
- Active-session records persist the exact `opened_at_unix` value independently of project metadata edits. Existing databases containing the earlier string-only active marker remain readable.

## UI integration

Use `(application as AstravaApplication).runtime.dispatch(action, payload)` from a lifecycle-aware coroutine. Check `status == "ok"` before reading `data`. A successful `project.open` means the metadata session is active; it does not mean a Minecraft world has been opened.

The UI may expose project listing, creation, rename, open, close, and metadata deletion. Do not label project metadata as a world save or imply Minecraft world import/export exists.
