# Resource Center, Projects and Content Manager

## Parts

| Part | Where | Job |
| --- | --- | --- |
| Catalog backend | `backend/supabase` | Public list of projects; the only place listings are written |
| Catalog client | `android/app/.../catalog` | Reads the catalog and asks its function for changes |
| GitHub client | `.../github` | Repositories and releases, without credentials |
| Downloads | `.../download`, `platform/DownloadService` | Release files into private storage |
| Content library | `platform/ContentLibrary`, `content` | Validation, import, history |
| Screens | `app/ResourceCenterScreen`, `ContentScreen`, `ProjectsHubScreen`, `ProjectEditorScreen`, `HubViewModel` | Interface |

`net`, `github`, `catalog`, `download` and `content` have no Android imports, so
their unit tests run on any JVM.

## From a release to the library

1. The project page asks GitHub for the releases. The catalog's copy is used
   when GitHub cannot be asked, and the page says it may be out of date.
2. The app downloads the asset's `browser_download_url`, following GitHub's
   redirect. ASTRA never hosts, proxies or caches release files for others, so
   GitHub's download counter stays true.
3. Downloads run one at a time. A dropped connection is retried and resumed with
   a `Range` request; a paused or interrupted file survives closing the app.
4. The finished file must have the listed size, be a ZIP archive and match
   GitHub's SHA-256 digest when GitHub gives one.
5. It then goes through the same import as a file chosen by hand: archive
   inspection with size and entry limits, manifest parsing, duplicate detection.

Nothing is installed into Minecraft. Sending a file to the game stays a separate
action the person starts.

## Storage

All of it is ASTRA's app-private storage (`filesDir`):

| Folder or file | Holds |
| --- | --- |
| `resources/imports` | Imported packs |
| `worlds` | Imported worlds |
| `downloads` | Unfinished and unverified downloads |
| `network` | Cached GitHub answers and pictures (cleared with temporary files) |
| `creator` | The creator key and project drafts |

## Publishing and ownership

The app is not trusted with facts about a repository. The `catalog` function
reads repository, releases and assets from GitHub itself, and accepts a change
only with the key whose hash the creator committed to `.astra-verify`. Database
rules let the public key read listed projects and nothing else. Details and
deployment steps are in [`backend/supabase/README.md`](../../backend/supabase/README.md).

Publishing needs no GitHub token in the app. The optional `GITHUB_TOKEN` lives
only in the function's secrets.

## Configuration

A build takes the catalog's URL and publishable key from `astra.catalogUrl` and
`astra.catalogKey` (or `ASTRA_CATALOG_URL` and `ASTRA_CATALOG_KEY`). Without
them the app says the catalog is not connected, and local features work as
before.

## Limits

- The catalog reads at most ten pages of releases (300).
- Signed-out GitHub requests are limited to 60 an hour per network. Answers are
  cached for ten minutes and rechecked with their ETag.
- "Past 7 days" comes from daily totals recorded when a listing is synchronised,
  so it is approximate for projects that are rarely opened.
- Losing the app's data loses the creator key. Publishing the same repository
  again recovers the listing.
