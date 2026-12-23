/// <reference types="node" />
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { PGlite } from '@electric-sql/pglite'

export const newDatabase = () => new PGlite()

/** Runs the real SQL files in a real Postgres (PGlite), with Supabase's roles, auth and storage stood in. */
export async function runMigrations(db: PGlite) {
  await db.exec(`
    create role anon; create role authenticated;
    create schema auth; grant usage on schema auth to anon, authenticated;
    create function auth.jwt() returns jsonb language sql stable
      as $$ select nullif(current_setting('request.jwt.claims', true), '')::jsonb $$;
    create schema storage; grant usage on schema storage to anon, authenticated;
    create table storage.buckets (id text primary key, name text, public boolean);
    create table storage.objects (id uuid primary key default gen_random_uuid(), bucket_id text, name text);
    alter table storage.objects enable row level security;
    grant all on storage.objects to anon, authenticated;
    -- Supabase opens new tables to both roles by default; the migrations must close them.
    alter default privileges in schema public grant all on tables to anon, authenticated;
  `)
  // Tests run from web/.
  const folder = join(process.cwd(), '../supabase/migrations')
  for (const f of readdirSync(folder).sort()) await db.exec(readFileSync(join(folder, f), 'utf8'))
}
