-- Pengulangan walk-in dan hapus ulasan sendiri (0025). Semua di-rollback.
begin;
insert into auth.users (id, email) values
 ('e0000001-0000-4000-8000-000000000000', 'e1@x.id'),
 ('e0000002-0000-4000-8000-000000000000', 'e2@x.id');
insert into public.restaurant_staff (restaurant_id, user_id)
values ('00000001-0000-4000-8000-000000000000', 'e0000001-0000-4000-8000-000000000000');

do $$
declare
    r uuid := '00000001-0000-4000-8000-000000000000';
    ref uuid := gen_random_uuid();
    a public.queues%rowtype;
    b public.queues%rowtype;
begin
    perform set_config('request.jwt.claim.sub', 'e0000001-0000-4000-8000-000000000000', true);
    a := public.staff_add_walk_in(r, 2, ref);
    b := public.staff_add_walk_in(r, 2, ref);
    assert a.id = b.id, 'replayed walk-in must not duplicate';
    update public.queues set user_id = 'e0000002-0000-4000-8000-000000000000' where id = a.id;
    insert into public.reviews (restaurant_id, user_id, queue_id, rating)
    values (r, 'e0000002-0000-4000-8000-000000000000', a.id, 5);
end $$;

set local role authenticated;
set local request.jwt.claim.sub = 'e0000001-0000-4000-8000-000000000000';
delete from public.reviews where user_id = 'e0000002-0000-4000-8000-000000000000';
do $$ begin
    assert exists (select 1 from public.reviews where user_id = 'e0000002-0000-4000-8000-000000000000'),
        'cannot delete another user review';
end $$;
set local request.jwt.claim.sub = 'e0000002-0000-4000-8000-000000000000';
delete from public.reviews where user_id = 'e0000002-0000-4000-8000-000000000000';
do $$ begin
    assert not exists (select 1 from public.reviews where user_id = 'e0000002-0000-4000-8000-000000000000'),
        'owner can delete';
    raise notice 'offline_sync PASSED';
end $$;
rollback;
