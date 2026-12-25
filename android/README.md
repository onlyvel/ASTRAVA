# Android Host

The Android application host will use Kotlin and Jetpack Compose. UI implementation and visual design are handled separately; this directory owns platform integration.

Planned responsibilities:
- application lifecycle and permission orchestration
- Storage Access Framework and content URI handling
- overlay and notification integration
- JNI loading and request dispatch
- SQLite database lifecycle and migrations
- audio routing and Android platform capabilities

The Rust core must remain independent of Android UI classes. No production Android application module has been generated yet.
