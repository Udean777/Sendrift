# Rencana Redesign Sendrift

Dokumen ini merekam rencana redesign awal. Untuk perilaku UI terkini, lihat [Sendrift Design System](../DESIGN.md#feedback-and-recovery).

## Tujuan dan urutan pengerjaan

Ubah tampilan Sendrift menjadi aplikasi transfer dengan kanvas hangat, aksen brick rose, judul serif, daftar yang mudah dipindai, serta kode verifikasi dan progres yang langsung terlihat. Implementasikan secara berurutan pada **Android → iPhone → Desktop → Web**. Android menjadi acuan visual bagi platform berikutnya. Perbarui `DESIGN.md` di root pada fase Android dan catat penyesuaian lintas platform di sana.

## Spesifikasi lintas platform

| Referensi | Penerapan |
|---|---|
| [Bear](https://raw.githubusercontent.com/Meliwat/awesome-ios-design-md/main/design-md/productivity/bear/DESIGN.md) | Kanvas charcoal, permukaan datar, navigasi tenang, aksen hangat |
| [Apple Notes](https://raw.githubusercontent.com/Meliwat/awesome-ios-design-md/main/design-md/productivity/apple-notes/DESIGN.md) | Nuansa kertas terang, judul menonjol, daftar berseparator |
| [Flighty](https://raw.githubusercontent.com/Meliwat/awesome-ios-design-md/main/design-md/travel/flighty/DESIGN.md) | Hierarki progres, angka tabular, status dengan ikon dan label |
| [Dropbox](https://raw.githubusercontent.com/Meliwat/awesome-ios-design-md/main/design-md/productivity/dropbox/DESIGN.md) | Susunan ikon jenis file, nama, dan metadata |

| Token | Terang | Gelap |
|---|---|---|
| Kanvas | `#FAF5ED` | `#21252B` |
| Navigasi dan modal | `#FFFDF8` | `#282C34` |
| Permukaan inset | `#F0E7DC` | `#2F343D` |
| Pemisah | `#DED2C6` | `#3D434D` |
| Teks utama | `#292421` | `#F2ECE6` |
| Teks sekunder | `#675C54` | `#ADB3BD` |
| Brick rose | `#9C3E48` | `#F09AA3` |
| Teks tombol utama | `#FFFFFF` | `#30161C` |
| Berhasil | `#087D43` | `#34D38B` |
| Peringatan | `#8A4B03` | `#FDE89B` |
| Gagal | `#9E1510` | `#FFD0CD` |

Gunakan brick rose untuk aksi utama, seleksi, fokus, dan progres. Gabungkan warna status dengan ikon dan label. Tampilkan nama OS sebagai metadata netral.

| Peran | Font | Ukuran / tinggi baris | Bobot |
|---|---|---|---|
| Judul layar sempit | Lora | 32/38 | 600 |
| Judul layar lebar | Lora | 36/44 | 600 |
| Judul bagian | Inter | 20/28 | 600 |
| Nama perangkat dan file | Inter | 16/24 | 600 |
| Isi dan kontrol | Inter | 16/24 | 400 untuk isi, 600 untuk kontrol |
| Metadata | Inter | 13/18 | 400 |
| Kecepatan, byte, hitung mundur | JetBrains Mono | 13/18 | 400 |
| Kode verifikasi dan persentase | JetBrains Mono | 36/44 | 600 |

Bundel font dan lisensinya secara lokal. Ikuti penskalaan teks platform dan gunakan angka tabular untuk kode serta telemetri.

- Pakai skala jarak 4, 8, 12, 16, 24, 32. Gunakan inset horizontal 20 di layar sempit dan 32 di layar lebar, radius 8 untuk tombol dan input, serta radius 20 untuk sheet dan dialog.
- Gunakan navigasi bawah berlabel di layar sempit dan rail 200 mulai lebar efektif 840. Gunakan sheet di layar sempit dan dialog terpusat di layar lebar.
- Tampilkan ikon, nama, platform, dan aksi kirim pada baris perangkat. Tampilkan ikon jenis file, nama, ukuran, dan status yang tersedia pada baris file. Kelompokkan riwayat berdasarkan tanggal lokal. Gunakan separator dan beri ruang agar baris bisa bertambah tinggi saat teks diperbesar.
- Tetapkan target sentuh minimum 48dp di Android, 44pt di iOS, dan 44 CSS px di web. Sediakan fokus keyboard yang terlihat. Gunakan transisi 160 ms dan hilangkan animasi visual saat reduced motion aktif.
- Bedakan keadaan belum ada perangkat, penemuan dijeda, dan koneksi gagal. Tampilkan tindakan pemulihan yang tersedia pada platform tersebut.

## Fase 1 — Android dan spesifikasi dasar

Revisi setelah uji visual di ponsel memakai sans sistem Android dan angka tabular. Judul menunjukkan layar aktif, navigasi ponsel memakai tab berlabel dengan garis penanda, dan keadaan kosong tampil langsung pada kanvas. Lihat [spesifikasi Android](../DESIGN.md#feedback-and-recovery).

1. Perbarui `DESIGN.md` dengan token, tipografi, layout, komponen, dan contoh keadaan utama menggunakan istilah Sendrift.
2. Terapkan token Material 3 dan tipografi Android di `SendriftTheme.kt`. Terapkan gaya tombol, input, navigasi, fokus, dan progres melalui tema serta `SendriftComponents.kt`.
3. Ubah layar perangkat terdekat menjadi daftar datar. Satukan identitas perangkat lokal, status penemuan, dan kontrol pindai di bagian atas. Terapkan gaya baru ke pemilih sumber, komposer teks, dan alur Android Sharesheet.
4. Susun konfirmasi keluar dan persetujuan masuk dengan identitas peer, ringkasan konten, kode empat digit, waktu tersisa, lalu aksi. Pastikan aksi dapat dijangkau saat keyboard terbuka atau teks diperbesar.
5. Tampilkan persentase sebagai fokus layar transfer dengan satu bar progres, telemetri, dan daftar file di bawahnya. Terapkan pengelompokan tanggal serta status transfer dan sinkronisasi pada riwayat.
6. Jalankan lint dan build Android. Periksa ponsel sempit dan layar lebar. Ambil tangkapan layar perangkat, verifikasi, progres, dan riwayat dalam tema terang dan gelap sebagai acuan fase berikutnya.

**Syarat selesai.** Uji penemuan perangkat, kirim file dan teks, terima dan tolak, kode kedaluwarsa, batalkan, selesaikan transfer, dan buka riwayat. Pastikan nama panjang tetap tersedia bagi pembaca layar dan aksi utama tetap terlihat.

## Fase 2 — iPhone dan adaptasi iOS

1. Tambahkan token adaptif dan font lokal ke `SendriftTheme.swift`. Gunakan Dynamic Type untuk judul, baris, kontrol, dan angka.
2. Terapkan desain ke `ContentView` dan layar perangkat, transfer, serta riwayat. Gunakan tab di iPhone dan rail ketika lebar efektif mencapai 840.
3. Terapkan tema pada pemilihan konten, komposer teks, pratinjau, dan persetujuan SwiftUI. Periksa safe area, keyboard, rotasi, ukuran teks aksesibilitas, VoiceOver, dan Reduce Motion.
4. Cocokkan hierarki, warna, dan posisi aksi dengan acuan Android.

**Syarat selesai.** Build dengan Xcode penuh dan jalankan di simulator iPhone. Uji pengiriman Android ke iPhone dan sebaliknya, termasuk verifikasi serta entri riwayat. Pemeriksaan awal menemukan bahwa `xcode-select` masih menunjuk ke Command Line Tools. Verifikasi simulator membutuhkan Xcode penuh.

## Fase 3 — Desktop

1. Terapkan token dan font lokal pada `DesktopTheme.kt`, lalu perbarui navigasi serta panel perangkat, transfer, dan riwayat.
2. Pakai rail 200 mulai lebar efektif 840. Pada jendela sempit, gunakan navigasi bawah dan tumpuk metadata. Pada riwayat lebar, sejajarkan ukuran, waktu, dan status dalam kolom.
3. Gunakan dialog terpusat pada jendela lebar dan panel dari bawah pada jendela sempit. Terapkan gaya baru pada drop target dan pemilih file yang tersedia. Kembalikan fokus ke pemicu setelah dialog ditutup.
4. Kompilasi target JVM. Uji ukuran jendela, navigasi keyboard, fokus, drag-and-drop, pemilihan file, dan pertukaran file dengan aplikasi mobile.

**Syarat selesai.** Aksi utama dapat dijangkau melalui keyboard dan daftar serta dialog tetap terbaca saat jendela dipersempit. Uji macOS, Windows, dan Linux sesuai lingkungan yang tersedia. Catat platform yang belum bisa diverifikasi langsung.

## Fase 4 — Web dan pemeriksaan lintas platform

1. Terapkan token, font lokal, dan ukuran teks relatif pada CSS global. Perbarui shell React serta panel perangkat, konfirmasi, transfer, dan riwayat di `/app`.
2. Gunakan navigasi bawah di viewport sempit dan rail mulai 840 CSS px. Terapkan tema terang dan gelap, `:focus-visible`, dan `prefers-reduced-motion`. Periksa urutan fokus dalam modal dan pengembaliannya setelah modal ditutup.
3. Terapkan palette, tipografi, dan gaya kontrol ke halaman utama, unduhan, cara kerja, dan privasi. Pertahankan struktur konten, rute, dan metadata SEO sesuai cakupan redesign.
4. Jalankan typecheck, tes, build, dan pemeriksaan SEO. Uji viewport mobile dan desktop, keyboard, zoom 200%, serta transfer web dengan platform native pada alur yang tersedia.
5. Bandingkan keempat platform untuk warna, hierarki, status, dan perilaku saat ruang menyempit. Periksa kontras AA teks dan kontrol, fokus, pembesaran teks, serta nama file yang panjang. Perbarui `DESIGN.md` dengan perilaku akhir yang sudah diverifikasi.

**Syarat selesai.** Pemeriksaan yang tersedia lulus dan alur cari perangkat, pilih konten, verifikasi, pantau progres, serta buka riwayat sesuai kemampuan masing-masing platform. Catat perangkat, browser, atau OS yang belum diuji.

## Batas pekerjaan

Cakupan implementasi meliputi presentasi dan interaksi yang sudah tersedia, termasuk layar utama, navigasi, modal, dan keadaan kosong, gagal, serta selesai. Model transfer, protokol, discovery, penyimpanan riwayat, dan integrasi berbagi berada di luar cakupan perubahan. Catat alasan penyesuaian visual khusus platform di `DESIGN.md`.
