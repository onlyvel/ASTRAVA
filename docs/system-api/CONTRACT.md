# System API Contract — v1

## Request

```json
{
  "request_id": "req_001",
  "api_major": 1,
  "action": "resource.list",
  "payload": {}
}
```

## Response

```json
{
  "request_id": "req_001",
  "api_major": 1,
  "status": "ok",
  "data": {}
}
```

Errors use `status: "error"` and an `error` object containing `code`, `message` and `retryable`.

## Initial action registry

- System: `system.info`, `system.status`
- Modules: `module.list`, `module.enable`, `module.disable`
- Resources: `resource.list`, `resource.import`, `resource.validate`, `resource.enable`, `resource.disable`, `resource.remove`, `resource.dependencies`
- Worlds: `world.list`, `world.backup`, `world.restore`
- Profiles: `profile.list`, `profile.create`, `profile.get`, `profile.rename`, `profile.update_settings`, `profile.delete`, `profile.switch`
- Performance: `performance.snapshot`, `performance.configure`
- Updates: `update.check`, `update.install`
- Social: `social.friends`, `social.message.send`
- Voice: `voice.session.create`, `voice.session.leave`
- Developer: `developer.validate_avm`, `developer.module.info`

Profile and resource actions requiring local persistence must be called only after `SystemApiClient.initialize(databasePath)` succeeds. Resource import accepts a manifest and an optional Android Storage Access Framework `content://` URI; selecting and copying the actual archive remains the Android host adapter responsibility. `profile.switch` remains unavailable until platform settings adapters are implemented.

## Compatibility rules

- Breaking changes require a new major version.
- Additive optional fields may be introduced compatibly.
- Unknown actions return a structured error.
- Every operation validates payloads and permissions before touching files or persistent state.
- UI must not query SQLite or call Rust crate internals directly.
