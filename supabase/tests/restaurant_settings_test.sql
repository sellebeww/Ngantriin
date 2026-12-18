-- =============================================================================
-- NGANTRIIN: update_restaurant_settings dan batas jumlah orang (0026). Berakhir dengan rollback.
-- =============================================================================
begin;

insert into auth.users (id, email) values
    ('f2000000-0000-4000-8000-0000000000f2', 'settings-staff@example.com')
on conflict (id) do nothing;
insert into public.users (id, email, name, role) values
    ('f2000000-0000-4000-8000-0000000000f2', 'settings-staff@example.com', 'Settings Staff', 'CUSTOMER')
on conflict (id) do nothing;

do $$
declare
    v_r1 uuid; v_r2 uuid; v_row public.restaurants; v_failed boolean;
    v_uid constant uuid := 'f2000000-0000-4000-8000-0000000000f2';
begin
    select id into v_r1 from public.restaurants order by id limit 1;
    select id into v_r2 from public.restaurants order by id offset 1 limit 1;
    perform public.grant_staff('settings-staff@example.com', v_r1);
    perform set_config('request.jwt.claims', json_build_object('sub', v_uid, 'role', 'authenticated')::text, true);
    perform set_config('request.jwt.claim.sub', v_uid::text, true);

    v_row := public.update_restaurant_settings(v_r1, ' desc ', 'No pets', null, '09:00', '21:00', 5, 40, 15, 4);
    if v_row.house_rules <> 'No pets' or v_row.max_party_size <> 4 or v_row.checkin_window_minutes <> 15
       or v_row.description <> 'desc' then
        raise exception 'FAILED case 1: settings not saved';
    end if;
    raise notice 'PASSED case 1: staff updates own restaurant';

    v_failed := false;
    begin
        perform public.update_restaurant_settings(v_r2, '', '', null, '09:00', '21:00', 5, 40, 15, 4);
    exception when others then v_failed := sqlerrm like '%NOT_RESTAURANT_STAFF%';
    end;
    if not v_failed then raise exception 'FAILED case 2: other restaurant accepted'; end if;
    raise notice 'PASSED case 2: other restaurant is rejected';

    v_failed := false;
    begin
        perform public.update_restaurant_settings(v_r1, '', '', 'https://evil.example/x.jpg', '09:00', '21:00', 5, 40, 15, 4);
    exception when others then v_failed := sqlerrm like '%INVALID_SETTINGS%';
    end;
    if not v_failed then raise exception 'FAILED case 3: foreign photo URL accepted'; end if;
    raise notice 'PASSED case 3: photo must come from the caller folder';

    v_failed := false;
    begin
        insert into public.queues (restaurant_id, user_id, queue_number, ticket_sequence, party_size, status)
        values (v_r1, v_uid, 'Z-999', 999999, 5, 'WAITING');
    exception when others then v_failed := sqlerrm like '%INVALID_PARTY_SIZE%';
    end;
    if not v_failed then raise exception 'FAILED case 4: party over the limit accepted'; end if;
    raise notice 'PASSED case 4: party size limit is enforced';
end;
$$;

rollback;
