<div align="center">

<img src="app/src/main/res/drawable-nodpi/ngantriin_logo.png" alt="Ngantriin" width="200">

### Good Food • Less Wait • Happier You

<p>Aplikasi Android antrean restoran digital: cari restoran, ambil nomor antrean, pantau giliran, dan check-in dengan foto.</p>

<p><a href="https://github.com/sellebeww/Ngantriin/actions/workflows/ci.yml"><img src="https://github.com/sellebeww/Ngantriin/actions/workflows/ci.yml/badge.svg" alt="CI"></a> <img src="https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white&labelColor=3a3f47" alt="Kotlin 2.3"> <img src="https://img.shields.io/badge/Jetpack%20Compose-2026.09-4285F4?logo=jetpackcompose&logoColor=white&labelColor=3a3f47" alt="Jetpack Compose 2026.09"> <img src="https://img.shields.io/badge/Supabase-backend-3FCF8E?logo=supabase&logoColor=white&labelColor=3a3f47" alt="Supabase backend"> <img src="https://img.shields.io/badge/Firebase-FCM-FFCA28?logo=firebase&logoColor=white&labelColor=3a3f47" alt="Firebase FCM"> <img src="https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white&labelColor=3a3f47" alt="platform Android"></p>

<p><a href="#video-demo">Video Demo</a> · <a href="#fitur-utama">Fitur</a> · <a href="#tampilan-aplikasi">Tampilan</a> · <a href="#cara-menjalankan">Cara Menjalankan</a> · <a href="#arsitektur">Arsitektur</a> · <a href="#anggota-kelompok">Tim</a></p>

</div>

## Deskripsi Aplikasi

Ngantriin adalah aplikasi Android yang membantu pengguna menemukan restoran, mengambil nomor antrean secara digital, serta memantau perkembangan antrean tanpa harus menunggu di lokasi sejak awal. Aplikasi menyediakan informasi outlet, jumlah antrean, dan estimasi waktu tunggu. Pengguna juga menerima notifikasi saat giliran mendekat, melakukan check-in ketika tiba di restoran, melihat riwayat antrean, serta memberikan penilaian dan ulasan.

Di sisi restoran, staf dapat mengelola antrean melalui dashboard, memanggil pelanggan berikutnya, memperbarui status tiket, dan memeriksa foto check-in. Dengan informasi restoran dan pengelolaan antrean dalam satu aplikasi, Ngantriin bertujuan membuat proses menunggu lebih praktis, terorganisasi, dan nyaman.

## Video Demo

▶ **[Tonton Video Demo Ngantriin di Google Drive](https://drive.google.com/file/d/1sxTP8jGzjPeeZGZPBCGBieA_eKFkm0ue/view?usp=drivesdk)**

📱 **[Unduh APK](https://github.com/sellebeww/Ngantriin/releases/latest)** (Android 8.1+, terhubung ke backend Supabase)

## Fitur Utama

### Pelanggan

- **Cari restoran:** melihat dan mencari outlet, termasuk informasi detail restoran.
- **Informasi antrean:** melihat jumlah antrean, nomor yang sedang dilayani, dan estimasi waktu tunggu.
- **Ambil antrean digital:** bergabung ke antrean melalui aplikasi tanpa harus langsung menunggu di lokasi.
- **Pantau antrean:** mengikuti perubahan posisi dan status antrean.
- **Notifikasi:** menerima pemberitahuan ketika giliran mendekat atau meja siap.
- **Petunjuk arah:** membuka rute ke restoran di aplikasi peta.
- **Tunda giliran:** mundur paling banyak 3 antrean (sekali per tiket) tanpa kehilangan nomor.
- **Check-in dengan foto:** mengonfirmasi kehadiran di restoran setelah dipanggil.
- **Riwayat dan ulasan:** melihat riwayat antrean serta memberikan rating dan ulasan setelah kunjungan.
- **Tetap bisa dipakai offline:** antre, check-in, batal, ulasan, dan aksi staf disimpan di HP lalu terkirim otomatis saat online ([strategi konflik](docs/ARCHITECTURE.md#conflict-and-duplicate-strategy)).
- **Restoran favorit:** menyimpan restoran favorit agar lebih mudah ditemukan kembali.

### Staf Restoran

- **Mendaftarkan restoran:** saat membuat akun pilih "Staf restoran", lalu isi nama, alamat, kategori, foto, lokasi, jam buka, pengaturan antrean, kontak, dan unggah dokumen usaha. Status pengajuan: *Pending Verification*, *Approved*, atau *Rejected* (dengan alasan dan opsi ajukan ulang). Akses staf dan tampil di pencarian baru aktif setelah *Approved*; pendaftar otomatis terhubung hanya dengan restoran yang ia daftarkan.
- **Mengaktifkan / menjeda restoran:** restoran yang dijeda hilang dari pencarian dan tidak menerima tiket baru (tiket yang sudah ada tetap berjalan).
- Staf hanya dapat mengelola antrean restoran miliknya sendiri.
- Melihat ringkasan antrean melalui dashboard, termasuk ringkasan harian (dilayani, batal, tidak datang, jam ramai).
- Menambahkan tamu walk-in ke antrean.
- Memanggil antrean berikutnya dan mencari nomor tiket.
- Memperbarui status antrean, termasuk saat pelanggan datang, meja siap, dan kunjungan selesai.
- Memeriksa foto check-in pelanggan.

### Admin

- Meninjau pengajuan restoran beserta dokumen usahanya, lalu menyetujui atau menolak (wajib disertai alasan).

## Teknologi yang Digunakan

- **Bahasa dan UI:** Kotlin, Jetpack Compose
- **Arsitektur:** Model–View–ViewModel (MVVM)
- **Backend dan database:** Supabase
- **Penyimpanan lokal:** Room
- **Pekerjaan terjadwal dan sinkronisasi:** WorkManager
- **Push notification:** Firebase Cloud Messaging (FCM)

## Tampilan Aplikasi

### Pelanggan

<table width="100%">
  <tr>
    <th width="33%">Onboarding</th>
    <th width="33%">Login</th>
    <th width="33%">Beranda</th>
  </tr>
  <tr align="center">
    <td><img src="docs/screenshots/02-onboarding.png" width="220" alt="Halaman onboarding"></td>
    <td><img src="docs/screenshots/04-login.png" width="220" alt="Halaman login"></td>
    <td><img src="docs/screenshots/05-home.png" width="220" alt="Halaman beranda"></td>
  </tr>
  <tr align="center">
    <td>Pengenalan cara kerja aplikasi</td>
    <td>Masuk atau membuat akun</td>
    <td>Daftar restoran dan informasi antrean</td>
  </tr>
</table>

| Pencarian Restoran | Detail Restoran | Berhasil Antre |
| :---: | :---: | :---: |
| <img src="docs/screenshots/06-search.png" width="220" alt="Pencarian restoran"> | <img src="docs/screenshots/07-detail.png" width="220" alt="Detail restoran"> | <img src="docs/screenshots/08-join.png" width="220" alt="Berhasil mengambil antrean"> |
| Mencari dan mengurutkan restoran | Informasi outlet dan antrean | Nomor antrean dan estimasi tunggu |

| Antrean Saya | Notifikasi | Profil |
| :---: | :---: | :---: |
| <img src="docs/screenshots/09-my-queue.png" width="220" alt="Pemantauan antrean"> | <img src="docs/screenshots/10-notifications.png" width="220" alt="Notifikasi aplikasi"> | <img src="docs/screenshots/11-profile.png" width="220" alt="Profil pengguna"> |
| Status dan perkembangan antrean | Pengingat giliran | Informasi dan pengaturan akun |

| Favorit di Beranda | Pencarian Favorit |
| :---: | :---: |
| <img src="docs/screenshots/14-favorit.png" width="220" alt="Restoran favorit di beranda"> | <img src="docs/screenshots/15-cari-favorit.png" width="220" alt="Filter restoran favorit"> |
| Akses ke restoran yang disimpan | Menyaring daftar restoran favorit |

### Staf Restoran

| Dashboard Staf | Kelola Antrean |
| :---: | :---: |
| <img src="docs/screenshots/12-staff-dashboard.png" width="220" alt="Dashboard staf restoran"> | <img src="docs/screenshots/13-staff-kelola.png" width="220" alt="Halaman pengelolaan antrean"> |
| Ringkasan dan antrean berikutnya | Memanggil serta memperbarui status tiket |

## Cara Menjalankan

Jalankan perintah berikut dari direktori utama proyek:

```bash
./gradlew :app:installDebug
```

**Kebutuhan:** JDK 17+, Android SDK, serta emulator atau perangkat Android yang kompatibel.

**Backend:** skema dan data awal Supabase ada di `supabase/migrations/` (0001–0025; `0022_real_restaurants.sql` mengganti restoran contoh dengan restoran nyata, `0023_trim_to_15_restaurants.sql` memangkasnya jadi 15), dengan pengujian SQL di `supabase/tests/`.

Jika konfigurasi backend belum tersedia, aplikasi dapat berjalan dalam **mode contoh** dengan data restoran dan antrean simulasi. Mode ini dapat digunakan untuk mencoba alur utama aplikasi.

Di mode contoh tersedia 15 restoran nyata di Serpong, BSD, Gading Serpong, Alam Sutera, Bintaro, dan Jakarta (misalnya Gubug Berkah Resto, Sushi Tei, Bebek Bengil, Bandar Djakarta, Social House, dan Café Batavia). **HAKA Dimsum Shop BSD** dan **McDonald’s BSD Sunburst** diatur buka 24 jam. Koordinat masih perkiraan tingkat area/mal, sedangkan jam buka dan foto bersifat sementara; rating mulai dari 0 sampai ada ulasan sungguhan. Setiap restoran punya akun staf sendiri yang hanya mengelola restoran itu: `staff@ngantriin.id` (Gubug Berkah Resto) dan `staff.<nama>@ngantriin.id` untuk yang lain, misalnya `staff.remboelan@`, `staff.bengil@`, `staff.sushitei@`, `staff.haka@`, `staff.mcd@`, `staff.batavia@`. Email lain bebas; untuk mencoba pendaftaran, masuk dengan email apa pun lalu buka **Profil → Daftarkan restoranmu**.

### Pengujian

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug   # unit test dan lint
./scripts/sql-tests.sh                            # migrasi dan test SQL
```

Keduanya juga dijalankan otomatis oleh [GitHub Actions](.github/workflows/ci.yml) pada setiap push ke `main`.

## Arsitektur

```
Compose screen → ViewModel → Repository ┬→ RemoteDataSource → Supabase
                                        └→ Room (sumber tampilan, cache-first)
```

Status satu tiket antrean:

```mermaid
stateDiagram-v2
    direction LR
    [*] --> WAITING
    WAITING --> ALMOST_THERE
    ALMOST_THERE --> CALLED
    CALLED --> CHECKED_IN
    CHECKED_IN --> TABLE_READY
    TABLE_READY --> COMPLETED
    CALLED --> EXPIRED: tidak check-in
    WAITING --> CHECKED_IN: sudah di lokasi
    ALMOST_THERE --> CHECKED_IN: sudah di lokasi
    COMPLETED --> [*]
```

Tiket yang masih berjalan juga bisa dibatalkan (`CANCELLED`). Penjelasan lengkap (bahasa Inggris): [Arsitektur](docs/ARCHITECTURE.md) dan [Kontrak Backend](docs/BACKEND.md).

## Anggota Kelompok

| Nama | NIM |
| --- | --- |
| Jesslyn Claresta Sanders | 00000110617 |
| Vassel Goleyu | 00000138850 |
| Peter Juan Purnama | 00000110898 |
| Rorensia Versica | 00000110629 |

## Pembagian Tugas dan Kontribusi Anggota

Pengerjaan proyek dibagi berdasarkan kebutuhan pengembangan aplikasi, meliputi perancangan konsep dan UI/UX, implementasi fitur, integrasi database, pengujian, serta dokumentasi dan presentasi. Setiap anggota berkontribusi sesuai tanggung jawab masing-masing dan berkoordinasi selama proses pengembangan serta revisi aplikasi.

### Jesslyn Claresta Sanders

- Mengembangkan ide dan konsep utama Ngantriin serta menyusun alur penggunaan aplikasi dari onboarding, autentikasi, penjelajahan outlet, pengambilan antrean, hingga riwayat dan ulasan.
- Merancang design system, termasuk palet warna dan tipografi, serta UI/UX untuk halaman onboarding, login/signup, beranda, review, dan mendukung perancangan detail outlet beserta prototipe alurnya.
- Menyusun dan merapikan presentasi PowerPoint serta membuat flowchart yang menggambarkan proses dan interaksi pengguna dengan aplikasi.
- Melakukan pengujian manual, mencatat kendala, membantu mencari solusi untuk masalah implementasi bersama tim, dan mengevaluasi perbaikan.
- Mengedit video demo untuk memperlihatkan tampilan, fitur utama, dan alur penggunaan Ngantriin.

### Vassel Goleyu

- Bertanggung jawab atas implementasi kode aplikasi dan menerjemahkan rancangan UI/UX menjadi halaman serta interaksi yang berfungsi.
- Mengembangkan halaman onboarding, login/signup, beranda, pencarian dan detail outlet, join queue, tracking dan pembatalan antrean, check-in, notifikasi, review, serta riwayat antrean.
- Mengintegrasikan aplikasi dengan Supabase dan menghubungkan frontend dengan backend untuk penyimpanan, pengambilan, dan pembaruan data.
- Mengimplementasikan logika utama antrean, termasuk pembuatan nomor dan posisi antrean, estimasi waktu tunggu, perubahan status, pembatalan, batas waktu check-in, penyelesaian antrean, serta pencatatan riwayat.
- Menghubungkan alur antarhalaman dan melakukan pengujian, debugging, serta perbaikan bug dengan memeriksa navigasi, fungsi tombol, koneksi database, konsistensi data, dan kesesuaian implementasi terhadap rancangan.

### Peter Juan Purnama

- Mengembangkan modul dan komponen pendukung untuk fitur pencarian outlet serta halaman detail restoran.
- Melakukan pengujian tampilan antarmuka pada berbagai ukuran layar perangkat mobile.
- Memperbaiki kendala visual dan bug pada halaman daftar restoran/F&B.

### Rorensia Versica

- Merancang dan mengembangkan UI untuk fitur Join Queue, Queue Tracking, Cancel Queue, Completed Queue History, dan Queue History.
- Menyusun materi presentasi PowerPoint untuk bagian Problem Statement dan Solution, serta materi yang menjelaskan fitur After Checked-In, Review Page, dan History Page.
- Mendukung dokumentasi dan pembuatan video demonstrasi dengan merekam alur penggunaan serta fitur utama aplikasi.
- Membantu mengidentifikasi dan menganalisis masalah logika pemrograman, berdiskusi mengenai perbaikan alur, serta berkoordinasi dengan tim untuk menyelaraskan UI, implementasi, dan kebutuhan proyek.

---

*Proyek aplikasi antrean restoran digital — Ngantriin.*
