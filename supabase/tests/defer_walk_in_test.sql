-- Tunda giliran dan walk-in (0024). Semua di-rollback.
begin;
insert into auth.users (id, email) select ('d000000' || n || '-0000-4000-8000-000000000000')::uuid, 'd' || n || '@x.id'
from generate_series(1, 6) n;
insert into public.restaurant_staff (restaurant_id, user_id)
values ('00000001-0000-4000-8000-000000000000', 'd0000006-0000-4000-8000-000000000000');
update public.restaurants set opening_time = '00:00', closing_time = '00:00', is_open = true, available_seats = 0
where id = '00000001-0000-4000-8000-000000000000';

do $$
declare
    r uuid := '00000001-0000-4000-8000-000000000000';
    t public.queues%rowtype;
    first public.queues%rowtype;
    order_now text;
begin
    for n in 1..5 loop
        perform set_config('request.jwt.claim.sub', 'd000000' || n || '-0000-4000-8000-000000000000', true);
        t := public.join_queue(r, 1, null);
        if n = 1 then first := t; end if;
    end loop;

    perform set_config('request.jwt.claim.sub', first.user_id::text, true);
    t := public.defer_queue(first.id);
    assert t.queue_number = first.queue_number, 'number must not change';
    select string_agg(right(user_id::text, 0) || substr(user_id::text, 8, 1), '' order by ticket_sequence)
    into order_now from public.queues where restaurant_id = r and user_id is not null;
    assert order_now = '23415', 'expected 23415, got ' || order_now;

    begin
        perform public.defer_queue(first.id);
        assert false, 'second defer must fail';
    exception when check_violation then null; end;

    begin
        perform public.staff_add_walk_in(r, 2);
        assert false, 'customer cannot add walk-in';
    exception when insufficient_privilege then null; end;

    perform set_config('request.jwt.claim.sub', 'd0000006-0000-4000-8000-000000000000', true);
    t := public.staff_add_walk_in(r, 2);
    assert t.user_id is null and t.status = 'CHECKED_IN' and t.called_at is null;
    t := public.staff_add_walk_in(r, 2);  -- dua walk-in tidak boleh bentrok

    for n in 1..6 loop t := public.call_next(r); end loop;
    assert t.user_id is null and t.status = 'TABLE_READY', 'walk-in goes straight to the table';
    raise notice 'defer_walk_in PASSED';
end $$;
rollback;
