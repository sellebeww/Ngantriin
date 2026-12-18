-- =============================================================================
-- NGANTRIIN: pengaturan restoran yang dilihat pelanggan.
-- Diubah staf restoran itu sendiri atau admin, hanya lewat update_restaurant_settings.
-- Nama, alamat, dan lokasi tidak bisa diubah di sini: itu yang diverifikasi.
-- =============================================================================
alter table public.restaurants
    add column if not exists house_rules    text    not null default '',
    add column if not exists max_party_size integer not null default 20;

do $$ begin
    alter table public.restaurants add constraint restaurants_max_party_size_valid
        check (max_party_size between 1 and 20);
exception when duplicate_object then null; end $$;

create or replace function public.update_restaurant_settings(
    p_restaurant_id          uuid,
    p_description            text,
    p_house_rules            text,
    p_image_url              text,
    p_opening_time           time,
    p_closing_time           time,
    p_average_service_minutes integer,
    p_queue_capacity         integer,
    p_checkin_window_minutes integer,
    p_max_party_size         integer
) returns public.restaurants
language plpgsql
security definer set search_path = public
as $$
declare
    v_row public.restaurants;
begin
    if auth.uid() is null
       or not (public.is_restaurant_staff(p_restaurant_id) or public.is_admin()) then
        raise exception 'NOT_RESTAURANT_STAFF';
    end if;

    if p_opening_time is null or p_closing_time is null
       or length(coalesce(p_description, '')) > 500
       or length(coalesce(p_house_rules, '')) > 1000
       or p_average_service_minutes is null or p_average_service_minutes not between 1 and 60
       or p_queue_capacity is null or p_queue_capacity not between 1 and 500
       or p_checkin_window_minutes is null or p_checkin_window_minutes not between 1 and 60
       or p_max_party_size is null or p_max_party_size not between 1 and 20
       -- Foto baru hanya boleh dari folder pemanggil di bucket restaurant-photos.
       or (p_image_url is not null and p_image_url not like
           'https://%/storage/v1/object/public/restaurant-photos/' || auth.uid()::text || '/%') then
        raise exception 'INVALID_SETTINGS' using errcode = 'check_violation';
    end if;

    update public.restaurants set
        description             = btrim(coalesce(p_description, '')),
        house_rules             = btrim(coalesce(p_house_rules, '')),
        image_url               = coalesce(p_image_url, image_url),
        opening_time            = p_opening_time,
        closing_time            = p_closing_time,
        average_service_minutes = p_average_service_minutes,
        queue_capacity          = p_queue_capacity,
        checkin_window_minutes  = p_checkin_window_minutes,
        max_party_size          = p_max_party_size
    where id = p_restaurant_id and verification_status = 'APPROVED'
    returning * into v_row;

    if v_row.id is null then
        raise exception 'RESTAURANT_NOT_FOUND';
    end if;
    return v_row;
end;
$$;

revoke all on function public.update_restaurant_settings(
    uuid, text, text, text, time, time, integer, integer, integer, integer
) from public, anon;
grant execute on function public.update_restaurant_settings(
    uuid, text, text, text, time, time, integer, integer, integer, integer
) to authenticated;

-- Batas jumlah orang per resto. Walk-in ditambahkan staf sendiri, jadi dikecualikan.
create or replace function public.queues_check_party_limit()
returns trigger
language plpgsql
security definer set search_path = public
as $$
begin
    if new.user_id is not null and new.party_size >
       (select max_party_size from public.restaurants where id = new.restaurant_id) then
        raise exception 'INVALID_PARTY_SIZE' using errcode = 'check_violation';
    end if;
    return new;
end;
$$;

revoke execute on function public.queues_check_party_limit() from public, anon, authenticated;

drop trigger if exists queues_party_limit on public.queues;
create trigger queues_party_limit
    before insert on public.queues
    for each row execute function public.queues_check_party_limit();
