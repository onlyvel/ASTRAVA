# Threading and Cancellation

## Android host

Use Kotlin coroutines for asynchronous orchestration. JNI dispatch must not be called from the main thread when an action can perform non-trivial work.

## Rust core

Keep core operations synchronous and deterministic where practical. Long-running operations should expose cooperative cancellation checkpoints and progress events through a future host-managed event channel.

## Cancellation contract

- Every long-running operation has a unique request ID.
- Cancellation is best-effort and never implies rollback unless the operation explicitly guarantees transactional behavior.
- File writes should use temporary files and atomic replacement where the platform supports it.
- A cancelled import must not leave a partially registered resource.

## Resource constraints

- Bound worker concurrency.
- Avoid unbounded queues.
- Release archive and image buffers as soon as possible.
- Do not poll device metrics continuously when the dashboard is not visible.
