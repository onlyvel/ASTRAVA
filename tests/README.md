# Test Strategy

The project is early-stage. Tests should be added alongside each implementation.

## Required layers

- Unit tests: pure Rust validation, state transitions and serialization.
- Integration tests: System API dispatch, SQLite persistence and migration behavior.
- Compatibility tests: Android API levels, Minecraft version capability detection and low-memory behavior.
- Security tests: malformed archives, path traversal attempts, invalid manifests, permission denial and untrusted module handling.

Never use real user worlds or personal files as destructive test fixtures.
