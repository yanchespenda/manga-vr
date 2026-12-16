# Catatan Suwayomi

Dicek 16 Des 2026 ke server yang dipakai, dilengkapi dari source Suwayomi-Server (`4081b05`).

## Server yang dipakai

- Versi **v2.4.2373** (Stable).
- Mode auth: **tanpa login**. Query yang butuh login tetap dijawab tanpa kredensial.
- Schema hasil introspection: `infra/src/main/graphql/schema.graphqls`. Ambil ulang setelah server
  di-update.
- Library berisi sekitar 1.700 manga, jadi daftar manga harus diambil per halaman (`first`, `offset`).

## Endpoint

| Hal | Temuan | Dicek di server |
|---|---|---|
| Port default | 4567, bind `0.0.0.0` | Ya |
| GraphQL | `POST /api/graphql`, introspection aktif | Ya |
| Cek server | Query `aboutServer { name version }`, nama `Suwayomi-Server` | Ya |
| Thumbnail | `thumbnailUrl` berupa path relatif, `/api/v1/manga/{id}/thumbnail` | Ya |
| Gambar halaman | `GET /api/v1/manga/{mangaId}/chapter/{sourceOrder}/page/{index}`, index mulai 0 | Ya, setelah `fetchChapterPages` |
| Daftar halaman | Mutasi `fetchChapterPages(input: { chapterId })`, hasilnya `pages` (path relatif) | Ya, 1 chapter |
| Simpan progress | Mutasi `updateChapter` dengan `isRead` dan `lastPageRead` | Belum |
| Pengumuman di jaringan | Tidak ditemukan mDNS maupun broadcast | Source saja |

## Yang perlu ditangani client

- **Panggil `fetchChapterPages` sebelum meminta gambar.** Endpoint gambar membaca daftar halaman dari
  database server dan menjawab 404 kalau daftar itu belum ada. Pakai URL dari `pages`, jangan
  menyusun URL sendiri.
- Ke-14 chapter yang ditandai terunduh di server ini (semuanya dari satu manga) menjawab 404 untuk
  halaman pertamanya. Dugaan dari source: file unduhannya tidak terbaca dan daftar halamannya kosong.
  `fetchChapterPages` tidak dicoba pada chapter ini, karena bisa menghapus tanda unduhannya.
- Pada chapter biasa, `fetchChapterPages` mengembalikan 33 halaman dan empat gambar pertamanya
  terambil dalam 40–60 ms per gambar (WebP, 150–230 KB). Chapter itu pernah dibaca, jadi gambarnya
  mungkin dari cache server. Chapter baru bisa lebih lambat. Status baca tidak berubah.
- **Jangan percaya `Content-Type`.** Satu thumbnail berisi halaman HTML padahal ditandai `image/jpg`.
  Gambar yang gagal di-decode harus tampil sebagai cover kosong.
- **Ukuran cover tidak menentu**: dari 6 contoh, 53 KB sampai 4,7 MB. Decode sesuai ukuran tampil.
- Thumbnail pertama butuh sekitar 5 detik, jadi grid harus bisa tampil sebelum cover selesai dimuat.

- **Kategori bawaan (id 0) tidak bisa difilter dengan `categoryId: 0`**, hasilnya kosong. Pakai
  `categoryId: { isNull: true }`.
- **Login yang kurang dilaporkan dengan HTTP 200**, sebagai error GraphQL berakhiran `Unauthorized`.
- Server memberi `Cache-Control: max-age=86400` pada gambar, jadi cache disk memakai aturan itu.

Server bisa dipasang di bawah subpath, jadi alamat dasar tidak selalu berakhir di port.

## Mode auth (dari source)

| Mode | Cara kerja |
|---|---|
| `NONE` (default) | Tanpa login |
| `BASIC_AUTH` (deprecated) | Header Basic di setiap request, termasuk `aboutServer` |
| `SIMPLE_LOGIN` | Cookie sesi dari halaman login |
| `UI_LOGIN` | Mutasi `login` dan `refreshToken`, lalu header `Authorization: Bearer` |

App mendukung `NONE` dan `BASIC_AUTH`. Dua mode lain dikenali dan ditolak dengan pesan yang jelas
(`ConnectResult.UnsupportedLogin`).
