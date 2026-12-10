<!-- to-plan:conversation-plan:v1 id=0481231b-95dd-4ad2-875d-b422905d57c8 -->

# Sendrift Android feedback, error states, dan dialog

**Planned against:** `dev` at `8f5f3e1204ac5f9f0aead306eb4d7e5bb13aa9d9`  
**Local state:** Ada perubahan dari pekerjaan sebelumnya. Dua file Nearby sudah punya perubahan animasi pilihan dan identitas item yang perlu dibawa saat implementasi. Perubahan desktop, web, dan iOS berada di luar lingkup rencana ini.

## Approved source contract

Perkuat identitas Sendrift pada feedback Android di Nearby, Transfer, dan History. Gunakan snackbar untuk hasil aksi sementara, kartu untuk kondisi yang bertahan, serta dialog untuk keputusan penting. Terapkan pada shell compact dan wide, light/dark, dan reduced motion. Android mengikuti lifecycle sistem saat aplikasi ditutup. Transfer, penyimpanan, dan notifikasi sistem tidak berubah sebagai bagian dari pekerjaan ini. Permintaan saat ini menghasilkan rencana, dengan eksekusi kode pada tahap berikutnya.

## Approach

Implementasikan satu host snackbar di root. Setelah itu, perbaiki kartu Nearby, Transfer, dan History sesuai state masing-masing. Terakhir, samakan gaya dialog yang sudah ada dan lakukan pengujian terintegrasi.

## Guardrails

- Reuse `SendriftTheme`, `SendriftThemeExtras`, `SendriftIcons`, `SendriftCard`, `PillActionButton`, dan perilaku reduced motion yang sudah tersedia.
- Satu kejadian mendapat satu feedback utama. Gunakan ikon dan teks untuk arti status agar pengguna tidak bergantung pada warna. Pertahankan fokus, Back, target sentuh, TalkBack, ukuran font besar, dan keyboard.
- Error transfer bertahan sampai pengguna bertindak atau state berubah. Snackbar tidak menjadi satu-satunya tempat pesan yang perlu ditindaklanjuti.
- Aksi pemulihan hanya memakai kemampuan yang benar-benar tersedia. Pertahankan persetujuan dua arah, timeout, guard sesi, status terminal, foreground service, dan notifikasi sistem.
- Pertahankan perubahan pemilihan peer yang sedang ada. Catat koreksi mekanis dan ulangi check yang terdampak. Hentikan bagian terkait jika perubahan membutuhkan izin Android baru atau kontrak protokol baru.

## Planning decisions

- **Snackbar satu pintu.** Root sudah menampilkan `SendriftToastOverlay` dan memiliki `SendriftToastHost` berbasis Material. Pertahankan satu jalur yang dipakai compact/wide. Gunakan `SnackbarHostState` untuk lifecycle, custom visual memakai token Sendrift, dan satu action opsional bila aksi memiliki hasil yang jelas. Hapus jalur lama setelah semua pemanggil bermigrasi dan pencarian repo membuktikan jalur tersebut tak dipakai.
- **Nada feedback.** Informasi dan sukses singkat untuk aksi yang sudah berhasil. Warning/error singkat untuk kegagalan lokal yang masih bisa diperbaiki di konteks saat ini. Pakai pesan shared `SendriftUiEvent.Message` sebagai informasi selama kontraknya hanya menyediakan teks. Pemilihan tone tidak berdasarkan isi string.
- **Clipboard.** Saat Android menampilkan UI clipboard sistem, pakai feedback tersebut. Pada API 32 ke bawah pertahankan satu konfirmasi lokal setelah penyalinan berhasil. Pesan gagal menyalin tetap lokal. [Panduan clipboard Compose](https://developer.android.com/develop/ui/compose/touch-input/copy-and-paste)
- **Retry.** Discovery error menjalankan aksi discovery yang sudah ada. `TransferState.Error.retryable` saat ini memberi jalan kembali ke kondisi siap. Tombol mengarahkan pengguna untuk memilih ulang perangkat/konten bila perlu, dengan label seperti “Back to nearby” hanya jika memang menavigasi ke sana.
- **Dialog.** Pakai dialog branded untuk pembatalan transfer yang sedang berjalan dan clear history. Penolakan incoming offer, timeout, Back, serta aksi darurat dari notifikasi mengikuti semantik sekarang.

## Implementation context

- `SendriftApp.kt` menyambungkan `store.events` dan callback lokal `onShowMessage`. Host ditampilkan di root setelah shell compact/wide. `SendriftOverlays.kt` memiliki controller toast, overlay, dan `SendriftAlertModal`. `SendriftMotion.kt` memiliki host snackbar Material dan pengendali reduced motion.
- `screens/nearby/NearbyDevicesScreen.kt` memilih kapan menampilkan `EmptyDiscoveryState` di `PeerDeviceCard.kt`. Aksi existing terhubung ke `SendriftAction.StartDiscovery`. Android-specific discovery juga perlu ditelusuri sebelum menautkan Settings.
- `screens/transfer/ActiveTransferScreen.kt` memilih kartu dengan `AnimatedContent`. `TransferStateCards.kt` memiliki `TransferErrorCard`. `ActiveSessionCard.kt` memegang kontrol sesi. `components/TransferConfirmationSheets.kt` dan `MainActivity.kt` memiliki flow approval dan permission notifikasi.
- `screens/history/HistoryScreen.kt` sudah punya UI filter, empty state, copy, dan `SendriftAlertModal` untuk clear all. `SendriftComponents.kt` juga memiliki tombol copy inline. `SendriftPresentationContract.kt` dan `SendriftTransferStore.kt` menjelaskan aksi dan event bersama.

## Implementation slices

**Graf dependensi.** T0 → T1 → T2/T3/T4. T5 menunggu T3, T4. T6 menunggu T1–T5. File root, shell, dan host snackbar dimiliki T1. T3 dan T5 mengedit layar Transfer secara berurutan. T4 dan T5 mengedit History secara berurutan. T2 mempertahankan diff Nearby yang sudah ada. T2–T4 dapat dikerjakan terpisah setelah kontrak pesan dan host stabil.

### Verifikasi perilaku dan wiring Android

**Task ID:** T0  
**Depends on:** none

- Jalankan dari root `./gradlew :androidApp:lintDebug :androidApp:assembleDebug :shared:testAndroidHostTest --no-daemon`. Gunakan emulator/perangkat Android dengan satu peer uji dan dua contoh riwayat lokal. Rekam adanya animasi pemilihan pada Nearby, mode compact/wide, daftar kosong, snackbar lama, dan dialog yang telah ada.
- Trace `PermissionDenied` dari driver ke layar. Jika OS menyediakan pengaturan aplikasi yang dapat mengubah izin terkait, gunakan intent app-details terarah saat pengguna memilih Settings. Jika kondisi berasal dari kebijakan perangkat atau jaringan, tampilkan petunjuk yang sesuai dan aksi retry yang nyata. Jangan menautkan Settings jika layar tujuan tidak relevan atau tidak bisa di-resolve.
- **Selesai.** Daftar sumber feedback, kondisi yang bisa dipicu, serta hasil baseline dan batas perangkat tercatat sebelum perubahan.

### Snackbar Sendrift

**Task ID:** T1  
**Depends on:** T0

- **Files dan symbols.** `SendriftApp.kt`, `SendriftOverlays.kt`, `SendriftMotion.kt`, serta pemanggil `onShowMessage` di shell, History, Transfer, dan aksi salin inline yang menampilkan feedback.
- **Implementasi.** Buat satu host di root dan pakai `SnackbarHostState` pada scope komposisi yang sama. Tambahkan model visual internal Android hanya jika diperlukan untuk tone, durasi, action label, dan dismiss. Kunci aksi pada konteks yang masih valid. Snackbar dengan aksi memakai durasi yang cukup dan tombol dismiss. Reservasi posisi agar host tidak menutup dock, navigation bar, IME, atau kontrol utama. Hindari menampilkan snackbar di balik modal. Jangan menambah snackbar sukses ketika store belum melaporkan sukses.
- **Validasi.** Dari root jalankan `./gradlew :androidApp:lintDebug :androidApp:assembleDebug --no-daemon`. Picu pesan informasi, salin sukses, dan aksi kegagalan lokal yang dapat dipulihkan. Ulangi dengan tiga aksi berurutan, dismiss, perpindahan tab, rotasi, dan modal terbuka. Copot relevansi action lalu pastikan klik yang terlambat tidak menjalankan aksi basi. Cek TalkBack dan copy pada API 32 serta API 33+.
- **Selesai.** Satu host bekerja pada compact/wide, dengan branding konsisten, satu feedback per kejadian, dan aksi hanya dieksekusi sekali.

### Nearby

**Task ID:** T2  
**Depends on:** T1

- **Files.** `NearbyDevicesScreen.kt`, `PeerDeviceCard.kt`, dan handler Android untuk Settings hanya jika T0 membuktikan relevansinya.
- **Implementasi.** Bedakan **Starting discovery**, **Waiting for nearby devices**, **Discovery paused**, **Local network access unavailable**, dan **Could not find devices**. Starting mendapat indikator sementara dengan fallback statis saat reduced motion. Waiting mendapat petunjuk satu jaringan. Paused mempunyai **Resume discovery**. Kegagalan sementara mempunyai **Try again** dan permission state punya **Open settings** jika dapat ditindaklanjuti. Saat peer muncul, kartu hilang dan daftar kembali menggunakan identitas peer stabil.
- **Validasi.** Jalankan command T1, uji discovery mulai/berhenti, jaringan tersedia tanpa peer, satu peer muncul, kegagalan, retry, dan Settings/Back. Pastikan satu tap tidak menghasilkan prompt berulang.
- **Selesai.** Setiap state memberi alasan dan aksi yang sesuai, dengan tampilan yang tetap terbaca dalam dua shell.

### Transfer

**Task ID:** T3  
**Depends on:** T1

- **Files.** `ActiveTransferScreen.kt`, `TransferStateCards.kt`, dan `ActiveSessionCard.kt` bila perlu meneruskan callback cancel.
- **Implementasi.** Beri identitas yang konsisten pada kartu kosong dan gagal. Kartu kosong mengarah ke Nearby. Kartu gagal menampilkan judul, detail yang dapat dibaca, serta **Back to ready** atau **Dismiss** sesuai kontrak saat ini. Pertahankan polling/countdown, pause/resume, dan progres. Hindari snackbar kedua ketika kartu gagal sudah terlihat.
- **Validasi.** Jalankan command T1 dan `./gradlew :shared:testAndroidHostTest --no-daemon` dari root. Verifikasi idle, menunggu persetujuan, transfer berjalan, sukses, gagal retryable dan non-retryable. Uji satu transfer yang dibatalkan dan satu transfer berikutnya yang berhasil. Pastikan UI lama tidak tertinggal setelah berpindah sesi.
- **Selesai.** Kegagalan terlihat dan dapat dipulihkan melalui aksi yang tersedia.

### History

**Task ID:** T4  
**Depends on:** T1

- **Files.** `HistoryScreen.kt`, `HistoryRecordRow.kt`, dan UI salin bersama bila diperlukan.
- **Implementasi.** Riwayat kosong punya aksi kembali ke Nearby jika alurnya tersedia. Hasil pencarian atau filter kosong mendapat **Clear filters** yang mengembalikan seluruh parameter filter yang aktif. Pakai snackbar untuk hasil akhir yang sudah diketahui, termasuk copy sesuai keputusan di atas.
- **Validasi.** Jalankan command T1. Uji riwayat baru, pencarian tanpa hasil, status filter tanpa hasil, clear filters, dan copy. Dengan dua record lokal, konfirmasi bahwa keseluruhan data tetap ada seusai perubahan filter.
- **Selesai.** Empty state berbeda untuk koleksi kosong dan hasil filter kosong, dan copy menggunakan satu feedback.

### Dialog dan keputusan destruktif

**Task ID:** T5  
**Depends on:** T3, T4

- **Files.** `SendriftOverlays.kt`, `HistoryScreen.kt`, `ActiveTransferScreen.kt`, dan `TransferConfirmationSheets.kt` untuk penyelarasan visual bila diperlukan.
- **Implementasi.** Reuse `SendriftAlertModal` dengan gaya visual destructive yang eksplisit pada konfirmasi. Tambahkan konfirmasi cancel untuk sesi aktif di layar Transfer. Simpan ID sesi yang sedang dipertimbangkan, tutup dialog jika sesi berakhir/berganti, dan periksa ulang ID sebelum dispatch `CancelTransfer`. Clear history mempertahankan dialog yang sudah ada dan dispatch setelah konfirmasi. Selaraskan token dialog approval tanpa mengganti pilihan atau timing.
- **Validasi.** Jalankan command T1. Uji dismiss dengan Back serta aksi Keep transferring, Cancel transfer, dan Clear all. Biarkan sesi selesai ketika dialog cancel masih terbuka, lalu verifikasi konfirmasi lama tidak dapat membatalkan sesi baru. Uji keyboard eksternal dan TalkBack pada dialog. Untuk history, verifikasi dismiss menyimpan dua record dan confirm menghapus keduanya.
- **Selesai.** Aksi destruktif dari layar yang dicakup memerlukan keputusan eksplisit dan hanya diterapkan sekali pada target yang benar.

### Audit terintegrasi Android

**Task ID:** T6  
**Depends on:** T1, T2, T3, T4, T5

- Dari root jalankan `./gradlew :androidApp:ktlintCheck :androidApp:lintDebug :androidApp:assembleDebug :androidApp:assembleRelease :shared:testAndroidHostTest --no-daemon`. Gunakan distribusi Android resmi proyek untuk smoke compact/wide, light/dark, animator scale normal/nol, TalkBack, navigasi keyboard, dan font scale 200%.
- Uji snackbar ketika keyboard muncul, rotasi, dan dialog aktif. Uji tawaran masuk saat aplikasi foreground/background dan saat permission notifikasi ditolak. Verifikasi cancel, decline, timeout, perubahan ukuran layar saat transfer, dan history persisten setelah relaunch.
- Audit diff untuk state berlapis, event ganda, dismissal sesi basi, kontrast visual, token hardcoded, dan efek yang berjalan di luar scope UI. Verifikasi dengan `git diff --check`.
- **Selesai.** Catat hasil per perangkat/OS. Tandai skenario yang belum tervalidasi dan sebutkan blocker spesifik.

## Acceptance coverage

| Hasil | Slice | Bukti |
| --- | --- | --- |
| Branding dan aksesibilitas konsisten pada satu snackbar host | T1, T6 | Burst, modal, keyboard, TalkBack dan clipboard |
| Empty, paused, permission dan error discovery punya aksi tepat | T2 | State preview atau runtime dan retry |
| Kartu gagal bertahan serta bisa dipulihkan | T3 | Alur gagal, sesi baru, dan transfer berhasil |
| History kosong dan hasil filter kosong dapat dibedakan | T4 | Dua fixture riwayat dan reset filter |
| Dialog aman terhadap dismiss, konfirmasi ganda, dan sesi basi | T5 | Back, aksi destruktif, dan sesi berganti |
| Penutupan Android dan jalur notifikasi tetap mengikuti lifecycle sistem | T6 | Smoke foreground/background, Back, notifikasi, relaunch |

## Final validation

- Jalankan command Gradle T6 pada kandidat Android terintegrasi. Jalankan `git diff --check` setelah perubahan terakhir. Build dan profil runtime adalah bagian eksekusi, dengan hasil tercatat per perangkat.
- Pemeriksaan saat perencanaan mencocokkan call site, kondisi dan aksi, serta meninjau diff lokal kedua file Nearby. Perubahan itu berada pada penempatan key dan animasi pemilihan peer. Patch status/error harus mempertahankannya.
