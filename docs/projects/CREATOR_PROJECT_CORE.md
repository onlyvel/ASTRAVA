# Creator Project Core

This document describes the first local System Core slice for creator projects.

## Scope implemented

Creator project drafts are stored in ASTRA's local SQLite-backed System Core. They are separate from ordinary local Project Workspace records.

Each draft stores:
- name (1–80 characters)
- summary (1–160 characters)
- full description (up to 10,000 characters)
- optional HTTPS icon URL
- canonical public GitHub repository URL
- category
- up to 12 tags
- created/updated timestamps
- verification state

Repository URLs are normalized to `https://github.com/{owner}/{repository}`. Nested paths, non-HTTPS URLs, query strings and fragments are rejected.

## System API

All actions use the normal System API envelope (`api_major: 1`) and the local database.

### Create draft

Action: `creator.project.create`

Payload:
```json
{
  "name": "Example Addon",
  "summary": "A short summary",
  "description": "Full project description",
  "icon_url": "https://example.com/icon.png",
  "repository_url": "https://github.com/creator/example-addon",
  "category": "addons",
  "tags": ["survival", "bedrock"]
}
```

Returns `data.project`.

### List drafts

Action: `creator.project.list`

Returns `data.projects`.

### Get draft

Action: `creator.project.get`

Payload: `{"id":"<creator-project-uuid>"}`

Returns `data.project`.

### Update draft

Action: `creator.project.update`

Requires `id` plus all create fields. Updating metadata resets verification to `unverified`.

### Delete draft

Action: `creator.project.delete`

Payload: `{"id":"<creator-project-uuid>"}`

## Important publication boundary

A saved draft is **not** a published Resource Center project. The local core cannot prove that a GitHub repository is public, that it has a published release, or that release assets are safe and downloadable. Therefore the record remains `verification_state: "unverified"`.

The next integration must:
1. Query GitHub's public repository and releases APIs.
2. Reject private, missing, archived or otherwise ineligible repositories according to product policy.
3. Require at least one published, non-draft release with supported downloadable assets.
4. Validate asset metadata and supported file types.
5. Submit the verified metadata to a trusted shared catalog backend.
6. Revalidate on refresh so deleted releases and changed repositories do not remain falsely available.

The Android client must not be allowed to self-assert a verified/published state. The shared catalog write must be performed by a trusted backend using server-side validation and Row Level Security. Do not put a Supabase service-role key in the APK.

## Not implemented in this slice

- GitHub repository/release network client
- GitHub release refresh and asset snapshots
- creator authentication/ownership
- shared Resource Center catalog
- download manager and GitHub asset download accounting
- server-side publication verification

No ASTRA-specific Supabase project is currently configured in the connected account. Do not silently create a paid/hosted backend project as part of this local core change.
