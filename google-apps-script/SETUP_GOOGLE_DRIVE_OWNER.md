# Panduan Aktivasi Google Drive Owner — ReShoes (Google Apps Script)

Backend ini dijalankan di akun **Google Owner (`shoesre7@gmail.com`)** sehingga seluruh foto dari **6 akun** (1 Owner, 1 Admin, 4 Teknisi) tersimpan terpusat di Google Drive Owner tanpa membagikan kredensial Owner ke perangkat pengguna.

## Langkah Konfigurasi (Sekali Saja oleh Owner)

1. Login ke [https://script.google.com](https://script.google.com) menggunakan akun **Owner (`shoesre7@gmail.com`)**.
2. Klik **New project** dan beri nama **`ReShoes Drive Storage Backend`**.
3. Salin seluruh isi file `google-apps-script/Code.gs` ke editor `Code.gs`.
4. (Opsional) Aktifkan *Show "appsscript.json" manifest file* di **Project Settings**, lalu samakan dengan `google-apps-script/appsscript.json`.
5. *(Opsional)* Nilai default proyek ReShoes (`gen-lang-client-0051194397`, database ID, dan `shoesre7@gmail.com`) **sudah tertanam di `Code.gs`** dan **TIDAK MEMERLUKAN `FIREBASE_WEB_API_KEY`** lagi (verifikasi token Firebase & role dilakukan langsung oleh Google Firestore REST API).
6. Klik **Deploy → New deployment** *(atau jika sudah pernah deploy sebelumnya: **Deploy → Manage deployments → ikon Pensil (Edit) → Version: New version → Deploy**)*:
   - Type: **Web app**
   - Description: `ReShoes Centralized Drive v2`
   - Execute as: **Me (`shoesre7@gmail.com`)**
   - Who has access: **Anyone** *(aman: setiap request wajib menyertakan Firebase ID Token & diverifikasi role aktifnya di Firestore `workshop_members`)*
7. Klik **Deploy**, setujui izin akses Google Drive akun Owner, lalu salin **Web app URL** (`https://script.google.com/macros/s/.../exec`).
8. Buka aplikasi **ReShoes** di HP Owner → menu **Akun & Audit** → kartu **Penyimpanan Foto Terpusat (Google Drive Owner)**:
   - Tempel **Web app URL**.
   - Pilih mode **Google Drive**.
   - Tekan **Uji Drive** lalu **Simpan**.
   - Konfigurasi otomatis tersinkronisasi real-time ke seluruh 6 perangkat melalui Firestore.
   - Folder `RESHOES_DATABASE_OWNER` beserta subfoldernya (`01_TRANSAKSI`, `02_DOKUMENTASI_OPERASIONAL`, `03_BUKTI_TRANSAKSI`, `04_BACKUP`) akan dibuat otomatis dan bersifat **PRIVATE**.
