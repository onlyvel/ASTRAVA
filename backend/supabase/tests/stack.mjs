// A local stand-in for a Supabase project and for GitHub: PostgREST is real,
// storage and GitHub are kept in memory.
import { createHmac } from "node:crypto";
import { createServer } from "node:http";
import { handle } from "../functions/catalog/logic.ts";

const secret = process.env.JWT_SECRET;
const encode = (value) => Buffer.from(JSON.stringify(value)).toString("base64url");
function token(role) {
  const body = `${encode({ alg: "HS256", typ: "JWT" })}.${encode({ role })}`;
  return `${body}.${createHmac("sha256", secret).update(body).digest("base64url")}`;
}

export const anonKey = token("anon");
export const serviceKey = token("service_role");

export async function startStack(port = 0) {
  const github = { repos: new Map(), calls: [], rateLimited: false };
  const icons = new Map();
  const server = createServer(async (request, response) => {
    try {
      const chunks = [];
      for await (const chunk of request) chunks.push(chunk);
      await route(request, response, Buffer.concat(chunks));
    } catch (error) {
      console.error(error);
      response.writeHead(500).end();
    }
  });
  await new Promise((done) => server.listen(port, "127.0.0.1", done));
  const url = `http://127.0.0.1:${server.address().port}`;
  const env = { supabaseUrl: url, serviceKey, githubApi: `${url}/github`, githubRaw: `${url}/raw` };

  async function route(request, response, body) {
    const path = new URL(request.url, url).pathname;
    const send = (status, value, headers = {}) =>
      response.writeHead(status, { "content-type": "application/json", ...headers }).end(value === undefined ? "" : JSON.stringify(value));

    if (path.startsWith("/rest/v1/")) {
      const headers = {};
      for (const name of ["authorization", "content-type", "accept", "prefer"]) {
        if (request.headers[name]) headers[name] = request.headers[name];
      }
      const upstream = await fetch(process.env.POSTGREST_URL + request.url.slice("/rest/v1".length), {
        method: request.method, headers, body: body.length ? body : undefined,
      });
      response.writeHead(upstream.status, { "content-type": "application/json" });
      return response.end(Buffer.from(await upstream.arrayBuffer()));
    }
    if (path === "/functions/v1/catalog") {
      const reply = await handle(new Request(url + path, { method: request.method, body: body.length ? body : undefined }), env);
      response.writeHead(reply.status, { "content-type": "application/json" });
      return response.end(await reply.text());
    }
    if (path.startsWith("/storage/v1/object/")) {
      const name = path.replace("/storage/v1/object/", "").replace("public/", "").replace("icons/", "");
      if (request.method === "POST") {
        if (request.headers.authorization !== `Bearer ${serviceKey}`) return send(403, {});
        icons.set(name, body);
        return send(200, {});
      }
      if (request.method === "DELETE") return send(icons.delete(name) ? 200 : 404, {});
      return icons.has(name) ? response.writeHead(200).end(icons.get(name)) : send(404, {});
    }
    github.calls.push(path);
    const raw = path.match(/^\/raw\/([^/]+)\/([^/]+)\/HEAD\/\.astra-verify$/);
    if (raw) {
      const repo = github.repos.get(`${raw[1]}/${raw[2]}`);
      return repo?.verify && !repo.private ? response.writeHead(200).end(repo.verify) : send(404, {});
    }
    const api = path.match(/^\/github\/repos\/([^/]+)\/([^/]+)(\/releases)?$/);
    if (api) {
      if (github.rateLimited) return send(403, {}, { "x-ratelimit-remaining": "0" });
      const repo = github.repos.get(`${api[1]}/${api[2]}`);
      if (!repo) return send(404, {});
      if (api[3]) return send(200, repo.releases);
      return send(200, {
        id: repo.id, name: api[2], private: repo.private, disabled: false, stargazers_count: repo.stars,
        owner: { login: api[1], avatar_url: "https://avatars.githubusercontent.com/u/1" },
      });
    }
    send(404, {});
  }

  return { url, github, icons, close: () => new Promise((done) => server.close(done)) };
}

export function release(id, tag, assets, extra = {}) {
  return {
    id, tag_name: tag, name: tag, body: `Notes for ${tag}`, draft: false, prerelease: false,
    published_at: new Date(Date.UTC(2026, 0, id)).toISOString(), assets, ...extra,
  };
}

export function asset(id, name, downloads = 0, size = 1000) {
  return {
    id, name, size, download_count: downloads, state: "uploaded", digest: `sha256:${"ab".repeat(32)}`,
    browser_download_url: `https://github.com/maker/castle/releases/download/v1/${name}`,
  };
}
