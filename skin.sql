-- In Supabase > SQL Editor einmal ausfuehren.
alter table public.profiles add column if not exists skin text;

create or replace function public.set_skin(p_name text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'Nicht angemeldet'; end if;
  if p_name !~ '^[A-Za-z0-9_]{3,16}$' then raise exception 'Ungueltiger Name'; end if;
  update profiles set skin = p_name where id = auth.uid();
end $$;

revoke all on function public.set_skin(text) from public, anon;
grant execute on function public.set_skin(text) to authenticated;
