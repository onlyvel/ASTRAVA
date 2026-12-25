# System API Error Catalog — v1

| Code | Meaning | Retryable |
|---|---|---|
| API_VERSION_UNSUPPORTED | Client and core major versions differ | No |
| REQUEST_TOO_LARGE | Request exceeds the configured size limit | No |
| INVALID_JSON | Request body is not valid JSON | No |
| INVALID_ENVELOPE | Required envelope fields are missing or invalid | No |
| UNKNOWN_ACTION | Action is not registered in this API version | No |
| PERMISSION_DENIED | Host or user permission is missing | No |
| RESOURCE_UNAVAILABLE | Requested resource is temporarily unavailable | Maybe |
| OFFLINE | Network-dependent operation cannot run offline | Yes |
| CONFLICT | State changed since the operation was prepared | Maybe |
| INTERNAL_ERROR | Unexpected internal failure | Maybe |

## Response shape

```json
{
  "request_id": "req_001",
  "api_major": 1,
  "status": "error",
  "error": {
    "code": "UNKNOWN_ACTION",
    "message": "The requested action is not available.",
    "retryable": false
  }
}
```

Clients should branch on code, not localized message text.
