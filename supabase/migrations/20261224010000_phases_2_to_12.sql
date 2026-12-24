-- Phases 2 to 12: photos, settings, farm spots, reports, approvals, tasks, photo checks and payroll.
-- The report, alert and pay rules are functions here, so the phone and the website always agree.
-- Days and hours follow Philippine time.

create table public.settings (
  id int primary key default 1 check (id = 1),
  work_start time not null default '07:00',
  work_end time not null default '17:00',
  grace_minutes int not null default 15 check (grace_minutes >= 0),
  -- Alert the owner about absences from this time.
  absent_alert_at time not null default '09:00',
  checks_per_day int not null default 2 check (checks_per_day between 0 and 4),
  check_limit_minutes int not null default 10 check (check_limit_minutes between 1 and 120),
  -- Up to this many minutes is paid as half a day.
  half_day_max_minutes int not null default 300 check (half_day_max_minutes >= 0),
  -- 125 = overtime is paid at 1.25 times the hourly rate. 0 = no overtime pay.
  overtime_percent int not null default 125 check (overtime_percent >= 0),
  -- "salt:sha256(salt:pin)". The farm login can read it: it only guards manual logs, which always need review.
  caretaker_pin text
);
insert into public.settings default values;

create table public.spots (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  latitude double precision not null check (latitude between -90 and 90),
  longitude double precision not null check (longitude between -180 and 180),
  radius_meters real not null default 30 check (radius_meters > 0),
  active boolean not null default true
);

alter table public.attendance
  add column altitude_meters real,
  add column satellites int,
  add column spot_id uuid references public.spots (id),
  add column distance_meters real,
  drop constraint attendance_source_check,
  add constraint attendance_source_check check (source in ('CAMERA', 'MANUAL', 'WEBSITE'));

alter table public.photo_checks
  add column accuracy_meters real,
  add column flag_reason text;

alter table public.tasks
  add column spot_id uuid references public.spots (id),
  add column assigned_worker_ids uuid[] not null default '{}',
  drop column assigned_worker_id;

alter table public.task_progress
  add column before_at timestamptz,
  add column after_at timestamptz,
  add column latitude double precision,
  add column longitude double precision,
  add column accuracy_meters real,
  add column flag_reason text;

create table public.payrolls (
  id uuid primary key default gen_random_uuid(),
  from_day date not null,
  to_day date not null check (to_day >= from_day),
  created_at timestamptz not null default now(),
  -- Nobody can be paid twice for the same day.
  constraint payroll_days_paid_once exclude using gist (daterange(from_day, to_day, '[]') with &&)
);

create table public.payslips (
  id uuid primary key default gen_random_uuid(),
  payroll_id uuid not null references public.payrolls (id) on delete cascade,
  worker_id uuid not null references public.workers (id),
  worker_name text not null,
  job text not null,
  pay_type text not null,
  rate_centavos bigint not null,
  piece_unit text,
  days numeric not null,
  output numeric not null,
  overtime_minutes int not null,
  basic_centavos bigint not null,
  overtime_centavos bigint not null,
  advances_centavos bigint not null,
  deductions_centavos bigint not null,
  carried_in_centavos bigint not null,
  net_centavos bigint not null check (net_centavos >= 0),
  carried_out_centavos bigint not null check (carried_out_centavos >= 0),
  unique (payroll_id, worker_id)
);
create index on public.payslips (worker_id);

-- Undoing a payroll frees its advances and deductions again.
alter table public.cash_advances add foreign key (deducted_in_payslip_id) references public.payslips (id) on delete set null;
alter table public.deductions add foreign key (deducted_in_payslip_id) references public.payslips (id) on delete set null;

do $$
declare t text;
begin
  foreach t in array array['settings', 'spots', 'payrolls', 'payslips'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant select, insert, update, delete on public.%I to authenticated', t);
    execute format('create policy owner_all on public.%I for all to authenticated
                    using ((select public.app_role()) = ''owner'')', t);
  end loop;
  -- payrolls and payslips are left out on purpose.
  foreach t in array array['settings', 'spots'] loop
    execute format('create policy farm_read on public.%I for select to authenticated
                    using ((select public.app_role()) = ''farm'')', t);
  end loop;
end $$;

-- Website time-ins count right away too; they are labeled "location approximate".
drop policy farm_add on public.attendance;
create policy farm_add on public.attendance for insert to authenticated
  with check (
    (select public.app_role()) = 'farm'
    and (status = 'PENDING_REVIEW'
         or (status = 'OK' and source <> 'MANUAL' and flag_reason is null and not is_mock_location))
  );

-- Photos are private. The farm login can add and see them, but not change them or the workers' face photos.
insert into storage.buckets (id, name, public) values ('photos', 'photos', false);
create policy photos_owner on storage.objects for all to authenticated
  using (bucket_id = 'photos' and (select public.app_role()) = 'owner');
create policy photos_farm_read on storage.objects for select to authenticated
  using (bucket_id = 'photos' and (select public.app_role()) = 'farm');
create policy photos_farm_add on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and (select public.app_role()) = 'farm' and name not like 'workers/%');

create function public.farm_today() returns date
language sql stable set search_path = ''
as $$ select (now() at time zone 'Asia/Manila')::date $$;

-- One row per worker per day. counted_only leaves out records that still wait for the owner (used for pay).
create function public.attendance_days(from_day date, to_day date, counted_only boolean default false)
returns table (
  work_date date, worker_id uuid, name text, job text, photo_path text,
  state text, -- present, late, absent, not_yet
  first_in timestamptz, last_out timestamptz, minutes int,
  clocked_in boolean, needs_review boolean, spots text, flags text
)
language sql stable set search_path = ''
as $$
  with punches as (
    select a.*, s.name as spot,
      lead(a.type) over w as next_type,
      lead(a."timestamp") over w as next_at
    from public.attendance a left join public.spots s on s.id = a.spot_id
    where a.work_date between from_day and to_day
      and (a.status in ('OK', 'APPROVED') or (a.status = 'PENDING_REVIEW' and not counted_only))
    window w as (partition by a.worker_id, a.work_date order by a."timestamp")
  ), days as (
    select p.worker_id, p.work_date,
      min(p."timestamp") filter (where p.type = 'IN') as first_in,
      max(p."timestamp") filter (where p.type = 'OUT') as last_out,
      -- Only an IN followed by an OUT is worked time.
      coalesce(sum(extract(epoch from p.next_at - p."timestamp"))
        filter (where p.type = 'IN' and p.next_type = 'OUT') / 60, 0)::int as minutes,
      bool_or(p.type = 'IN' and p.next_type is null) as clocked_in,
      bool_or(p.status = 'PENDING_REVIEW') as needs_review,
      string_agg(distinct p.spot, ', ') as spots,
      string_agg(distinct coalesce(p.flag_reason, p.manual_reason), '; ') as flags
    from punches p group by 1, 2
  )
  select x.day::date, w.id, w.name, w.job, w.photo_path,
    case
      when d.worker_id is null and now() < start.late_after then 'not_yet'
      when d.worker_id is null then 'absent'
      when d.first_in > start.late_after then 'late'
      else 'present'
    end,
    d.first_in, d.last_out, coalesce(d.minutes, 0),
    coalesce(d.clocked_in, false), coalesce(d.needs_review, false), d.spots, d.flags
  from generate_series(from_day, least(to_day, public.farm_today()), interval '1 day') as x(day)
  cross join public.settings s
  cross join lateral (
    select ((x.day::date + s.work_start) at time zone 'Asia/Manila') + make_interval(mins => s.grace_minutes) as late_after
  ) start
  cross join public.workers w
  left join days d on d.worker_id = w.id and d.work_date = x.day::date
  where d.worker_id is not null
     or (w.active and x.day::date >= (w.created_at at time zone 'Asia/Manila')::date)
  order by 1, w.name
$$;

-- Everything waiting for the owner's yes or no.
create function public.approvals()
returns table (
  kind text, id uuid, worker_name text, at timestamptz, title text, detail text,
  photo_path text, before_photo_path text, amount_centavos bigint
)
language sql stable set search_path = ''
as $$
  select 'attendance', a.id, w.name, a."timestamp", a.type || ' ' || a.source,
    concat_ws('; ', a.manual_reason, a.flag_reason), a.photo_path, null::text, null::bigint
  from public.attendance a join public.workers w on w.id = a.worker_id where a.status = 'PENDING_REVIEW'
  union all
  select 'task_progress', p.id, w.name, p.created_at, t.title,
    concat_ws('; ', p.amount_done::text || coalesce(' ' || t.unit, ''), p.flag_reason),
    p.after_photo_path, p.before_photo_path, null
  from public.task_progress p
  join public.tasks t on t.id = p.task_id
  join public.workers w on w.id = p.worker_id where p.status = 'PENDING_REVIEW'
  union all
  select 'cash_advances', c.id, w.name, c.requested_at, 'Cash advance', c.reason, null, null, c.amount_centavos
  from public.cash_advances c join public.workers w on w.id = c.worker_id where c.status = 'PENDING_REVIEW'
  order by 4
$$;

create function public.review(kind text, record_id uuid, approve boolean) returns void
language plpgsql set search_path = ''
as $$
declare
  decision text := case when approve then 'APPROVED' else 'REJECTED' end;
begin
  if kind = 'attendance' then
    update public.attendance set status = decision where id = record_id and status = 'PENDING_REVIEW';
  elsif kind = 'task_progress' then
    update public.task_progress set status = decision where id = record_id and status = 'PENDING_REVIEW';
  elsif kind = 'cash_advances' then
    update public.cash_advances set status = decision, decided_at = now() where id = record_id and status = 'PENDING_REVIEW';
  end if;
  if not found then
    raise exception 'This was already decided. Refresh the list.';
  end if;
end $$;

-- What the owner should know now. alert_key lets a phone show each alert only once.
create function public.alerts()
returns table (kind text, alert_key text, who text, detail text)
language sql stable set search_path = ''
as $$
  with clock as (
    select public.farm_today() as today, (now() at time zone 'Asia/Manila')::time as time_now, s.*
    from public.settings s
  )
  select 'absent', 'absent ' || d.work_date || ' ' || d.worker_id, d.name, null::text
  from clock c cross join lateral public.attendance_days(c.today, c.today) d
  where d.state = 'absent' and c.time_now >= c.absent_alert_at
  union all
  select 'review', 'review ' || a.id, a.worker_name, concat_ws(' – ', a.title, nullif(a.detail, '')) from public.approvals() a
  union all
  select 'missed_check', 'check ' || p.id, w.name, to_char(p.scheduled_at at time zone 'Asia/Manila', 'HH12:MI AM')
  from clock c
  join public.photo_checks p on p.work_date = c.today and p.status = 'MISSED'
  join public.workers w on w.id = p.worker_id
  union all
  select 'target', 'target ' || t.id, t.title, coalesce(done.amount, 0) || ' / ' || t.target || coalesce(' ' || t.unit, '')
  from clock c
  join public.tasks t on t.work_date between c.today - 1 and c.today
    and (t.work_date < c.today or c.time_now >= c.work_end)
  left join lateral (
    select sum(p.amount_done) as amount from public.task_progress p where p.task_id = t.id and p.status <> 'REJECTED'
  ) done on true
  where coalesce(done.amount, 0) < t.target
$$;

-- Pay for a period, before it is saved. Pay = whole centavos, rounded once per line.
--   DAILY: full and half days. PIECE: approved output in the worker's own unit. MONTHLY: share of the calendar month.
--   Overtime (not for PIECE): minutes after work_end, and only beyond 8 hours worked.
--   What is owed but does not fit is carried to the next payslip.
create function public.payroll_preview(from_day date, to_day date)
returns table (
  worker_id uuid, worker_name text, job text, pay_type text, rate_centavos bigint, piece_unit text,
  days numeric, output numeric, overtime_minutes int, basic_centavos bigint, overtime_centavos bigint,
  advances_centavos bigint, deductions_centavos bigint, carried_in_centavos bigint,
  net_centavos bigint, carried_out_centavos bigint,
  no_time_out int, -- days with a time-in but no time-out: not paid
  other_output text -- approved output in another unit: not paid
)
language sql stable set search_path = ''
as $$
  with worked as (
    select d.worker_id,
      sum(case when d.minutes = 0 then 0 when d.minutes <= s.half_day_max_minutes then 0.5 else 1 end) as days,
      sum(greatest(0, least(
        d.minutes - 480,
        floor(extract(epoch from d.last_out - ((d.work_date + s.work_end) at time zone 'Asia/Manila')) / 60)
      )))::int as overtime,
      count(*) filter (where d.clocked_in)::int as no_time_out
    from public.attendance_days(from_day, to_day, true) d cross join public.settings s
    group by 1
  ), done as (
    select p.worker_id, lower(trim(t.unit)) as unit, sum(p.amount_done)::numeric as amount
    from public.task_progress p join public.tasks t on t.id = p.task_id
    where p.status = 'APPROVED' and t.work_date between from_day and to_day and p.amount_done > 0
    group by 1, 2
  ), lines as (
    select w.id, w.name, w.job, pay.pay_type, pay.rate_centavos, pay.piece_unit,
      coalesce(k.days, 0) as days, coalesce(k.overtime, 0) as overtime, coalesce(k.no_time_out, 0) as no_time_out,
      coalesce((select sum(amount) from done where done.worker_id = w.id and pay.pay_type = 'PIECE'
        and done.unit is not distinct from lower(trim(pay.piece_unit))), 0) as output,
      (select string_agg(amount || coalesce(' ' || unit, ''), ', ') from done where done.worker_id = w.id
        and pay.pay_type = 'PIECE' and done.unit is distinct from lower(trim(pay.piece_unit))) as other_output,
      coalesce((select sum(c.amount_centavos) from public.cash_advances c where c.worker_id = w.id
        and c.status = 'APPROVED' and c.deducted_in_payslip_id is null
        and (c.requested_at at time zone 'Asia/Manila')::date <= to_day), 0)::bigint as advances,
      coalesce((select sum(x.amount_centavos) from public.deductions x where x.worker_id = w.id
        and x.deducted_in_payslip_id is null and x.work_date <= to_day), 0)::bigint as deductions,
      coalesce((select l.carried_out_centavos from public.payslips l join public.payrolls r on r.id = l.payroll_id
        where l.worker_id = w.id order by r.to_day desc limit 1), 0) as carried_in,
      w.active, s.overtime_percent
    from public.workers w cross join public.settings s
    left join public.worker_pay pay on pay.worker_id = w.id
    left join worked k on k.worker_id = w.id
  ), earned as (
    select l.*,
      round(case l.pay_type
        when 'DAILY' then l.rate_centavos * l.days
        when 'PIECE' then l.rate_centavos * l.output
        when 'MONTHLY' then case when l.active or l.days > 0 then (
          select sum(l.rate_centavos::numeric
            / extract(day from date_trunc('month', g.day) + interval '1 month' - interval '1 day')::numeric)
          from generate_series(from_day::timestamp, to_day::timestamp, interval '1 day') as g(day)) else 0 end
        else 0 end)::bigint as basic,
      round(case l.pay_type
        when 'DAILY' then l.rate_centavos / 8.0
        when 'MONTHLY' then l.rate_centavos / 26.0 / 8.0
        else 0 end * l.overtime / 60.0 * l.overtime_percent / 100.0)::bigint as overtime_pay
    from lines l
  )
  select e.id, e.name, e.job, e.pay_type, e.rate_centavos, e.piece_unit, e.days, e.output, e.overtime,
    e.basic, e.overtime_pay, e.advances, e.deductions, e.carried_in,
    greatest(0, e.basic + e.overtime_pay - e.advances - e.deductions - e.carried_in),
    greatest(0, e.advances + e.deductions + e.carried_in - e.basic - e.overtime_pay),
    e.no_time_out, e.other_output
  from earned e
  where e.active or e.days > 0 or e.no_time_out > 0 or e.output > 0 or e.advances + e.deductions + e.carried_in > 0
  order by e.name
$$;

create function public.payroll_save(from_day date, to_day date) returns uuid
language plpgsql set search_path = ''
as $$
declare
  new_id uuid;
  waiting int;
  unpaid text;
begin
  if to_day > public.farm_today() then
    raise exception 'The last day of the period is still in the future.';
  end if;
  -- An older payroll would take what the newer one carried over, and the next payroll would take it again.
  if exists (select 1 from public.payrolls p where p.from_day > payroll_save.to_day) then
    raise exception 'A later period is already paid. Undo that payroll first.';
  end if;
  -- Their day would be saved as unpaid and could never be paid again. After 16 hours it is a forgotten time-out.
  if exists (select 1 from public.attendance_days(greatest(from_day, public.farm_today() - 1), to_day) d
             where d.clocked_in and d.first_in > now() - interval '16 hours') then
    raise exception 'Some workers are still clocked in. Save after they time out, or end the period earlier.';
  end if;
  -- Nothing may be approved or added between counting it and marking it as deducted.
  lock table public.cash_advances, public.deductions, public.attendance, public.task_progress in share row exclusive mode;
  select (select count(*) from public.attendance a where a.status = 'PENDING_REVIEW' and a.work_date between from_day and to_day)
       + (select count(*) from public.task_progress p join public.tasks t on t.id = p.task_id
          where p.status = 'PENDING_REVIEW' and t.work_date between from_day and to_day) into waiting;
  if waiting > 0 then
    raise exception 'Approve or reject the % waiting records of this period first.', waiting;
  end if;
  select string_agg(p.worker_name, ', ') into unpaid
  from public.payroll_preview(from_day, to_day) p where p.pay_type is null and (p.days > 0 or p.no_time_out > 0);
  if unpaid is not null then
    raise exception 'Set the pay rate first: %', unpaid;
  end if;

  insert into public.payrolls (from_day, to_day) values (payroll_save.from_day, payroll_save.to_day) returning id into new_id;
  insert into public.payslips (payroll_id, worker_id, worker_name, job, pay_type, rate_centavos, piece_unit, days, output,
    overtime_minutes, basic_centavos, overtime_centavos, advances_centavos, deductions_centavos, carried_in_centavos,
    net_centavos, carried_out_centavos)
  select new_id, p.worker_id, p.worker_name, p.job, p.pay_type, p.rate_centavos, p.piece_unit, p.days, p.output,
    p.overtime_minutes, p.basic_centavos, p.overtime_centavos, p.advances_centavos, p.deductions_centavos, p.carried_in_centavos,
    p.net_centavos, p.carried_out_centavos
  from public.payroll_preview(from_day, to_day) p where p.pay_type is not null;
  update public.cash_advances c set deducted_in_payslip_id = l.id from public.payslips l
  where l.payroll_id = new_id and l.worker_id = c.worker_id and c.status = 'APPROVED' and c.deducted_in_payslip_id is null
    and (c.requested_at at time zone 'Asia/Manila')::date <= payroll_save.to_day;
  update public.deductions x set deducted_in_payslip_id = l.id from public.payslips l
  where l.payroll_id = new_id and l.worker_id = x.worker_id and x.deducted_in_payslip_id is null
    and x.work_date <= payroll_save.to_day;
  return new_id;
exception when exclusion_violation then
  raise exception 'Some of these days were already paid in another payroll.';
end $$;

-- Only the latest payroll can be undone, because later ones carry its amounts over.
create function public.payroll_undo(payroll_id uuid) returns void
language plpgsql set search_path = ''
as $$
begin
  delete from public.payrolls p where p.id = payroll_undo.payroll_id
    and not exists (select 1 from public.payrolls later where later.to_day > p.to_day);
  if not found then
    raise exception 'Only the latest payroll can be undone.';
  end if;
end $$;
