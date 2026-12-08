-- Offline-first: pengulangan walk-in tidak boleh menggandakan tamu, dan
-- pelanggan boleh menghapus ulasannya sendiri.

alter table public.queues add column if not exists client_ref uuid unique;

drop function if exists public.staff_add_walk_in(uuid, integer);

create or replace function public.staff_add_walk_in(
    p_restaurant_id uuid,
    p_party_size    integer default 1,
    p_client_ref    uuid    default null
) returns public.queues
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

    -- Sudah pernah diterima (responsnya hilang di jalan): kembalikan baris yang sama.
    if p_client_ref is not null then
        select * into v_row from public.queues
        where client_ref = p_client_ref and restaurant_id = p_restaurant_id;
        if found then
            return v_row;
        end if;
    end if;

    insert into public.queue_stats (restaurant_id) values (p_restaurant_id)
    on conflict (restaurant_id) do nothing;
    update public.queue_stats set last_issued_seq = last_issued_seq + 1, updated_at = now()
    where restaurant_id = p_restaurant_id
    returning last_issued_seq into v_seq;

    insert into public.queues (
        restaurant_id, user_id, queue_number, ticket_sequence, party_size, status, checked_in_at, client_ref
    ) values (
        p_restaurant_id, null,
        v_restaurant.queue_prefix || '-' || lpad(v_seq::text, 3, '0'),
        v_seq, p_party_size, 'CHECKED_IN', now(), p_client_ref
    )
    returning * into v_row;
    return v_row;
end;
$$;

revoke execute on function public.staff_add_walk_in(uuid, integer, uuid) from public, anon;
grant execute on function public.staff_add_walk_in(uuid, integer, uuid) to authenticated;

drop policy if exists reviews_delete_own on public.reviews;
create policy reviews_delete_own on public.reviews
    for delete using (user_id = auth.uid());
grant delete on public.reviews to authenticated;
