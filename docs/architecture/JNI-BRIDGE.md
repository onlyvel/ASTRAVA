# Kotlin ↔ Rust Bridge

Status: interface design draft. No JNI entry points are implemented yet.

## Responsibilities

Kotlin owns Android lifecycle, permissions, file-picker URIs, notifications, overlay windows and platform APIs. Rust owns portable business rules and validation.

## Boundary rules

- Expose a small set of versioned JNI methods; do not expose Rust pointers or internal structs.
- Exchange UTF-8 JSON envelopes at the boundary initially.
- Validate request size, API major, action name and payload before dispatch.
- Convert Rust panics into controlled native errors; never allow unwinding across JNI.
- Do not perform long-running work on the Android main thread.
- Use explicit cancellation and lifecycle handling for asynchronous operations.
- Treat Android content URIs as opaque host-owned references; Rust must not invent filesystem paths.
- Keep secrets and Android permission decisions in the host layer.

## Initial bridge surface

- `nativeGetApiVersion(): Int`
- `nativeDispatch(requestJson: String): String`
- `nativeCancel(requestId: String): Boolean`

These names are proposals and must be aligned with the Android implementation before use.
