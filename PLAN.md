# PLAN — Pembaca manga VR untuk Meta Quest 3 (client Suwayomi)

Nama kerja: `manga-vr` (ganti kapan saja; jangan pakai nama, logo, atau aset Hotaru).

## 1. Tujuan

App native Meta Quest 3/3S untuk membaca manga dan komik dari Suwayomi-Server milik sendiri.
Pola interaksinya mengikuti Hotaru: jelajah library di jendela, lalu pindah ke ruang baca
imersif kapan saja tanpa kehilangan posisi, dan bisa kembali ke jendela.

Bukan tujuan (untuk sekarang): rilis ke Meta Store, headset selain Quest, mengelola
extension/source dari dalam headset, download offline, multi-user.

## 2. Asumsi (koreksi kalau salah)

- Dipakai sendiri, dipasang lewat sideload (developer mode + ADB/MQDH).
- Suwayomi-Server sudah jalan di homelab dan bisa diakses dari jaringan yang sama dengan headset.
- Alamat server diatur dari dalam app saat pertama kali dibuka, bukan ditanam saat build.
  App menyimpan satu server aktif, yang bisa diganti lewat pengaturan.
- Mesin build: Mac atau Windows dengan JDK 21 dan Android SDK.
- Repo Hotaru di-clone di folder terpisah sebagai referensi baca saja:
  https://github.com/Anthonyy232/Hotaru

## 3. Stack

- Kotlin, Jetpack Compose, Meta Spatial SDK, Gradle (version catalog).
- Jaringan: OkHttp + client GraphQL (Apollo Kotlin, kecuali Tahap 0 menemukan alasan lain).
- Gambar: Coil untuk panel 2D; decoder sendiri untuk halaman di mode imersif.
- Penyimpanan lokal: DataStore (pengaturan, server), cache disk untuk halaman.
- Tes: JUnit + MockWebServer untuk modul non-VR.

Versi persis (Spatial SDK, AGP, Kotlin, Compose) ditentukan di Tahap 0 dari dokumentasi
resmi dan `libs.versions.toml` Hotaru. Jangan menebak dari ingatan.

## 4. Struktur modul

Meniru pemisahan Hotaru supaya logika non-VR bisa dites tanpa headset.

| Modul | Isi | Butuh headset untuk tes? |
|---|---|---|
| `app/quest` | Activity, registrasi panel, scene imersif, wiring | Ya |
| `ui` | Layar Compose: connect, library, detail, pengaturan, tema | Sebagian (preview Compose cukup untuk layout) |
| `core` | Model domain, use case, state pembaca (halaman, arah baca, mode) | Tidak |
| `infra` | Client Suwayomi (GraphQL + gambar), pencarian server di jaringan lokal, auth, cache, DataStore | Tidak |
| `platform` | Pembungkus Spatial SDK: panel, input controller/tangan, transisi | Ya |
| `build-logic` | Convention plugin Gradle | Tidak |

Aturan ketergantungan: `core` tidak bergantung pada Android UI maupun Spatial SDK.
`ui` dan `platform` bergantung pada `core`. Hanya `app/quest` yang merangkai semuanya.

## 5. Tahapan

Setiap tahap selesai kalau `./gradlew check :app:quest:assembleDebug` lolos dan
kriteria terimanya terpenuhi. Tahap bertanda (H) butuh verifikasi di headset oleh pemilik.

### Tahap 0 — Riset dan fondasi

- Baca repo Hotaru: setup Gradle, cara panel didaftarkan, cara pindah jendela ke imersif,
  penanganan input. Tulis temuan ke `docs/hotaru-notes.md`.
- Baca dokumentasi Spatial SDK (Panels, Create hybrid experiences, HybridSample).
  Catat versi SDK terbaru dan batas resolusi panel/layer ke `docs/spatial-sdk-notes.md`.
- Ambil schema GraphQL dari server Suwayomi yang sebenarnya (introspection) dan simpan di
  `infra/src/main/graphql/schema.graphqls`. Catat versi server dan mode auth yang aktif.
- Buat kerangka proyek multi-modul yang bisa di-build menjadi APK kosong.

Terima: APK terpasang dan menampilkan satu panel "hello" di headset (H). Tiga catatan riset ada.

### Tahap 1 — Client Suwayomi (tanpa headset)

- Simpan dan validasi alamat server; dukung mode auth yang ditemukan di Tahap 0.
  Input tanpa skema (misalnya `192.168.1.10`) dicoba sebagai `http://` dengan port 4567; URL
  lengkap dipakai apa adanya supaya alamat reverse proxy tetap jalan. Izinkan HTTP tanpa
  enkripsi lewat network security config, karena server lokal umumnya tidak memakai HTTPS.
- Cari server otomatis di jaringan lokal:
  - Suwayomi tidak mengumumkan dirinya di jaringan (tidak ada mDNS atau broadcast), jadi app
    memindai port 4567 di subnet IPv4 privat milik headset. Maksimal satu blok /24, paralel
    terbatas, timeout pendek, dan bisa dibatalkan.
  - Host yang port-nya terbuka diperiksa dengan query GraphQL `aboutServer { name version }`,
    yang bisa dipanggil tanpa login kecuali pada mode basic auth.
  - Balasan 401 dengan `WWW-Authenticate: Basic` masuk daftar sebagai "kemungkinan Suwayomi,
    perlu login". Host lain diabaikan.
  - Hasil dikirim bertahap lewat Flow. Username dan password tidak pernah dikirim saat memindai.
- Query: kategori, daftar manga di library, detail manga, daftar chapter.
- Ambil daftar halaman satu chapter dan unduh gambarnya dengan header auth yang benar.
- Mutasi: tandai chapter terbaca dan simpan halaman terakhir.
- Cache disk untuk thumbnail dan halaman, dengan batas ukuran.

Terima: unit test dengan MockWebServer lolos, termasuk pencarian server (Suwayomi ditemukan,
server basic auth, host lain di port yang sama, tidak ada hasil, dibatalkan);
satu tes integrasi opsional terhadap server asli lewat variabel lingkungan `SUWAYOMI_URL`.

### Tahap 2 — Jendela library (H)

- Setup pertama kali: kalau belum ada server tersimpan, app membuka dialog connect.
  - Pencarian otomatis langsung berjalan dan server yang aktif muncul satu per satu di daftar
    (nama, alamat, versi). Ada tombol "Cari lagi".
  - Input URL manual selalu tersedia di dialog yang sama, untuk port lain, subnet lain, VPN,
    atau reverse proxy.
  - Setelah server dipilih: cek koneksi, minta login kalau server memerlukannya, simpan, lalu
    masuk ke library. Pembukaan berikutnya langsung ke library.
  - Kalau server tersimpan tidak bisa dihubungi, tawarkan coba lagi, cari ulang, atau ganti alamat.
- Grid cover per kategori, pencarian di library, detail manga dengan daftar chapter dan tombol
  lanjut baca.
- Tema gelap, ukuran target sentuh dan teks yang nyaman untuk controller dan tangan.
- State kosong, loading, dan error untuk tiap layar.

Terima: dari app dingin sampai melihat daftar chapter tanpa keyboard fisik; server di port
default pada subnet yang sama ditemukan tanpa mengetik URL; input manual tetap berhasil saat
pencarian tidak menemukan apa pun; teks terbaca jelas pada jarak panel default.

### Tahap 3 — Pembaca di jendela (H)

- Pembaca satu halaman dan dua halaman, arah baca kanan-ke-kiri dan kiri-ke-kanan.
- Balik halaman dengan thumbstick, trigger di tepi halaman, dan pinch tangan.
- Preload halaman berikutnya; progress tersimpan ke server.

Terima: satu chapter bisa dibaca habis tanpa jeda muat yang terasa setelah halaman pertama.

### Tahap 4 — Ruang baca imersif (H)

- Tombol "Baca imersif" memindahkan chapter yang sedang dibuka ke scene imersif pada
  halaman yang sama; "Baca di jendela" mengembalikannya.
- Halaman dirender sebagai permukaan beresolusi tinggi (pakai opsi layer yang ditemukan di
  Tahap 0) supaya teks kecil tetap tajam.
- Atur jarak, ukuran, dan kemiringan halaman; pilihan latar gelap atau passthrough.
- Zoom ke area halaman dengan thumbstick atau pinch dua tangan.

Terima: teks furigana terbaca tanpa zoom pada ukuran default; pindah mode tidak mengulang
muat chapter.

### Tahap 5 — Webtoon dan pemolesan (H)

- Mode scroll vertikal untuk webtoon dengan deteksi otomatis yang bisa ditimpa per manga.
- Pengaturan per manga (arah baca, mode halaman) tersimpan lokal.
- Lanjut ke chapter berikutnya, daftar "lanjutkan membaca" di beranda.
- Pemeriksaan performa: frame rate stabil, pemakaian memori saat chapter panjang.

### Tahap 6 — Tampilan bergaya Hotaru dan gerakan halus (H)

- Jendela transparan dengan bentuk membulat, menu di kiri: Library, Updates, Browse, History, Settings.
- Jelajah source, tambah atau hapus manga dari library, periksa chapter baru dari headset.
- Halaman mengikuti seretan dan bergeser saat dibalik, di jendela maupun ruang imersif; gulir, zoom,
  ukuran, dan jarak bergerak halus. Halaman imersif digambar oleh GPU.
- Bahasa source, urutan dan filter per kategori, serta pencarian tersimpan mengikuti setelan web UI di
  server, jadi sama di semua perangkat. Source bisa dijelajahi dengan filter miliknya sendiri.
- Bar di jendela baca sembunyi sendiri; layar imersif mengikuti bentuk halaman. Setelah chapter terakhir ada
  jalan kembali ke manga dan library. Sampul yang belum dimuat tampil sebagai placeholder.
- Yang dipasang ke headset adalah build release, bukan debug.

Terima: pemilik menilai gerakannya tidak lagi kaku di kedua mode.

### Nanti (belum dijadwalkan)

Download offline, sinkronisasi tracker, memindahkan halaman imersif dengan tangan.

## 6. Risiko dan cara meredamnya

| Risiko | Peredam |
|---|---|
| API Spatial SDK berubah atau model salah ingat | Tahap 0 wajib baca dokumentasi dan contoh resmi; bukti selalu berupa build yang lolos |
| Teks halaman buram | Uji ketajaman lebih dulu di Tahap 0/4 dengan satu halaman uji sebelum membangun fitur lain di atasnya |
| Hasil visual tidak bisa dilihat agen | Pemilik mengirim screenshot atau rekaman dari headset; agen menulis langkah uji yang spesifik tiap tahap (H) |
| Skema atau auth Suwayomi berbeda antar versi | Pakai schema hasil introspection dari server sendiri, bukan asumsi |
| Pencarian otomatis tidak menemukan server (port diganti, beda subnet/VLAN, isolasi client di Wi-Fi) | Input URL manual selalu ada di dialog yang sama; pesan kosong menjelaskan kemungkinan penyebabnya |
| Lisensi MPL 2.0 Hotaru | Pola boleh ditiru dengan kode sendiri; file yang disalin harus tetap MPL dan dicatat di `NOTICE.md` |
| Memori habis pada halaman besar | Decode sesuai ukuran tampil, batasi jumlah halaman yang ditahan di memori |

## 7. Hal yang harus diverifikasi di Tahap 0 (belum pasti saat rencana ini ditulis)

- Versi terbaru Spatial SDK (rujukan API yang terlihat: v0.15.0) dan versi minimum Horizon OS.
- Path endpoint GraphQL dan gambar halaman di versi Suwayomi yang dipakai
  (dugaan: `/api/graphql`). Port default 4567 sudah dipastikan dari source Suwayomi-Server.
- `aboutServer` bisa dipanggil tanpa login di versi server yang dipakai (di source terbaru bisa,
  kecuali mode basic auth), dan izin Horizon OS yang diperlukan untuk memindai jaringan lokal.
- Mode auth yang tersedia di server (basic auth, login sederhana, atau login berbasis token).
- Batas resolusi panel dan opsi layer untuk gambar tajam.
- Mekanisme persis yang dipakai Hotaru untuk pindah jendela ke imersif tanpa memulai ulang.

## 8. Pembagian model (saran)

- Tahap 0, Tahap 4, dan debug yang mentok: model terkuat yang tersedia.
- Tahap 1, 2, 3, 5 dan pekerjaan rutin: Sonnet. Naikkan model kalau gagal dua kali pada
  masalah yang sama.
