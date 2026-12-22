# FACEBOOK REELS ASSISTANT

Asisten Android native (Kotlin) untuk membantu interaksi pada Facebook Reels melalui
Accessibility Service. Seluruh tindakan otomatis berada di bawah kendali pengguna
(START / PAUSE / STOP) dan aplikasi tidak pernah melakukan Unlike.

> **Status:** source code lengkap, unit/UI test lulus, APK berhasil dibangun.
> Interaksi terhadap aplikasi Facebook asli belum dapat diuji di lingkungan ini
> karena tidak tersedia perangkat/emulator Android. Lihat
> [Pengujian manual yang diperlukan](#pengujian-manual-yang-diperlukan).

---

## Fitur

| Fitur | Status |
|---|---|
| Auto Scroll dengan interval yang dapat diatur | Diimplementasikan, diuji otomatis (logika UI/state) |
| Auto Like hanya jika belum disukai | Diimplementasikan dengan heuristik node, belum diuji di Facebook asli |
| Deteksi status Like (liked / not liked / unknown) | Diimplementasikan + unit test |
| Tidak pernah Auto Unlike | Dijamin oleh desain `LikeStateResolver` + unit test |
| Template komentar (tambah / edit / hapus / pilih) | Diimplementasikan + UI test |
| Jeda komentar | Diimplementasikan |
| Mode komentar Otomatis / Konfirmasi / Manual | Diimplementasikan |
| Anti komentar duplikat per Reel | Diimplementasikan (fingerprint + riwayat persisten) + unit test |
| Image picker + preview + "Gambar Pertama" | Diimplementasikan + UI test |
| Lampiran gambar pada komentar (best effort) | Diimplementasikan, belum dapat diuji di Facebook asli |
| Kontrol START / PAUSE / STOP | Diimplementasikan + unit test + UI test |
| Counter Reel / Like / Komentar | Diimplementasikan + UI test |
| Accessibility Service khusus Facebook Reels | Dikonfigurasi untuk `com.facebook.katana` (+ package Assistant untuk diagnostik foreground); aktivasi di perangkat belum diuji |
| Deteksi dipicu event + polling | Event window/content/scroll Facebook mempercepat siklus; hanya satu loop otomatis (tanpa proses ganda) + unit test sinyal conflated |
| Diagnostik event aksesibilitas di Log Aktivitas | Diimplementasikan + unit test (ringkasan satu baris, throttling, active window, klasifikasi foreground) |
| Diagnostik alasan deteksi Reels | `ReelsDetector.diagnose()` melaporkan alasan diterima/ditolak; engine menulis perubahan alasan ke log tanpa spam |

---

## Batasan yang diketahui

1. **Lampiran gambar bersifat best effort dan belum terverifikasi.**
   Setelah teks komentar diisi, aplikasi mencoba membuka pemilih gambar Facebook,
   memilih kotak pertama (gambar terbaru) dan menekan tombol konfirmasi. Pemilih
   Facebook tidak menyediakan alamat gambar per kotak, jadi gambar yang dipilih
   pengguna tidak dapat dicocokkan - gunakan "Gambar Pertama" agar sesuai. Bila
   salah satu langkah gagal, komentar **tidak dikirim** (mode Otomatis/Konfirmasi)
   dan alasannya ditulis ke Log Aktivitas.
2. **Heuristik tampilan Facebook dapat berubah.**
   Facebook memakai view id yang diobfuscate. Detektor dibuat *fail-safe*: bila sinyal
   Reels, tombol, atau status Like tidak jelas, aplikasi tidak melakukan tindakan dan
   menulis alasan ke Log Aktivitas.
3. **Belum diuji pada perangkat fisik.**
   `adb` pada lingkungan ini gagal dijalankan (binary tidak kompatibel), tidak ada
   emulator ARM64, sehingga instalasi dan perilaku terhadap aplikasi Facebook asli
   memerlukan pengujian manual.
4. **Hanya Facebook Reels.**
   Otomatisasi hanya berjalan pada package `com.facebook.katana`. Service juga
   menerima event dari package Assistant sendiri agar Log Aktivitas dapat
   membedakan "Facebook foreground" dari "Assistant foreground"; tidak ada
   aplikasi lain yang dipantau.
5. **Tidak melewati mekanisme keamanan Facebook.**
   Tidak ada penyimpanan kredensial, tidak ada koneksi jaringan (aplikasi tidak memiliki
   izin INTERNET).
6. **Bahasa UI: Indonesia.**

---

## Kebutuhan build

- JDK 17
- Gradle 8.9 (wrapper 8.9 disertakan) atau Gradle sistem
- Android SDK Platform 35 (`android.jar`)
- Android Build Tools 35.0.0
- `local.properties` berisi lokasi SDK, contoh:
  ```properties
  sdk.dir=/opt/android-sdk
  ```

Pada lingkungan ARM64, AGP membutuhkan `aapt2` yang kompatibel. Di mesin ini diatur
lewat properti lokal (bukan bagian repository):

```properties
# ~/.gradle/gradle.properties
android.aapt2FromMavenOverride=/opt/android-sdk/build-tools/35.0.0/aapt2
```

## Build

```bash
# Debug APK (installable)
gradle :app:assembleDebug
# atau: ./gradlew :app:assembleDebug

# Release APK (unsigned, perlu signing)
gradle :app:assembleRelease

# Unit test + test UI Robolectric
gradle :app:testDebugUnitTest

# Android Lint
gradle :app:lintDebug
```

Hasil build:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release-unsigned.apk`
- `dist/` hanya berisi satu APK siap pasang: `facebook-reels-assistant.apk`
  (signed debug key), beserta `SHA256SUMS.txt`.

### Signing release

Belum ada konfigurasi signing di repository (jangan commit keystore). Untuk menandatangani:

```bash
keytool -genkeypair -v -keystore release.keystore -alias fbreels \
  -keyalg RSA -keysize 2048 -validity 10000
apksigner sign --ks release.keystore \
  --out dist/app-release-signed.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Debug APK di `dist/` sudah ditandatangani dengan debug key sehingga bisa langsung
di-install untuk pengujian.

## Instalasi

1. Install APK debug:
   ```bash
   adb install -r dist/facebook-reels-assistant.apk
   ```
   atau buka file APK dari perangkat.
2. Buka aplikasi.
3. Aktifkan **Layanan Aksesibilitas**:
   - Tekan "Buka Pengaturan Aksesibilitas", lalu aktifkan **Facebook Reels Assistant**.
   - Status di aplikasi harus berubah menjadi **Aktif**.
4. Buka Facebook, masuk ke Reels, lalu kembali ke aplikasi untuk mengatur fitur dan
   menekan **MULAI** (atau mulai lalu pindah ke Facebook).

## Penggunaan

1. **Auto Scroll** – atur interval (3–60 detik).
2. **Auto Like** – aktifkan bila diinginkan. Aplikasi hanya menekan Like jika node
   menunjukkan Reel *belum* disukai; status yang tidak jelas dilewati.
3. **Comment Assistant**
   - Tambahkan template melalui "Kelola Template".
   - Pilih template dan jeda.
   - Pilih mode:
     - **Otomatis** – komentar dikirim langsung setelah diisi.
     - **Konfirmasi** – notifikasi muncul dengan aksi Kirim / Batal (butuh izin
       notifikasi Android 13+).
     - **Manual** – komentar hanya diisi; pengguna yang mengirim.
   - Satu Reel hanya diproses sekali per sesi/riwayat.
4. **Gambar Komentar** – pilih dari galeri atau "Gambar Pertama" (gambar terbaru,
   biasanya kiri atas pada galeri yang diurutkan terbaru). Preview ditampilkan.
5. **Panel kontrol**
   - **MULAI** – menjalankan; setelah jeda berubah menjadi **LANJUTKAN**.
   - **JEDA** – menghentikan sementara tanpa kehilangan progres.
   - **HENTIKAN** – menghentikan total: loop dibatalkan, jeda dibatalkan, konfirmasi
     komentar tertunda dibatalkan, notifikasi dihapus.

## Izin aplikasi

| Izin | Kegunaan |
|---|---|
| Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`) | Membaca node tampilan Facebook dan melakukan aksi |
| `POST_NOTIFICATIONS` | Notifikasi konfirmasi komentar (opsional) |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VISUAL_USER_SELECTED` / `READ_EXTERNAL_STORAGE` | Hanya untuk fitur "Gambar Pertama" |

Aplikasi **tidak** memiliki izin INTERNET dan tidak menyimpan kredensial Facebook.

## Keamanan & desain kontrol

- Accessibility Service dibatasi ke `com.facebook.katana` dan package Assistant
  sendiri (`android:packageNames`); setiap aksi tetap memverifikasi bahwa root
  node berasal dari package Facebook.
- Setiap aksi memeriksa bahwa root node berasal dari package Facebook.
- Like: `LIKED` → tidak ada aksi; `UNKNOWN` → lewati; tidak pernah menekan tombol yang
  berstatus liked/unlike.
- Komentar: nonaktif secara default, mode default **Konfirmasi**, template wajib dipilih,
  anti-duplikat berbasis fingerprint Reel (Jaccard similarity) dan riwayat persisten.
- START/PAUSE/STOP memakai state machine dengan *generation token*; STOP menaikkan
  generation sehingga seluruh delay dan aksi tertunda berhenti.
- Tidak ada data yang dikirim keluar perangkat.

## Arsitektur

```
app/src/main/java/com/vickydevan/fbreelsassistant/
├── MainActivity.kt                  # panel kontrol, pengaturan, statistik, picker
├── FbReelsApplication.kt            # komposisi repository
├── accessibility/
│   ├── FacebookReelsAccessibilityService.kt
│   ├── AccessibilityEventPolicy.kt  # routing event: Facebook / diagnostik / abaikan
│   ├── AccessibilityDiagnostics.kt  # event log, active window, foreground
│   └── AccessibilityUtils.kt
├── automation/
│   ├── AutomationController.kt      # state machine RUNNING/PAUSED/IDLE + counter
│   ├── ReelsAutomationEngine.kt     # loop aksi, delay, STOP semantics
│   ├── ReelsDetector.kt             # heuristik node Facebook
│   ├── ReelSignature.kt             # fingerprint + riwayat anti-duplikat
│   ├── LikeStateResolver.kt         # liked / not liked / unknown
│   ├── CommentConfirmationGate.kt   # jembatan notifikasi konfirmasi
│   ├── CommentConfirmationReceiver.kt
│   └── AutomationLog.kt
├── data/
│   ├── AppSettings.kt
│   ├── SettingsRepository.kt
│   ├── CommentTemplate.kt
│   ├── TemplateCodec.kt
│   ├── CommentTemplateRepository.kt
│   └── ReelHistoryStore.kt
├── ui/                              # TemplateManagerActivity + adapter
└── util/                            # NotificationHelper, ImageUtils
```

Alur singkat:

1. `AutomationController.start()` → status `RUNNING` (generation baru bila dari IDLE).
2. `ReelsAutomationEngine` (di dalam service) mengamati status dan menjalankan loop.
3. Setiap siklus: deteksi konteks Reels → identifikasi Reel → Like/Komentar (sekali per Reel)
   → scroll sesuai interval.
4. `pause()` → loop menunggu tanpa menghabiskan sisa interval.
5. `stop()` → generation berubah, job dibatalkan, konfirmasi tertunda dijawab "Batal".

## Hasil pengujian

Dijalankan di repository ini:

```text
gradle :app:testDebugUnitTest   → BUILD SUCCESSFUL
gradle :app:assembleDebug       → BUILD SUCCESSFUL
gradle :app:assembleRelease     → BUILD SUCCESSFUL
gradle :app:lintDebug           → BUILD SUCCESSFUL (0 errors, 10 warnings)
```

**115 test lulus** (0 gagal):

- `AccessibilityDiagnosticsTest` (11) – ringkasan event type/package, active window
  tersedia atau null, kegagalan membaca root, klasifikasi foreground, throttling
  event berulang, dan service terputus.
- `AccessibilityEventPolicyTest` (6) – hanya event Facebook (window, content,
  scroll, windows changed) yang diteruskan; event Assistant/aplikasi lain tidak.
- `AccessibilityServiceConfigTest` (1, Robolectric) – event type, flag, daftar
  package, capability, dan notification timeout pada konfigurasi service.
- `AccessibilityUtilsTest` (5) – status service dari Settings dan AccessibilityManager.
- `AutomationControllerTest` (6) – transisi START/PAUSE/STOP, generation, counter.
- `AutomationLogTest` (6) – StateFlow diperbarui, batas 50 baris, clear, dan
  penggabungan pesan identik berurutan.
- `ReelScrollerTest` (11) – scroll node/gesture, verifikasi perubahan Reel, STOP/PAUSE.
- `ReelSignatureTest` (10) – fingerprint, Jaccard, riwayat, codec.
- `ReelsEventSignalTest` (3) – burst event digabung menjadi satu wake-up (tidak ada
  proses ganda), timeout, dan clear.
- `LikeStateResolverTest` (7) – liked/unliked/unknown, label Indonesia/Inggris.
- `ReelsDetectorTest` (13) – deteksi layar Reels dan elemen pendukung.
- `ReelsDetectorDiagnosticsTest` (12) – alasan diterima/ditolak: window kosong,
  package bukan Facebook, Like/Komentar hilang, composer feed, navigasi feed,
  baris aksi horizontal, rail vertikal, sinyal Reels, dan label teks.
- `ReelsDetectorLabelsTest` (5) – label tombol lampiran, konfirmasi picker, kotak
  gambar, pratinjau lampiran, dan penolakan label yang tidak relevan (avatar).
- `TemplateCodecTest` (5) – JSON template, data rusak, duplikat.
- `AppSettingsTest` (5) – validasi interval, default aman, parsing mode.
- `MainActivityTest` (6, Robolectric) – panel kontrol, dialog aksesibilitas, switch,
  statistik, dropdown template, dan rendering Log Aktivitas.
- `TemplateManagerActivityTest` (3, Robolectric) – daftar template, empty state,
  tambah template lewat dialog.

Verifikasi APK:

- `aapt dump badging` – package, versionName 1.0.1, minSdk 26, targetSdk 35.
- `zipalign -c 4` – OK untuk APK debug di `dist/`.
- `apksigner verify` – APK debug di `dist/` tervalidasi (debug key).

Lint tersisa hanya warning non-fungsional: versi dependensi yang lebih baru tersedia,
ukuran layout utama > 80 view, saran compound drawable, dan monochrome launcher icon
pada varian non-v33.

Unit test Robolectric dijalankan pada SDK 34. Runtime native Robolectric untuk SDK 35
tidak tersedia pada lingkungan aarch64 ini, sehingga kompatibilitas `targetSdk 35`
diverifikasi lewat build, Lint, dan konfigurasi XML (bukan klaim pengujian perangkat).

## Pengujian manual yang diperlukan

Belum dapat diuji tanpa perangkat fisik/emulator dengan aplikasi Facebook asli:

1. Aktivasi Accessibility Service sampai status **Aktif**.
2. Auto Scroll pada Reels: tiap interval, lalu ubah interval.
3. JEDA berhenti menggulir; LANJUTKAN melanjutkan; HENTIKAN menghentikan total.
4. HENTIKAN saat notifikasi konfirmasi komentar tampil → tidak ada komentar terkirim.
5. Auto Like pada Reel yang belum disukai → Like muncul, counter bertambah.
6. Auto Like pada Reel yang sudah disukai → tidak ada perubahan (tidak pernah unlike).
7. Reel dengan status Like tidak jelas → log "dilewati", tidak ada aksi.
8. Komentar mode Konfirmasi → Kirim mengirim satu kali, Batal tidak mengirim.
9. Komentar duplikat: kembali ke Reel yang sama → tidak ada komentar kedua.
10. Mode Manual → kolom terisi tetapi tidak terkirim otomatis.
11. Picker gambar: pilih dari galeri, "Gambar Pertama", preview, hapus.
12. Komentar dengan gambar (mode Konfirmasi/Otomatis) → gambar terlampir dan
    terkirim; bila pemilih gambar Facebook tidak dikenali → komentar dibatalkan,
    bukan terkirim tanpa gambar.
13. Tidak ada aksi saat aplikasi lain aktif atau Facebook bukan di layar Reels.
14. Perilaku saat izin notifikasi ditolak → mode konfirmasi aman dilewati.
15. Rotasi layar, layar mati/nyala, dan service dimatikan saat berjalan.

## Catatan pengembangan

- `dist/` berisi APK hasil build yang sudah diverifikasi; file build lain ada di
  `app/build/outputs/`.
- Repository ini hanya menyentuh proyek FACEBOOK-REELS-ASSISTANT; repository
  REELS-ASSISTANT (Instagram) tidak diubah.
- Gunakan aplikasi secara wajar dan sesuai ketentuan Facebook.
