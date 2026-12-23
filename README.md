# RiffMB v4.3
Main game Android pakai keyboard dan mouse fisik (butuh Shizuku).

1. Build: unggah ke GitHub, tab Actions > Build APK, unduh artifact (file `RiffMB-v4.3.apk`).
2. Pasang Shizuku, jalankan lewat Debugging nirkabel.
3. Buka RiffMB, ketuk kartu Persiapan sampai semua centang (izin Shizuku, overlay, akses penggunaan).
4. Tambah game, Mulai game. Ketuk tab RiffMB di tepi atas untuk membuka menu.

## Baru di 4.3 (belum dibuild / diuji)
- Mouse dikunci sebelum gerakan pertama; status kunci tampil di diagnosa.
- Kamera: ruang geser hampir selayar, dan menunggu satu frame setelah jari baru diletakkan.
- Kursor di lapisan Aksesibilitas digeser tanpa memindah jendela (lebih mulus).
- Klik tengah mouse memunculkan / menyembunyikan kursor (kalau tidak dipakai tombol lain).
- Perbaikan: label tombol tidak lagi bisa memblokir klik kursor.

## Baru di 4.2 (belum dibuild / diuji)
- Selalu memakai kursor RiffMB; pilihan kursor bawaan HP dibuang.
- Menu Mouse > Tampilkan di atas notifikasi: kursor lewat lapisan Aksesibilitas, tidak tembus pandang.

## Baru di 4.1 (belum dibuild / diuji)
- Kamera diproses langsung di proses Shizuku, dikirim sampai 250 Hz, area geser lebih luas.
- Perbaikan: tombol panah sensitivitas di editor sekarang berpengaruh.
- Perbaikan: ketukan / putaran roda yang cepat tidak lagi menyatu.
- Perbaikan: Hapus membatalkan permintaan tombol.

## Baru di 4.0 (belum dibuild / diuji)
- Gerakan kamera selaras dengan frame layar dan lebih jarang mengulang dari tengah.
- Kursor RiffMB tampil di atas panel.

## Baru di 3.9 (belum dibuild / diuji)
- Gerakan kamera lebih mulus: laporan mouse digabung, ruang geser lebih luas, jeda lepas lebih lama.
- Panel tambah tombol tidak lagi terpotong.

## Baru di 3.8 (belum dibuild / diuji)
- Pembaca input dijalankan lewat proses shell Shizuku, bukan UserService (crash di Android 16 pada sebagian HP).

## Baru di 3.7 (belum dibuild / diuji)
- Tombol Salin log di menu Logo untuk mencari penyebab layanan input gagal tersambung.

## Baru di 3.6 (belum dibuild / diuji)
- Editor bisa membaca tombol keyboard tanpa Shizuku.
- Diagnosa input: perangkat, event, sentuhan, dan galat.

## Baru di 3.5 (belum dibuild / diuji)
- Editor tidak lagi terbuka otomatis saat masuk game.

## Baru di 3.4 (belum dibuild / diuji)
- Deteksi game hanya lewat Akses penggunaan. Shizuku hanya untuk kontrol keyboard/mouse.
- Game ditutup: logo hilang, layanan dimatikan lewat tombol Matikan di notifikasi.

## Baru di 3.3 (belum dibuild / diuji)
- Deteksi keluar game lewat izin Akses penggunaan, tidak bergantung pada Shizuku.
- Logo baru muncul setelah game tampil di layar.
- Sambung ulang Shizuku membuang layanan yang macet; diagnosa menampilkan status server.

## Baru di 3.2 (belum dibuild / diuji)
- Diagnosa lebih lengkap, sambung ulang layanan Shizuku, batas waktu perintah shell.

## Baru di 3.1 (belum dibuild / diuji)
- Baca jendela fokus untuk deteksi game, dan teks diagnosa di menu Logo.

## Baru di 3.0 (belum dibuild / diuji)
- Listener pergantian aplikasi lewat Shizuku, dengan cek berkala sebagai cadangan.

## Baru di 2.9 (belum dibuild / diuji)
- Menu Logo: atur ukuran dan kepekatan.
- Logo lebih cepat hilang saat keluar game.

## Baru di 2.8 (belum dibuild / diuji)
- Tiap pilihan di menu logo punya menu sendiri; profil bisa ditambah dan dihapus (maksimal 3).

## Baru di 2.7 (belum dibuild / diuji)
- Perbaikan logo melayang tidak muncul.
- Pintasan keyboard (F1, F2, F3, Alt) dan halaman Panduan dihapus.

## Baru di 2.6 (belum dibuild / diuji)
- Logo melayang menempel di tepi atas sebagai tab kecil.

## Baru di 2.5 (belum dibuild / diuji)
- Menu + tidak terpotong, tombol mapping dan logo lebih kecil, logo pindah ke kiri.
- Mapping baru aktif saat game di depan; editor terbuka otomatis untuk game baru.

## Baru di 2.4 (belum dibuild / diuji)
- Desain ulang bar elemen terpilih dan panel Setelan.

## Baru di 2.3 (belum dibuild / diuji)
- Persen jalan pelan diatur di Setelan joystik.
- Tampilan baru: warna, sudut membulat, animasi sentuh, menu dan editor.

## Baru di 2.2 (belum dibuild / diuji)
- Tahan Caps Lock untuk jalan pelan (kalau Caps Lock tidak dipakai keymap).
- Perbaikan: sentuhan nyangkut saat klik mouse dilepas di mode kursor.
- Perbaikan: roda mouse mengikuti mode Toggle, Mengetik, dan Buka tas/peta.
- Lebih ringan: ukuran layar dan fungsi injeksi disimpan, cek game tiap 1 detik (sebelumnya 0,4).

## Baru di 2.1
- Pintasan ganti profil 1/2/3 (F3) dengan keterangan "Profil N" di layar.
- Notifikasi RiffMB punya tombol Matikan.
- Bagikan tata letak lewat aplikasi apa pun (selain salin / tempel).
- Beranda: gradasi merah RiffMB, label versi, keadaan kosong dengan logo, ikon tema untuk Android 13+.
- Tombol keyboard baru bisa dipasang: F11, F12, tanda baca, Home/End/PageUp/PageDown, Insert, Delete, Win.
- Aplikasi lebih ringan: pustaka Compose yang tidak dipakai dibuang.

## Perbaikan bug di 2.1
- Proses shell di layanan Shizuku tidak lagi bocor (pemeriksaan game di depan jalan tiap 1,5 detik, versi lama tidak menutup pipa/proses).
- F1/F2/F3 di aplikasi lain tidak lagi memicu RiffMB saat game tidak di depan.
- Ketukan beruntun pada tombol yang sama tidak lagi melepas sentuhan terlalu cepat (mode Ketuk dan Turbo).
- Tombol pintasan tidak bisa dipasang ke tombol keymap (sebelumnya diam-diam tidak berfungsi).
- Menu dan editor tidak membuat layanan crash kalau izin overlay dicabut; editor tidak lagi macet.
- Layar berputar saat kursor nyala: batas kursor ikut diperbarui.
- Layanan tidak menganggur kalau dimulai tanpa game.
- Impor tata letak divalidasi (posisi, ukuran, mode, jenis elemen).
- Jendela kursor dan ikon dibuat agak transparan (alpha 0,8) agar sentuhan di bawahnya tidak diblokir Android 12+.

## Catatan jujur
- Versi 2.1 belum diuji di perangkat dan belum dibuild di lingkungan penyusunnya (tidak ada Android SDK). Build lewat GitHub Actions; kalau ada galat kompilasi, kirim lognya.
- Penangkapan mouse (EVIOCGRAB) memakai fungsi tersembunyi Android; di sebagian ROM tidak berfungsi, mapping tetap jalan tetapi kursor sistem ikut bergerak.
