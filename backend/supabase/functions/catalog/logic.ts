// The only way anything is written to the catalog. Nothing the app sends about a
// repository is trusted: ownership is proven by a file committed to it, and
// repository, release and asset facts are read from GitHub here.

export interface Env {
  supabaseUrl: string;
  /** Address the app can reach, for public icon links. Defaults to supabaseUrl. */
  publicUrl?: string;
  serviceKey: string;
  /** Optional, raises GitHub's rate limit. Needs no permissions. */
  githubToken?: string;
  githubApi?: string;
  githubRaw?: string;
}

const CATEGORIES = ["addons", "resource_packs", "behavior_packs", "worlds", "skins", "maps", "texture_packs", "templates"];
const CONTENT = /\.(mcpack|mcaddon|mcworld|mctemplate|zip)$/i;
const VERSION = /^\d{1,3}(\.\d{1,3}){1,3}$/;
const TAG = /^[a-z0-9][a-z0-9-]{0,31}$/;
const VERIFY_FILE = ".astra-verify";
const MAX_BODY = 700_000;
const MAX_ICON = 262_144;
const MAX_PAGES = 10;
/** How stale a project must be before someone who is not its owner can refresh it. */
const PUBLIC_REFRESH_SECONDS = 30 * 60;
const OWNER_REFRESH_SECONDS = 60;

const PROJECT_COLUMNS = "id,repo_id,owner_login,repo_name,owner_avatar_url,name,summary,description,category,tags," +
  "icon_url,screenshots,mc_min_version,mc_max_version,license,featured,stars,total_downloads,latest_tag," +
  "latest_release_at,release_count,status,moderation,moderation_note,synced_at,created_at,updated_at";

class Failure extends Error {
  code: string;
  status: number;
  constructor(code: string, status: number, message: string) {
    super(message);
    this.code = code;
    this.status = status;
  }
}

type Json = Record<string, unknown>;

export async function handle(request: Request, env: Env): Promise<Response> {
  try {
    if (request.method !== "POST") throw new Failure("BAD_REQUEST", 405, "Send a POST request.");
    const body = await readBody(request);
    const data = await route(body, env);
    return reply(200, { ok: true, data });
  } catch (error) {
    if (error instanceof Failure) {
      return reply(error.status, { ok: false, error: { code: error.code, message: error.message } });
    }
    console.error(error);
    return reply(500, { ok: false, error: { code: "INTERNAL", message: "The catalog could not finish that request." } });
  }
}

function reply(status: number, body: Json): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json" } });
}

async function readBody(request: Request): Promise<Json> {
  const text = await request.text();
  if (text.length > MAX_BODY) throw new Failure("BAD_REQUEST", 413, "The request is too large.");
  try {
    const value = JSON.parse(text);
    if (value && typeof value === "object" && !Array.isArray(value)) return value as Json;
  } catch { /* reported below */ }
  throw new Failure("BAD_REQUEST", 400, "The request is not a JSON object.");
}

async function route(body: Json, env: Env): Promise<Json> {
  const database = new Database(env);
  const github = new GitHub(env);
  switch (body.action) {
    case "publish":
      return { project: await publish(body, env, database, github) };
    case "update":
      return { project: await update(body, env, database, github) };
    case "refresh":
      return { project: await refresh(body, database, github) };
    case "set_status":
      return { project: await setStatus(body, database, github) };
    case "delete":
      await remove(body, env, database);
      return {};
    case "mine":
      return { projects: (await database.projects(`owner_key_hash=eq.${await keyHash(body)}&order=created_at.desc`)).map(publicShape) };
    default:
      throw new Failure("BAD_REQUEST", 400, "Unknown action.");
  }
}

// Actions -----------------------------------------------------------------

async function publish(body: Json, env: Env, database: Database, github: GitHub): Promise<Json> {
  const hash = await keyHash(body);
  const form = readForm(body.form);
  const icon = readIcon(body.icon);
  if (!icon) throw invalid("Choose a project icon.");
  const source = await inspect(github, form.repository, hash);
  const [existing] = await database.projects(`repo_id=eq.${source.repository.id}`);
  const fields: Json = {
    ...form.fields,
    ...repositoryFields(source.repository),
    icon_url: await database.storeIcon(env, source.repository.id, icon),
    // Proving control of the repository is what makes someone its publisher, so
    // this also recovers a listing whose key was lost.
    owner_key_hash: hash,
    status: "published",
  };
  const id = await database.save(existing ? existing.id as string : null, fields, source.releases);
  // Publishing a listed repository again may bring a new icon; the old file goes.
  if (existing && existing.icon_url !== fields.icon_url) await database.removeIcon(env, existing.icon_url as string);
  return publicShape(await database.project(id));
}

async function update(body: Json, env: Env, database: Database, github: GitHub): Promise<Json> {
  const hash = await keyHash(body);
  const project = await owned(body, database, hash);
  const form = readForm(body.form);
  const icon = readIcon(body.icon);
  const source = await inspect(github, form.repository, hash);
  if (source.repository.id !== Number(project.repo_id)) {
    throw new Failure("REPOSITORY_CHANGED", 422, "A listing keeps its repository. Register the other one as a new project.");
  }
  const fields: Json = { ...form.fields, ...repositoryFields(source.repository) };
  if (icon) fields.icon_url = await database.storeIcon(env, source.repository.id, icon);
  await database.save(project.id as string, fields, source.releases);
  if (icon && fields.icon_url !== project.icon_url) await database.removeIcon(env, project.icon_url as string);
  return publicShape(await database.project(project.id as string));
}

async function refresh(body: Json, database: Database, github: GitHub): Promise<Json> {
  const project = await database.project(uuid(body.project_id));
  const owner = typeof body.key === "string" && (await keyHash(body)) === await database.ownerHash(project.id as string);
  // Anyone may bring a public listing up to date, but only so often.
  if (!owner && (project.status !== "published" || project.moderation !== "visible")) throw notFound();
  const age = (Date.now() - Date.parse(project.synced_at as string)) / 1000;
  if (age < (owner ? OWNER_REFRESH_SECONDS : PUBLIC_REFRESH_SECONDS)) return publicShape(project);

  let source;
  try {
    source = await read(github, { owner: project.owner_login as string, name: project.repo_name as string });
    if (source.repository.id !== Number(project.repo_id)) throw gone();
  } catch (error) {
    if (error instanceof Failure && (error.code === "REPOSITORY_NOT_FOUND" || error.code === "REPOSITORY_PRIVATE")) {
      // A listing nobody can download from is taken down until its owner publishes it again.
      await database.save(project.id as string, { status: "unpublished" }, null);
    }
    throw error;
  }
  await database.save(project.id as string, repositoryFields(source.repository), source.releases);
  return publicShape(await database.project(project.id as string));
}

async function setStatus(body: Json, database: Database, github: GitHub): Promise<Json> {
  const hash = await keyHash(body);
  const project = await owned(body, database, hash);
  if (typeof body.published !== "boolean") throw new Failure("BAD_REQUEST", 400, "Say whether it is published.");
  if (body.published) {
    const source = await inspect(github, { owner: project.owner_login as string, name: project.repo_name as string }, hash);
    if (source.repository.id !== Number(project.repo_id)) throw gone();
    await database.save(project.id as string, { ...repositoryFields(source.repository), status: "published" }, source.releases);
  } else {
    await database.save(project.id as string, { status: "unpublished" }, null);
  }
  return publicShape(await database.project(project.id as string));
}

/** Removes the listing only; the repository and its releases are never touched. */
async function remove(body: Json, env: Env, database: Database): Promise<void> {
  const project = await owned(body, database, await keyHash(body));
  await database.delete(project.id as string);
  await database.removeIcon(env, project.icon_url as string);
}

async function owned(body: Json, database: Database, hash: string): Promise<Json> {
  const project = await database.project(uuid(body.project_id));
  if (await database.ownerHash(project.id as string) !== hash) {
    throw new Failure("NOT_OWNER", 403, "This project was registered from another installation. Publish it again to manage it here.");
  }
  return project;
}

/** Proof of control first, because it costs no GitHub API request. */
async function inspect(github: GitHub, ref: RepoRef, hash: string): Promise<Source> {
  await github.verify(ref, hash);
  return read(github, ref);
}

async function read(github: GitHub, ref: RepoRef): Promise<Source> {
  const repository = await github.repository(ref);
  if (repository.private) throw new Failure("REPOSITORY_PRIVATE", 422, "The repository is private. Only public repositories can be listed.");
  if (repository.disabled) throw new Failure("REPOSITORY_DISABLED", 422, "GitHub has disabled this repository.");
  const releases = await github.releases({ owner: repository.owner, name: repository.name });
  if (releases.length === 0) throw new Failure("NO_RELEASE", 422, "It has no published release. Publish a release on GitHub first.");
  if (!releases.some((release) => release.assets.some((asset) => CONTENT.test(asset.name) && asset.size > 0))) {
    throw new Failure("NO_ASSET", 422, "No release has a .mcpack, .mcaddon, .mcworld, .mctemplate or .zip file attached.");
  }
  return { repository, releases };
}

function repositoryFields(repository: Repository): Json {
  return {
    repo_id: repository.id,
    owner_login: repository.owner,
    repo_name: repository.name,
    owner_avatar_url: repository.avatar,
    stars: repository.stars,
  };
}

function publicShape(row: Json): Json {
  const { repo_id: _repo, synced_at: _synced, ...rest } = row;
  return rest;
}

// Input -------------------------------------------------------------------

interface RepoRef {
  owner: string;
  name: string;
}

function parseRepository(input: unknown): RepoRef {
  const problem = invalid("Enter a GitHub repository address, such as github.com/owner/name.");
  if (typeof input !== "string" || input.length > 300) throw problem;
  let url: URL;
  try {
    const text = input.trim();
    url = new URL(text.includes("://") ? text : `https://${text}`);
  } catch {
    throw problem;
  }
  if (!["https:", "http:"].includes(url.protocol) || url.username || url.password) throw problem;
  if (!["github.com", "www.github.com"].includes(url.hostname)) throw problem;
  const [owner, rawName] = url.pathname.split("/").filter(Boolean);
  const name = (rawName ?? "").replace(/\.git$/, "");
  if (!/^[A-Za-z0-9][A-Za-z0-9-]{0,38}$/.test(owner ?? "") || !/^[A-Za-z0-9._-]{1,100}$/.test(name) || name === "." || name === "..") {
    throw problem;
  }
  return { owner, name };
}

function readForm(value: unknown): { repository: RepoRef; fields: Json } {
  if (!value || typeof value !== "object") throw new Failure("BAD_REQUEST", 400, "The project form is missing.");
  const form = value as Json;
  const text = (key: string) => (typeof form[key] === "string" ? (form[key] as string).trim() : "");
  const length = (s: string) => [...s].length;
  const name = text("name");
  const summary = text("summary");
  const description = text("description");
  if (length(name) < 3 || length(name) > 80 || /\p{Cc}/u.test(name)) throw invalid("The name needs 3 to 80 characters.");
  if (length(summary) < 10 || length(summary) > 160 || /\p{Cc}/u.test(summary)) throw invalid("The summary needs 10 to 160 characters.");
  if (length(description) < 20 || length(description) > 10_000) throw invalid("The description needs 20 to 10000 characters.");
  if (!CATEGORIES.includes(text("category"))) throw invalid("Choose a category.");

  const list = (key: string, max: number, ok: (item: string) => boolean, message: string): string[] => {
    const items = form[key] ?? [];
    if (!Array.isArray(items) || items.length > max || !items.every((item) => typeof item === "string" && ok(item))) throw invalid(message);
    return [...new Set(items as string[])];
  };
  const tags = list("tags", 12, (tag) => TAG.test(tag), "Use up to 12 tags of letters, numbers and dashes.");
  const screenshots = list("screenshots", 8, isGitHubImage, "Screenshots must be up to 8 image links hosted on GitHub.");

  const min = text("mc_min_version");
  const max = text("mc_max_version");
  for (const version of [min, max]) {
    if (version && !VERSION.test(version)) throw invalid("Use a Minecraft version such as 1.21.0.");
  }
  if (min && max && compareVersions(min, max) > 0) throw invalid("The newest version is older than the oldest one.");
  const license = text("license");
  if (length(license) > 60) throw invalid("The license needs 60 characters or fewer.");

  return {
    repository: parseRepository(form.repository_url),
    fields: {
      name, summary, description, category: text("category"), tags, screenshots,
      mc_min_version: min || null, mc_max_version: max || null, license: license || null,
    },
  };
}

function compareVersions(a: string, b: string): number {
  // 26.10 is the store's name for what packs call 1.26.10.
  const parts = (s: string) => {
    const numbers = s.split(".").map(Number);
    return numbers[0] >= 20 ? [1, ...numbers] : numbers;
  };
  const [x, y] = [parts(a), parts(b)];
  for (let i = 0; i < Math.max(x.length, y.length); i++) {
    const difference = (x[i] ?? 0) - (y[i] ?? 0);
    if (difference !== 0) return difference;
  }
  return 0;
}

function isGitHubImage(value: string): boolean {
  try {
    const url = new URL(value);
    return value.length <= 2048 && url.protocol === "https:" && !url.username && !url.password &&
      (url.hostname === "github.com" || url.hostname.endsWith(".githubusercontent.com"));
  } catch {
    return false;
  }
}

interface Icon {
  bytes: Uint8Array;
  type: string;
  extension: string;
}

function readIcon(value: unknown): Icon | null {
  if (value === null || value === undefined || value === "") return null;
  if (typeof value !== "string" || value.length > MAX_ICON * 4 / 3 + 4) throw invalid("The icon must be 256 KB or smaller.");
  let bytes: Uint8Array;
  try {
    bytes = Uint8Array.from(atob(value), (c) => c.charCodeAt(0));
  } catch {
    throw invalid("The icon could not be read.");
  }
  if (bytes.length > MAX_ICON) throw invalid("The icon must be 256 KB or smaller.");
  const starts = (...magic: number[]) => magic.every((byte, i) => bytes[i] === byte);
  if (starts(0x89, 0x50, 0x4e, 0x47)) return { bytes, type: "image/png", extension: "png" };
  if (starts(0xff, 0xd8, 0xff)) return { bytes, type: "image/jpeg", extension: "jpg" };
  if (starts(0x52, 0x49, 0x46, 0x46) && bytes[8] === 0x57 && bytes[9] === 0x45) return { bytes, type: "image/webp", extension: "webp" };
  throw invalid("The icon must be a PNG, JPEG or WebP image.");
}

function uuid(value: unknown): string {
  if (typeof value === "string" && /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(value)) return value;
  throw new Failure("BAD_REQUEST", 400, "Unknown project.");
}

async function keyHash(body: Json): Promise<string> {
  const key = body.key;
  if (typeof key !== "string" || !/^[0-9a-f]{64}$/.test(key)) throw new Failure("BAD_REQUEST", 400, "The creator key is missing.");
  return sha256(new TextEncoder().encode(key));
}

async function sha256(bytes: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", bytes as BufferSource);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

const invalid = (message: string) => new Failure("INVALID_FIELD", 422, message);
const notFound = () => new Failure("NOT_FOUND", 404, "That project is not in the catalog.");
const gone = () => new Failure("REPOSITORY_NOT_FOUND", 422, "GitHub no longer has this repository.");

// GitHub ------------------------------------------------------------------

interface Repository {
  id: number;
  owner: string;
  name: string;
  private: boolean;
  disabled: boolean;
  stars: number;
  avatar: string | null;
}

interface Release {
  id: number;
  tag: string;
  name: string;
  notes: string;
  prerelease: boolean;
  published_at: string;
  assets: { id: number; name: string; size: number; download_count: number; download_url: string; sha256: string | null }[];
}

interface Source {
  repository: Repository;
  releases: Release[];
}

class GitHub {
  private env: Env;
  constructor(env: Env) {
    this.env = env;
  }

  async verify(ref: RepoRef, hash: string): Promise<void> {
    const base = this.env.githubRaw ?? "https://raw.githubusercontent.com";
    const response = await this.fetch(`${base}/${ref.owner}/${ref.name}/HEAD/${VERIFY_FILE}`, {});
    const text = response.ok ? (await response.text()).slice(0, 10_000) : "";
    if (!response.ok) await response.body?.cancel();
    if (!text.split("\n").some((line) => line.trim() === `astra-verify=${hash}`)) {
      throw new Failure("NOT_VERIFIED", 403,
        `Commit the ${VERIFY_FILE} line to the repository's default branch, then try again. GitHub can take a few minutes to show a new file.`);
    }
  }

  async repository(ref: RepoRef): Promise<Repository> {
    const json = await this.api(`/repos/${ref.owner}/${ref.name}`) as Json;
    const owner = json.owner as Json;
    return {
      id: Number(json.id),
      owner: String(owner.login),
      name: String(json.name),
      private: json.private === true,
      disabled: json.disabled === true,
      stars: Number(json.stargazers_count ?? 0),
      avatar: typeof owner.avatar_url === "string" ? owner.avatar_url : null,
    };
  }

  async releases(ref: RepoRef): Promise<Release[]> {
    const result: Release[] = [];
    for (let page = 1; page <= MAX_PAGES; page++) {
      const items = await this.api(`/repos/${ref.owner}/${ref.name}/releases?per_page=30&page=${page}`) as Json[];
      for (const item of items) {
        if (item.draft === true || typeof item.published_at !== "string") continue;
        result.push({
          id: Number(item.id),
          tag: String(item.tag_name),
          name: String(item.name ?? "").slice(0, 200),
          notes: String(item.body ?? "").slice(0, 20_000),
          prerelease: item.prerelease === true,
          published_at: item.published_at,
          assets: ((item.assets ?? []) as Json[])
            .filter((asset) => (asset.state ?? "uploaded") === "uploaded")
            .map((asset) => ({
              id: Number(asset.id),
              name: String(asset.name),
              size: Number(asset.size),
              download_count: Number(asset.download_count ?? 0),
              download_url: String(asset.browser_download_url),
              sha256: /^sha256:[0-9a-f]{64}$/.test(String(asset.digest)) ? String(asset.digest).slice(7) : null,
            })),
        });
      }
      if (items.length < 30) break;
    }
    return result;
  }

  private async api(path: string): Promise<unknown> {
    const headers: Record<string, string> = { accept: "application/vnd.github+json", "x-github-api-version": "2022-11-28" };
    if (this.env.githubToken) headers.authorization = `Bearer ${this.env.githubToken}`;
    const response = await this.fetch(`${this.env.githubApi ?? "https://api.github.com"}${path}`, headers);
    if (response.ok) return response.json();
    await response.body?.cancel();
    if (response.status === 404) throw new Failure("REPOSITORY_NOT_FOUND", 422, "GitHub has no public repository at this address.");
    if (response.status === 429 || (response.status === 403 && response.headers.get("x-ratelimit-remaining") === "0")) {
      throw new Failure("RATE_LIMITED", 429, "GitHub's request limit is used up. Try again in a while.");
    }
    throw new Failure("GITHUB_UNAVAILABLE", 502, "GitHub did not answer. Try again in a while.");
  }

  private async fetch(url: string, headers: Record<string, string>): Promise<Response> {
    try {
      return await fetch(url, { headers: { ...headers, "user-agent": "ASTRA-Catalog" }, signal: AbortSignal.timeout(15_000) });
    } catch {
      throw new Failure("GITHUB_UNAVAILABLE", 502, "GitHub could not be reached. Try again in a while.");
    }
  }
}

// Database ----------------------------------------------------------------

class Database {
  private env: Env;
  constructor(env: Env) {
    this.env = env;
  }

  async projects(filter: string): Promise<Json[]> {
    return await this.request("GET", `/rest/v1/projects?select=${PROJECT_COLUMNS}&${filter}`) as Json[];
  }

  async project(id: string): Promise<Json> {
    const [row] = await this.projects(`id=eq.${id}`);
    if (!row) throw notFound();
    return row;
  }

  async ownerHash(id: string): Promise<string> {
    const [row] = await this.request("GET", `/rest/v1/projects?select=owner_key_hash&id=eq.${id}`) as Json[];
    if (!row) throw notFound();
    return row.owner_key_hash as string;
  }

  async save(id: string | null, fields: Json, releases: Release[] | null): Promise<string> {
    return await this.request("POST", "/rest/v1/rpc/save_project", { p_id: id, p_fields: fields, p_releases: releases }) as string;
  }

  async delete(id: string): Promise<void> {
    await this.request("DELETE", `/rest/v1/projects?id=eq.${id}`);
  }

  /** Named after its content, so a changed icon has a new address and caches stay correct. */
  async storeIcon(env: Env, repoId: number, icon: Icon): Promise<string> {
    const path = `${repoId}/${(await sha256(icon.bytes)).slice(0, 16)}.${icon.extension}`;
    const response = await fetch(`${env.supabaseUrl}/storage/v1/object/icons/${path}`, {
      method: "POST",
      headers: { ...this.headers(), "content-type": icon.type, "x-upsert": "true" },
      body: icon.bytes as BodyInit,
    });
    await response.body?.cancel();
    if (!response.ok) throw new Error(`icon upload failed: ${response.status}`);
    return `${env.publicUrl ?? env.supabaseUrl}/storage/v1/object/public/icons/${path}`;
  }

  async removeIcon(env: Env, url: string): Promise<void> {
    const path = url.split("/storage/v1/object/public/icons/")[1];
    if (!path) return;
    try {
      const response = await fetch(`${env.supabaseUrl}/storage/v1/object/icons/${path}`, { method: "DELETE", headers: this.headers() });
      await response.body?.cancel();
    } catch (error) {
      console.error("icon removal failed", error);
    }
  }

  private headers(): Record<string, string> {
    return { apikey: this.env.serviceKey, authorization: `Bearer ${this.env.serviceKey}` };
  }

  private async request(method: string, path: string, body?: unknown): Promise<unknown> {
    const response = await fetch(`${this.env.supabaseUrl}${path}`, {
      method,
      headers: { ...this.headers(), ...(body === undefined ? {} : { "content-type": "application/json" }) },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const text = await response.text();
    if (!response.ok) throw new Error(`database ${method} ${path.split("?")[0]} failed: ${response.status} ${text}`);
    return text ? JSON.parse(text) : null;
  }
}
