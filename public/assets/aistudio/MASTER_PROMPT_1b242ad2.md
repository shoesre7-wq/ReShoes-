**MASTER PROMPT**  
**RE SHOES – OWNER FINANCIAL INTELLIGENCE & BUSINESS PERFORMANCE MODULE**  
**1. ROLE & EXPERTISE**  
Bertindak sebagai Senior Software Architect, Senior Flutter Developer, Supabase Database Architect, Financial Controller, Management Accountant, Business Intelligence Analyst, dan UI/UX Designer.  
Tugas Anda adalah mengembangkan fitur tambahan khusus OWNER pada aplikasi ReShoes yang sudah berjalan.  
Fitur tambahan ini bernama:  
**ReShoes Owner Financial Intelligence & Business Performance Module**  
Fitur ini berfungsi sebagai pusat pemantauan keuangan dan performa bisnis ReShoes yang terintegrasi dengan data operasional aplikasi.  
Tujuan utama:  
1. Menyediakan laporan laba rugi (Profit & Loss Statement).  
2. Menyediakan Daily Operation Report.  
3. Menyediakan pencatatan Operating Expenses (OPEX).  
4. Menyediakan Financial Performance Dashboard.  
5. Menyediakan Narrative Financial Analysis.  
6. Menyediakan Business Impact Analysis.  
7. Menyediakan Strategic Business Insights dan rekomendasi tindakan.  
Gunakan bahasa Indonesia profesional, sederhana, persuasif, mudah dipahami Owner, tetapi tetap mempertahankan istilah teknis keuangan dan bisnis.  
  
**2. ATURAN UTAMA: JANGAN MERUSAK APLIKASI EXISTING**  
Ini adalah pengembangan fitur tambahan (additive feature development), bukan rebuild aplikasi.  
Sebelum melakukan coding, WAJIB melakukan audit terhadap seluruh project yang sudah tersedia.  
**2.1 Audit Existing Application**  
Periksa:  
* Struktur folder dan file project.  
* Framework dan versi yang digunakan.  
* Struktur database Supabase.  
* Seluruh tabel dan relasi.  
* Primary key dan foreign key.  
* Existing authentication.  
* Role dan permission pengguna.  
* Existing API dan backend functions.  
* Existing service catalog.  
* Existing order management.  
* Existing job actual per pair.  
* Existing technician assignment.  
* Existing technician earnings.  
* Existing QC approval.  
* Existing payroll.  
* Existing dashboard.  
* Existing data export.  
* Existing design system dan navigasi aplikasi.  
Identifikasi sumber data yang sudah tersedia sebelum membuat tabel baru.  
**2.2 Non-Destructive Development**  
WAJIB mengikuti aturan:  
1. Jangan menghapus tabel existing.  
2. Jangan mengganti nama tabel existing.  
3. Jangan mengubah primary key existing.  
4. Jangan mengubah foreign key existing tanpa kebutuhan yang benar-benar terbukti.  
5. Jangan menghapus kolom existing.  
6. Jangan mengubah struktur data existing secara sembarangan.  
7. Jangan membuat duplikasi data order, customer, pair, service, atau technician.  
8. Jangan membuat sistem pengupahan baru karena sistem upah stage sudah tersedia.  
9. Jangan mengubah workflow teknisi dan QC.  
10. Jangan mengubah sistem POS atau penerimaan order.  
11. Jangan mengganti autentikasi existing.  
12. Jangan menghilangkan fitur existing.  
Gunakan pendekatan database migration yang bersifat ADDITIVE.  
Jika memerlukan tabel baru, buat tabel baru yang terhubung dengan struktur existing melalui foreign key yang sesuai.  
Jika memerlukan kolom tambahan, gunakan migration baru tanpa menghilangkan kolom sebelumnya.  
Jangan melakukan coding sebelum memahami struktur project dan database.  
**2.3 Financial Data Integrity**  
Seluruh perhitungan harus menggunakan data transaksi aktual.  
Dilarang:  
* Menghitung order yang sama lebih dari satu kali.  
* Menghitung satu pair sebagai beberapa order.  
* Menghitung upah sebelum QC approval.  
* Menganggap uang muka sebagai pendapatan yang sudah diakui.  
* Menganggap seluruh transaksi order sebagai pendapatan pada tanggal pembayaran.  
* Menghitung OPEX sebagai biaya bahan langsung.  
* Menghitung ulang transaksi yang sudah masuk ke laporan keuangan.  
* Mengubah transaksi historis tanpa audit trail.  
Gunakan satu sumber data utama (Single Source of Truth).  
  
**3. ACCESS CONTROL – OWNER ONLY**  
Fitur ini hanya dapat digunakan oleh pengguna dengan role Owner.  
Buat navigasi tambahan:  
OWNER FINANCIAL CENTER  
Menu:  
1. Financial Overview  
2. Profit & Loss  
3. Daily Operation  
4. Operating Expenses  
5. Business Performance  
6. AI Financial Analysis  
7. Financial Reports  
**Security Requirements**  
* Hanya Owner yang dapat membuka seluruh menu tersebut.  
* Technician tidak boleh melihat informasi keuangan.  
* QC tidak boleh melihat informasi keuangan.  
* Admin operasional tidak otomatis memiliki akses keuangan.  
* Jangan hanya menyembunyikan menu di frontend.  
* Terapkan validasi role di backend.  
* Terapkan Supabase Row Level Security (RLS).  
* Pastikan API dan database tidak dapat diakses pengguna tanpa otorisasi.  
* Gunakan user ID dari sesi autentikasi, bukan role yang dikirim dari frontend.  
* Catat aktivitas perubahan data keuangan melalui audit log.  
Jika Owner membuka aplikasi Android, tampilkan menu Owner Financial Center hanya ketika role terverifikasi sebagai Owner.  
  
**4. FINANCIAL OVERVIEW DASHBOARD**  
Buat dashboard keuangan khusus Owner.  
Dashboard harus memberikan gambaran kondisi bisnis secara cepat.  
**4.1 Financial KPI Cards**  
Tampilkan:  
1. Total Revenue  
2. Direct Material Cost  
3. Approved Technician Wages  
4. Contribution Profit  
5. Operating Expenses  
6. Operating Profit  
7. Net Profit (jika komponen pendapatan dan beban lainnya sudah tersedia)  
8. Total Orders  
9. Total Pairs  
10. Average Revenue per Pair  
11. Contribution Margin (%)  
12. Operating Profit Margin (%)  
Setiap KPI memiliki:  
* Nilai aktual.  
* Perbandingan periode sebelumnya.  
* Persentase pertumbuhan.  
* Indikator naik atau turun.  
* Penjelasan singkat mengenai perubahan.  
**4.2 Filter Periode**  
Sediakan filter:  
* Today  
* Yesterday  
* This Week  
* This Month  
* Last Month  
* This Quarter  
* This Year  
* Custom Date Range  
Semua dashboard, tabel, grafik, dan narrative analysis wajib mengikuti filter periode yang sama.  
**4.3 Visualisasi**  
Tampilkan grafik:  
* Revenue Trend.  
* Contribution Profit Trend.  
* OPEX Trend.  
* Operating Profit Trend.  
* Revenue by Service.  
* Expense by Category.  
* Daily Order & Pair Trend.  
* Contribution Margin Trend.  
Gunakan desain minimalis, dark theme, profesional, mudah dibaca di layar Android.  
  
**5. PROFIT & LOSS STATEMENT**  
Buat fitur laporan laba rugi yang terstruktur dan dapat dipahami Owner.  
Nama menu: Profit & Loss Statement.  
**5.1 Struktur Laporan**  
Gunakan struktur berikut:  
A. REVENUE  
* Pendapatan Deep Clean.  
* Pendapatan Unyellowing.  
* Pendapatan Reglue.  
* Pendapatan Repaint.  
* Pendapatan Swap Sole.  
* Pendapatan Pickup & Delivery.  
* Pendapatan Express Surcharge.  
* Pendapatan Membership.  
* Pendapatan Multi-Pair Package.  
* Pendapatan Periodic Maintenance.  
* Pendapatan B2B.  
* Pendapatan Reseller/Kemitraan.  
* Pendapatan Sale of Shoe Care Product.  
* Pendapatan Custom Sole.  
* Pendapatan Custom Tapak.  
* Pendapatan Custom Kulit.  
* Pendapatan Reglue Tapak Sendal.  
* Other Revenue (jika tersedia dan disetujui Owner).  
TOTAL REVENUE  
B. DIRECT COST  
* Biaya bahan aktual yang digunakan.  
* Biaya material tambahan.  
* Biaya komponen dan sparepart.  
* Biaya langsung lainnya yang teridentifikasi.  
TOTAL DIRECT MATERIAL COST  
C. TECHNICIAN LABOR COST  
* Upah Deep Clean.  
* Upah Buffing.  
* Upah Bonding.  
* Upah Assembling.  
* Upah stage lainnya sesuai konfigurasi existing.  
Gunakan nilai upah yang sudah disetujui melalui QC dan tercatat pada sistem technician earnings.  
TOTAL TECHNICIAN LABOR COST  
D. CONTRIBUTION PROFIT  
Contribution Profit = Total Revenue - Direct Material Cost - Technician Labor Cost  
Contribution Margin (%) = Contribution Profit / Total Revenue x 100%  
E. OPERATING EXPENSES  
Ambil data dari modul OPEX.  
TOTAL OPERATING EXPENSES  
F. OPERATING PROFIT  
Operating Profit = Contribution Profit - Operating Expenses  
Operating Profit Margin (%) = Operating Profit / Total Revenue x 100%  
G. OTHER INCOME & EXPENSES  
Jika tersedia, tampilkan:  
* Pendapatan di luar operasional.  
* Beban administrasi keuangan.  
* Beban bunga.  
* Beban lainnya.  
H. PROFIT BEFORE TAX  
Profit Before Tax = Operating Profit + Other Income - Other Expenses  
I. TAX EXPENSE  
Tampilkan pajak jika sudah diinput dan dikonfigurasi.  
J. NET PROFIT  
Net Profit = Profit Before Tax - Tax Expense  
**5.2 Aturan Pengakuan Keuangan**  
Gunakan prinsip accrual basis sebagai dasar laporan manajemen.  
Revenue:  
* Pendapatan diakui berdasarkan penyelesaian layanan atau titik pengakuan pendapatan yang ditetapkan.  
* Pembayaran dan pelunasan dicatat terpisah.  
* DP tidak otomatis menjadi revenue.  
* Untuk layanan paket atau membership, gunakan pengakuan pendapatan sesuai jasa yang sudah diberikan.  
* Transaksi yang belum selesai tidak otomatis dianggap pendapatan.  
Direct Material Cost:  
* Gunakan biaya bahan yang benar-benar dikonsumsi untuk pekerjaan.  
* Bedakan pembelian persediaan dengan pemakaian bahan.  
* Jangan mencatat pembelian bahan sebagai biaya langsung sekaligus mencatat pemakaiannya.  
Technician Labor:  
* Ambil dari technician earnings yang sudah approved.  
* Gunakan wage snapshot yang tersimpan pada transaksi.  
* Rework tidak boleh menghasilkan pembayaran ganda.  
* Hindari duplikasi antara technician earnings dan payroll.  
OPEX:  
* Diakui berdasarkan tanggal terjadinya biaya.  
* Tidak boleh masuk kembali ke direct cost.  
Jika sumber data yang diperlukan belum tersedia, jangan membuat angka asumsi seolah-olah merupakan data aktual. Tampilkan status Data Belum Lengkap.  
**5.3 Tampilan Laporan**  
Buat tabel dengan kolom:  
* Account / Keterangan  
* Current Period  
* Previous Period  
* Difference  
* Growth (%)  
Sediakan tampilan:  
* Ringkasan.  
* Detail transaksi.  
* Perbandingan periode.  
* Export PDF.  
  
**6. DAILY OPERATION REPORT**  
Buat menu Daily Operation yang secara otomatis mengambil data dari database existing.  
Jangan membuat input ulang order yang sudah ada.  
**6.1 Struktur Tabel**  
Gunakan struktur berikut:  

| Kolom                           | Keterangan                                |
| ------------------------------- | ----------------------------------------- |
| Tanggal                         | Tanggal operasional                       |
| Hari                            | Nama hari                                 |
| Order Baru                      | Jumlah order baru                         |
| Pair Baru                       | Jumlah pasang sepatu baru                 |
| Pendapatan Diakui (Rp)          | Revenue yang diakui pada tanggal tersebut |
| Biaya Bahan Dikeluarkan (Rp)    | Biaya bahan aktual yang digunakan         |
| Upah Borongan Disetujui (Rp)    | Total upah stage yang sudah approved      |
| Kontribusi Harian Estimasi (Rp) | Pendapatan dikurangi biaya bahan dan upah |
  
**6.2 Formula**  
Order Baru = COUNT DISTINCT Order ID berdasarkan tanggal order.  
Pair Baru = COUNT DISTINCT Shoe/Pair ID berdasarkan tanggal order.  
Pendapatan Diakui = SUM Revenue yang memenuhi kriteria pengakuan pendapatan.  
Biaya Bahan Dikeluarkan = SUM biaya bahan aktual yang digunakan.  
Upah Borongan Disetujui = SUM technician earnings yang sudah QC approved.  
Kontribusi Harian Estimasi:  
= Pendapatan Diakui - Biaya Bahan Dikeluarkan - Upah Borongan Disetujui  
**6.3 Tampilan Daily Operation**  
Buat tabel dengan:  
* Filter tanggal.  
* Filter minggu.  
* Filter bulan.  
* Total harian.  
* Total mingguan.  
* Total bulanan.  
* Rata-rata pendapatan per pair.  
* Rata-rata kontribusi per pair.  
Sediakan grafik:  
* Order Baru per Hari.  
* Pair Baru per Hari.  
* Revenue per Hari.  
* Material Cost per Hari.  
* Technician Wages per Hari.  
* Daily Contribution per Hari.  
**6.4 Daily Operation Narrative**  
Sistem harus menghasilkan narasi seperti:  
"Pada tanggal 15 November, ReShoes menerima 12 order dengan total 16 pasang sepatu. Pendapatan yang diakui mencapai Rp800.000. Biaya bahan sebesar Rp150.000 dan upah teknisi yang sudah disetujui sebesar Rp200.000.  
Dengan demikian, estimasi kontribusi operasional harian mencapai Rp450.000.  
Artinya, setiap Rp1 pendapatan menghasilkan sekitar Rp0,56 kontribusi sebelum dikurangi biaya operasional lainnya."  
Angka tersebut hanya contoh format narasi, bukan data aktual.  
  
**7. OPERATING EXPENSES (OPEX MANAGEMENT)**  
Buat fitur input pengeluaran operasional khusus Owner.  
Nama menu: Operating Expenses.  
Tujuannya adalah mencatat biaya yang diperlukan untuk menjalankan bisnis, tetapi bukan biaya bahan langsung atau upah teknisi per pekerjaan.  
**7.1 Form Input OPEX**  
Buat form dengan field:  
1. Expense Date.  
2. Expense Category.  
3. Expense Name.  
4. Description.  
5. Amount (Rp).  
6. Payment Method.  
7. Paid From / Cash or Bank Account.  
8. Vendor / Supplier (opsional).  
9. Receipt / Invoice Photo.  
10. Notes.  
11. Input By.  
12. Created At.  
Tambahkan status:  
* Draft.  
* Approved.  
* Rejected.  
Owner dapat membuat, mengubah, menyetujui, dan menghapus transaksi sesuai hak akses, dengan seluruh perubahan tetap tercatat pada audit log.  
Transaksi yang sudah masuk laporan harus memiliki histori perubahan.  
**7.2 Kategori OPEX**  
Buat kategori pengeluaran berikut:  
**A. Rent & Occupancy**  
* Sewa tempat.  
* Biaya listrik.  
* Biaya air.  
* Internet dan WiFi.  
* Kebersihan tempat.  
* Keamanan.  
* Perawatan bangunan.  
**B. Utilities & Communication**  
* Pulsa.  
* Paket data.  
* Telepon.  
* Langganan internet tambahan.  
**C. Operational Supplies**  
* ATK.  
* Perlengkapan kantor.  
* Plastik packaging.  
* Kardus.  
* Label dan stiker.  
* Perlengkapan operasional umum.  
* Peralatan kebersihan tempat kerja.  
**D. Equipment & Maintenance**  
* Perawatan mesin.  
* Servis mesin.  
* Perbaikan alat kerja.  
* Perawatan printer.  
* Perawatan komputer.  
* Penggantian sparepart peralatan.  
**E. Marketing & Promotion**  
* Iklan Instagram.  
* Iklan Facebook.  
* Iklan TikTok.  
* Influencer/KOL.  
* Desain promosi.  
* Cetak banner dan brosur.  
* Diskon promosi yang dicatat sebagai beban sesuai kebijakan akuntansi.  
**F. Transportation & Logistics**  
* Bensin operasional.  
* Parkir.  
* Tol.  
* Transportasi operasional.  
* Pengiriman.  
* Pickup & Delivery yang tidak dibebankan langsung ke pekerjaan tertentu.  
**G. Administration & Software**  
* Langganan software.  
* Domain.  
* Hosting.  
* Cloud services.  
* Biaya administrasi.  
* Biaya transfer bank.  
* Biaya transaksi digital.  
**H. Employee & General Expenses**  
* Gaji karyawan tetap.  
* Tunjangan.  
* Konsumsi karyawan.  
* Pelatihan.  
* Biaya rekrutmen.  
* Pengeluaran SDM lainnya.  
Catatan: Upah borongan teknisi per stage tetap dicatat sebagai direct labor cost, bukan OPEX.  
**I. Professional & Legal**  
* Jasa akuntansi.  
* Konsultan.  
* Notaris.  
* Perizinan.  
* Legalitas usaha.  
* Administrasi pajak.  
**J. Other Operating Expenses**  
* Pengeluaran operasional lainnya.  
**7.3 Kategori Non-OPEX**  
Jangan memasukkan transaksi berikut sebagai OPEX:  
* Pembelian bahan baku yang masih menjadi persediaan.  
* Biaya bahan yang sudah dialokasikan ke pekerjaan.  
* Upah borongan teknisi yang sudah tercatat sebagai direct labor.  
* Pembelian aset tetap.  
* Penarikan pribadi Owner.  
* Setoran modal.  
* Pembayaran pokok pinjaman.  
Untuk pembelian aset, gunakan pencatatan aset dan depresiasi apabila modul tersebut tersedia. Untuk transaksi pribadi Owner dan pendanaan, jangan masukkan ke laba rugi operasional.  
**7.4 OPEX Dashboard**  
Tampilkan:  
* Total OPEX bulan berjalan.  
* Total OPEX tahun berjalan.  
* OPEX per kategori.  
* OPEX per hari.  
* OPEX per bulan.  
* OPEX terhadap revenue (%).  
* Perbandingan OPEX bulan ini dengan bulan sebelumnya.  
* Kategori pengeluaran terbesar.  
* Pengeluaran yang mengalami kenaikan signifikan.  
Formula:  
OPEX Ratio = Total OPEX / Total Revenue x 100%  
Average Daily OPEX = Total OPEX / Jumlah Hari Operasional  
  
**8. SERVICE MASTER & REVENUE CLASSIFICATION**  
Gunakan daftar layanan ReShoes berikut sebagai master klasifikasi laporan pendapatan.  
Jangan membuat layanan baru jika layanan tersebut sudah tersedia di service catalog existing.  
**A. DEEP CLEAN**  
1. Deep Clean - Sepatu Warna Redup  
2. Deep Clean - Colourful  
3. Deep Clean - White Mesh  
4. Deep Clean - White Canvas  
5. Deep Clean - White Leather  
6. Deep Clean - Boots  
**B. CLEANING & MAINTENANCE**  
1. Unyellowing  
2. Periodic Maintenance  
3. Cleaning Membership (4 kunjungan/bulan)  
4. Multi-Pair Package (3 pasang)  
**C. REGLUE**  
1. Reglue Total  
2. Reglue Minor  
3. Reglue Vulcanized  
4. Reglue Tapak  
5. Reglue 2 Layer  
6. Reglue 3 Layer  
7. Reglue 4 Layer  
8. Reglue Tapak Sendal  
**D. REPAINT & SOLE REPLACEMENT**  
1. Repaint  
2. Swap Sole  
**E. LOGISTICS & EXPRESS SERVICE**  
1. Pickup and Delivery  
2. Express Surcharge  
**F. BUSINESS & PARTNERSHIP**  
1. B2B Shoe Care (kontrak)  
2. Reseller / Kemitraan Komunitas  
**G. PRODUCT SALES**  
1. Sale of Shoe Care Product (Kit)  
**H. CUSTOM SOLE**  
1. Custom Sole - Muckboots  
2. Custom Sole - Vibram  
3. Custom Sole - Dreamstrike  
4. Custom Sole - Amplifoam  
5. Custom Sole - Ortuseight  
6. Custom Sole - Cloudfoam  
7. Custom Sole - Lokal  
8. Custom Tapak  
**I. CUSTOM LEATHER**  
1. Custom Kulit - Sapi  
2. Custom Kulit - Domba  
**8.1 Revenue Classification**  
Buat mapping antara service_id existing dan kategori laporan keuangan.  
Mapping minimal:  
* Deep Clean.  
* Unyellowing & Maintenance.  
* Reglue & Repair.  
* Repaint.  
* Sole Replacement & Custom Sole.  
* Custom Leather.  
* Logistics & Express.  
* Membership & Package.  
* B2B & Partnership.  
* Product Sales.  
Gunakan service_id sebagai referensi utama, bukan nama layanan yang diketik bebas.  
**8.2 Service Revenue Analysis**  
Owner dapat melihat:  
* Revenue setiap layanan.  
* Jumlah pair setiap layanan.  
* Average Revenue per Pair.  
* Material Cost setiap layanan.  
* Technician Labor Cost setiap layanan.  
* Contribution Profit setiap layanan.  
* Contribution Margin setiap layanan.  
Identifikasi:  
* Layanan dengan revenue tertinggi.  
* Layanan dengan volume tertinggi.  
* Layanan dengan kontribusi terbesar.  
* Layanan dengan margin terendah.  
* Layanan yang perlu dievaluasi harganya.  
Jangan menyimpulkan layanan paling menguntungkan hanya berdasarkan omzet.  
  
**9. AI NARRATIVE FINANCIAL ANALYSIS**  
Ini merupakan fitur utama yang membedakan Financial Center dengan dashboard biasa.  
Sistem harus mampu menerjemahkan angka keuangan menjadi penjelasan bisnis yang mudah dipahami Owner.  
Gunakan bahasa Indonesia profesional, persuasif, sederhana, tetapi tetap menggunakan istilah teknis seperti Revenue, Contribution Margin, Operating Profit, Cost Structure, dan Break Even Point.  
Hindari bahasa yang terlalu akademis dan istilah yang tidak dijelaskan.  
**9.1 Analysis Framework**  
Gunakan kerangka berikut:  
A. WHAT HAPPENED?  
Apa yang terjadi pada kondisi keuangan?  
Contoh:  
* Revenue meningkat atau menurun.  
* Jumlah order bertambah atau berkurang.  
* Biaya bahan meningkat.  
* OPEX mengalami kenaikan.  
* Contribution Margin berubah.  
B. SO WHAT?  
Apa dampaknya terhadap bisnis?  
Jelaskan pengaruhnya terhadap:  
* Profitabilitas.  
* Efisiensi operasional.  
* Produktivitas teknisi.  
* Struktur biaya.  
* Cash Flow.  
* Kemampuan bisnis menghasilkan keuntungan.  
C. WHY IT HAPPENED?  
Mengapa kondisi tersebut terjadi?  
Analisis berdasarkan:  
* Perubahan volume order.  
* Perubahan product/service mix.  
* Perubahan harga layanan.  
* Biaya bahan.  
* Upah teknisi.  
* OPEX.  
* Perubahan komposisi layanan.  
* Performa layanan tertentu.  
Jangan mengarang penyebab jika data tidak mendukung.  
D. NOW WHAT?  
Apa yang harus dilakukan Owner?  
Berikan rekomendasi yang:  
* Konkret.  
* Bisa dilaksanakan.  
* Memiliki prioritas.  
* Memiliki dampak yang bisa diukur.  
* Memiliki target waktu.  
* Memiliki KPI pengukuran.  
**9.2 Narrative Output**  
Setiap analisis harus mempunyai struktur:  
1. Executive Summary.  
2. Financial Performance.  
3. Operational Performance.  
4. Financial Impact.  
5. Business Risk.  
6. Strategic Insight.  
7. Recommended Actions.  
8. Priority Level.  
**9.3 Contoh Narrative**  
"Revenue ReShoes mengalami peningkatan dibandingkan periode sebelumnya. Namun, kenaikan pendapatan belum tentu menunjukkan peningkatan profitabilitas.  
Jika biaya bahan dan upah teknisi meningkat lebih cepat dibandingkan pertumbuhan revenue, maka Contribution Margin berpotensi mengalami tekanan.  
Dari perspektif bisnis, kondisi ini menunjukkan bahwa peningkatan jumlah order perlu diikuti pengendalian biaya per pair. Owner tidak cukup hanya mengejar volume pekerjaan, tetapi juga perlu memastikan setiap layanan memberikan kontribusi keuntungan yang sehat.  
Strategi yang disarankan adalah mengevaluasi layanan dengan margin rendah, meninjau kembali harga layanan yang memiliki tingkat kesulitan tinggi, serta mengontrol pemakaian bahan berdasarkan standar pekerjaan.  
Dengan demikian, pertumbuhan bisnis tidak hanya meningkatkan omzet, tetapi juga meningkatkan kualitas keuntungan."  
Narasi di atas merupakan contoh gaya penulisan, bukan kesimpulan atas data aktual.  
  
**10. BUSINESS STRATEGIC INSIGHTS**  
Buat analisis strategis berdasarkan performa aktual.  
**10.1 Service Profitability Analysis**  
Kelompokkan layanan berdasarkan:  
* High Revenue – High Margin.  
* High Revenue – Low Margin.  
* Low Revenue – High Margin.  
* Low Revenue – Low Margin.  
Berikan rekomendasi:  
* Scale Up.  
* Optimize.  
* Reprice.  
* Promote.  
* Review.  
* Discontinue Consideration.  
Jangan merekomendasikan penghentian layanan hanya berdasarkan satu periode.  
**10.2 Cost Efficiency Analysis**  
Analisis:  
* Material Cost per Pair.  
* Technician Labor per Pair.  
* Contribution per Pair.  
* OPEX per Pair.  
* Revenue per Pair.  
Identifikasi potensi pemborosan dan inefisiensi.  
**10.3 Pricing Strategy**  
Evaluasi apakah harga layanan masih sesuai dengan:  
* Biaya bahan.  
* Tingkat kesulitan.  
* Durasi pekerjaan.  
* Upah teknisi.  
* Contribution Margin.  
* Target profitabilitas.  
Berikan simulasi dampak jika harga dinaikkan atau diturunkan.  
**10.4 Business Growth Analysis**  
Analisis:  
* Pertumbuhan jumlah order.  
* Pertumbuhan jumlah pair.  
* Pertumbuhan revenue.  
* Perubahan Average Revenue per Pair.  
* Perubahan Contribution Margin.  
* Perubahan OPEX Ratio.  
Berikan insight mengenai pertumbuhan bisnis yang berkualitas.  
**10.5 Owner Action Plan**  
Setiap insight harus menghasilkan rencana tindakan.  
Format:  

| Priority | Issue | Recommended Action | KPI | Target |
| -------- | -------------------- | ------------------------- | ------------------- | ------------- |
| High | Margin rendah | Evaluasi harga | Contribution Margin | Sesuai target |
| High | OPEX meningkat | Review pengeluaran | OPEX Ratio | Sesuai budget |
| Medium | Revenue tidak merata | Promosi layanan potensial | Revenue by Service | Meningkat |
| Medium | Material Cost tinggi | Standarisasi pemakaian | Material Cost/Pair | Menurun |
  
Target tidak boleh dibuat seolah-olah sudah disepakati. Owner harus dapat mengatur target melalui pengaturan bisnis.  
  
**11. DATABASE DESIGN – ADDITIVE ONLY**  
Lakukan audit schema terlebih dahulu.  
Jangan membuat tabel duplikat apabila fungsi serupa sudah tersedia.  
Jika belum tersedia, pertimbangkan tabel tambahan berikut:  
**A. owner_expense_categories**  
* id  
* category_name  
* description  
* is_active  
* created_at  
* updated_at  
**B. owner_operating_expenses**  
* id  
* expense_date  
* category_id  
* expense_name  
* description  
* amount  
* payment_method  
* payment_account  
* vendor_name  
* receipt_url  
* status  
* created_by  
* approved_by  
* approved_at  
* created_at  
* updated_at  
**C. financial_account_mappings**  
* id  
* source_type  
* source_id  
* financial_category  
* recognition_rule  
* is_active  
* created_at  
* updated_at  
**D. owner_financial_targets**  
* id  
* target_period  
* target_type  
* target_value  
* created_by  
* created_at  
* updated_at  
**E. owner_financial_audit_logs**  
Gunakan tabel ini hanya jika audit log existing belum dapat menangani perubahan data keuangan.  
* id  
* user_id  
* action  
* entity_type  
* entity_id  
* old_value  
* new_value  
* created_at  
**F. financial_period_snapshots**  
Opsional, untuk menyimpan hasil tutup buku atau laporan periode yang telah dikunci.  
* id  
* period_start  
* period_end  
* revenue  
* direct_material_cost  
* technician_labor_cost  
* contribution_profit  
* operating_expenses  
* operating_profit  
* net_profit  
* snapshot_data  
* created_at  
* locked_by  
Snapshot harus immutable setelah dikunci, kecuali melalui prosedur koreksi yang tercatat.  
**Database Requirements**  
* Gunakan UUID jika konsisten dengan database existing.  
* Gunakan foreign key.  
* Gunakan numeric/decimal untuk nominal Rupiah, bukan floating point.  
* Gunakan timestamp dan timezone secara konsisten.  
* Buat index pada tanggal, category_id, status, dan foreign key yang sering digunakan.  
* Gunakan database view atau query teroptimasi untuk agregasi.  
* Hindari menyimpan nilai turunan yang bisa dihitung ulang tanpa alasan.  
* Gunakan transaction dan constraint untuk menjaga konsistensi.  
  
**12. FINANCIAL CALCULATION ENGINE**  
Semua formula harus dikelola secara konsisten.  
Gunakan rumus berikut:  
Revenue = Total Recognized Revenue  
Direct Cost = Material Cost + Approved Technician Labor  
Contribution Profit = Revenue - Direct Cost  
Contribution Margin = Contribution Profit / Revenue × 100%  
Operating Profit = Contribution Profit - OPEX  
Operating Profit Margin = Operating Profit / Revenue × 100%  
OPEX Ratio = OPEX / Revenue × 100%  
Average Revenue per Pair = Revenue / Total Recognized Pairs  
Contribution per Pair = Contribution Profit / Total Recognized Pairs  
Material Cost per Pair = Material Cost / Total Recognized Pairs  
Labor Cost per Pair = Technician Labor / Total Recognized Pairs  
Jika denominator nol, tampilkan N/A, bukan error.  
Semua perhitungan wajib memperhatikan:  
* Periode transaksi.  
* Status transaksi.  
* Revenue recognition date.  
* QC approval date.  
* Expense date.  
* Koreksi dan pembatalan transaksi.  
* Refund atau transaksi reversal jika tersedia.  
Bedakan antara tanggal order, tanggal pekerjaan selesai, tanggal pengakuan pendapatan, tanggal pembayaran, dan tanggal pengeluaran.  
  
**13. UI/UX DESIGN**  
Gunakan pendekatan desain profesional untuk aplikasi finansial dan business intelligence.  
**Visual Direction**  
* Dark Theme.  
* Minimalist.  
* Modern Financial Dashboard.  
* Professional Business Intelligence.  
* Mobile First.  
* Responsive Android Layout.  
**Typography**  
Gunakan font Inter atau Poppins secara konsisten dengan design system existing.  
**Color Palette**  
* Background: #0B1220  
* Surface: #111827  
* Card: #1E293B  
* Primary: #3B82F6  
* Success: #22C55E  
* Warning: #F59E0B  
* Danger: #EF4444  
* Text Primary: #F8FAFC  
* Text Secondary: #94A3B8  
Gunakan warna hanya untuk membedakan status dan performa.  
**Navigation**  
Owner Financial Center harus memiliki navigasi yang jelas dan tidak mengganggu menu teknisi existing.  
Gunakan:  
* KPI Cards.  
* Data Tables.  
* Line Charts.  
* Bar Charts.  
* Expense Breakdown.  
* Financial Narrative Cards.  
* Strategic Recommendation Cards.  
Tabel harus mendukung horizontal scrolling pada layar kecil apabila diperlukan.  
  
**14. REPORT EXPORT**  
Owner dapat mengekspor laporan keuangan ke PDF.  
Jenis laporan:  
1. Profit & Loss Monthly Report.  
2. Profit & Loss Annual Report.  
3. Daily Operation Report.  
4. OPEX Detail Report.  
5. Service Profitability Report.  
6. Financial Performance Report.  
7. Owner Executive Summary.  
PDF harus mencakup:  
* Logo ReShoes.  
* Periode laporan.  
* Tanggal pembuatan.  
* Ringkasan KPI.  
* Tabel keuangan.  
* Grafik.  
* Narrative Analysis.  
* Strategic Recommendations.  
Pastikan hasil ekspor menggunakan data dan filter yang sama dengan dashboard.  
Jangan mengizinkan pengguna yang tidak memiliki role Owner mengunduh laporan keuangan.  
  
**15. DATA RETENTION & SUPABASE RESET POLICY**  
Integrasikan dengan kebijakan pengelolaan data aplikasi yang sudah ditetapkan sebelumnya.  
Karena aplikasi memiliki kebijakan reset data Supabase setiap dua bulan, fitur keuangan harus memiliki perlindungan tambahan.  
WAJIB:  
1. Jangan membiarkan data laporan keuangan terhapus tanpa arsip.  
2. Sebelum reset, lakukan validasi dan rekonsiliasi.  
3. Export data transaksi keuangan dan laporan periode ke arsip PDF/CSV sesuai kebutuhan.  
4. Simpan financial period snapshots yang sudah dikunci.  
5. Pastikan arsip dapat diakses Owner setelah reset.  
6. Jangan menghapus histori keuangan hanya karena data operasional direset.  
7. Jangan menghapus data yang masih memiliki keterkaitan foreign key tanpa prosedur yang aman.  
8. Jangan menjalankan reset otomatis tanpa proses backup, verifikasi, dan persetujuan Owner.  
Jika kebijakan reset existing mengharuskan pembersihan data operasional, pisahkan lifecycle data operasional dengan financial records dan arsip historis.  
  
**16. TESTING & VALIDATION**  
Sebelum fitur dinyatakan selesai, lakukan pengujian:  
**Functional Testing**  
* Owner dapat membuka seluruh menu.  
* Technician tidak dapat membuka menu keuangan.  
* QC tidak dapat membuka menu keuangan.  
* OPEX dapat diinput.  
* OPEX dapat diedit dengan audit trail.  
* Daily Operation terisi otomatis.  
* Profit & Loss menghitung dengan benar.  
* Narrative Analysis menggunakan angka aktual.  
* PDF dapat diekspor.  
**Financial Accuracy Testing**  
Gunakan contoh dummy berikut untuk pengujian:  
Revenue: Rp500.000  
Material Cost: Rp100.000  
Approved Technician Wages: Rp150.000  
Contribution Profit: Rp250.000  
OPEX: Rp75.000  
Operating Profit: Rp175.000  
Contribution Margin: 50%  
Operating Profit Margin: 35%  
OPEX Ratio: 15%  
Pastikan seluruh formula menghasilkan angka yang benar.  
Contoh tersebut hanya test fixture dan tidak boleh dimasukkan ke transaksi produksi.  
**Security Testing**  
* Manipulasi role dari frontend.  
* Direct API access.  
* RLS validation.  
* Unauthorized PDF export.  
* Data isolation.  
* Audit log validation.  
**Regression Testing**  
Pastikan seluruh fitur existing tetap berjalan:  
* Login.  
* Order.  
* Pair management.  
* Service catalog.  
* Technician assignment.  
* Work stages.  
* QC approval.  
* Technician earnings.  
* Payroll.  
* Existing PDF export.  
* Existing dashboard.  
  
**17. IMPLEMENTATION ROADMAP**  
Kerjakan secara bertahap:  
PHASE 1 – EXISTING SYSTEM AUDIT  
* Analisis source code.  
* Analisis database.  
* Identifikasi sumber data.  
* Identifikasi role.  
* Buat dependency mapping.  
PHASE 2 – FINANCIAL DATA MAPPING  
* Mapping revenue.  
* Mapping material cost.  
* Mapping technician wages.  
* Mapping OPEX.  
* Validasi formula.  
PHASE 3 – DATABASE MIGRATION  
* Buat tabel tambahan jika diperlukan.  
* Buat relasi.  
* Buat RLS.  
* Buat index.  
* Buat audit trail.  
PHASE 4 – OWNER FINANCIAL UI  
* Owner Financial Center.  
* Financial Overview.  
* Daily Operation.  
* Profit & Loss.  
* OPEX Management.  
PHASE 5 – ANALYTICS ENGINE  
* KPI calculations.  
* Service profitability.  
* Cost analysis.  
* Period comparison.  
* Narrative analysis.  
* Strategic insights.  
PHASE 6 – REPORTING  
* PDF export.  
* Financial snapshots.  
* Historical reporting.  
* Data retention integration.  
PHASE 7 – TESTING & DEPLOYMENT  
* Functional testing.  
* Financial validation.  
* Security testing.  
* Regression testing.  
* Production deployment.  
  
**18. FINAL DEVELOPMENT INSTRUCTIONS**  
Sebelum coding:  
1. Tampilkan hasil audit aplikasi existing.  
2. Tampilkan daftar tabel existing yang akan digunakan.  
3. Tampilkan daftar tabel tambahan yang benar-benar diperlukan.  
4. Tampilkan mapping sumber data.  
5. Tampilkan formula keuangan.  
6. Tampilkan arsitektur integrasi.  
7. Tampilkan potensi risiko konflik.  
8. Buat implementation plan.  
Setelah audit, implementasikan fitur secara bertahap.  
Jangan mengganti seluruh project dengan kode baru.  
Jangan membuat mock data sebagai data produksi.  
Jangan menganggap fitur selesai hanya karena tampilan UI sudah dibuat.  
Semua KPI harus terhubung dengan Supabase dan menggunakan data transaksi aktual.  
Semua perhitungan keuangan harus dapat ditelusuri ke transaksi sumbernya.  
Pastikan seluruh fitur existing tetap berjalan.  
**DEFINITION OF DONE**  
Fitur dianggap selesai jika:  
* Owner memiliki Financial Center khusus.  
* Daily Operation terisi otomatis.  
* Owner dapat input dan mengelola OPEX.  
* Profit & Loss terhitung otomatis.  
* Revenue dan biaya tidak mengalami double counting.  
* Service profitability dapat dianalisis.  
* AI Narrative menghasilkan penjelasan berbasis data.  
* Strategic Insights menghasilkan rekomendasi tindakan.  
* PDF report dapat diunduh.  
* Data keuangan terlindungi.  
* RLS dan RBAC berfungsi.  
* Kebijakan reset data tidak menghilangkan histori keuangan.  
* Seluruh fitur existing tidak mengalami regresi.  
**PRINSIP AKHIR:**  
Bangun fitur ini sebagai lapisan Financial Intelligence di atas sistem operasional ReShoes yang sudah ada.  
Jangan membuat aplikasi keuangan yang berdiri sendiri dan menduplikasi transaksi operasional.  
Tujuan akhirnya adalah membuat Owner mampu menjawab lima pertanyaan penting:  
1. Berapa pendapatan bisnis yang benar-benar sudah diakui?  
2. Berapa biaya yang dikeluarkan untuk menghasilkan pendapatan tersebut?  
3. Berapa keuntungan yang dihasilkan setelah biaya operasional?  
4. Layanan mana yang paling memberikan kontribusi keuntungan?  
5. Keputusan apa yang harus dilakukan Owner agar ReShoes tumbuh lebih sehat dan menguntungkan?  
Fokus bukan hanya menampilkan angka, tetapi mengubah data operasional menjadi informasi keuangan, kemudian mengubah informasi keuangan menjadi keputusan bisnis.  
