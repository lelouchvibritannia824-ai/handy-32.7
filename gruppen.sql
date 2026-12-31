-- In Supabase > SQL Editor einmal ausfuehren.
create table if not exists public.handy_groups (
  id bigint generated always as identity primary key,
  name text not null check (char_length(name) between 1 and 30));
create table if not exists public.handy_members (
  grp bigint references public.handy_groups on delete cascade,
  uid uuid references public.profiles on delete cascade,
  primary key (grp, uid));
create table if not exists public.handy_group_messages (
  id bigint generated always as identity primary key,
  grp bigint not null references public.handy_groups on delete cascade,
  sender uuid not null references public.profiles on delete cascade,
  body text not null check (char_length(body) between 1 and 500),
  created_at timestamptz not null default now());
-- keine Regeln: Zugriff nur ueber die Funktionen unten
alter table public.handy_groups enable row level security;
alter table public.handy_members enable row level security;
alter table public.handy_group_messages enable row level security;

create or replace function public.create_group(p_name text, p_members uuid[]) returns void
language plpgsql security definer set search_path = public as $$
declare g bigint;
begin
  if auth.uid() is null then raise exception 'Nicht angemeldet'; end if;
  insert into handy_groups (name) values (trim(p_name)) returning id into g;
  insert into handy_members values (g, auth.uid());
  -- nur eigene Freunde koennen hinzugefuegt werden
  insert into handy_members select g, m from unnest(p_members) m where is_friend(m) on conflict do nothing;
end $$;

create or replace function public.group_send(p_grp bigint, p_body text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not exists (select 1 from handy_members where grp = p_grp and uid = auth.uid())
    then raise exception 'Nicht in der Gruppe'; end if;
  insert into handy_group_messages (grp, sender, body) values (p_grp, auth.uid(), p_body);
end $$;

create or replace function public.group_sync(p_after bigint) returns json
language sql security definer set search_path = public as $$
  select json_build_object(
    'groups', coalesce((select json_agg(json_build_object('id', g.id, 'name', g.name) order by g.name)
      from handy_groups g join handy_members m on m.grp = g.id where m.uid = auth.uid()), '[]'::json),
    'messages', coalesce((select json_agg(x order by x.id) from (
      select s.id, s.grp, p.name, s.body, s.sender = auth.uid() as mine, s.created_at
      from handy_group_messages s
      join handy_members m on m.grp = s.grp and m.uid = auth.uid()
      join profiles p on p.id = s.sender
      where s.id > p_after order by s.id limit 200) x), '[]'::json))
$$;

create or replace function public.leave_group(p_grp bigint) returns void
language sql security definer set search_path = public as $$
  delete from handy_members where grp = p_grp and uid = auth.uid()
$$;

revoke all on function public.create_group(text, uuid[]), public.group_send(bigint, text),
  public.group_sync(bigint), public.leave_group(bigint) from public, anon;
grant execute on function public.create_group(text, uuid[]), public.group_send(bigint, text),
  public.group_sync(bigint), public.leave_group(bigint) to authenticated;
