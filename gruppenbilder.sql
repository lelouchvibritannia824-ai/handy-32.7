-- In Supabase > SQL Editor einmal ausfuehren (nach gruppen.sql).
alter table public.handy_group_messages add column if not exists image text;

insert into storage.buckets (id, name, public) values ('gruppen', 'gruppen', false) on conflict do nothing;

create or replace function public.in_group(p_grp text) returns boolean
language sql security definer set search_path = public as $$
  select exists (select 1 from handy_members where grp::text = p_grp and uid = auth.uid())
$$;

drop policy if exists gruppen_lesen on storage.objects;
create policy gruppen_lesen on storage.objects for select to authenticated
  using (bucket_id = 'gruppen' and public.in_group(split_part(name, '/', 1)));
drop policy if exists gruppen_schreiben on storage.objects;
create policy gruppen_schreiben on storage.objects for insert to authenticated
  with check (bucket_id = 'gruppen' and public.in_group(split_part(name, '/', 1)));

create or replace function public.group_send_image(p_grp bigint, p_image text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not public.in_group(p_grp::text) then raise exception 'Nicht in der Gruppe'; end if;
  if split_part(p_image, '/', 1) <> p_grp::text then raise exception 'Falscher Pfad'; end if;
  insert into handy_group_messages (grp, sender, body, image) values (p_grp, auth.uid(), 'Foto', p_image);
end $$;

create or replace function public.group_sync(p_after bigint) returns json
language sql security definer set search_path = public as $$
  select json_build_object(
    'groups', coalesce((select json_agg(json_build_object('id', g.id, 'name', g.name) order by g.name)
      from handy_groups g join handy_members m on m.grp = g.id where m.uid = auth.uid()), '[]'::json),
    'messages', coalesce((select json_agg(x order by x.id) from (
      select s.id, s.grp, p.name, s.body, s.image, s.sender = auth.uid() as mine, s.created_at
      from handy_group_messages s
      join handy_members m on m.grp = s.grp and m.uid = auth.uid()
      join profiles p on p.id = s.sender
      where s.id > p_after order by s.id limit 200) x), '[]'::json))
$$;

revoke all on function public.in_group(text), public.group_send_image(bigint, text) from public, anon;
grant execute on function public.in_group(text), public.group_send_image(bigint, text) to authenticated;
