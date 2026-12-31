create table public.posts (id bigint generated always as identity primary key,
  author uuid not null default auth.uid() references public.profiles on delete cascade,
  title text not null check (char_length(title) between 1 and 80), image text not null);
create table public.likes (post bigint references public.posts on delete cascade,
  user_id uuid default auth.uid() references public.profiles on delete cascade, primary key (post, user_id));
create table public.comments (id bigint generated always as identity primary key,
  post bigint not null references public.posts on delete cascade,
  author uuid not null default auth.uid() references public.profiles on delete cascade,
  body text not null check (char_length(body) between 1 and 200));
alter table public.posts enable row level security;
alter table public.likes enable row level security;
alter table public.comments enable row level security;
grant select on public.posts, public.likes, public.comments to authenticated;
grant insert (title, image) on public.posts to authenticated;
grant insert (post), delete on public.likes to authenticated;
grant insert (post, body) on public.comments to authenticated;
create policy p_read on public.posts for select to authenticated using (author = auth.uid() or public.is_friend(author));
create policy p_add on public.posts for insert to authenticated with check (author = auth.uid() and image like auth.uid()::text || '/%');
create policy l_read on public.likes for select to authenticated using (exists (select 1 from public.posts where id = post));
create policy l_add on public.likes for insert to authenticated with check (user_id = auth.uid() and exists (select 1 from public.posts where id = post));
create policy l_del on public.likes for delete to authenticated using (user_id = auth.uid());
create policy c_read on public.comments for select to authenticated using (exists (select 1 from public.posts where id = post));
create policy c_add on public.comments for insert to authenticated with check (author = auth.uid() and exists (select 1 from public.posts where id = post));
create function public.toggle_like(post_id bigint) returns void language plpgsql set search_path = '' as $$
begin
  delete from public.likes where post = post_id and user_id = auth.uid();
  if not found then insert into public.likes (post) values (post_id); end if;
end $$;
grant execute on function public.toggle_like(bigint) to authenticated;
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types) values ('posts', 'posts', false, 5242880, array['image/png']);
create policy posts_upload on storage.objects for insert to authenticated
  with check (bucket_id = 'posts' and (storage.foldername(name))[1] = auth.uid()::text);
create policy posts_view on storage.objects for select to authenticated
  using (bucket_id = 'posts' and ((storage.foldername(name))[1] = auth.uid()::text or public.is_friend(((storage.foldername(name))[1])::uuid)));
