# Supabase Backend

Supabase is reserved for online identity and shared ecosystem data. Local
records stay on the device. Nothing here is required for ASTRA's local features.

## Project catalog

The public list behind the Resource Center.

```
App ── reads ──▶ PostgREST (publishable key, Row Level Security)
App ── changes ▶ Edge Function `catalog` ──▶ GitHub (checks)
                                          └─▶ Postgres + Storage (service role)
App ── downloads ▶ GitHub release asset (never through this backend)
```

- `migrations/` holds the schema. The public roles can only `select` listed
  projects, their releases and assets. `owner_key_hash` and moderation holds are
  not readable.
- `functions/catalog/` is the only writer. It never trusts what the app says
  about a repository: it reads the repository, releases and assets from GitHub.
- Release files are not copied or proxied, so GitHub's download counts stay true.

### Who owns a listing

Each installation makes a random key. To publish, the creator commits the line
`astra-verify=<sha256 of the key>` to `.astra-verify` on the repository's default
branch. Only someone who can write to the repository can do that, and the app
needs no GitHub sign-in or token. Publishing a repository that is already listed
hands the listing to the new key, which also recovers a lost phone.

A listing keeps GitHub's numeric repository id, so renames and transfers are
followed and a reused name cannot take it over.

### Function actions

`POST /functions/v1/catalog` with `{"action": …}`. Replies are
`{"ok": true, "data": …}` or `{"ok": false, "error": {"code", "message"}}`.

| Action | Needs | Does |
| --- | --- | --- |
| `publish` | key, form, icon | Verifies the repository and lists it |
| `update` | key, project_id, form, icon or null | Changes the listing, re-reads releases |
| `refresh` | project_id, key or null | Re-reads releases (owner: once a minute, others: once in 30 minutes) |
| `set_status` | key, project_id, published | Unpublishes, or verifies again and republishes |
| `delete` | key, project_id | Removes the listing; the repository is untouched |
| `mine` | key | Lists this key's projects, published or not |

### Moderation

There is no admin screen. In the Supabase dashboard set `featured`, or set
`moderation = 'hidden'` with a `moderation_note` (the owner sees the note). A
hidden repository stays hidden if it is deleted and published again; remove its
row from `moderation_holds` to lift that.

### Deploy

No hosted project is created by this repository. With a project of your own:

```sh
supabase --workdir backend link --project-ref <ref>
supabase --workdir backend db push
supabase --workdir backend secrets set GITHUB_TOKEN=<token with no permissions>
supabase --workdir backend functions deploy catalog
```

`GITHUB_TOKEN` is optional but recommended: without it GitHub allows only 60
requests an hour from the function's shared address.

Then give the app the project URL and **publishable** key, which are public:
set the repository variables `ASTRA_CATALOG_URL` and `ASTRA_CATALOG_KEY` for CI,
or pass `-Pastra.catalogUrl=… -Pastra.catalogKey=…` to Gradle. A build without
them says the catalog is not connected.

### Test

```sh
POSTGREST=/path/to/postgrest backend/supabase/tests/run.sh
```

Runs the migrations on a throwaway PostgreSQL with a real PostgREST and a
stand-in for GitHub and Storage. CI runs the same script.

## Later

- Auth for user identity, Realtime for chat events and voice-session signaling,
  Storage for community module packages and approved assets.

## Rules

- Never place the service-role key in the Android app or Rust client.
- Enable and test RLS for every user-facing table.
- Validate ownership and permissions server-side.
- Keep voice media transport separate from signaling; Realtime signaling alone
  is not a voice-media server.
