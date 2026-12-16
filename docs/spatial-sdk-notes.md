# Catatan Spatial SDK

Dicek 16 Des 2026. Sumber: dokumentasi resmi, Meta-Spatial-SDK-Samples (`a969b72`), dan isi AAR 0.15.0.

## Versi

- SDK terbaru: **0.15.0** (Maven Central, 3 Nov 2026).
- Hybrid app butuh Horizon OS **v69** ke atas.
- Manifest: dokumentasi terbaru memakai `metavr:uses-metavr-sdk`; contoh resmi dan Hotaru masih
  `horizonos:uses-horizonos-sdk`. Kita pakai yang kedua karena sudah terbukti dipakai.

## Resolusi panel

- Eye buffer Quest 3: 2064 x 2208 px per mata, FOV 110° x 96° (sekitar 23 px per derajat vertikal).
- Meta menyarankan panel tidak melebihi 2064 x 2208 px. Di atas itu bisa terpotong atau muncul
  piksel hitam. Pengecualiannya permukaan langsung (`VideoSurfacePanelRegistration`).
- Opsi: `DpPerMeterDisplayOptions` untuk UI, `PixelDisplayOptions` untuk gambar.
- Perkiraan: halaman setinggi 1 m pada jarak 1,1 m menempati sekitar 49°, jadi hanya sekitar
  1.100–1.250 px yang benar-benar terlihat. Scan 2.000 px tidak otomatis lebih tajam; pengecilannya
  harus bagus, atau halamannya dibuat lebih besar/dekat.

## Layer untuk halaman tajam (usulan Tahap 4)

- Panel harus dirender sebagai compositor layer (default), bukan mesh. Mesh membuat teks buram.
- `VideoSurfacePanelRegistration` memberi `Surface` yang bisa digambari halaman manga langsung,
  dengan `PixelDisplayOptions` sesuai ukuran halaman.
- `MediaPanelRenderOptions(layerFilters = ...)` menerima nilai `LayerFilters`:
  `NORMAL_SUPER_SAMPLING`, `QUALITY_SUPER_SAMPLING`, `NORMAL_SHARPENING`, `QUALITY_SHARPENING`,
  `AUTO_FILTER`, `DEFAULT_QUALITY`, `HIGHEST_QUALITY`.
- Permukaan ini tidak menerima input Android. Klik ditangani lewat `addInputListener` di panel.
- Belum diuji: menggambar gambar diam ke permukaan ini, dan filter mana yang paling tajam.

Pilihan Tahap 4 (16 Desember 2026): tekstur seukuran piksel asli halaman, tanpa filter, karena paling
sederhana. Pemilik menilai semua pilihan mirip, tetapi log hanya mencatat pilihan tanpa filter yang pernah
tampil. Kalau furigana kurang tajam, coba `layerFilters` di `ReadingRoom.pagePanel`.

Mengukur ketajaman di headset: Meta menyediakan log resolusi tiap layer, termasuk resolusi yang
disarankan.

1. `adb shell setprop debug.oculus.sysPropDebug 1`
2. Matikan lalu nyalakan layar headset dengan dua kali tekan tombol power.
3. `adb shell setprop debug.oculus.layerProperties 1`
4. Buka app, lalu `adb logcat -s CompositorVR`.

## Pindah jendela dan imersif

- Jendela ke imersif: `startActivity` lalu `finishAndRemoveTask()`.
- Imersif ke jendela: intent Home dengan `extra_launch_in_home_pending_intent`.
- Masalah yang diketahui: `finish()` pada activity imersif yang masih punya panel bisa crash atau
  membuat jendela tidak muncul. Hancurkan entity panel dulu dan pakai jalur Home. Contoh resmi dan
  Hotaru tetap memanggil `finish()` setelah intent Home dikirim.

## Input

- Dengan Interaction SDK aktif, pakai pointer event-nya, bukan `onInput` mentah.
- Thumbstick dan tombol: komponen `Controller` (`buttonState`, `changedButtons`, `ButtonBits`).
- Pinch telunjuk terbaca sebagai `ButtonX` (kiri) dan `ButtonA` (kanan).
- Microgesture ibu jari (geser kiri/kanan, ketuk) tersedia lewat `MicrogesturesSystem`. Kandidat
  bagus untuk balik halaman dengan tangan.
- Masalah yang diketahui: daftar yang bisa digulir kadang tidak merespons sentuhan langsung; pointer
  jarak jauh tetap jalan.

## Performa

Build debug jauh lebih lambat daripada release. Ukur frame rate hanya di build release, dan pasang
build itu untuk pemakaian sehari-hari (`./gradlew :app:quest:assembleRelease`, ditandatangani kunci debug
sehingga bisa saling menimpa dengan build debug).

Halaman imersif digambar dengan `Surface.lockHardwareCanvas()`. `lockCanvas()` menggambar dengan CPU dan
terlalu lambat untuk animasi. Bitmap di canvas hardware paling besar 100 MB (`PageBitmaps` membatasi 96 MB).

## Komponen UI

`com.meta.spatial:meta-spatial-sdk-uiset` adalah set UI resmi Meta, versinya mengikuti SDK. Yang dipakai:
tombol, ikon, font Inter, dan efek sorot. Pasang `MaterialTheme` di luar `SpatialTheme`.

## Sumber

- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/spatial-sdk-2dpanel-resolution/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/spatial-sdk-2dpanel-layers/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/spatial-sdk-media-playback/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/hybrid-apps-overview/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/spatial-sdk-inputs-controllers/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/spatial-sdk-known-issues/
- https://developers.meta.com/vr/documentation/android-apps/spatial-sdk/os-compositor-layers/
- https://github.com/meta-quest/Meta-Spatial-SDK-Samples/tree/main/HybridSample
