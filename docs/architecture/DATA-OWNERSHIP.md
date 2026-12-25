# Data Ownership and Persistence

## Local SQLite

SQLite is the source of truth for device-local launcher data:
- app preferences and selected interface mode
- resource and world metadata indexes
- profile definitions and HUD configuration
- operation history and backup metadata
- pending synchronization operations

## Supabase

Supabase stores account and shared online data:
- authentication identity
- friend relationships and requests
- private/group chat records and delivery metadata
- creator profiles and repository metadata
- update catalog metadata
- references to package objects in Storage

## Sync behavior

- Local features must remain usable without network access.
- Queue eligible changes for later synchronization.
- Resolve conflicts explicitly; do not silently overwrite user-authored files.
- Do not upload worlds, packs or personal files without clear user action and consent.

## Credentials

The Android client may contain only public client configuration. Supabase service-role credentials belong only in trusted server-side functions.
