-- In Supabase > SQL Editor einmal ausfuehren.
create table if not exists public.handy_uno (
  id bigint generated always as identity primary key,
  state jsonb not null,
  updated timestamptz not null default now());
alter table public.handy_uno enable row level security; -- nur ueber die Funktionen

create or replace function public.uno_card() returns text language sql volatile as $$
  with deck as (
    select c || v as card, case when v = '0' then 1 else 2 end as n
      from unnest(array['r','g','b','y']) c, unnest(array['0','1','2','3','4','5','6','7','8','9','S','R','D']) v
    union all select unnest(array['wW','wF']), 4)
  select card from deck, generate_series(1, n) order by random() limit 1
$$;

create or replace function public.uno_cards(k int) returns jsonb language sql volatile as $$
  select jsonb_agg(uno_card()) from generate_series(1, k)
$$;

create or replace function public.uno_create(p_players uuid[]) returns void
language plpgsql security definer set search_path = public as $$
declare ids uuid[]; u uuid; hands jsonb := '{}'; top text;
begin
  if auth.uid() is null then raise exception 'Nicht angemeldet'; end if;
  select array[auth.uid()] || coalesce(array_agg(distinct m), '{}') into ids
    from unnest(p_players) m where is_friend(m) and m <> auth.uid();
  if cardinality(ids) not between 2 and 16 then raise exception '2 bis 16 Spieler'; end if;
  foreach u in array ids loop hands := hands || jsonb_build_object(u::text, uno_cards(7)); end loop;
  loop top := uno_card(); exit when top ~ '^[rgby][0-9]$'; end loop;
  insert into handy_uno (state) values (jsonb_build_object('order', to_jsonb(ids), 'hands', hands,
    'turn', 0, 'dir', 1, 'top', top, 'color', left(top, 1), 'winner', null));
  delete from handy_uno where updated < now() - interval '7 days';
end $$;

create or replace function public.uno_list() returns json
language sql security definer set search_path = public as $$
  select coalesce(json_agg(json_build_object(
    'id', g.id, 'top', g.state->>'top', 'color', g.state->>'color',
    'hand', g.state->'hands'->(auth.uid()::text),
    'mine', g.state->'order'->>((g.state->>'turn')::int) = auth.uid()::text,
    'winner', (select name from profiles where id::text = g.state->>'winner'),
    'players', (select json_agg(json_build_object('name', p.name,
        'n', jsonb_array_length(g.state->'hands'->o.id), 'turn', o.i - 1 = (g.state->>'turn')::int) order by o.i)
      from jsonb_array_elements_text(g.state->'order') with ordinality o(id, i)
      join profiles p on p.id::text = o.id)) order by g.id), '[]'::json)
  from handy_uno g where g.state->'order' ? auth.uid()::text
$$;

-- Zug: p_card = -1 heisst ziehen (und aussetzen)
create or replace function public.uno_move(p_id bigint, p_card int, p_color text) returns void
language plpgsql security definer set search_path = public as $$
declare s jsonb; me text := auth.uid()::text; hand jsonb; card text; n int; t int; d int; step int := 1; nxt text; extra int := 0;
begin
  select state into s from handy_uno where id = p_id for update;
  if s is null or s->>'winner' is not null then raise exception 'Kein Spiel'; end if;
  n := jsonb_array_length(s->'order'); t := (s->>'turn')::int; d := (s->>'dir')::int;
  if s->'order'->>t is distinct from me then raise exception 'Nicht dran'; end if;
  hand := s->'hands'->me;
  if p_card < 0 then
    hand := hand || uno_cards(1);
    s := jsonb_set(s, array['hands', me], hand);
  else
    card := hand->>p_card;
    if card is null or not (left(card, 1) = 'w' or left(card, 1) = s->>'color' or substr(card, 2) = substr(s->>'top', 2))
      then raise exception 'Passt nicht'; end if;
    if left(card, 1) = 'w' and p_color not in ('r','g','b','y') then raise exception 'Farbe fehlt'; end if;
    hand := hand - p_card;
    s := jsonb_set(s, array['hands', me], hand);
    s := s || jsonb_build_object('top', card, 'color', case when left(card, 1) = 'w' then p_color else left(card, 1) end);
    if jsonb_array_length(hand) = 0 then s := s || jsonb_build_object('winner', me); end if;
    case substr(card, 2)
      when 'S' then step := 2;
      when 'R' then d := -d; if n = 2 then step := 2; end if;
      when 'D' then extra := 2;   -- Ziehender ist danach selbst dran
      when 'F' then extra := 4;
      else null;
    end case;
    if extra > 0 then
      nxt := s->'order'->>(((t + d) % n + n) % n);
      s := jsonb_set(s, array['hands', nxt], (s->'hands'->nxt) || uno_cards(extra));
    end if;
  end if;
  s := s || jsonb_build_object('dir', d, 'turn', ((t + d * step) % n + n) % n);
  update handy_uno set state = s, updated = now() where id = p_id;
end $$;

create or replace function public.uno_play(p_id bigint, p_card int, p_color text) returns void
language plpgsql security definer set search_path = public as $$
begin
  if p_card < 0 then raise exception 'Keine Karte'; end if;
  perform uno_move(p_id, p_card, p_color);
end $$;

create or replace function public.uno_draw(p_id bigint) returns void
language sql security definer set search_path = public as $$ select uno_move(p_id, -1, '') $$;

create or replace function public.uno_leave(p_id bigint) returns void
language plpgsql security definer set search_path = public as $$
declare s jsonb; me text := auth.uid()::text; t text; rest jsonb;
begin
  select state into s from handy_uno where id = p_id for update;
  if s is null or not (s->'order' ? me) then return; end if;
  t := s->'order'->>((s->>'turn')::int);
  rest := (s->'order') - me;
  if jsonb_array_length(rest) = 0 then delete from handy_uno where id = p_id; return; end if;
  if t = me then t := rest->>(((s->>'turn')::int) % jsonb_array_length(rest)); end if;
  s := s || jsonb_build_object('order', rest, 'turn',
    (select i - 1 from jsonb_array_elements_text(rest) with ordinality o(id, i) where id = t));
  if jsonb_array_length(rest) = 1 and s->>'winner' is null then s := s || jsonb_build_object('winner', rest->>0); end if;
  update handy_uno set state = s, updated = now() where id = p_id;
end $$;

revoke all on function public.uno_card(), public.uno_cards(int), public.uno_move(bigint, int, text),
  public.uno_create(uuid[]), public.uno_list(), public.uno_play(bigint, int, text), public.uno_draw(bigint),
  public.uno_leave(bigint) from public, anon, authenticated;
grant execute on function public.uno_create(uuid[]), public.uno_list(), public.uno_play(bigint, int, text),
  public.uno_draw(bigint), public.uno_leave(bigint) to authenticated;
