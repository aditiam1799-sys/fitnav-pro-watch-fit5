# FitNav Pro — Navigasi Peta & Turn-by-Turn untuk Huawei Watch Fit 5 Pro

Aplikasi navigasi **Hybrid** (terinspirasi **G Navigation / GNavi**, **EZ Maps**, **G Nav**, dan **Petal Maps**) khusus untuk **Huawei Watch Fit 5 Pro** (layar AMOLED LTPO **408 × 480 px**, HarmonyOS 6.1 **Lite Wearable**).

## Fitur Utama (v2 · GNavi + EZ Maps Edition)

1. **Mode Hybrid (2 Sumber Navigasi di HP Android)**
   - **Mode OSM Mandiri**: Cari tujuan via OpenStreetMap Nominatim, hitung rute belokan demi belokan via OSRM, ambil jaringan jalan sekitar + rambu batas kecepatan (`maxspeed`) via Overpass API (gratis tanpa API key).
   - **Mode Google Maps Mirror**: Menangkap notifikasi navigasi aktif dari Google Maps (`NotificationListenerService`) lalu menggabungkannya dengan GPS HP + peta jalan sekitar & batas kecepatan OSM agar tetap punya mini-map di jam.
2. **4 Mode Tampilan di Watch Fit 5 Pro (Ketuk layar jam untuk ganti instan)**
   - **1. Peta Penuh (Gelap AMOLED)**: Area peta luas, latar gelap hemat baterai + widget batas kecepatan kiri.
   - **2. Peta Terang**: Kontras tinggi agar tetap tajam di bawah terik matahari (3.000 nits) + widget batas kecepatan kiri.
   - **3. Panah Besar**: Panah manuver raksasa + teks jarak ekstra besar untuk sekilas pandang saat naik motor, dengan mini-map di bagian bawah.
   - **4. GNavi Pro (Default)**: Pill atas `ETA · jarak · jam tiba (HH:MM)`, kapsul kiri **Batas Kecepatan + Speedometer** (otomatis merah saat *overspeed*), panah putih tepat di tikungan rute biru, pilihan **ikon kendaraan (Mobil / Motor / Panah)**, pratinjau belokan berikutnya (`Lalu ↰ 130 m`), serta dock gelap bawah dengan jarak kuning + tombol **`×`** untuk menghentikan navigasi langsung dari jam.
3. **Deteksi Keluar Jalur (*Auto Re-Routing*) & Panduan Suara TTS Indonesia**
   - Otomatis mendeteksi keluar jalur (> 45 m selama 3 detik), menghitung ulang rute OSRM, dan menampilkan banner oranye *"Menghitung ulang rute..."* di jam.
   - Panduan suara Text-to-Speech Bahasa Indonesia (`VoiceGuidanceManager.kt`) untuk belokan, *auto re-route*, dan peringatan *overspeed*.
4. **Arsitektur Vektor Canvas `< 1 KB`**
   - Semua data rute, jalan sekitar, batas kecepatan, dan manuver dikirim sebagai JSON ringkas (`~265–320 byte`, selalu di bawah batas **1024 byte** Huawei Wear Engine P2P) dan dirender langsung di `<canvas>` ArkUI Lite tanpa perlu konversi gambar `.bin`.

---

## Struktur Proyek

```text
fitnav-pro-watch-fit5/
├── simulator.html                 # Simulator interaktif Watch Fit 5 Pro (buka di browser laptop!)
├── protocol/
│   ├── schema.md                  # Spesifikasi protokol JSON Wear Engine P2P v2 (< 1 KB)
│   └── sample-packets.json        # Contoh paket OSM GNavi, Overspeed, & Google Maps Mirror
├── watch-app/                     # Proyek HarmonyOS Lite Wearable (buka di DevEco Studio)
│   └── entry/src/main/
│       ├── config.json            # deviceType: liteWearable, designWidth: 408
│       └── js/MainAbility/
│           ├── common/nav-renderer.js      # Renderer vektor peta, speed widget & panah 408x480
│           ├── common/wearengine-shim.js   # Wrapper Huawei Wear Engine JS SDK
│           └── pages/index/                # UI HML + CSS + controller JS
├── android-companion/             # Proyek Android Companion (buka di Android Studio)
│   └── app/src/main/java/com/fitnav/pro/
│       ├── MainActivity.kt                 # UI Compose + GNavi HUD + preview peta OSMDroid
│       ├── model/NavModels.kt              # Model & encoder JSON <= 960 byte
│       ├── protocol/VectorProjector.kt     # Proyeksi heading-up, Douglas-Peucker, off-route math
│       ├── maps/                           # Nominatim, OSRM, Overpass (+ maxspeed)
│       ├── voice/VoiceGuidanceManager.kt   # Panduan suara TTS Bahasa Indonesia
│       ├── gmaps/GoogleMapsNotificationListener.kt
│       ├── wear/WearEngineBridge.kt        # Huawei Wear Engine Android SDK (2 arah)
│       └── service/NavigationForegroundService.kt
└── tests/
    └── verify_protocol.mjs        # Uji otomatis 4 mode × 10 manuver × 3 kendaraan & batas 1 KB
```

---

## Memulai di Laptop Anda

```bash
git clone https://github.com/aditiam1799-sys/fitnav-pro-watch-fit5.git
cd fitnav-pro-watch-fit5

# Jalankan uji otomatis protokol & renderer
node tests/verify_protocol.mjs
```

> Untuk mencoba simulator langsung di laptop tanpa DevEco Studio, buka file `simulator.html` di browser (Chrome/Edge/Firefox).

---

## Panduan Build & Instalasi ke Huawei Watch Fit 5 Pro

### Tahap 1 — Persiapan Akun & Sertifikat Huawei (Sekali Saja)
1. Daftar akun **Huawei Developer** (gratis, verifikasi identitas diperlukan oleh Huawei untuk akses Wear Engine & profil debug): https://developer.huawei.com
2. Pasang aplikasi **Huawei Health** di HP Android Anda dan pasangkan (**pair**) Huawei Watch Fit 5 Pro.
3. Pasang **HUAWEI DevEco Assistant** di HP Android untuk membaca **UDID** jam dan menginstal `.hap` debug via Bluetooth.
4. Buka **AppGallery Connect (AGC)** → **Certificates, app IDs, and profiles**:
   - Daftarkan **App ID** untuk Watch (`com.fitnav.pro.watch`) dan Android (`com.fitnav.pro`).
   - Tambahkan **Device** baru (pilih *Sport Watch*) lalu masukkan **UDID** Watch Fit 5 Pro dari DevEco Assistant.
   - Buat **Debug Certificate (`.cer`)** dan **Debug Profile (`.p7b`)** yang mengikat UDID jam Anda.
   - Di menu **App Services → Wear Engine**, ajukan aktivasi layanan **Wear Engine** (`Device management` & `Message communication`) untuk aplikasi Android `com.fitnav.pro`.

### Tahap 2 — Build & Sideload Watch App (`watch-app/`)
1. Buka folder `watch-app/` di **HUAWEI DevEco Studio** (versi 5.x / 6.x).
2. Unduh **Wear Engine JS SDK (Lite Wearable)** dari Huawei Developer Portal, lalu salin file `wearengine.js` ke:
   `watch-app/entry/src/main/js/MainAbility/common/wearengine.js`
3. Buka `watch-app/entry/src/main/js/MainAbility/common/wearengine-shim.js`:
   - Uncomment `import { P2pClient, Message, Builder } from './wearengine.js';`
   - Ubah `USE_OFFICIAL_SDK = true`
   - Isi `PEER_FINGERPRINT` dengan SHA-256 keystore Android Anda (tanpa `:`).
4. Di DevEco Studio: **File → Project Structure → Signing Configs**, masukkan `.p12`, `.cer`, dan `.p7b` dari Tahap 1.
5. Jalankan **Build → Build Hap(s)/APP(s) → Build Hap(s)** untuk menghasilkan `entry-default-signed.hap`.
6. Salin file `.hap` ke folder `haps/` di HP Android, buka **DevEco Assistant → Apps**, lalu ketuk **Install** ke Huawei Watch Fit 5 Pro.

### Tahap 3 — Build Android Companion App (`android-companion/`)
1. Buka folder `android-companion/` di **Android Studio**.
2. Unduh `agconnect-services.json` resmi dari proyek AppGallery Connect Anda dan letakkan di `android-companion/app/agconnect-services.json`.
3. Di `android-companion/app/build.gradle.kts`:
   - Uncomment `id("com.huawei.agconnect")`
   - Isi `WATCH_FINGERPRINT` dengan fingerprint sertifikat Lite Wearable Anda (`bundleName_base64(publicKey)`).
4. Di `android-companion/app/src/main/AndroidManifest.xml`, ganti `REPLACE_WITH_AGC_APP_ID` dengan App ID AGC Anda.
5. Build & instal APK ke HP Android Anda.
6. Buka **FitNav Pro** di HP → ketuk **Hubungkan Jam** → setujui izin Wear Engine → untuk Mode Google Maps Mirror, aktifkan **Akses Notifikasi** untuk FitNav Pro.
