# FitNav Pro v3 — Navigasi Profesional untuk Huawei Watch Fit 5 Pro

Aplikasi navigasi **Hybrid Kelas Profesional** (terinspirasi riset mendalam **G Navigation / GNavi**, **EZ Maps**, **OsmAnd**, dan standar UX smartwatch) khusus untuk **Huawei Watch Fit 5 Pro** (AMOLED LTPO **408 × 480 px**, HarmonyOS 6.1 **Lite Wearable**).

## Fitur Profesional (v3 Pro Suite)

1. **5 Mode Tampilan di Watch Fit 5 Pro (Tersimpan permanen via `@system.storage`)**
   - **1. Peta Penuh (Gelap AMOLED)**: Area peta luas hemat baterai + batas kecepatan + kompas + *lane bar*.
   - **2. Peta Terang (3000 nits)**: Kontras tinggi untuk terik matahari Indonesia.
   - **3. Panah Besar**: Panah manuver raksasa + *lane bar* + mini-map khusus pengendara motor.
   - **4. GNavi Pro (Auto Siang / Malam 18:00–06:00)**: Pill ETA + jam tiba (`HH:MM`), kompas jarum Utara, kapsul batas kecepatan + speedometer (merah saat *overspeed*), panah putih di tikungan biru, *lane guidance*, tombol Mute & Stop (`×`).
   - **5. HUD Minimal (AMOLED Hitam Pekat)**: Mode touring jarak jauh dengan konsumsi daya minimum (LTPO 1 Hz).
2. **Fitur Berkendara Khusus Indonesia**
   - **Routing Motor Hindari Jalan Tol (`exclude=motorway`)** + profil Mobil, Sepeda, Jalan Kaki.
   - **Peringatan Kamera ETLE / Speed Camera (`highway=speed_camera`)**: Banner merah di jam (`ETLE 180 m · 50`) + peringatan suara TTS Indonesia.
   - **Lane Guidance (`L|S|R*`)**: Penunjuk lajur aktif berwarna hijau di persimpangan besar (diambil dari OSRM `intersections.lanes`).
   - **Pola Getar Arah (*Directional Haptics*)**: Belok Kiri = 2 ketukan pendek (*tik-tik*), Belok Kanan = 3 ketukan pendek (*tik-tik-tik*), ETLE/Overspeed = 1 getar panjang, Sampai = pendek+panjang, Auto Re-route = 2 getar panjang.
   - **Cari POI Terdekat 1-Ketuk & Multi-Stop (hingga 5 titik singgah)**: SPBU, SPKLU, Masjid, ATM, Bengkel, RS/Apotek, & Parkir.
   - **Share Langsung dari Google Maps (`Bagikan → FitNav Pro`)**: Mendukung link pendek `maps.app.goo.gl` dan `geo:lat,lon`!
   - **Offline Route Cache & Auto Re-Route**: Rute tersimpan di memori HP agar tahan terowongan/daerah susah sinyal; keluar jalur > 45 m otomatis dihitung ulang.
   - **Ringkasan Perjalanan (*Trip Summary*)**: Menampilkan jarak tempuh, durasi, kecepatan rata-rata, & kecepatan maksimal di jam saat selesai.

---

## Memulai di Laptop Anda

```bash
git clone https://github.com/aditiam1799-sys/fitnav-pro-watch-fit5.git
cd fitnav-pro-watch-fit5

# Jalankan uji otomatis 300 kombinasi renderer & batas 1 KB Wear Engine
node tests/verify_protocol.mjs
```

- Buka `simulator.html` di browser laptop untuk langsung mencoba seluruh 5 mode & fitur v3 Pro secara interaktif.
- Buka `watch-app/` di **HUAWEI DevEco Studio** (salin `wearengine.js` resmi ke `common/wearengine.js`, atur signing UDID Watch Fit 5 Pro, lalu instal `.hap` via **DevEco Assistant**).
- Buka `android-companion/` di **Android Studio** (tambahkan `agconnect-services.json`, isi `WATCH_FINGERPRINT` & `APP_ID`, lalu build APK).
