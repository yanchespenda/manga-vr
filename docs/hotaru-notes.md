# Catatan Hotaru

Dibaca dari commit `9c77a34` (12 Des 2026). Hotaru adalah client Jellyfin (video), lisensi MPL 2.0.
Pola di bawah ditiru dengan kode sendiri. Belum ada file Hotaru yang disalin.
File Gradle wrapper (`gradlew`, `gradle-wrapper.jar`) diambil dari folder Hotaru, tapi itu file
milik Gradle (Apache 2.0); checksum jar-nya cocok dengan rilis resmi 9.9.3.

## Gradle

- Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.3, Compose 1.13.1, Spatial SDK 0.15.0, JDK 21.
- `compileSdk` 37.2 (diminta Compose 1.13.1), `minSdk` dan `targetSdk` 34 (Horizon OS = Android 14).
- Hanya ABI `arm64-v8a`, karena Spatial SDK tidak menyediakan yang lain.
- Plugin Gradle Spatial SDK tidak dipakai. Plugin itu hanya untuk scene dari Spatial Editor.

## Dua activity

| | Jendela | Imersif |
|---|---|---|
| Kelas | `PanelActivity : ComponentActivity` | `ImmersiveActivity : AppSystemActivity` |
| Kategori intent | `com.oculus.intent.category.2D` + `LAUNCHER` | `com.oculus.intent.category.VR` |
| Isi | Compose biasa | Scene + panel Compose + permukaan video |

## Pindah mode tanpa memulai ulang

State tidak dikirim lewat intent. Semua yang harus bertahan (pemutar, posisi, pengaturan) hidup di
objek tingkat `Application`, dan kedua activity hanya menampilkannya.

1. Jendela ke imersif: state `isImmersive` berubah, jendela memanggil `startActivity(ImmersiveActivity)`
   dengan `FLAG_ACTIVITY_NEW_TASK`, lalu `finishAndRemoveTask()`.
2. Imersif ke jendela: buka Home dengan extra `extra_launch_in_home_pending_intent` berisi
   `PendingIntent` ke `PanelActivity`, lalu `finish()`. Entity layar dihancurkan sebelum itu.

Untuk kita: chapter, halaman aktif, dan cache gambar disimpan di objek tingkat `Application`, jadi
pindah mode tidak memuat ulang chapter.

## Scene imersif

- Fitur: `VRFeature`, `ComposeFeature`. Locomotion dimatikan.
- Panel kontrol: `ComposeViewPanelRegistration` + `DpPerMeterDisplayOptions`.
- Layar utama: `VideoSurfacePanelRegistration`, yang memberi `Surface` mentah beresolusi piksel persis.
- Penempatan ditunda sampai pose kepala terlacak (pose awal selalu identitas).
- Gelap/redup/passthrough: passthrough tetap menyala, kecerahannya diatur lewat LUT.
- Pegang dan ubah ukuran: `IsdkGrabbable`, `IsdkPanelResize`, `IsdkPanelGrabHandle`.
- Jangkauan pointer ISDK default 5 m; perlu dinaikkan kalau layar lebih jauh.
- Tombol back: `onBackInvokedDispatcher`, karena activity VR tidak punya `OnBackPressedDispatcher`.

## Koneksi server

- Ada pencarian otomatis, lewat broadcast UDP milik Jellyfin. Suwayomi tidak punya padanannya.
- Alamat manual dicoba dalam beberapa bentuk sekaligus; yang pertama menjawab dipakai.
- HTTP tanpa enkripsi diizinkan lewat `network_security_config.xml`.
