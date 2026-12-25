# JNI Message Flow — v1 Draft

## Design decision

The first bridge version uses a JSON request/response envelope. This is intentionally simple and inspectable. It avoids exposing Rust-owned pointers or complex native object lifetimes to Kotlin.

## Request lifecycle

1. Kotlin creates a request ID and serializes a System API request.
2. Kotlin calls the native dispatch entry point from a background dispatcher.
3. Rust checks input size, UTF-8 validity, API major version and action syntax.
4. Rust dispatches only registered actions.
5. Rust serializes a bounded response envelope.
6. Kotlin parses the response and maps stable error codes to UI-safe states.

## Threading

- Never run disk scans, archive inspection, network requests or database work on Android's main thread.
- JNI entry points must return promptly or be wrapped by an asynchronous Kotlin layer.
- Cancellation is cooperative and keyed by request ID.
- Native callbacks into Kotlin are not part of v1.

## Limits

Initial proposed limits (subject to measurement):
- Request JSON: 1 MiB maximum.
- Response JSON: 2 MiB maximum.
- Request ID: 128 UTF-8 bytes maximum.
- Action: 96 UTF-8 bytes maximum.

Reject oversized input before parsing. Do not silently truncate JSON.

## Error codes

- API_VERSION_UNSUPPORTED
- REQUEST_TOO_LARGE
- INVALID_JSON
- INVALID_ENVELOPE
- UNKNOWN_ACTION
- PERMISSION_DENIED
- RESOURCE_UNAVAILABLE
- INTERNAL_ERROR

Error messages must not expose secrets, absolute private paths or stack traces.
