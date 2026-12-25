# Profile System — Storage Contract

## Ownership

The Rust `astrava-profile-system` crate owns profile validation and persistence rules. Android/UI layers must call the versioned System API; they must not access SQLite or this crate directly.

## Local data

Profiles are stored in the application-private SQLite database through `astrava-storage-core`.

- Index key: `profiles/index`
- Record key: `profiles/item/{uuid}`
- Profile schema version: `1`
- Maximum profiles: `100`
- Name: 1–64 trimmed Unicode characters
- Description: maximum 240 Unicode characters
- Settings: JSON value owned by the profile schema
- Timestamps: Unix seconds supplied by the platform adapter

The storage crate does not decide which Minecraft worlds or packs are active. A profile stores configuration metadata only. Switching profiles must never move, overwrite, or delete world files.

## Supported crate operations

| Operation | Behavior |
|---|---|
| list | Read indexed profiles and sort by name |
| create | Validate and persist a new UUID profile |
| get | Retrieve one profile by UUID |
| rename | Change the display name and update timestamp |
| update_settings | Replace profile settings and update timestamp |
| delete | Remove the profile record and index entry |

## Transaction and recovery note

The current index and profile record writes are separate SQLite statements. A future migration should move multi-record mutations into a single transaction before exposing profile creation/deletion through the public System API. On startup, a consistency checker should reconcile orphan records and missing index entries without deleting user data automatically.

## API mapping (planned)

- `profile.list` → `ProfileManager::list`
- `profile.create` → `ProfileManager::create`
- `profile.switch` → resolve and validate a profile, then apply its settings through explicit platform adapters

These actions are not yet wired into the JSON dispatcher. The crate is an internal foundation, not a claim that the end-user profile UI is functional.
