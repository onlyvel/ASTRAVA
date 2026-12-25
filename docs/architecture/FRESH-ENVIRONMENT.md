# Fresh Environment and Data Isolation

## Product rule

ASTRAVA starts with a completely empty, app-owned environment. Installing or opening
ASTRAVA must never import, copy, scan, migrate, index, or expose existing Minecraft
user data.

This is a product-level invariant, not an optional setup preference.

## First launch state

A new ASTRAVA installation starts with:
- an empty world library;
- an empty resource catalog (resource packs, behavior packs, textures, skins,
  fonts/UI packs, and templates);
- no user-created profiles;
- default ASTRAVA settings only;
- empty activity/history records;
- empty app-managed cache.

System-required defaults (database schema, bundled app resources, and default
settings) are not user Minecraft data.

## Storage boundary

- Store ASTRAVA-owned data inside ASTRAVA's application-private storage.
- Never treat Minecraft's private app directory as an ASTRAVA data source.
- Never attempt to bypass Android scoped storage, app sandboxing, or permissions.
- Do not infer that a Minecraft installation grants ASTRAVA access to its files.
- Do not create symlinks, copy hidden directories, or use privileged access to
  bridge the two applications.

## Import behavior

Import is always explicit and user-initiated:
1. The user selects a supported file or folder through Android's Storage Access
   Framework (SAF) picker.
2. ASTRAVA validates the selected content and displays what will be imported.
3. The user confirms the import.
4. ASTRAVA copies supported content into its own managed storage and registers it.
5. Cancelling or rejecting the operation leaves both environments unchanged.

A selected SAF URI is a reference granted for that operation; it is not permission
to scan neighboring directories or the Minecraft app's private storage.

No automatic Minecraft migration, world discovery, pack discovery, profile
migration, or settings migration is permitted.

## Launching Minecraft

Launching an already-installed, legitimate Minecraft app is a separate operation
from importing its data. ASTRAVA may request Android to launch the installed app
through supported package/intent mechanisms. This does not grant access to
Minecraft's private files and must not change Minecraft's data.

ASTRAVA must not claim that its separate world/resource library is automatically
visible inside Minecraft. Any future transfer must use an explicit, supported,
permission-based user action and must be documented separately.

## Reset and uninstall

- Clearing ASTRAVA data affects only ASTRAVA's own app-private data.
- ASTRAVA must never clear or reset Minecraft data.
- Uninstalling ASTRAVA must not delete or modify Minecraft worlds, packs, settings,
  or other Minecraft-owned data.

## Required QA checks

- Fresh install produces empty worlds, resources, profiles, and history.
- Existing Minecraft worlds and packs are not enumerated on first launch.
- Launching Minecraft does not copy or modify its data.
- Cancelling an SAF picker leaves ASTRAVA unchanged.
- Importing one explicitly selected file imports only that selection.
- Clearing ASTRAVA storage does not affect Minecraft.
- No code path performs background directory discovery against Minecraft storage.
