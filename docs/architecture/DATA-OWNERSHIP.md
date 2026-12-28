# Data Ownership and Persistence

## ASTRA private storage

ASTRA owns its app-private Android storage. It is separate from the official Minecraft Bedrock application's sandbox.

ASTRA stores:
- local project records and session metadata
- pack and world metadata in its private SQLite database
- imported pack copies under `filesDir/resources/imports`
- imported world copies under `filesDir/worlds`
- a diagnostic log under `filesDir/logs`
- app settings, profiles, and operation metadata

The Android document picker grants access only to a user-selected source document. ASTRA copies the selected archive into its own private directory and does not retain permission to browse unrelated documents.

## Minecraft storage

Minecraft Bedrock remains separately installed and owns its own app data. ASTRA must not:
- enumerate Minecraft's private directories
- read or modify Minecraft worlds, packs, settings, or databases
- silently copy ASTRA resources into Minecraft
- claim that an ASTRA-imported pack is active in Minecraft

## Explicit resource transfer

Importing a pack or world into ASTRA means only that a private ASTRA copy and metadata record have been created. It does not install anything into Minecraft, and later play in Minecraft does not change ASTRA's copy.

Transfer is a separate action the user starts and confirms from the Resources or Worlds page. It either grants Minecraft temporary read access to that one archive through a `FileProvider` (limited to `filesDir/resources/imports` and `filesDir/worlds`), or writes a copy to a location picked with the system document picker. ASTRA reports only that the file was handed over or saved, never that Minecraft imported it. No route bypasses Android sandbox protections.

## Online synchronization

- Local features should remain usable without network access.
- Do not upload worlds, packs, or personal files without clear user action and consent.
- Resolve conflicts explicitly; do not silently overwrite user-authored files.

## Credentials

The Android client may contain only public client configuration. Supabase service-role credentials belong only in trusted server-side functions.