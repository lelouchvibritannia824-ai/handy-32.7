-- Anrufe im Spiel: einmal in Supabase > SQL Editor ausfuehren. Braucht is_friend().
create table if not exists public.handy_calls (
  id bigint generated always as identity primary key,
  caller uuid not null references public.profiles on delete cascade,
  callee uuid not null references public.profiles on delete cascade,
  status text not null default 'ringing',
  offer text, answer text,
  created_at timestamptz not null default now(),
  seen_caller timestamptz not null default now(),
  seen_callee timestamptz not null default now());
alter table public.handy_calls enable row level security; -- Zugriff nur ueber die Funktionen

create or replace function public.call_tidy() returns void language sql security definer set search_path = public as $$
  update handy_calls set status = 'ended', offer = null, answer = null
  where status <> 'ended' and (
    (status = 'ringing' and (created_at < now() - interval '45 seconds' or seen_caller < now() - interval '20 seconds'))
    or (status = 'active' and (seen_caller < now() - interval '20 seconds' or seen_callee < now() - interval '20 seconds')))
$$;

create or replace function public.call_start(p_to uuid, p_offer text) returns bigint
language plpgsql security definer set search_path = public as $$
declare n bigint;
begin
  if auth.uid() is null or p_to = auth.uid() or not coalesce(is_friend(p_to), false) then raise exception 'Nur Kontakte'; end if;
  if length(p_offer) > 60000 then raise exception 'Zu gross'; end if;
  perform call_tidy();
  if exists (select 1 from handy_calls where status <> 'ended' and (caller in (auth.uid(), p_to) or callee in (auth.uid(), p_to)))
    then raise exception 'Besetzt'; end if;
  insert into handy_calls (caller, callee, offer) values (auth.uid(), p_to, p_offer) returning id into n;
  return n;
end $$;

create or replace function public.call_poll() returns json language plpgsql security definer set search_path = public as $$
declare r json;
begin
  update handy_calls set seen_caller = now() where caller = auth.uid() and status <> 'ended';
  update handy_calls set seen_callee = now() where callee = auth.uid() and status <> 'ended';
  perform call_tidy();
  select json_build_object('id', c.id, 'status', c.status, 'incoming', c.callee = auth.uid(),
      'name', p.name, 'offer', c.offer, 'answer', c.answer) into r
    from handy_calls c join profiles p on p.id = case when c.caller = auth.uid() then c.callee else c.caller end
    where c.status <> 'ended' and auth.uid() in (c.caller, c.callee) order by c.id desc limit 1;
  return coalesce(r, '{}'::json);
end $$;

create or replace function public.call_answer(p_id bigint, p_answer text) returns void
language sql security definer set search_path = public as $$
  update handy_calls set status = 'active', answer = p_answer, seen_callee = now()
  where id = p_id and callee = auth.uid() and status = 'ringing' and length(p_answer) <= 60000
$$;

create or replace function public.call_end(p_id bigint) returns void
language sql security definer set search_path = public as $$
  update handy_calls set status = 'ended', offer = null, answer = null where id = p_id and auth.uid() in (caller, callee)
$$;

revoke all on function public.call_tidy() from public, anon, authenticated;
revoke all on function public.call_start(uuid, text), public.call_poll(), public.call_answer(bigint, text),
  public.call_end(bigint) from public, anon;
grant execute on function public.call_start(uuid, text), public.call_poll(), public.call_answer(bigint, text),
  public.call_end(bigint) to authenticated;

-- Zugang zum Weiterleitungsserver. Er steht nur hier, nicht in der Mod.
create table if not exists public.handy_relay (one int primary key default 1 check (one = 1), ice jsonb not null);
alter table public.handy_relay enable row level security;
create or replace function public.call_relay() returns jsonb language sql security definer set search_path = public as $$
  select coalesce((select ice from handy_relay where auth.uid() is not null), '[]'::jsonb)
$$;
revoke all on function public.call_relay() from public, anon;
grant execute on function public.call_relay() to authenticated;
