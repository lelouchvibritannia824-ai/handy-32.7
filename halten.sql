-- In Supabase > SQL Editor einmal ausfuehren.
create table if not exists public.handy_halten (
  id uuid primary key references auth.users on delete cascade,
  mc uuid not null,
  mode int not null,
  seen timestamptz not null default now()
);
-- keine Regeln: Zugriff nur ueber die Funktion unten
alter table public.handy_halten enable row level security;

create or replace function public.halten(p_mc uuid, p_mode int, p_players uuid[])
returns table (mc uuid, mode int)
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Nicht angemeldet'; end if;
  insert into handy_halten as h (id, mc, mode, seen) values (auth.uid(), p_mc, p_mode, now())
  on conflict (id) do update set mc = excluded.mc, mode = excluded.mode, seen = now();
  return query select h.mc, h.mode from handy_halten h
    where h.id <> auth.uid() and h.mode > 0 and h.mc = any(p_players)
      and h.seen > now() - interval '10 seconds';
end $$;

revoke all on function public.halten(uuid, int, uuid[]) from public, anon;
grant execute on function public.halten(uuid, int, uuid[]) to authenticated;
