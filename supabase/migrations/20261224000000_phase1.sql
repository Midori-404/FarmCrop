-- Phase 1: tables and security rules.
-- Money is whole centavos. Record ids are made on the phone, so a re-sent record is never a duplicate.

-- 'owner' or 'farm'. Kept in the login's app_metadata, which users cannot change themselves.
-- Anyone without a role (including someone who signs themselves up) can see nothing.
create function public.app_role() returns text
language sql stable set search_path = ''
as $$ select auth.jwt() -> 'app_metadata' ->> 'role' $$;

create table public.workers (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  job text not null,
  photo_path text,
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- Pay is apart from workers because the farm login may read workers but never pay.
create table public.worker_pay (
  worker_id uuid primary key references public.workers (id),
  pay_type text not null check (pay_type in ('DAILY', 'PIECE', 'MONTHLY')),
  rate_centavos bigint not null check (rate_centavos >= 0),
  piece_unit text
);

create table public.attendance (
  id uuid primary key default gen_random_uuid(),
  worker_id uuid not null references public.workers (id),
  type text not null check (type in ('IN', 'OUT')),
  "timestamp" timestamptz not null,
  -- Milliseconds since the phone started. Empty for website records.
  elapsed_realtime bigint,
  work_date date not null,
  photo_path text,
  latitude double precision,
  longitude double precision,
  accuracy_meters real,
  is_mock_location boolean not null default false,
  source text not null default 'CAMERA' check (source in ('CAMERA', 'MANUAL')),
  manual_reason text,
  status text not null default 'OK' check (status in ('OK', 'PENDING_REVIEW', 'APPROVED', 'REJECTED')),
  flag_reason text,
  created_at timestamptz not null default now()
);
create index on public.attendance (worker_id);
create index on public.attendance (work_date);

create table public.photo_checks (
  id uuid primary key default gen_random_uuid(),
  worker_id uuid not null references public.workers (id),
  work_date date not null,
  scheduled_at timestamptz not null,
  responded_at timestamptz,
  photo_path text,
  latitude double precision,
  longitude double precision,
  status text not null default 'PENDING' check (status in ('PENDING', 'DONE', 'MISSED'))
);
create index on public.photo_checks (worker_id);
create index on public.photo_checks (work_date);

create table public.tasks (
  id uuid primary key default gen_random_uuid(),
  work_date date not null,
  title text not null,
  description text,
  unit text,
  target double precision,
  assigned_worker_id uuid references public.workers (id),
  created_at timestamptz not null default now()
);
create index on public.tasks (work_date);

create table public.task_progress (
  id uuid primary key default gen_random_uuid(),
  task_id uuid not null references public.tasks (id),
  worker_id uuid not null references public.workers (id),
  before_photo_path text,
  after_photo_path text,
  amount_done double precision,
  status text not null default 'PENDING_REVIEW' check (status in ('PENDING_REVIEW', 'APPROVED', 'REJECTED')),
  created_at timestamptz not null default now()
);
create index on public.task_progress (task_id);
create index on public.task_progress (worker_id);

create table public.cash_advances (
  id uuid primary key default gen_random_uuid(),
  worker_id uuid not null references public.workers (id),
  amount_centavos bigint not null check (amount_centavos > 0),
  reason text,
  requested_at timestamptz not null default now(),
  status text not null default 'PENDING_REVIEW' check (status in ('PENDING_REVIEW', 'APPROVED', 'REJECTED')),
  decided_at timestamptz,
  deducted_in_payslip_id uuid
);
create index on public.cash_advances (worker_id);

create table public.deductions (
  id uuid primary key default gen_random_uuid(),
  worker_id uuid not null references public.workers (id),
  work_date date not null,
  label text not null,
  amount_centavos bigint not null check (amount_centavos > 0),
  deducted_in_payslip_id uuid
);
create index on public.deductions (worker_id);

-- Only for trying out offline uploads in Phase 1. Drop it once time in/out uploads (Phase 4).
create table public.test_notes (
  id uuid primary key default gen_random_uuid(),
  note text not null,
  created_at timestamptz not null default now()
);

-- Every table: closed to logged-out visitors, fully open to the owner.
do $$
declare t text;
begin
  foreach t in array array['workers', 'worker_pay', 'attendance', 'photo_checks', 'tasks',
                           'task_progress', 'cash_advances', 'deductions', 'test_notes'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant select, insert, update, delete on public.%I to authenticated', t);
    execute format('create policy owner_all on public.%I for all to authenticated
                    using ((select public.app_role()) = ''owner'')', t);
  end loop;

  -- Farm login: reads these. worker_pay and deductions are left out on purpose.
  foreach t in array array['workers', 'attendance', 'photo_checks', 'tasks',
                           'task_progress', 'cash_advances', 'test_notes'] loop
    execute format('create policy farm_read on public.%I for select to authenticated
                    using ((select public.app_role()) = ''farm'')', t);
  end loop;
end $$;

-- Farm login: adds records but cannot edit, delete or approve them.
create policy farm_add on public.attendance for insert to authenticated
  with check (
    (select public.app_role()) = 'farm'
    and (status = 'PENDING_REVIEW'
         or (status = 'OK' and source = 'CAMERA' and flag_reason is null and not is_mock_location))
  );
create policy farm_add on public.photo_checks for insert to authenticated
  with check ((select public.app_role()) = 'farm');
create policy farm_add on public.task_progress for insert to authenticated
  with check ((select public.app_role()) = 'farm' and status = 'PENDING_REVIEW');
create policy farm_add on public.cash_advances for insert to authenticated
  with check ((select public.app_role()) = 'farm' and status = 'PENDING_REVIEW'
              and decided_at is null and deducted_in_payslip_id is null);
create policy farm_add on public.test_notes for insert to authenticated
  with check ((select public.app_role()) = 'farm');
