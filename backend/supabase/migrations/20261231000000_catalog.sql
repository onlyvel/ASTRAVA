-- ASTRA's public project catalog.
--
-- Everyone may read published, visible projects. Nobody may write through the
-- public API: every change goes through the `catalog` Edge Function, which
-- checks the repository with GitHub first and then calls the functions below as
-- the service role.

create table public.projects (
  id                uuid primary key default gen_random_uuid(),
  -- GitHub's numeric id: stays the same when a repository is renamed or moved.
  repo_id           bigint not null unique,
  owner_login       text not null,
  repo_name         text not null,
  owner_avatar_url  text,
  name              text not null check (char_length(name) between 3 and 80),
  summary           text not null check (char_length(summary) between 10 and 160),
  description       text not null check (char_length(description) between 20 and 10000),
  category          text not null check (category in (
    'addons', 'resource_packs', 'behavior_packs', 'worlds', 'skins', 'maps', 'texture_packs', 'templates')),
  tags              text[] not null default '{}' check (cardinality(tags) <= 12),
  icon_url          text not null,
  screenshots       text[] not null default '{}' check (cardinality(screenshots) <= 8),
  mc_min_version    text check (mc_min_version ~ '^\d{1,3}(\.\d{1,3}){1,3}$'),
  mc_max_version    text check (mc_max_version ~ '^\d{1,3}(\.\d{1,3}){1,3}$'),
  license           text check (char_length(license) <= 60),
  status            text not null default 'published' check (status in ('published', 'unpublished')),
  moderation        text not null default 'visible' check (moderation in ('visible', 'hidden')),
  moderation_note   text,
  featured          boolean not null default false,
  -- SHA-256 of the creator's secret. Never readable through the public API.
  owner_key_hash    text not null check (owner_key_hash ~ '^[0-9a-f]{64}$'),
  stars             integer not null default 0,
  total_downloads   bigint not null default 0,
  latest_tag        text,
  latest_release_at timestamptz,
  release_count     integer not null default 0,
  search_text       text not null default '',
  synced_at         timestamptz not null default now(),
  created_at        timestamptz not null default now(),
  updated_at        timestamptz not null default now()
);

create table public.releases (
  project_id        uuid not null references public.projects (id) on delete cascade,
  github_release_id bigint not null,
  tag               text not null,
  name              text not null default '',
  notes             text not null default '',
  prerelease        boolean not null default false,
  published_at      timestamptz not null,
  primary key (project_id, github_release_id)
);

create table public.assets (
  project_id        uuid not null,
  github_release_id bigint not null,
  github_asset_id   bigint not null,
  name              text not null,
  size              bigint not null check (size >= 0),
  download_count    bigint not null default 0,
  -- GitHub's own address; ASTRA never hosts or proxies release files.
  download_url      text not null check (download_url like 'https://github.com/%'),
  sha256            text check (sha256 ~ '^[0-9a-f]{64}$'),
  primary key (project_id, github_asset_id),
  foreign key (project_id, github_release_id)
    references public.releases (project_id, github_release_id) on delete cascade
);

-- One total per day, to work out what was downloaded in the last week.
create table public.download_snapshots (
  project_id uuid not null references public.projects (id) on delete cascade,
  day        date not null,
  total      bigint not null,
  primary key (project_id, day)
);

-- A hidden project stays hidden even if it is deleted and registered again.
create table public.moderation_holds (
  repo_id bigint primary key,
  note    text,
  held_at timestamptz not null default now()
);

create extension if not exists pg_trgm with schema extensions;

create index projects_category_idx on public.projects (category) where status = 'published' and moderation = 'visible';
create index projects_updated_idx on public.projects (latest_release_at desc nulls last) where status = 'published' and moderation = 'visible';
create index projects_downloads_idx on public.projects (total_downloads desc) where status = 'published' and moderation = 'visible';
create index projects_created_idx on public.projects (created_at desc) where status = 'published' and moderation = 'visible';
create index projects_owner_key_idx on public.projects (owner_key_hash);
create index projects_search_idx on public.projects using gin (search_text extensions.gin_trgm_ops);
create index releases_published_idx on public.releases (project_id, published_at desc);
create index assets_release_idx on public.assets (project_id, github_release_id);

create function public.projects_derive() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.search_text := lower(concat_ws(' ', new.name, new.summary, new.owner_login, new.repo_name,
    pg_catalog.array_to_string(new.tags, ' ')));
  return new;
end $$;

create trigger projects_derive before insert or update on public.projects
  for each row execute function public.projects_derive();

create function public.projects_keep_hold() returns trigger
language plpgsql set search_path = '' as $$
begin
  if old.moderation = 'hidden' then
    insert into public.moderation_holds (repo_id, note) values (old.repo_id, old.moderation_note)
    on conflict (repo_id) do update set note = excluded.note;
  end if;
  return old;
end $$;

create trigger projects_keep_hold before delete on public.projects
  for each row execute function public.projects_keep_hold();

-- Access -----------------------------------------------------------------

alter table public.projects enable row level security;
alter table public.releases enable row level security;
alter table public.assets enable row level security;
alter table public.download_snapshots enable row level security;
alter table public.moderation_holds enable row level security;

-- Supabase grants everything on new tables to the public roles; take it back.
revoke all on public.projects, public.releases, public.assets,
  public.download_snapshots, public.moderation_holds from anon, authenticated;

grant select (
  id, repo_id, owner_login, repo_name, owner_avatar_url, name, summary, description, category, tags,
  icon_url, screenshots, mc_min_version, mc_max_version, license, status, moderation, featured,
  stars, total_downloads, latest_tag, latest_release_at, release_count, search_text, synced_at,
  created_at, updated_at
) on public.projects to anon, authenticated;
grant select on public.releases, public.assets, public.download_snapshots to anon, authenticated;

create policy projects_public on public.projects for select to anon, authenticated
  using (status = 'published' and moderation = 'visible');
-- The subqueries run under the policy above, so only public projects match.
create policy releases_public on public.releases for select to anon, authenticated
  using (exists (select 1 from public.projects p where p.id = project_id));
create policy assets_public on public.assets for select to anon, authenticated
  using (exists (select 1 from public.projects p where p.id = project_id));
create policy snapshots_public on public.download_snapshots for select to anon, authenticated
  using (exists (select 1 from public.projects p where p.id = project_id));

create view public.public_projects with (security_invoker = true) as
select
  p.id, p.owner_login, p.repo_name, p.owner_avatar_url, p.name, p.summary, p.description, p.category,
  p.tags, p.icon_url, p.screenshots, p.mc_min_version, p.mc_max_version, p.license, p.featured,
  p.stars, p.total_downloads,
  -- Gained since the last total recorded a week ago, or since the first one.
  greatest(0, p.total_downloads - coalesce(
    (select s.total from public.download_snapshots s
      where s.project_id = p.id and s.day <= current_date - 7 order by s.day desc limit 1),
    (select s.total from public.download_snapshots s
      where s.project_id = p.id order by s.day limit 1),
    p.total_downloads)) as downloads_7d,
  p.latest_tag, p.latest_release_at, p.release_count, p.created_at, p.updated_at, p.synced_at, p.search_text
from public.projects p
where p.status = 'published' and p.moderation = 'visible';

revoke all on public.public_projects from anon, authenticated;
grant select on public.public_projects to anon, authenticated;

-- Writes -----------------------------------------------------------------

-- Creates (p_id null) or changes a project and, when p_releases is given,
-- replaces its release list, all in one transaction. p_fields holds only the
-- columns to set.
create function public.save_project(p_id uuid, p_fields jsonb, p_releases jsonb)
returns uuid language plpgsql security invoker set search_path = '' as $$
declare
  v_id uuid := p_id;
  v_total bigint;
begin
  if v_id is null then
    insert into public.projects (
      repo_id, owner_login, repo_name, owner_avatar_url, name, summary, description, category, tags,
      icon_url, screenshots, mc_min_version, mc_max_version, license, stars, owner_key_hash,
      moderation, moderation_note)
    select r.repo_id, r.owner_login, r.repo_name, r.owner_avatar_url, r.name, r.summary, r.description,
      r.category, coalesce(r.tags, '{}'), r.icon_url, coalesce(r.screenshots, '{}'), r.mc_min_version,
      r.mc_max_version, r.license, coalesce(r.stars, 0), r.owner_key_hash,
      case when h.repo_id is null then 'visible' else 'hidden' end, h.note
    from jsonb_populate_record(null::public.projects, p_fields) r
    left join public.moderation_holds h on h.repo_id = r.repo_id
    returning id into v_id;
  else
    update public.projects p set
      (owner_login, repo_name, owner_avatar_url, name, summary, description, category, tags, icon_url,
       screenshots, mc_min_version, mc_max_version, license, stars, status, owner_key_hash, updated_at)
      = (select r.owner_login, r.repo_name, r.owner_avatar_url, r.name, r.summary, r.description,
           r.category, r.tags, r.icon_url, r.screenshots, r.mc_min_version, r.mc_max_version, r.license,
           r.stars, r.status, r.owner_key_hash,
           -- A change the creator made, as opposed to a release refresh.
           case when p_fields ? 'name' then now() else p.updated_at end
         -- Columns absent from p_fields keep the row's current values.
         from jsonb_populate_record(p, p_fields) r)
    where p.id = v_id;
    if not found then
      raise exception 'project not found' using errcode = 'P0002';
    end if;
  end if;

  if p_releases is not null then
    delete from public.releases where project_id = v_id;
    insert into public.releases (project_id, github_release_id, tag, name, notes, prerelease, published_at)
    select v_id, r.id, r.tag, coalesce(r.name, ''), coalesce(r.notes, ''), r.prerelease, r.published_at
    from jsonb_to_recordset(p_releases)
      as r(id bigint, tag text, name text, notes text, prerelease boolean, published_at timestamptz);
    insert into public.assets (
      project_id, github_release_id, github_asset_id, name, size, download_count, download_url, sha256)
    select v_id, r.id, a.id, a.name, a.size, a.download_count, a.download_url, a.sha256
    from jsonb_to_recordset(p_releases) as r(id bigint, assets jsonb)
    cross join lateral jsonb_to_recordset(r.assets)
      as a(id bigint, name text, size bigint, download_count bigint, download_url text, sha256 text);

    select coalesce(sum(download_count), 0) into v_total from public.assets where project_id = v_id;
    update public.projects set
      total_downloads = v_total,
      release_count = (select count(*) from public.releases where project_id = v_id),
      (latest_tag, latest_release_at) = (
        select tag, published_at from public.releases where project_id = v_id
        order by prerelease, published_at desc limit 1),
      synced_at = now()
    where id = v_id;
    insert into public.download_snapshots (project_id, day, total) values (v_id, current_date, v_total)
    on conflict (project_id, day) do update set total = excluded.total;
  end if;
  return v_id;
end $$;

revoke all on function public.save_project(uuid, jsonb, jsonb) from public, anon, authenticated;
grant execute on function public.save_project(uuid, jsonb, jsonb) to service_role;

-- Icons ------------------------------------------------------------------

-- Readable by anyone through its public address; only the service role writes.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('icons', 'icons', true, 262144, array['image/png', 'image/jpeg', 'image/webp'])
on conflict (id) do nothing;
