// Supabase Edge Function `catalog`. SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY
// are provided by the platform; GITHUB_TOKEN is an optional secret.
import { handle } from "./logic.ts";

// deno-lint-ignore no-explicit-any
const deno = (globalThis as any).Deno;
const env = (name: string): string | undefined => deno.env.get(name) || undefined;

deno.serve((request: Request) =>
  handle(request, {
    supabaseUrl: env("SUPABASE_URL")!,
    serviceKey: env("SUPABASE_SERVICE_ROLE_KEY")!,
    githubToken: env("GITHUB_TOKEN"),
  })
);
