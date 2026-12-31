-- Einmal in Supabase > SQL Editor ausfuehren (nach update.sql).
create or replace function public.remove_friend(p_id uuid) returns void
language sql security definer set search_path = public as $$
  delete from friends where (a = auth.uid() and b = p_id) or (b = auth.uid() and a = p_id)
$$;

-- Schach mit Uhr: die Zeit laeuft ab dem ersten Zug
alter table public.handy_schach add column if not exists white_ms bigint not null default 600000;
alter table public.handy_schach add column if not exists black_ms bigint not null default 600000;
alter table public.handy_schach add column if not exists moved timestamptz;
alter table public.handy_schach add column if not exists result text;

drop function if exists public.chess_create(uuid);
create or replace function public.chess_create(p_other uuid, p_min int) returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null or not is_friend(p_other) then raise exception 'Kein Kontakt'; end if;
  if p_min not in (1, 3, 10) then raise exception 'Zeit'; end if;
  delete from handy_schach where updated < now() - interval '14 days';
  insert into handy_schach (white, black, board, white_ms, black_ms) values (auth.uid(), p_other,
    'rnbqkbnr' || 'pppppppp' || repeat('.', 32) || 'PPPPPPPP' || 'RNBQKBNR', p_min * 60000, p_min * 60000);
end $$;

-- Restzeit der Seite am Zug
create or replace function public.chess_left(g public.handy_schach) returns bigint language sql stable as $$
  select greatest(0, case when g.turn = 'w' then g.white_ms else g.black_ms end
    - coalesce((extract(epoch from now() - g.moved) * 1000)::bigint, 0))
$$;

create or replace function public.chess_list() returns json
language sql security definer set search_path = public as $$
  select coalesce(json_agg(json_build_object('id', g.id, 'board', g.board, 'meta', g.meta,
    'white', g.white = auth.uid(),
    'mine', case when g.turn = 'w' then g.white else g.black end = auth.uid(),
    'other', (select name from profiles where id = case when g.white = auth.uid() then g.black else g.white end),
    'running', g.moved is not null and g.winner is null,
    'my_ms', case when g.winner is null and (g.turn = 'w') = (g.white = auth.uid()) then chess_left(g)
             when g.white = auth.uid() then g.white_ms else g.black_ms end,
    'other_ms', case when g.winner is null and (g.turn = 'w') <> (g.white = auth.uid()) then chess_left(g)
             when g.white = auth.uid() then g.black_ms else g.white_ms end,
    'result', g.result,
    'winner', case when g.winner = 'draw' then 'draw' else (select name from profiles where id::text = g.winner) end)
    order by g.id), '[]'::json)
  from handy_schach g where auth.uid() in (g.white, g.black)
$$;

-- Zeit abgelaufen: der andere gewinnt
create or replace function public.chess_flag(p_id bigint) returns void
language plpgsql security definer set search_path = public as $$
declare g handy_schach;
begin
  select * into g from handy_schach where id = p_id and auth.uid() in (white, black) for update;
  if g.id is null or g.winner is not null or chess_left(g) > 0 then return; end if;
  update handy_schach set winner = (case when g.turn = 'w' then g.black else g.white end)::text, result = 'time',
    white_ms = case when g.turn = 'w' then 0 else white_ms end,
    black_ms = case when g.turn = 'b' then 0 else black_ms end, updated = now() where id = p_id;
end $$;

create or replace function public.chess_move(p_id bigint, p_old text, p_board text, p_meta text, p_end text) returns void
language plpgsql security definer set search_path = public as $$
declare g handy_schach; rest bigint;
begin
  select * into g from handy_schach where id = p_id for update;
  if g.id is null or g.winner is not null or g.board <> p_old or length(p_board) <> 64
     or auth.uid() is distinct from (case when g.turn = 'w' then g.white else g.black end)
    then raise exception 'Nicht dran'; end if;
  rest := chess_left(g);
  if rest <= 0 then perform chess_flag(p_id); return; end if;
  update handy_schach set board = p_board, meta = p_meta, moved = now(), updated = now(),
    white_ms = case when g.turn = 'w' then rest else white_ms end,
    black_ms = case when g.turn = 'b' then rest else black_ms end,
    turn = case when g.turn = 'w' then 'b' else 'w' end,
    winner = case p_end when 'win' then auth.uid()::text when 'draw' then 'draw' end,
    result = case p_end when 'win' then 'mate' when 'draw' then 'draw' end
  where id = p_id;
end $$;

revoke all on function public.remove_friend(uuid), public.chess_create(uuid, int), public.chess_left(public.handy_schach),
  public.chess_flag(bigint) from public, anon;
grant execute on function public.remove_friend(uuid), public.chess_create(uuid, int), public.chess_flag(bigint) to authenticated;
