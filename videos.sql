-- Fuer das Teilen eigener Videos: einmal in Supabase > SQL Editor ausfuehren.
-- Braucht is_friend() und in_group() aus den anderen SQL-Dateien.
insert into storage.buckets (id, name, public, file_size_limit) values ('videos', 'videos', false, 20971520)
on conflict (id) do nothing;
drop policy if exists videos_upload on storage.objects;
drop policy if exists videos_read on storage.objects;
create policy videos_upload on storage.objects for insert to authenticated
  with check (bucket_id = 'videos' and split_part(name, '/', 1) = auth.uid()::text);
create policy videos_read on storage.objects for select to authenticated
  using (bucket_id = 'videos' and case
    when split_part(name, '/', 1) = auth.uid()::text then true
    when split_part(name, '/', 2) like 'g-%' then public.in_group(substr(split_part(name, '/', 2), 3))
    else split_part(name, '/', 2) = auth.uid()::text end);
