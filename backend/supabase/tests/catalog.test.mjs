import assert from "node:assert/strict";
import { execSync } from "node:child_process";
import { createHash } from "node:crypto";
import { after, before, beforeEach, test } from "node:test";
import { anonKey, asset, release, serviceKey, startStack } from "./stack.mjs";

const sql = (statement) => execSync(`${process.env.PSQL} -c "${statement}"`, { encoding: "utf8" }).trim();
const key = "1".repeat(64);
const otherKey = "2".repeat(64);
const line = (value) => `astra-verify=${createHash("sha256").update(value).digest("hex")}\n`;
const png = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3]).toString("base64");
const form = {
  repository_url: "github.com/maker/castle", name: "Castle", summary: "Builds a castle anywhere",
  description: "A behaviour pack that builds a castle where you stand.", category: "addons",
  tags: ["castle", "survival"], mc_min_version: "1.21.0", mc_max_version: "", license: "MIT", screenshots: [],
};

let stack;
before(async () => { stack = await startStack(); });
after(async () => { await stack.close(); });
beforeEach(() => {
  sql("delete from public.projects; delete from public.moderation_holds;");
  stack.github.rateLimited = false;
  stack.github.calls.length = 0;
  stack.icons.clear();
  stack.github.repos.clear();
  stack.github.repos.set("maker/castle", {
    id: 77, private: false, stars: 4, verify: line(key),
    releases: [
      release(2, "v2", [asset(21, "castle.mcaddon", 5), asset(22, "castle.mcpack", 2)]),
      release(1, "v1", [asset(11, "castle-old.mcaddon", 40)]),
      release(3, "draft", [asset(31, "x.mcaddon", 9)], { draft: true }),
    ],
  });
});

async function call(payload) {
  const response = await fetch(`${stack.url}/functions/v1/catalog`, { method: "POST", body: JSON.stringify(payload) });
  return { status: response.status, ...(await response.json()) };
}
const publish = (overrides = {}) => call({ action: "publish", key, form, icon: png, ...overrides });
const published = async () => {
  const result = await publish();
  assert.equal(result.ok, true, JSON.stringify(result.error));
  return result.data.project;
};
async function read(path, token = anonKey, method = "GET", body) {
  const response = await fetch(`${stack.url}/rest/v1/${path}`, {
    method, body: body && JSON.stringify(body),
    headers: { authorization: `Bearer ${token}`, "content-type": "application/json" },
  });
  const text = await response.text();
  return { status: response.status, body: text ? JSON.parse(text) : null };
}

test("publishing reads releases and assets from GitHub", async () => {
  const project = await published();
  assert.equal(project.total_downloads, 47);
  assert.equal(project.latest_tag, "v2");
  assert.equal(project.release_count, 2);
  assert.equal(project.owner_login, "maker");
  assert.equal(project.owner_key_hash, undefined);
  assert.equal(stack.icons.size, 1);
  const releases = (await read(
    `releases?select=github_release_id,tag,assets(github_asset_id,name,sha256,download_url)&project_id=eq.${project.id}&order=published_at.desc`)).body;
  assert.deepEqual(releases.map((r) => [r.tag, r.assets.length]), [["v2", 2], ["v1", 1]]);
  assert.equal(releases[0].assets[0].sha256, "ab".repeat(32));
  const listed = (await read("public_projects?select=*&search_text=ilike.*castle*&search_text=ilike.*maker*")).body;
  assert.equal(listed.length, 1);
  assert.equal(listed[0].downloads_7d, 0);
});

test("publishing needs proof of control, checked before spending API requests", async () => {
  stack.github.repos.get("maker/castle").verify = line(otherKey);
  const result = await publish();
  assert.equal(result.error.code, "NOT_VERIFIED");
  assert.deepEqual(stack.github.calls.filter((path) => path.startsWith("/github")), []);
  assert.equal(sql("select count(*) from public.projects"), "0");
});

test("unusable repositories are rejected", async () => {
  const repo = stack.github.repos.get("maker/castle");
  repo.releases = [];
  assert.equal((await publish()).error.code, "NO_RELEASE");
  repo.releases = [release(1, "v1", [asset(11, "readme.txt")])];
  assert.equal((await publish()).error.code, "NO_ASSET");
  assert.equal((await publish({ form: { ...form, repository_url: "github.com/maker/none" } })).error.code, "NOT_VERIFIED");
  stack.github.rateLimited = true;
  assert.equal((await publish()).status, 429);
});

test("form fields, keys and icons are checked on the server", async () => {
  for (const [field, value] of [
    ["name", "x"], ["summary", "short"], ["category", "cheats"], ["tags", ["Bad Tag"]],
    ["screenshots", ["https://example.com/a.png"]], ["mc_min_version", "new"],
    ["repository_url", "https://gitlab.com/a/b"],
  ]) {
    const result = await publish({ form: { ...form, [field]: value } });
    assert.equal(result.error.code, "INVALID_FIELD", field);
  }
  assert.equal((await publish({ key: "short" })).error.code, "BAD_REQUEST");
  assert.equal((await publish({ icon: Buffer.from("<svg/>").toString("base64") })).error.code, "INVALID_FIELD");
  assert.equal((await publish({ icon: null })).error.code, "INVALID_FIELD");
});

test("the public roles can read listed projects and write nothing", async () => {
  const project = await published();
  assert.ok((await read("projects?select=owner_key_hash")).status >= 400);
  assert.ok((await read("moderation_holds?select=*")).status >= 400);
  for (const [path, method, body] of [
    [`projects?id=eq.${project.id}`, "PATCH", { featured: true }],
    [`projects?id=eq.${project.id}`, "DELETE"],
    ["assets?project_id=eq." + project.id, "PATCH", { download_url: "https://github.com/x/y" }],
    ["releases", "POST", { project_id: project.id, github_release_id: 9, tag: "x", published_at: new Date() }],
    ["rpc/save_project", "POST", { p_id: project.id, p_fields: { featured: true }, p_releases: null }],
  ]) {
    const result = await read(path, anonKey, method, body);
    assert.ok(result.status >= 400, `${method} ${path} answered ${result.status}`);
  }
  assert.equal(sql("select featured from public.projects"), "f");
  assert.equal((await read("projects?select=owner_key_hash", serviceKey)).status, 200);
});

test("only the publisher can change, unpublish or delete a project", async () => {
  const project = await published();
  for (const action of ["update", "set_status", "delete"]) {
    const result = await call({ action, key: otherKey, project_id: project.id, form, published: false });
    assert.equal(result.error.code, "NOT_OWNER", action);
  }
  const updated = await call({ action: "update", key, project_id: project.id, form: { ...form, name: "Keep", license: "" }, icon: null });
  assert.equal(updated.data.project.name, "Keep");
  assert.equal(updated.data.project.license, null);
  assert.equal(updated.data.project.icon_url, project.icon_url);
  assert.equal(updated.data.project.total_downloads, 47);

  const hidden = await call({ action: "set_status", key, project_id: project.id, published: false });
  assert.equal(hidden.data.project.status, "unpublished");
  assert.deepEqual((await read("public_projects?select=*")).body, []);
  assert.deepEqual((await read("releases?select=*")).body, []);
  assert.deepEqual((await read("assets?select=*")).body, []);
  assert.equal((await call({ action: "mine", key })).data.projects.length, 1);
  assert.equal((await call({ action: "mine", key: otherKey })).data.projects.length, 0);

  await call({ action: "set_status", key, project_id: project.id, published: true });
  assert.equal((await read("public_projects?select=*")).body.length, 1);
  await call({ action: "delete", key, project_id: project.id });
  assert.equal(sql("select count(*) from public.assets"), "0");
  assert.equal(stack.icons.size, 0);
  assert.ok(stack.github.repos.has("maker/castle"));
});

test("whoever controls the repository can take the listing back", async () => {
  const first = await published();
  stack.github.repos.get("maker/castle").verify = line(otherKey);
  const newIcon = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 9]).toString("base64");
  const second = await call({ action: "publish", key: otherKey, form, icon: newIcon });
  assert.equal(second.data.project.id, first.id);
  assert.equal(stack.icons.size, 1);
  assert.equal((await call({ action: "delete", key, project_id: first.id })).error.code, "NOT_OWNER");
  assert.equal(sql("select count(*) from public.projects"), "1");
});

test("an update cannot move a listing to another repository", async () => {
  const project = await published();
  stack.github.repos.set("maker/other", { ...stack.github.repos.get("maker/castle"), id: 78 });
  const result = await call({ action: "update", key, project_id: project.id, form: { ...form, repository_url: "github.com/maker/other" } });
  assert.equal(result.error.code, "REPOSITORY_CHANGED");
});

test("refreshing is throttled, picks up new counts and takes down vanished repositories", async () => {
  const project = await published();
  stack.github.calls.length = 0;
  await call({ action: "refresh", project_id: project.id, key: null });
  await call({ action: "refresh", project_id: project.id, key });
  assert.deepEqual(stack.github.calls, []);

  // A week ago the total was 47.
  sql("update public.projects set synced_at = now() - interval '1 hour'; update public.download_snapshots set day = current_date - 8");
  stack.github.repos.get("maker/castle").releases[0].assets[0].download_count = 25;
  const fresh = await call({ action: "refresh", project_id: project.id, key: null });
  assert.equal(fresh.data.project.total_downloads, 67);
  assert.equal((await read("public_projects?select=downloads_7d")).body[0].downloads_7d, 20);
  assert.equal(fresh.data.project.updated_at, project.updated_at);

  sql("update public.projects set synced_at = now() - interval '1 hour'");
  stack.github.repos.get("maker/castle").private = true;
  assert.equal((await call({ action: "refresh", project_id: project.id, key: null })).error.code, "REPOSITORY_PRIVATE");
  assert.deepEqual((await read("public_projects?select=*")).body, []);
});

test("a hidden project stays hidden after being deleted and published again", async () => {
  const project = await published();
  sql("update public.projects set moderation = 'hidden', moderation_note = 'Reported'");
  assert.deepEqual((await read("public_projects?select=*")).body, []);
  assert.equal((await call({ action: "refresh", project_id: project.id, key: null })).error.code, "NOT_FOUND");
  await call({ action: "delete", key, project_id: project.id });
  const again = await published();
  assert.equal(again.moderation, "hidden");
  assert.equal(again.moderation_note, "Reported");
  assert.deepEqual((await read("public_projects?select=*")).body, []);
});
