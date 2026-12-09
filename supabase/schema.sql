-- Review Engine — minimal public schema.
-- Run this in Supabase → SQL Editor. Safe to run more than once.

create extension if not exists "pgcrypto";

create table if not exists public.links (
  slug text primary key,
  url text not null,
  created_at timestamptz not null default now()
);

create table if not exists public.leads (
  id uuid primary key default gen_random_uuid(),
  email text not null,
  phone text,
  business text,
  source text,
  created_at timestamptz not null default now()
);
create index if not exists leads_email_idx on public.leads (email);

create table if not exists public.plans (
  id uuid primary key default gen_random_uuid(),
  user_id uuid,                -- auth.users.id when signed in; nullable otherwise
  business text,
  inputs jsonb not null default '{}'::jsonb,
  plan jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index if not exists plans_user_idx on public.plans (user_id, created_at desc);

-- RLS on. Writes happen through the server (service role), reads through the
-- server too, so no anon policies are needed for the app to work.
alter table public.links enable row level security;
alter table public.leads enable row level security;
alter table public.plans enable row level security;

-- A signed-in user may read their own saved plans (used by /api/plans GET).
drop policy if exists "own plans read" on public.plans;
create policy "own plans read" on public.plans
  for select using (auth.uid() = user_id);

-- Verification queries
-- select count(*) from public.links;
-- select count(*) from public.leads;
-- select count(*) from public.plans;
