# Security Policy

ASTRAVA is in early development. Security-sensitive features are not considered production-ready.

## Reporting

Do not publish credentials, private user data or exploit details in public issues. Report suspected vulnerabilities privately to the repository owner.

## Security requirements

- Never embed Supabase service-role keys in Android or Rust client binaries.
- Enforce authorization with backend policies; authentication alone is not authorization.
- Validate imported archives and manifests before processing.
- Treat community modules as untrusted input.
- Verify package integrity before installation.
- Do not execute third-party module code until a permission model and sandbox are implemented.
- Preserve user data and require confirmation for destructive operations.
