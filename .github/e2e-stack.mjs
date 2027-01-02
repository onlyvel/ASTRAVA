// Temporary review catalog: the test stand-in for Supabase and GitHub, seeded with
// a few projects, plus a release download server that can stall, cut and redirect.
import { createHash, randomBytes } from "node:crypto";
import { readFileSync, writeFileSync } from "node:fs";
import { createServer } from "node:http";
import { execFileSync } from "node:child_process";
import { anonKey, startStack } from "../backend/supabase/tests/stack.mjs";

const fixtures = process.env.FIXTURES;
const file = (name) => readFileSync(`${fixtures}/${name}`);
const digest = (data) => createHash("sha256").update(data).digest("hex");
const stack = await startStack(54340);
writeFileSync("/tmp/anon.key", anonKey);

const downloads = new Map(); // path -> { data, behaviour, asset, cut }
const log = (line) => console.log(new Date().toISOString(), line);
let nextId = 100;

function addRepo(owner, name, releases) {
  const repo = { id: nextId++, private: false, stars: 12 + (nextId % 40), releases: [], verify: "" };
  let releaseDay = 20;
  for (const [tag, notes, assets] of releases) {
    const id = nextId++;
    repo.releases.push({
      id, tag_name: tag, name: tag, body: notes, draft: false, prerelease: false,
      published_at: new Date(Date.UTC(2026, 11, releaseDay--)).toISOString(),
      assets: assets.map(([fileName, source, count, behaviour]) => {
        const data = file(source);
        const path = `/${owner}/${name}/releases/download/${tag}/${fileName}`;
        const asset = {
          id: nextId++, name: fileName, size: data.length, download_count: count, state: "uploaded",
          digest: `sha256:${behaviour === "wrong-digest" ? "0".repeat(64) : digest(data)}`,
          browser_download_url: `https://github.com${path}`,
        };
        downloads.set(path, { data, behaviour, asset, cut: false });
        return asset;
      }),
    });
  }
  stack.github.repos.set(`${owner}/${name}`, repo);
  return repo;
}

const castle = addRepo("stoneworks", "castle-pack", [
  ["v2.0", "## Changes\n- New **gatehouse**\n- Fixed `portcullis`", [
    ["castle.mcaddon", "castle.mcaddon", 430, ""], ["castle-resources.mcpack", "castle-resources.mcpack", 88, ""]]],
]);
const midnight = addRepo("aurora-studio", "midnight-textures", [
  ["v1.2", "Deeper navy stone.", [["midnight.mcpack", "midnight.mcpack", 1204, ""]]],
  ["v1.1", "First public version.", [["midnight-1.1.mcpack", "midnight.mcpack", 310, ""]]],
]);
const sky = addRepo("skyforge", "sky-island", [["v1.0", "The island.", [["sky.mcworld", "sky.mcworld", 95, "slow"]]]]);
const lantern = addRepo("pixelsmith", "lantern-lights",
  [["v0.3", "Brighter lanterns.", [["lantern.mcpack", "lantern.mcpack", 61, "cut"]]]]);
const mirage = addRepo("mirage", "broken-mirage",
  [["v1", "", [["broken.mcpack", "broken.mcpack", 3, "wrong-digest"]]]]);
addRepo("newcomer", "river-biomes", [["v1.0", "Rivers.", [["river.mcpack", "river.mcpack", 0, ""]]]]);

async function publish(owner, name, repo, fields) {
  const key = randomBytes(32).toString("hex");
  repo.verify = `astra-verify=${digest(key)}\n`;
  const response = await fetch(`${stack.url}/functions/v1/catalog`, {
    method: "POST",
    body: JSON.stringify({
      action: "publish", key, icon: file(fields.icon).toString("base64"),
      form: {
        repository_url: `https://github.com/${owner}/${name}`, name: fields.name, summary: fields.summary,
        description: fields.description, category: fields.category, tags: fields.tags,
        mc_min_version: "1.21.0", mc_max_version: "", license: "MIT", screenshots: fields.screenshots ?? [],
      },
    }),
  });
  const body = await response.json();
  if (!body.ok) throw new Error(`seeding ${name}: ${JSON.stringify(body)}`);
}

const long = "## About\nBuilt for long sessions.\n\n- Works offline\n- No scripts needed\n\nSee the **release notes** for changes.";
await publish("skyforge", "sky-island", sky, { icon: "sky-icon.png", name: "Sky Island", category: "worlds",
  summary: "A survival world that starts on a floating island.", description: long, tags: ["survival", "skyblock"] });
await publish("pixelsmith", "lantern-lights", lantern, { icon: "lantern-icon.png", name: "Lantern Lights",
  category: "behavior_packs", summary: "Lanterns that light up when you walk past them.", description: long, tags: ["light"] });
await publish("mirage", "broken-mirage", mirage, { icon: "mirage-icon.png", name: "Broken Mirage",
  category: "texture_packs", summary: "A pack whose download does not match its listing.", description: long, tags: [] });
await publish("stoneworks", "castle-pack", castle, { icon: "castle-icon.png", name: "Castle Pack",
  category: "addons", summary: "Gatehouses, banners and a working drawbridge.", description: long, tags: ["castle", "medieval"] });
await publish("aurora-studio", "midnight-textures", midnight, { icon: "midnight-icon.png", name: "Midnight Textures",
  category: "resource_packs", summary: "Deep navy blocks and silver trim.", description: long, tags: ["dark", "clean"],
  screenshots: ["https://github.com/aurora-studio/midnight-textures/raw/main/shot.png",
    "https://github.com/aurora-studio/midnight-textures/raw/main/shot2.png"] });

execFileSync(`${process.env.PG_BIN}/psql`, ["-q", "-v", "ON_ERROR_STOP=1", "-h", "localhost", "-p", "54329",
  "-U", "postgres", "-d", "postgres", "-c",
  "update public.projects set featured = true where repo_name in ('midnight-textures','castle-pack'); " +
  "insert into public.download_snapshots (project_id, day, total) select id, current_date - 8, " +
  "greatest(total_downloads - 7 * length(name), 0) from public.projects"]);

const wait = (ms) => new Promise((done) => setTimeout(done, ms));

createServer(async (request, response) => {
  const path = new URL(request.url, "http://x").pathname;
  if (path === "/admin/verify") {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    const { repo, line } = JSON.parse(Buffer.concat(chunks));
    stack.github.repos.get(repo).verify = `${line}\n`;
    log(`verify committed to ${repo}`);
    return response.writeHead(200).end("ok");
  }
  if (path.endsWith("shot.png") || path.endsWith("shot2.png")) {
    return response.writeHead(200, { "content-type": "image/png" }).end(file("shot.png"));
  }
  const entry = downloads.get(path.replace(/^\/dl/, ""));
  if (!entry) {
    log(`404 ${path}`);
    return response.writeHead(404).end();
  }
  const range = request.headers.range?.match(/^bytes=(\d+)-$/);
  const start = range ? Number(range[1]) : 0;
  log(`${request.method} ${path} range=${request.headers.range ?? "-"} if-range=${request.headers["if-range"] ?? "-"}`);
  if (start === 0) entry.asset.download_count++;
  const headers = {
    "content-type": "application/octet-stream", etag: `"${digest(entry.data).slice(0, 16)}"`,
    "content-length": entry.data.length - start,
    ...(range ? { "content-range": `bytes ${start}-${entry.data.length - 1}/${entry.data.length}` } : {}),
  };
  response.writeHead(range ? 206 : 200, headers);
  const body = entry.data.subarray(start);
  if (entry.behaviour === "cut" && !entry.cut) {
    entry.cut = true;
    response.write(body.subarray(0, body.length >> 1), () => setTimeout(() => {
      log(`cut the connection after ${body.length >> 1} bytes`);
      response.destroy();
    }, 500));
    return;
  }
  if (entry.behaviour !== "slow") return response.end(body);
  for (let offset = 0; offset < body.length; offset += 128 * 1024) {
    if (response.destroyed) return log(`client left at ${start + offset} bytes`);
    response.write(body.subarray(offset, offset + 128 * 1024));
    await wait(250);
  }
  response.end();
}).listen(54341, "127.0.0.1", () => log("review catalog ready"));
