# PENS CARE

Aplikasi Android berbasis Kotlin dan Jetpack Compose untuk pelaporan kerusakan peralatan kebersihan dan pertamanan di PENS. Versi cloud memakai Supabase agar petugas dan admin bisa bekerja dari HP masing-masing. Jika konfigurasi Supabase dikosongkan, proyek menghasilkan versi demo offline dengan SQLite.

## Membuka proyek di Android Studio

1. Ekstrak arsip ZIP. Buka folder `PENS-Care-Android` yang berisi `settings.gradle.kts` melalui **File → Open**.
2. Pilih Android SDK Platform 35 melalui **Tools → SDK Manager** jika belum terpasang. Gunakan Android Studio yang mendukung Android Gradle Plugin 8.7.3 dan Gradle JDK 17 atau 21.
3. Tunggu Gradle Sync. Sinkronisasi awal perlu internet untuk mengambil Gradle dan dependensi.
4. Hubungkan HP dengan USB debugging atau buat emulator Android 8.0 (API 26) atau lebih baru.
5. Pilih konfigurasi `app`, pilih perangkat, lalu klik **Run**.

Alternatif build lewat terminal: `./gradlew :app:assembleDebug` di macOS/Linux atau `gradlew.bat :app:assembleDebug` di Windows. Hasilnya berada di `app/build/outputs/apk/debug/app-debug.apk`.

## Menghubungkan Supabase

1. Buat proyek di [Supabase Dashboard](https://supabase.com/dashboard). Di **SQL Editor**, jalankan isi lengkap [migrasi PENS CARE](supabase/migrations/202611140001_pens_care.sql) satu kali. Migrasi membuat tabel, kebijakan akses, dan fungsi database. Setelah itu jalankan [migrasi peninjauan akhir](supabase/migrations/202611160001_final_equipment_review.sql) lalu [migrasi profil akun](supabase/migrations/202611180001_account_profile.sql) dan [migrasi foto peralatan dan kritik/saran](supabase/migrations/202611240001_equipment_feedback.sql). Foto disimpan di database privat dan tidak memerlukan bucket Storage. Foto alat memakai foto tinjauan terakhir yang diunggah atau foto laporan pertama dengan lampiran untuk ID alat tersebut. Untuk database yang sudah digunakan, jalankan hanya migrasi yang belum terpasang sesuai urutan tanggal.
2. Jalankan [migrasi pembuatan profil otomatis](supabase/migrations/202611270001_auto_create_profiles.sql). Migrasi melengkapi profil akun lama yang belum memilikinya. Akun baru yang dibuat di **Authentication → Users → Add user → Create new user** otomatis mendapat profil `STAFF`.
3. Untuk akun yang ditunjuk sebagai Admin Sarana, salin UUID-nya dari **Authentication → Users**. Ganti `UUID_ADMIN` dengan UUID tersebut, lalu jalankan SQL ini di **SQL Editor**.

   ```sql
   update public.pens_profiles
   set role = 'ADMIN'
   where user_id = 'UUID_ADMIN'
   returning user_id, role;
   ```

   Pastikan hasilnya menampilkan satu baris dengan role `ADMIN`. Pengguna dapat mengganti nama awal **Petugas PENS** melalui **Pengaturan → Edit Profil**. Untuk proyek yang hanya menggunakan akun yang dibuat pengelola, nonaktifkan pendaftaran pengguna baru di pengaturan Authentication.
4. Ambil **Project URL** dan **Publishable key** dari dialog **Connect** atau **Settings → API Keys**. Tambahkan dua baris berikut di file `local.properties` pada folder yang sama dengan `settings.gradle.kts`. Pertahankan baris `sdk.dir` yang sudah dibuat Android Studio.

   ```properties
   PENS_SUPABASE_URL=https://PROJECT_REF.supabase.co
   PENS_SUPABASE_PUBLISHABLE_KEY=sb_publishable_...
   ```

   Gunakan kunci yang diawali `sb_publishable_`. Kunci ini disertakan dalam aplikasi, sementara izin data dikendalikan Supabase Auth dan Row Level Security. Simpan kunci secret dan service role di luar aplikasi. File `local.properties` sudah diabaikan oleh Git.
5. Jalankan **Gradle Sync**, lalu **Run** pada masing-masing HP atau buat satu APK debug dan pasang di keduanya. Aplikasi muncul sebagai **PENS CARE Cloud**. Gunakan email dan kata sandi yang dibuat di Supabase.

Referensi [Supabase API keys](https://supabase.com/docs/guides/getting-started/api-keys) dan [Row Level Security](https://supabase.com/docs/guides/database/postgres/row-level-security).

### Uji dengan dua HP

Gunakan proyek Supabase uji dengan dua akun yang sudah dikonfirmasi. Pasang APK **PENS CARE Cloud** di kedua HP, atau gunakan **Pengaturan → Keluar** untuk berganti akun di satu HP.

| Langkah | Tindakan | Hasil yang diperiksa |
|---|---|---|
| 1. Akun | Buat akun lewat **Authentication → Users**, lalu cek `pens_profiles`. Tetapkan role `ADMIN` hanya untuk akun pengelola sesuai petunjuk di atas. | Profil baru memakai UUID dari Auth dan role awal `STAFF`. Login membuka Beranda Petugas atau Dasbor Admin sesuai role yang tersimpan. |
| 2. Profil | Masuk dengan masing-masing akun. Ubah nama melalui **Pengaturan → Edit Profil**, simpan, lalu masuk kembali. | Nama tersimpan dan muncul di Pengaturan serta banner bersama email login. Jenis pekerjaan tampil untuk Petugas, dan Admin bisa menyimpan tanpa mengisinya. |
| 3. Laporan | Sebagai Petugas, buat laporan dengan nama alat unik, lokasi, deskripsi, dan foto. Catat kode laporan. | Laporan muncul di **Laporan Terbaru**. Alat baru tampil sebagai **Belum Diverifikasi** dengan foto awal dari laporan. |
| 4. Tinjauan | Sebagai Admin, cari laporan dan ubah status ke **Sedang Ditinjau → Disetujui → Dalam Perbaikan → Selesai**. Pada status terakhir, pilih kondisi akhir dan ketersediaan alat. Foto tinjauan bersifat opsional. | Di kedua HP, muat ulang laporan dan peralatan. Status, riwayat, kondisi, dan ketersediaan mengikuti hasil tinjauan. Jika Admin mengunggah foto pengganti, foto alat berubah dan foto bukti asli tetap ada di laporan. |
| 5. Kritik dan Saran | Sebagai Petugas, buka **Pengaturan → Kritik dan Saran**, lalu kirim pesan uji. Buka menu yang sama sebagai Admin. | Petugas melihat konfirmasi **Pesan terkirim**. Admin melihat isi pesan, nama pengirim, dan waktu WIB di kotak masuk baca saja. |
| 6. Hak akses | Masuk sebagai Petugas kedua dan buka **Lihat semua laporan**. | Laporan milik Petugas pertama tidak muncul. Admin dapat melihat laporan kedua Petugas. |

Di balik layar, Supabase Auth memberikan token sesi. Aplikasi membaca profil berdasarkan UUID untuk menentukan peran, lalu memakai token itu pada Data API. Kebijakan Row Level Security membatasi pembacaan data dan fungsi database memeriksa izin saat menyimpan profil, membuat laporan, meninjau laporan, atau mengirim saran.

Versi cloud mengambil data saat halaman dibuka atau saat daftar ditarik ke bawah untuk memuat ulang. Sesi cloud tersimpan selama proses aplikasi hidup. APK cloud dapat dipasang berdampingan dengan versi demo SQLite.

Untuk memeriksa transaksi dan aturan akses di database uji, jalankan [uji peninjauan akhir](supabase/tests/final_equipment_review.sql) dan [uji profil, foto peralatan, serta umpan balik](supabase/tests/equipment_feedback.sql) dari **SQL Editor** setelah semua migrasi terpasang dan ada profil `STAFF` serta `ADMIN`. Kedua skrip memakai rollback. Nomor identity dapat bertambah setelah pengujian.

## Akun demo offline

| Peran | Nama pengguna | Kata sandi |
|---|---|---|
| Petugas | `petugas` | `Demo123` |
| Admin | `admin` | `Demo123` |

Tombol **Petugas** dan **Admin** pada layar masuk mengisi akun demo. Tekan **Masuk** untuk melanjutkan. Gunakan **Pengaturan → Keluar** untuk berganti peran.

## Alur presentasi offline

1. Masuk sebagai petugas dan buka **Laporkan Kerusakan**. Ketik **Gunting Pangkas** pada **Nama Alat**, pilih **Alat pemotong** pada **Jenis Peralatan**, lalu isi lokasi. Kategori terisi **Peralatan Kebun** secara otomatis. Centang **Isi kategori manual** untuk mengetik kategori sendiri.
2. Isi deskripsi, misalnya “Pegangan retak saat digunakan.” Tambahkan satu foto melalui kamera atau galeri jika ada, lalu tekan **Kirim Laporan**. Simpan ID yang tampil. Foto laporan muncul pada kartu **Laporan Terbaru** di Beranda.
3. Masuk sebagai admin dan buka **Laporan**. Cari ID yang sama. Buka laporan dan tekan **Perbarui Status** untuk memilih **Sedang Ditinjau**. Lanjutkan ke **Disetujui**, lalu pilih **Dalam Perbaikan** atau **Penggantian Diminta**. Tambahkan catatan jika perlu dan pilih **Selesai**. Wajib pilih **Kondisi Akhir Alat** dan **Ketersediaan**, lalu simpan.
4. Masuk kembali sebagai petugas. Buka **Beranda → Lihat semua laporan**, cari ID tadi, lalu periksa riwayat status, waktu, dan catatan admin.
5. Sebagai admin, buka **Peralatan → Gunting Pangkas** untuk memeriksa kondisi dan ketersediaan yang sama dengan pilihan pada peninjauan akhir. Riwayat laporan alat tersedia pada halaman detailnya.

Untuk menguji penolakan, pilih **Ditolak** saat laporan berstatus **Sedang Ditinjau**, kemudian isi alasan. Laporan yang sudah masuk jalur perbaikan juga bisa dialihkan ke permintaan penggantian. Penolakan tidak mengubah kondisi atau ketersediaan alat. Penyelesaian laporan menyimpan status, riwayat, kondisi akhir, dan ketersediaan dalam satu transaksi; daftar laporan dan peralatan dimuat ulang setelah berhasil.

## Penyimpanan dan data demo offline

- Aplikasi berisi empat contoh alat dan tiga contoh laporan untuk memulai demo. Tanggal laporan baru dicatat otomatis dan ditampilkan dalam WIB.
- Foto bersifat opsional. Foto diperkecil dan disimpan bersama laporan. Kartu tanpa foto menampilkan ikon alat. Laporan, foto, kondisi, dan riwayat tetap tersedia setelah aplikasi ditutup.
- Laporan baru ditautkan ke alat yang memiliki nama, jenis, dan lokasi yang sama. Jika belum ada, alat ditampilkan sebagai **Belum Diverifikasi** sampai admin menyelesaikan laporan dengan hasil peninjauan akhir.
- Untuk memperbarui APK demo sebelumnya, pasang APK baru di atas instalasi lama. Database versi sebelumnya akan dimigrasikan saat dibuka.
- Login memakai dua akun lokal khusus demo. Semua data berada di HP tempat aplikasi dipasang. Menghapus data aplikasi atau memasang ulang setelah uninstall akan mengembalikan data contoh.
- Estimasi penyelesaian tidak ditampilkan karena alur demo belum memiliki target waktu yang ditetapkan.

## Pengujian peninjauan akhir

Jalankan `gradlew.bat :app:connectedDebugAndroidTest` dengan emulator/perangkat terhubung. Tes menggunakan SQLite dalam memori, tanpa mengubah data aplikasi: alat baru, penolakan alat baru/terverifikasi, penyelesaian dengan kedua pilihan ketersediaan, validasi wajib, akses peran, status usang, dan rollback saat penyimpanan peralatan gagal.

Untuk Supabase, jalankan [skrip regresi](supabase/tests/final_equipment_review.sql) melalui SQL Editor pada database uji setelah kedua migrasi, dengan profil STAFF dan ADMIN tersedia. Data uji di-rollback; nomor identity dapat bertambah.

Migrasi SQLite versi 3 dan migrasi Supabase mempertahankan nilai kondisi/ketersediaan lama. Karena versi lama tidak mencatat penanda verifikasi, alat dengan nilai selain bawaan `INSPECTION/false` atau laporan Selesai dianggap sudah diverifikasi. Kombinasi `INSPECTION/false` tanpa laporan Selesai ditampilkan Belum Diverifikasi. Riwayat lama tidak diberi hasil akhir buatan. Penyelesaian baru mencatat hasil akhir pada riwayat laporan dan peralatan. Jika beberapa laporan untuk alat yang sama selesai, hasil transaksi terakhir menjadi kondisi peralatan terkini.

## Struktur sumber

- `app/src/main/java/id/ac/pens/care/MainActivity.kt` — sesi, navigasi, dan koordinasi operasi penyimpanan.
- `data/Models.kt` dan `data/CareStore.kt` — peran, status, aturan transisi, serta tabel SQLite untuk peralatan, laporan, dan riwayat.
- `data/Photos.kt` — impor, orientasi, dan kompresi foto.
- `ui/` — layar Compose dan komponen visual.
- `app/src/main/res/drawable-nodpi/` — aset visual dari mockup PENS CARE yang disediakan.
- `data/SupabaseCare.kt` — autentikasi, sesi, dan akses HTTPS ke Supabase Data API.
- `supabase/migrations/` — skema PostgreSQL, izin akses, dan fungsi transaksi. Foto JPEG berukuran hingga 768 KiB disimpan di tabel privat yang memakai izin laporan.
