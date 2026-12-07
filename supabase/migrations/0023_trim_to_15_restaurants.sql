-- Pangkas restoran contoh dari 22 jadi 15 supaya kategorinya lebih seimbang.
-- Antrean, ulasan, dan favorit restoran ini ikut terhapus (on delete cascade).
delete from public.restaurants where id in (
    '00000007-0000-4000-8000-000000000000',
    '00000008-0000-4000-8000-000000000000',
    '00000009-0000-4000-8000-000000000000',
    '0000000e-0000-4000-8000-000000000000',
    '00000010-0000-4000-8000-000000000000',
    '00000011-0000-4000-8000-000000000000',
    '00000012-0000-4000-8000-000000000000'
);
