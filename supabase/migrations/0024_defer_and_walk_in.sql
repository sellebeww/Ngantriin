-- Tunda giliran (sekali per tiket) dan tamu walk-in yang dicatat staf.

alter table public.queues add column if not exists deferred_at timestamptz;
-- Tamu walk-in tidak punya akun.
alter table public.queues alter column user_id drop not null;

-- Mundur paling banyak 3 rombongan. Nomor antrean tetap, yang diputar hanya
-- ticket_sequence, jadi semua query urutan yang sudah ada tidak berubah.
create or replace function public.defer_queue(p_queue_id uuid)
returns public.queues
language plpgsql
security definer set search_path = public
as $$
declare
    v_row    public.queues%rowtype;
    v_next   record;
    v_free   integer;
    v_moved  integer := 0;
begin
    select * into v_row from public.queues where id = p_queue_id and user_id = auth.uid();
    if not found then
        raise exception 'QUEUE_NOT_FOUND' using errcode = 'no_data_found';
    end if;

    -- Kunci yang sama dengan join_queue, lalu baca ulang barisnya.
    perform 1 from public.restaurants where id = v_row.restaurant_id for update;
    select * into v_row from public.queues where id = p_queue_id for update;

    if v_row.status not in ('WAITING', 'ALMOST_THERE') or v_row.deferred_at is not null then
        raise exception 'DEFER_NOT_ALLOWED' using errcode = 'check_violation';
    end if;

    v_free := v_row.ticket_sequence;
    update public.queues set ticket_sequence = -v_free where id = v_row.id;

    for v_next in
        select id, ticket_sequence from public.queues
        where restaurant_id = v_row.restaurant_id
          and ticket_sequence > v_row.ticket_sequence
          and (status in ('WAITING', 'ALMOST_THERE') or (status = 'CHECKED_IN' and called_at is null))
        order by ticket_sequence
        limit 3
        for update
    loop
        update public.queues set ticket_sequence = v_free where id = v_next.id;
        v_free := v_next.ticket_sequence;
        v_moved := v_moved + 1;
    end loop;

    if v_moved = 0 then
        raise exception 'DEFER_NOT_ALLOWED' using errcode = 'check_violation';
    end if;

    update public.queues set ticket_sequence = v_free, deferred_at = now()
    where id = v_row.id
    returning * into v_row;
    return v_row;
end;
$$;

-- Tamunya sudah di pintu, jadi langsung CHECKED_IN tanpa dipanggil: tidak ada
-- jendela check-in yang bisa kedaluwarsa, dan call_next menjadikannya TABLE_READY.
create or replace function public.staff_add_walk_in(p_restaurant_id uuid, p_party_size integer default 1)
returns public.queues
language plpgsql
security definer set search_path = public
as $$
declare
    v_restaurant public.restaurants%rowtype;
    v_seq        integer;
    v_row        public.queues%rowtype;
begin
    if not public.is_restaurant_staff(p_restaurant_id) then
        raise exception 'NOT_RESTAURANT_STAFF' using errcode = '42501';
    end if;
    if coalesce(p_party_size, 0) < 1 or p_party_size > 20 then
        raise exception 'INVALID_PARTY_SIZE' using errcode = 'check_violation';
    end if;

    select * into v_restaurant from public.restaurants where id = p_restaurant_id for update;

    insert into public.queue_stats (restaurant_id) values (p_restaurant_id)
    on conflict (restaurant_id) do nothing;
    update public.queue_stats set last_issued_seq = last_issued_seq + 1, updated_at = now()
    where restaurant_id = p_restaurant_id
    returning last_issued_seq into v_seq;

    insert into public.queues (
        restaurant_id, user_id, queue_number, ticket_sequence, party_size, status, checked_in_at
    ) values (
        p_restaurant_id, null,
        v_restaurant.queue_prefix || '-' || lpad(v_seq::text, 3, '0'),
        v_seq, p_party_size, 'CHECKED_IN', now()
    )
    returning * into v_row;
    return v_row;
end;
$$;

revoke execute on function public.defer_queue(uuid) from public, anon;
revoke execute on function public.staff_add_walk_in(uuid, integer) from public, anon;
grant execute on function public.defer_queue(uuid) to authenticated;
grant execute on function public.staff_add_walk_in(uuid, integer) to authenticated;
