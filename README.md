ASTRA

ASTRA is an Android-first Minecraft Bedrock companion launcher and resource workspace.

## Project status

Early development.

## Architecture

- Kotlin + Jetpack Compose: Android application and interface
- Rust: platform-independent system core
- SQLite: device-local metadata and settings
- Supabase: optional online services

## Storage ownership

ASTRA uses its own Android app-private storage for projects, imported resource archives, indexes, and local metadata. Minecraft Bedrock remains a separately installed application with separately owned storage. ASTRA does not scan, read, copy, or modify Minecraft's private app data.

Imported `.mcpack` files are copied into ASTRA-private storage after the user selects them through Android's document picker. They are not installed into Minecraft automatically. A future export/integration action must be explicit, user-confirmed, and use a supported Android/Minecraft import mechanism.

Minecraft proprietary source code and assets are not included.