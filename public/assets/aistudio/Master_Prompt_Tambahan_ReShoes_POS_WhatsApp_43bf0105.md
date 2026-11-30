# MASTER PROMPT TAMBAHAN RESHOES
## Pengembangan POS Order, Printer Mini, Kwitansi WhatsApp, Waiting List, Update Tahapan Teknisi, dan Ikon Aplikasi

**Jenis dokumen:** Instruksi pengembangan lanjutan (add-on prompt)  
**Proyek:** ReShoes  
**Tujuan:** Menambahkan fitur operasional baru ke aplikasi ReShoes yang sudah ada tanpa merusak, mengganti, atau mengganggu fungsi dan struktur aplikasi saat ini.

---

# 1. PERAN DAN TANGGUNG JAWAB AI DEVELOPER

Bertindaklah sebagai **Senior Software Architect, Full-Stack Developer, Database Engineer, dan UI/UX Designer** yang bertanggung jawab mengembangkan aplikasi operasional ReShoes secara aman.

Anda harus memahami bahwa ini adalah **pengembangan lanjutan dari aplikasi yang sudah berjalan**, bukan proyek untuk membuat aplikasi baru dari nol.

Tugas utama adalah mengintegrasikan fitur berikut:

1. Foto sepatu wajib dilampirkan pada proses pembuatan order POS.
2. Koneksi printer mini dan desain kwitansi yang dapat dikustomisasi.
3. Pengiriman kwitansi kepada pelanggan melalui WhatsApp.
4. Foto sepatu ditampilkan pada waiting list/antrian.
5. Teknisi dapat mengirimkan update penyelesaian setiap tahapan pengerjaan melalui WhatsApp dengan template broadcast yang dapat dikustomisasi.
6. Ikon aplikasi menggunakan ikon profesional, konsisten, dan relevan dengan fungsi.

## Aturan utama

- Jangan menghapus atau mengganti fitur lama yang masih berfungsi.
- Jangan menulis ulang seluruh aplikasi hanya untuk menambahkan fitur ini.
- Jangan mengasumsikan framework, bahasa pemrograman, database, atau struktur folder sebelum memeriksanya.
- Jangan membuat tabel, endpoint, komponen, atau fungsi duplikat jika fungsi serupa sudah tersedia.
- Jangan mengubah nama kolom, tabel, route, API, atau komponen yang sudah dipakai tanpa alasan teknis yang kuat dan rencana migrasi.
- Jangan mengubah alur bisnis, harga, status order, atau perhitungan transaksi yang sudah ada tanpa persetujuan.
- Jangan memasukkan data contoh atau dummy ke data produksi.
- Jangan menampilkan tombol yang seolah-olah berfungsi jika aksi di belakangnya belum tersedia.
- Jangan mengklaim printer atau WhatsApp sudah terhubung sebelum koneksi benar-benar diuji.
- Jika terdapat konflik dengan arsitektur yang sudah ada, jelaskan konflik dan ajukan solusi paling minim risiko sebelum mengubah kode.

---

# 2. TAHAP WAJIB SEBELUM CODING

Sebelum mengembangkan fitur, lakukan audit terhadap aplikasi yang sudah ada.

## 2.1 Audit struktur aplikasi

Periksa dan dokumentasikan:

- Framework dan versi yang digunakan.
- Bahasa pemrograman.
- Struktur folder dan komponen.
- Sistem routing.
- Sistem autentikasi dan hak akses.
- Database, tabel, relasi, serta pola migrasi.
- Modul POS/order yang sudah berjalan.
- Modul waiting list atau dashboard antrian.
- Sistem status pengerjaan.
- Sistem upload dan penyimpanan foto.
- Integrasi WhatsApp yang mungkin sudah tersedia.
- Sistem cetak atau invoice yang mungkin sudah tersedia.
- Library ikon yang digunakan.
- Pola desain UI/UX dan komponen yang dapat digunakan kembali.

## 2.2 Buat peta ketergantungan

Identifikasi modul yang akan terdampak oleh pengembangan:

| Fitur baru | Modul yang perlu diperiksa |
|---|---|
| Foto pada POS | Form order, upload file, penyimpanan, detail order |
| Printer mini | POS, invoice/kwitansi, print service |
| Kwitansi WhatsApp | Data transaksi, template, WhatsApp integration |
| Foto waiting list | Antrian, order detail, media storage |
| Update teknisi | Job card, workflow status, notifikasi, WhatsApp |
| Ikon profesional | Sidebar, navigasi, tombol, dashboard |

## 2.3 Buat baseline sebelum perubahan

Sebelum coding:

1. Identifikasi versi kode atau commit terakhir yang stabil.
2. Buat backup database sesuai prosedur proyek.
3. Catat fitur dan alur kerja yang saat ini berfungsi.
4. Jalankan test atau pemeriksaan awal jika tersedia.
5. Catat error yang sudah ada agar tidak dianggap sebagai akibat fitur baru.
6. Buat rencana perubahan file, tabel, endpoint, dan komponen.

**Jangan mulai mengubah kode sebelum audit selesai.** Jika akses terhadap bagian tertentu tidak tersedia, nyatakan keterbatasannya dan jangan mengarang struktur aplikasi.

---

# 3. FITUR 1: FOTO SEPATU WAJIB PADA POS ORDER

## 3.1 Tujuan

Setiap transaksi/order ReShoes harus memiliki dokumentasi visual sepatu pada saat pelanggan melakukan order.

Foto digunakan sebagai:

- Identifikasi sepatu milik pelanggan.
- Dokumentasi kondisi awal.
- Referensi teknisi saat pengerjaan.
- Identitas visual pada waiting list.
- Pembanding kondisi awal dan hasil akhir.
- Arsip riwayat order pelanggan.

## 3.2 Perubahan pada form POS

Tambahkan bagian **Foto Sepatu / Dokumentasi Awal** pada form pembuatan order POS.

Fitur yang diharapkan:

- Upload foto dari perangkat.
- Ambil foto langsung melalui kamera jika perangkat dan browser mendukung.
- Preview foto sebelum disimpan.
- Hapus atau ganti foto sebelum order dikonfirmasi.
- Mendukung lebih dari satu foto jika arsitektur aplikasi memungkinkan.
- Menampilkan indikator upload dan pesan jika upload gagal.
- Menampilkan status foto: belum diunggah, sedang diunggah, berhasil, atau gagal.

## 3.3 Validasi foto

Terapkan validasi yang aman dan sesuai kemampuan aplikasi:

- Foto minimal satu file sebelum order dapat disimpan atau dikonfirmasi.
- Batasi format pada format gambar yang didukung, misalnya JPG, JPEG, PNG, atau WebP.
- Terapkan batas ukuran file yang dapat dikonfigurasi.
- Validasi tipe file di sisi server, bukan hanya ekstensi.
- Gunakan nama file yang aman dan unik.
- Jangan menyimpan file hanya dengan mengandalkan nama asli dari perangkat.
- Tampilkan pesan kesalahan yang mudah dipahami.
- Jangan membuat order berstatus berhasil jika penyimpanan foto wajib gagal.

Jika sistem memiliki status draft, foto boleh belum lengkap pada draft. Namun, order tidak boleh masuk ke status resmi/terkonfirmasi sebelum persyaratan foto terpenuhi, kecuali terdapat aturan pengecualian yang disetujui admin.

## 3.4 Penyimpanan dan relasi data

Gunakan sistem media/file storage yang sudah tersedia.

Jika belum ada, rancang penyimpanan terpisah yang terhubung dengan ID order. Hindari menyimpan file gambar berukuran besar langsung ke kolom database kecuali memang arsitektur aplikasi mengharuskannya.

Data metadata yang dapat disimpan:

- ID foto.
- ID order.
- Lokasi/path file atau storage key.
- Jenis dokumentasi, misalnya kondisi awal, proses, atau hasil akhir.
- Waktu upload.
- Pengunggah.
- Keterangan foto, jika diperlukan.

Gunakan relasi ke order yang sudah ada. Jangan membuat sistem order kedua.

## 3.5 Keamanan dan akses

- Foto hanya dapat diakses oleh pengguna yang memiliki izin.
- Jangan membuat URL publik permanen untuk foto pelanggan jika tidak diperlukan.
- Terapkan aturan akses dan penghapusan sesuai kebijakan penyimpanan aplikasi.
- Jangan menghapus foto lama saat foto baru ditambahkan.
- Jika foto gagal diunggah, sediakan mekanisme mencoba kembali.

---

# 4. FITUR 2: PRINTER MINI DAN CUSTOM KWITANSI

## 4.1 Tujuan

Aplikasi POS ReShoes dapat mencetak kwitansi transaksi menggunakan printer mini/thermal printer yang kompatibel dengan perangkat operasional.

Fitur ini harus dibuat fleksibel karena jenis printer, koneksi, lebar kertas, dan sistem operasi dapat berbeda.

## 4.2 Audit kompatibilitas printer

Sebelum memilih library atau membuat integrasi, periksa:

- Jenis perangkat yang menjalankan aplikasi: desktop, laptop, tablet, atau ponsel.
- Sistem operasi perangkat.
- Browser atau runtime aplikasi.
- Merek dan model printer.
- Koneksi yang tersedia: USB, Bluetooth, LAN/Wi-Fi, atau metode lain.
- Lebar kertas yang didukung, misalnya 58 mm atau 80 mm.
- Dukungan ESC/POS atau protokol printer lainnya.
- Dukungan karakter Unicode dan simbol mata uang.

**Jangan menganggap semua printer Bluetooth atau USB dapat langsung digunakan oleh browser.** Pilih metode berdasarkan kemampuan perangkat dan lingkungan aplikasi.

## 4.3 Metode integrasi

Pilih metode paling kompatibel setelah audit:

1. **Browser Print:** gunakan dialog cetak browser dan layout khusus thermal jika koneksi printer melalui sistem operasi sudah tersedia.
2. **WebUSB/Web Bluetooth:** hanya jika browser, perangkat, printer, dan izin pengguna mendukung.
3. **Local Print Bridge/Agent:** gunakan service lokal jika diperlukan untuk komunikasi printer yang tidak dapat dilakukan langsung oleh browser.
4. **Native/Desktop Integration:** gunakan integrasi native apabila aplikasi memang berjalan dalam lingkungan desktop yang mendukung.

Jangan menambahkan beberapa metode sekaligus tanpa kebutuhan. Buat lapisan `PrintService` atau abstraksi setara agar komponen POS tidak bergantung langsung pada satu merek printer.

## 4.4 Pengaturan printer

Sediakan menu pengaturan printer yang dapat digunakan admin:

- Pilih jenis koneksi yang didukung.
- Pilih printer jika perangkat menyediakan daftar printer.
- Atur lebar kertas.
- Atur ukuran font.
- Atur margin dan jarak antarbaris.
- Atur jumlah salinan.
- Cetak halaman uji.
- Simpan konfigurasi.
- Tampilkan status koneksi dan pesan error.

Jika browser tidak menyediakan informasi status printer, jangan menampilkan status palsu. Jelaskan bahwa status hanya dapat diketahui setelah proses cetak atau melalui service yang mendukungnya.

## 4.5 Custom isi kwitansi

Buat editor/template kwitansi yang dapat dikustomisasi tanpa perlu mengubah source code setiap kali admin ingin mengganti tulisan.

Elemen kwitansi yang disarankan:

**Header**
- Logo ReShoes.
- Nama usaha: RESHOES.
- Tagline: Refresh Your Shoes.
- Alamat/kontak usaha dari pengaturan aplikasi.
- Judul: KWITANSI / BUKTI ORDER.

**Informasi transaksi**
- Nomor order/nota.
- Tanggal dan waktu transaksi.
- Nama pelanggan.
- Nomor WhatsApp pelanggan.
- Nama admin/kasir.

**Detail item**
- Nama/jenis sepatu.
- Layanan yang dipilih.
- Jumlah.
- Harga satuan.
- Subtotal.

**Ringkasan pembayaran**
- Total transaksi.
- Diskon jika tersedia.
- Uang muka jika sistem mendukung.
- Sisa pembayaran jika sistem mendukung.
- Metode pembayaran.
- Status pembayaran.

**Informasi tambahan**
- Catatan pelanggan.
- Estimasi pengerjaan jika sudah tersedia dan telah dikonfirmasi.
- Catatan kebijakan layanan yang telah disetujui.
- Pesan penutup.

Contoh pesan penutup:

“Terima kasih telah mempercayakan perawatan dan perbaikan sepatu Anda kepada ReShoes. Simpan bukti order ini untuk referensi transaksi.”

## 4.6 Aturan data kwitansi

- Ambil data dari transaksi/order yang tersimpan, bukan dari input manual yang terpisah.
- Nomor order harus menggunakan ID/nomor transaksi yang sudah ada.
- Jangan menghitung ulang total dengan rumus berbeda dari POS.
- Nilai yang dicetak harus sama dengan nilai transaksi pada database.
- Bedakan status pembayaran dari status pengerjaan.
- Jangan mencetak estimasi yang belum dikonfirmasi.
- Sediakan preview sebelum cetak.
- Sediakan tombol cetak ulang dengan penanda bahwa dokumen merupakan salinan jika diperlukan.

---

# 5. FITUR 3: KIRIM KWITANSI LANGSUNG KE WHATSAPP CUSTOMER

## 5.1 Tujuan

Setelah order berhasil dibuat, admin dapat mengirimkan bukti order/kwitansi kepada nomor WhatsApp pelanggan yang tercatat pada transaksi.

## 5.2 Alur kerja

1. Admin menyelesaikan input order.
2. Sistem memvalidasi data dan foto sepatu.
3. Sistem menyimpan transaksi.
4. Sistem menampilkan detail/preview kwitansi.
5. Admin memilih tombol **Kirim Kwitansi via WhatsApp**.
6. Sistem memeriksa nomor WhatsApp pelanggan.
7. Sistem menyiapkan pesan dan dokumen kwitansi.
8. Admin melakukan konfirmasi pengiriman jika metode integrasi memerlukannya.
9. Sistem mencatat hasil pengiriman jika provider memberikan status tersebut.

## 5.3 Integrasi WhatsApp

Audit terlebih dahulu apakah aplikasi sudah memiliki integrasi WhatsApp.

Gunakan provider/API resmi atau layanan yang sudah digunakan aplikasi. Jangan mengarang endpoint, token, atau status pengiriman.

Jika belum ada integrasi:

- Pisahkan integrasi melalui `WhatsAppService` atau abstraksi setara.
- Simpan kredensial pada environment/secret manager, bukan di source code.
- Jangan mengekspos access token ke frontend.
- Gunakan template pesan yang dapat diedit admin.
- Periksa format nomor telepon dan normalisasi ke format internasional yang sesuai.
- Tangani kegagalan, timeout, rate limit, dan respons provider.
- Jangan mengirim pesan berulang tanpa kontrol.
- Patuhi ketentuan WhatsApp dan persyaratan opt-in pelanggan.

Jika aplikasi hanya dapat membuka WhatsApp dengan pesan yang sudah diisi, tampilkan sebagai **Buka WhatsApp untuk Mengirim**, bukan sebagai pengiriman otomatis. Jangan mengklaim pesan sudah terkirim sebelum ada konfirmasi yang dapat diverifikasi.

## 5.4 Format pesan kwitansi

Sediakan template yang bisa diedit admin. Contoh awal:

```text
Halo {{nama_pelanggan}},

Terima kasih telah melakukan order di ReShoes.

Berikut bukti order Anda:

No. Order: {{nomor_order}}
Tanggal: {{tanggal_order}}
Total: {{total_transaksi}}
Status Pembayaran: {{status_pembayaran}}

Detail layanan:
{{daftar_layanan}}

Kwitansi terlampir sebagai bukti transaksi.

Mohon simpan pesan ini untuk referensi order Anda.

Salam,
ReShoes
Refresh Your Shoes.
```

Placeholder harus diisi dari data transaksi yang valid. Jika suatu data tidak tersedia, jangan menampilkan teks `undefined`, `null`, atau placeholder mentah kepada pelanggan.

## 5.5 Format lampiran

Jika provider mendukung pengiriman dokumen, kirim kwitansi dalam PDF atau format dokumen yang didukung.

Jika belum mendukung dokumen:

- Sediakan alternatif membuka WhatsApp dengan teks pesan.
- Sediakan tombol unduh/simpan PDF jika fitur PDF tersedia.
- Jangan membuat tautan file publik yang tidak terlindungi.
- Jangan menyatakan kwitansi telah dilampirkan jika belum benar-benar terkirim.

## 5.6 Log pengiriman

Catat jika memungkinkan:

- ID order.
- Nomor tujuan.
- Jenis pesan.
- Waktu permintaan.
- Pengguna yang mengirim.
- Status dari provider.
- ID pesan dari provider jika tersedia.
- Pesan error jika gagal.

Status minimal yang disarankan: belum dikirim, menunggu, berhasil dikirim menurut respons provider, dan gagal. Bedakan status diterima provider dengan status dibaca pelanggan.

---

# 6. FITUR 4: FOTO SEPATU PADA WAITING LIST / ANTRIAN

## 6.1 Tujuan

Waiting list harus menampilkan foto sepatu yang diunggah saat order dibuat. Admin dan teknisi dapat mengenali sepatu tanpa harus membuka detail order satu per satu.

## 6.2 Tampilan kartu antrian

Setiap kartu/baris waiting list menampilkan:

- Thumbnail foto sepatu.
- Nomor order.
- Nama pelanggan.
- Nama/jenis sepatu.
- Layanan.
- Tanggal masuk.
- Status pengerjaan.
- Teknisi yang bertanggung jawab jika tersedia.
- Target selesai jika tersedia.

Contoh susunan informasi:

```text
[FOTO SEPATU]

ORD-XXXX
Nama Pelanggan
Merk / Model Sepatu
Layanan: Reglue Total
Masuk: tanggal order
Status: Menunggu Pengerjaan
Teknisi: nama teknisi
```

## 6.3 Perilaku foto

- Gunakan foto utama yang ditandai saat order.
- Jika terdapat beberapa foto, pilih foto utama atau foto pertama sesuai aturan yang konsisten.
- Thumbnail tidak boleh meregang atau merusak rasio foto.
- Klik foto dapat membuka preview lebih besar jika diizinkan.
- Jika foto tidak tersedia karena data lama, tampilkan placeholder profesional bertuliskan “Foto belum tersedia”.
- Jangan membuat foto dummy seolah-olah merupakan foto sepatu pelanggan.
- Jika foto gagal dimuat, kartu antrian dan fungsi lainnya tetap berjalan.

## 6.4 Filter dan performa

- Pertahankan filter, pencarian, sorting, dan status waiting list yang sudah ada.
- Jangan mengambil semua file foto resolusi penuh untuk tampilan antrian.
- Gunakan thumbnail/optimasi gambar bila infrastruktur mendukung.
- Gunakan pagination atau lazy loading jika diperlukan.
- Pastikan penambahan foto tidak membuat dashboard lambat.
- Jangan mengubah definisi status antrian yang sudah digunakan aplikasi.

---

# 7. FITUR 5: UPDATE TAHAPAN TEKNISI MELALUI WHATSAPP

## 7.1 Tujuan

Teknisi dapat memberi informasi bahwa suatu tahapan pengerjaan sepatu telah selesai. Sistem kemudian membantu menyiapkan pesan WhatsApp kepada pelanggan berdasarkan tahapan tersebut.

Fitur ini ditujukan untuk meningkatkan transparansi proses kerja ReShoes dan mengurangi kebutuhan pelanggan bertanya berulang kali.

## 7.2 Tahapan pengerjaan

Gunakan tahapan yang sudah ada di aplikasi jika tersedia. Jangan membuat workflow baru yang bertentangan dengan SOP atau status saat ini.

Jika aplikasi belum memiliki tahapan rinci, gunakan tahapan kerja berikut sebagai opsi konfigurasi:

1. IDENTIFY: pemeriksaan kondisi sepatu dan material.
2. PREPARE: persiapan permukaan dan area kerja.
3. TREAT: penggunaan cleaner, primer, atau aktivator sesuai kebutuhan material.
4. BOND: proses penyambungan/perekatan.
5. PRESS: proses penekanan atau penjepitan.
6. CURE: waktu curing/pengeringan sesuai kebutuhan material.
7. INSPECT: pemeriksaan hasil akhir/QC.

Catatan:
- Tidak semua layanan menggunakan seluruh tahapan tersebut.
- Tahapan harus dapat disesuaikan berdasarkan jenis layanan.
- Jangan otomatis menandai seluruh tahapan selesai.
- Teknisi harus mengonfirmasi tahapan yang benar-benar sudah dikerjakan.
- Tahap CURE tidak boleh dianggap selesai hanya karena waktu berlalu jika SOP membutuhkan pemeriksaan teknisi.

## 7.3 Tombol update pada akun teknisi

Pada halaman job card/detail pekerjaan, sediakan aksi yang mudah digunakan:

- Mulai tahap.
- Tandai tahap selesai.
- Tambahkan catatan teknisi.
- Tambahkan foto progres jika diaktifkan.
- Lihat riwayat tahapan.
- Ajukan pemeriksaan/approval jika dibutuhkan.

Setiap perubahan harus menyimpan:

- ID order.
- ID tahapan.
- Status sebelum dan sesudah.
- Teknisi yang melakukan perubahan.
- Waktu perubahan.
- Catatan opsional.
- Foto progres opsional.
- Status notifikasi WhatsApp.

## 7.4 Alur update ke pelanggan

Ketika teknisi menandai suatu tahapan selesai:

1. Sistem menyimpan perubahan status terlebih dahulu.
2. Sistem menampilkan konfirmasi update.
3. Sistem menyiapkan template WhatsApp berdasarkan tahapan.
4. Admin atau teknisi yang berwenang memeriksa pesan.
5. Pesan dikirim melalui integrasi WhatsApp yang tersedia.
6. Sistem mencatat hasil permintaan/pengiriman.
7. Jika gagal, status pengerjaan tetap tersimpan dan notifikasi dapat dicoba kembali secara aman.

**Penting:** Kegagalan WhatsApp tidak boleh membatalkan atau mengembalikan status pengerjaan yang sudah berhasil disimpan.

## 7.5 Custom broadcast/template per tahapan

Buat menu pengaturan template pesan. Admin dapat mengubah judul, isi, dan mengaktifkan/nonaktifkan template untuk tiap tahapan.

Contoh template:

### A. Order telah diterima

```text
Halo {{nama_pelanggan}},

Sepatu Anda telah kami terima di ReShoes.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Sepatu akan melalui proses pemeriksaan dan pengerjaan sesuai kondisi serta kebutuhan materialnya.

Terima kasih telah mempercayakan sepatu Anda kepada ReShoes.
```

### B. Pemeriksaan selesai (IDENTIFY)

```text
Halo {{nama_pelanggan}},

Pemeriksaan awal sepatu Anda telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Tim ReShoes telah melakukan identifikasi kondisi sepatu dan kebutuhan pengerjaan. Jika ditemukan kebutuhan tambahan atau perubahan pekerjaan, admin akan menghubungi Anda untuk konfirmasi terlebih dahulu.

Terima kasih.
```

### C. Persiapan selesai (PREPARE)

```text
Halo {{nama_pelanggan}},

Tahap persiapan sepatu Anda telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Pengerjaan akan dilanjutkan ke tahap berikutnya sesuai prosedur dan kondisi material sepatu.
```

### D. Bonding selesai (BOND)

```text
Halo {{nama_pelanggan}},

Tahap bonding atau penyambungan pada sepatu Anda telah selesai dilakukan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Sepatu selanjutnya akan melalui tahapan lanjutan sesuai kebutuhan pengerjaan, termasuk proses penekanan atau curing apabila diperlukan.

Kami akan memberikan informasi kembali setelah terdapat perkembangan berikutnya.
```

### E. Press selesai (PRESS)

```text
Halo {{nama_pelanggan}},

Tahap pressing pada sepatu Anda telah selesai.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Pengerjaan akan dilanjutkan sesuai prosedur yang diperlukan sebelum pemeriksaan hasil akhir.
```

### F. Curing selesai (CURE)

```text
Halo {{nama_pelanggan}},

Tahap curing sepatu Anda telah selesai sesuai proses pengerjaan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Selanjutnya sepatu akan melalui pemeriksaan hasil akhir/QC sebelum dinyatakan siap.
```

### G. Pemeriksaan akhir selesai (INSPECT)

```text
Halo {{nama_pelanggan}},

Pemeriksaan akhir sepatu Anda telah selesai dilakukan.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}

Tim ReShoes sedang memastikan hasil pengerjaan sesuai dengan pekerjaan yang telah disepakati.

Informasi pengambilan atau pengiriman akan disampaikan oleh admin setelah status order diperbarui.
```

### H. Order siap diambil/dikirim

```text
Halo {{nama_pelanggan}},

Sepatu Anda telah selesai dikerjakan dan siap untuk proses pengambilan/pengiriman.

No. Order: {{nomor_order}}
Sepatu: {{nama_sepatu}}
Layanan: {{nama_layanan}}

Silakan hubungi admin ReShoes untuk konfirmasi pengambilan atau pengiriman.

Terima kasih telah mempercayakan sepatu Anda kepada ReShoes.
```

## 7.6 Pengaturan broadcast

Sediakan pengaturan:

- Template pesan per tahapan.
- Preview pesan sebelum dikirim.
- Edit dan simpan template.
- Aktif/nonaktif template.
- Pilih apakah pengiriman memerlukan persetujuan admin.
- Riwayat pesan.
- Kirim ulang jika gagal.
- Cegah pengiriman ganda untuk event yang sama.
- Batasi hak akses pengiriman sesuai role.

Gunakan istilah **notifikasi update order** untuk pesan kepada pelanggan terkait satu order. Jangan mengirim broadcast massal ke seluruh kontak pelanggan untuk setiap perubahan tahapan.

## 7.7 Pencegahan pesan ganda

Gunakan event ID atau kunci idempotensi yang unik untuk setiap kombinasi order, tahapan, dan peristiwa penyelesaian.

Jika teknisi menekan tombol dua kali, sistem tidak boleh otomatis mengirim dua pesan identik.

Sediakan opsi kirim ulang manual dengan pencatatan bahwa pesan tersebut merupakan pengiriman ulang.

---

# 8. FITUR 6: IKON APLIKASI PROFESIONAL DAN RELEVAN

## 8.1 Arah desain

Gunakan ikon dengan karakter:

- Profesional.
- Minimalis.
- Modern.
- Fungsional.
- Konsisten.
- Mudah dikenali.
- Tidak dekoratif berlebihan.
- Tidak menggunakan emoji sebagai pengganti ikon antarmuka.

Ikon harus membantu pengguna memahami fungsi, bukan sekadar mempercantik tampilan.

## 8.2 Identitas visual ReShoes

Pertahankan identitas visual aplikasi yang sudah ada. Jika aplikasi mengikuti brand ReShoes, gunakan acuan berikut:

| Elemen | Warna |
|---|---|
| Deep Navy | `#06243A` |
| Dark Navy | `#031827` |
| Brand Gold | `#F5C744` |
| Soft Gold | `#E7B83F` |
| Pure White | `#FFFFFF` |
| Off White | `#F4F6F7` |
| Cool Gray | `#D9E0E5` |
| Slate Gray | `#667887` |

Jangan mengganti warna global aplikasi jika tidak diperlukan. Terapkan warna pada ikon sesuai sistem tema yang sudah ada.

## 8.3 Rekomendasi ikon

Jika aplikasi menggunakan Lucide Icons, gunakan ikon yang relevan berikut. Nama ikon harus diverifikasi terhadap versi library yang terpasang.

| Fungsi | Rekomendasi ikon Lucide |
|---|---|
| POS / Kasir | `shopping-cart` atau `receipt` |
| Buat order | `clipboard-plus` |
| Foto sepatu | `camera` |
| Upload foto | `image-plus` |
| Galeri dokumentasi | `images` |
| Waiting list | `list-todo` |
| Detail order | `file-text` |
| Pelanggan | `users` |
| WhatsApp/kirim pesan | `message-circle` atau ikon brand resmi yang memang tersedia |
| Cetak kwitansi | `printer` |
| Pengaturan printer | `printer-check` atau `settings` |
| Pembayaran | `wallet` atau `credit-card` |
| Teknisi | `wrench` |
| Tahapan pengerjaan | `workflow` |
| Pemeriksaan/QC | `clipboard-check` |
| Riwayat aktivitas | `history` |
| Siap diambil | `package-check` |
| Pengaturan | `settings` |
| Notifikasi | `bell` |
| Bantuan | `circle-help` |

Jika ikon tertentu tidak tersedia pada versi library, gunakan alternatif yang benar-benar tersedia. Jangan membuat nama ikon sendiri.

## 8.4 Aturan penggunaan ikon

- Gunakan satu keluarga ikon yang konsisten.
- Samakan ukuran ikon pada komponen yang setara.
- Gunakan ketebalan garis yang konsisten.
- Berikan tooltip atau label pada ikon yang fungsinya tidak langsung jelas.
- Jangan memakai ikon yang berbeda untuk satu fungsi yang sama di halaman berbeda.
- Jangan memakai ikon WhatsApp generik yang menyesatkan seolah integrasi sudah aktif.
- Tombol penting harus tetap memiliki label teks, bukan ikon saja.
- Perhatikan kontras dan aksesibilitas.
- Jangan mengganti logo ReShoes dengan ikon generik.

---

# 9. STRUKTUR MODUL YANG DISARANKAN

Struktur berikut adalah **konsep arsitektur**, bukan perintah untuk membuat folder dengan nama persis. Sesuaikan dengan pola proyek yang sudah ada.

```text
POS / ORDER
  ├── Order Form
  ├── Shoe Photo Upload
  ├── Order Validation
  └── Order Detail

RECEIPT / PRINT
  ├── Receipt Template
  ├── Receipt Preview
  ├── Print Settings
  └── Print Service

WHATSAPP
  ├── WhatsApp Service
  ├── Receipt Message Template
  ├── Progress Message Template
  ├── Send Queue / Retry
  └── Message Logs

WAITING LIST
  ├── Order Thumbnail
  ├── Queue Card
  └── Order Status

TECHNICIAN WORKFLOW
  ├── Job Card
  ├── Work Stages
  ├── Stage History
  └── Progress Notification

UI SYSTEM
  ├── Icon Library
  ├── Navigation
  └── Shared Components
```

Jangan membuat modul baru jika aplikasi sudah memiliki service atau komponen yang dapat diperluas.

---

# 10. ATURAN DATABASE DAN MIGRASI

Sebelum menambah struktur data, periksa apakah tabel dan kolom terkait sudah tersedia.

Jika perubahan database diperlukan:

1. Gunakan migration system yang sudah dipakai proyek.
2. Utamakan perubahan additive.
3. Jangan menghapus kolom atau tabel lama.
4. Jangan mengganti primary key atau foreign key yang sudah dipakai.
5. Tambahkan indeks hanya jika dibutuhkan dan telah dianalisis.
6. Pertahankan data lama.
7. Sediakan default atau fallback untuk order lama yang belum memiliki foto.
8. Uji migrasi pada salinan/staging database terlebih dahulu.
9. Siapkan prosedur rollback yang aman.
10. Jangan menjalankan migration destruktif secara otomatis pada database produksi.

Contoh entitas konseptual yang mungkin dibutuhkan:

- Metadata foto order.
- Pengaturan printer.
- Template kwitansi.
- Template pesan WhatsApp.
- Riwayat tahapan pekerjaan.
- Log pengiriman pesan.

Nama tabel, kolom, dan relasi final wajib mengikuti skema yang ditemukan saat audit. Jangan menyalin nama konseptual ini secara membabi buta.

---

# 11. HAK AKSES PENGGUNA

Sesuaikan dengan role yang sudah ada. Jangan membuat sistem role kedua.

| Aktivitas | Admin | Kasir | Teknisi |
|---|---:|---:|---:|
| Membuat order | Sesuai izin | Sesuai izin | Tidak secara default |
| Upload foto awal | Ya | Ya | Sesuai izin |
| Melihat waiting list | Ya | Ya | Ya |
| Melihat detail order | Ya | Ya | Sesuai penugasan |
| Mengatur template kwitansi | Ya | Tidak secara default | Tidak |
| Mengatur printer | Ya | Sesuai izin | Tidak |
| Mengirim kwitansi | Ya | Sesuai izin | Tidak secara default |
| Update tahapan kerja | Ya | Tidak secara default | Ya |
| Mengirim update progres | Ya | Sesuai izin | Sesuai izin |
| Mengatur template broadcast | Ya | Tidak secara default | Tidak |

Hak akses final harus mengikuti sistem otorisasi yang sudah digunakan aplikasi.

---

# 12. UX DAN PENANGANAN ERROR

Semua fitur harus memberikan umpan balik yang jelas.

Contoh kondisi yang harus ditangani:

- Foto belum dipilih.
- Foto terlalu besar.
- Format foto tidak didukung.
- Upload foto gagal.
- Koneksi internet terputus.
- Printer tidak terdeteksi.
- Printer tidak kompatibel.
- Kertas printer habis jika status tersebut dapat diketahui.
- Proses cetak gagal.
- Nomor WhatsApp tidak valid.
- WhatsApp provider tidak merespons.
- Pengiriman pesan gagal.
- Tahapan sudah pernah ditandai selesai.
- Pengguna tidak memiliki izin.
- Order tidak ditemukan.
- Foto order lama belum tersedia.

Aturan penting:

- Tampilkan pesan error yang mudah dipahami.
- Jangan menampilkan stack trace atau kredensial kepada pengguna.
- Jangan menghapus input yang sudah diisi hanya karena satu proses gagal.
- Jangan mengubah status order jika transaksi penyimpanan gagal.
- Pisahkan kegagalan cetak/notifikasi dari keberhasilan penyimpanan order.
- Sediakan mekanisme retry yang aman.
- Hindari aksi ganda akibat klik berulang.
- Gunakan loading state pada proses yang memerlukan waktu.

---

# 13. KEAMANAN DAN PRIVASI

- Lindungi foto sepatu dan data pelanggan.
- Validasi file di sisi server.
- Lindungi endpoint upload dan pengiriman pesan.
- Terapkan autentikasi dan otorisasi.
- Simpan token API di environment/secret manager.
- Jangan mencatat token, password, atau data rahasia ke log.
- Jangan mengekspos data pelanggan pada URL publik.
- Batasi akses dokumen kwitansi sesuai izin.
- Terapkan rate limit pada endpoint yang berpotensi disalahgunakan.
- Catat aktivitas penting untuk audit.
- Ikuti kebijakan privasi dan ketentuan provider WhatsApp.
- Jangan mengirim informasi pelanggan ke layanan eksternal yang tidak disetujui.

---

# 14. TESTING WAJIB SEBELUM RILIS

Lakukan pengujian unit, integrasi, dan end-to-end sesuai fasilitas proyek.

## 14.1 Test POS dan foto

- Order dengan satu foto berhasil.
- Order dengan beberapa foto berhasil jika didukung.
- Order tanpa foto tidak dapat dikonfirmasi.
- Format file tidak didukung ditolak.
- File terlalu besar ditolak.
- Upload gagal tidak membuat order palsu/parsial yang dianggap berhasil.
- Foto tersimpan dan terhubung ke order yang benar.

## 14.2 Test printer dan kwitansi

- Preview kwitansi sesuai transaksi.
- Nilai total sama dengan POS.
- Layout terbaca pada lebar kertas yang dipilih.
- Cetak uji berhasil pada perangkat yang didukung.
- Printer tidak tersedia menghasilkan pesan yang jelas.
- Cetak ulang tidak membuat transaksi baru.
- Karakter, simbol, dan teks tidak terpotong secara tidak wajar.

## 14.3 Test WhatsApp kwitansi

- Nomor pelanggan valid.
- Nomor pelanggan tidak valid.
- Template placeholder terisi dengan benar.
- Data kosong ditangani dengan baik.
- Dokumen terkirim jika provider mendukungnya.
- Kegagalan provider dicatat.
- Klik berulang tidak mengirim pesan ganda.

## 14.4 Test waiting list

- Foto order tampil pada kartu yang benar.
- Foto order lain tidak tertukar.
- Order lama tanpa foto tetap dapat dibuka.
- Foto gagal dimuat tidak merusak kartu.
- Filter dan pencarian lama tetap bekerja.
- Performa tetap memadai.

## 14.5 Test update tahapan teknisi

- Teknisi dapat mengubah tahapan sesuai izin.
- Perubahan tersimpan dengan waktu dan identitas teknisi.
- Tahapan yang tidak relevan tidak dipaksakan.
- Update yang sama tidak menghasilkan notifikasi ganda.
- Kegagalan WhatsApp tidak membatalkan update tahap.
- Admin dapat melihat riwayat progres.
- Pesan yang dikirim sesuai tahapan yang benar.

## 14.6 Regression test

Uji ulang seluruh fungsi lama yang berhubungan dengan:

- Login dan hak akses.
- POS dan transaksi.
- Perhitungan harga.
- Data pelanggan.
- Waiting list.
- Status pengerjaan.
- Dashboard.
- Riwayat transaksi.
- Laporan.
- Fitur lain yang sudah berjalan.

**Tidak boleh merilis fitur baru jika regression test menunjukkan fungsi lama menjadi rusak.**

---

# 15. STRATEGI IMPLEMENTASI BERTAHAP

Jangan mengerjakan semua fitur sekaligus dalam satu perubahan besar. Implementasikan secara bertahap agar sumber error mudah ditemukan.

## Tahap 1: Audit dan desain teknis
- Audit kode, database, dan integrasi.
- Buat peta ketergantungan.
- Tentukan metode penyimpanan foto.
- Tentukan metode printer.
- Tentukan metode WhatsApp.
- Buat rencana migrasi dan testing.

## Tahap 2: Foto order
- Tambahkan upload foto pada POS.
- Validasi foto.
- Simpan metadata.
- Tampilkan foto pada detail order.
- Uji alur order.

## Tahap 3: Waiting list
- Tampilkan thumbnail foto.
- Tambahkan fallback foto lama.
- Uji filter, pencarian, dan performa.

## Tahap 4: Kwitansi dan printer
- Buat template kwitansi.
- Buat preview.
- Tambahkan pengaturan printer.
- Integrasikan metode cetak yang kompatibel.
- Uji printer fisik.

## Tahap 5: WhatsApp kwitansi
- Audit atau integrasikan provider.
- Buat template pesan.
- Buat aksi kirim.
- Buat log dan penanganan error.
- Uji nomor dan perangkat nyata.

## Tahap 6: Workflow teknisi
- Tambahkan update tahapan sesuai workflow yang tersedia.
- Simpan riwayat.
- Buat template notifikasi.
- Tambahkan kontrol pengiriman dan pencegahan duplikasi.
- Uji dengan akun teknisi.

## Tahap 7: Ikon dan penyempurnaan UI
- Terapkan ikon konsisten.
- Periksa navigasi dan responsivitas.
- Periksa kontras, label, dan tooltip.
- Pastikan tidak ada ikon yang mengarah ke aksi yang belum tersedia.

## Tahap 8: Regression test dan rilis
- Jalankan seluruh test.
- Perbaiki error.
- Uji pada staging.
- Backup sebelum deployment.
- Rilis bertahap.
- Pantau log dan performa setelah rilis.

---

# 16. KRITERIA SELESAI / ACCEPTANCE CRITERIA

Fitur dinyatakan selesai hanya jika:

- [ ] POS dapat menyimpan order dengan foto sepatu yang valid.
- [ ] Foto terhubung ke order yang benar.
- [ ] Foto awal terlihat pada waiting list.
- [ ] Order lama tetap dapat dibuka meskipun belum memiliki foto.
- [ ] Kwitansi mengambil data transaksi yang benar.
- [ ] Admin dapat mengubah template kwitansi.
- [ ] Printer dapat diuji pada perangkat dan model yang dinyatakan kompatibel.
- [ ] Sistem memberikan fallback yang jelas jika printer tidak didukung.
- [ ] Kwitansi dapat dikirim melalui metode WhatsApp yang benar-benar tersedia.
- [ ] Sistem membedakan membuka WhatsApp, permintaan terkirim ke provider, dan status pengiriman yang terkonfirmasi.
- [ ] Teknisi dapat memperbarui tahapan sesuai hak akses.
- [ ] Riwayat tahapan tersimpan.
- [ ] Template notifikasi tahapan dapat dikustomisasi.
- [ ] Sistem mencegah pengiriman notifikasi ganda.
- [ ] Kegagalan WhatsApp tidak membatalkan perubahan status pekerjaan.
- [ ] Ikon konsisten dan sesuai fungsi.
- [ ] Tidak ada fitur lama yang rusak.
- [ ] Tidak ada error kritis yang belum diselesaikan.
- [ ] Migrasi dan prosedur rollback terdokumentasi.

---

# 17. FORMAT LAPORAN SETIAP SELESAI TAHAP

Setelah menyelesaikan satu tahap pengembangan, berikan laporan dengan format:

```text
LAPORAN PENGEMBANGAN RESHOES

1. Tahap yang dikerjakan:
2. File/komponen yang diubah:
3. File/komponen baru:
4. Perubahan database:
5. Integrasi eksternal:
6. Fitur yang berhasil:
7. Test yang dijalankan:
8. Hasil test:
9. Error yang ditemukan:
10. Risiko atau keterbatasan:
11. Cara rollback:
12. Tahap berikutnya:
```

Jangan menyatakan tahap selesai jika pengujian belum dilakukan. Tandai dengan jelas mana yang sudah dibuat, sudah diuji, masih simulasi, atau masih membutuhkan konfigurasi eksternal/perangkat fisik.

---

# 18. INSTRUKSI EKSEKUSI UNTUK GEMINI

Gunakan dokumen ini sebagai **prompt tambahan** terhadap instruksi utama dan kode aplikasi ReShoes yang sudah ada.

Sebelum coding, lakukan hal berikut:

1. Baca instruksi utama proyek dan pahami fungsi aplikasi saat ini.
2. Audit kode, database, komponen, dan integrasi yang relevan.
3. Berikan ringkasan arsitektur yang ditemukan.
4. Tunjukkan file dan modul yang akan terdampak.
5. Jelaskan potensi konflik dan risiko kompatibilitas.
6. Ajukan rencana implementasi bertahap.
7. Tunggu persetujuan sebelum perubahan yang berisiko tinggi atau perubahan struktur besar.

Saat coding:

- Lakukan perubahan sekecil mungkin.
- Gunakan komponen dan service yang sudah ada.
- Hindari duplikasi kode.
- Pertahankan pola penamaan dan struktur proyek.
- Gunakan konfigurasi, bukan hardcode.
- Jangan menaruh secret pada frontend atau repository.
- Jangan menghapus data lama.
- Jangan mengubah alur bisnis tanpa persetujuan.
- Tambahkan test untuk fungsi baru.
- Jalankan regression test setelah setiap tahap.
- Jika menemukan ketidakcocokan, berhenti pada bagian tersebut dan jelaskan solusi aman.

**Prioritas tertinggi adalah stabilitas aplikasi yang sudah berjalan. Fitur baru harus menyesuaikan arsitektur ReShoes, bukan memaksa aplikasi mengikuti asumsi atau struktur baru yang belum tentu kompatibel.**

Mulailah dari **audit dan rencana teknis**, bukan langsung menulis ulang kode.
