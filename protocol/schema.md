# FitNav Pro — Wear Engine P2P Navigation Protocol (v2 · GNavi + EZ Maps Edition)

Protokol komunikasi Bluetooth P2P antara **Android Companion App** dan **Huawei Watch Fit 5 Pro (HarmonyOS Lite Wearable)** melalui **Huawei Wear Engine**.

## Mengapa Protokol Vektor JSON (`<= 1024 byte`)?

Huawei Watch Fit 5 Pro berjalan di **HarmonyOS Lite Wearable (LiteOS + ArkUI Lite JS)** dengan dua batasan penting:
1. **Batas pesan P2P Wear Engine**: Maksimal **1 KB (1024 byte)** per pesan `sendMessage`.
2. **Format gambar Lite Wearable**: File PNG/JPG biasa yang dikirim lewat Bluetooth tidak dapat langsung dirender di komponen `<image>` Lite Wearable tanpa konversi ke format `.bin` biner khusus Huawei.

Dengan memproyeksikan peta OpenStreetMap + rute aktif ke **koordinat vektor layar lokal (`0..408 × 0..480`, rotasi heading-up)** di sisi HP lalu mengirimnya sebagai JSON ringkas (`~300–880 byte`):
- Pembaruan mulus **1–2 Hz** via P2P message tanpa menunggu transfer file Bluetooth.
- Pergantian 4 mode tampilan (**Peta Penuh Gelap**, **Peta Terang**, **Panah Besar**, **GNavi Pro**) terjadi **instan di jam** tanpa request ulang ke HP.
- Mendukung fitur lengkap referensi **G Navigation (GNavi)**: rambu batas kecepatan, speedometer + peringatan *overspeed*, jam perkiraan tiba (`HH:MM`), pratinjau belokan berikutnya, ikon kendaraan (Mobil/Motor/Panah), deteksi salah jalan (*auto re-route*), dan tombol hentikan navigasi (`×`) langsung dari jam.

---

## 1. Paket HP → Jam (`t: "nav"`)

```json
{
  "t": "nav",
  "src": "osm",
  "m": "R",
  "d": 70,
  "st": "Jalan Malioboro",
  "rem": 1600,
  "eta": 6,
  "arr": "18:20",
  "spd": 37,
  "lim": 50,
  "nm": "L",
  "nd": 130,
  "veh": 1,
  "rr": 0,
  "vib": 1,
  "rt": [204, 460, 204, 370, 204, 240, 385, 240],
  "rd": [
    [204, 480, 204, 80],
    [20, 240, 395, 240],
    [20, 345, 395, 345]
  ],
  "tp": [204, 240],
  "u": [204, 370]
}
```

### Kamus Field (Ringkas agar selalu `<= 960 byte`)

| Key | Tipe | Keterangan |
|---|---|---|
| `t` | `string` | Tipe paket: `"nav"` (update navigasi), `"idle"` (berhenti), `"cfg"` (sinkron pengaturan dari HP). |
| `src` | `string` | Sumber data: `"osm"` (OSM Mandiri) atau `"gmaps"` (Google Maps Mirror). |
| `m` | `string` | Kode manuver saat ini: `"S"`, `"L"`, `"R"`, `"SL"`, `"SR"`, `"HL"`, `"HR"`, `"U"`, `"RB"`, `"ARR"`. |
| `d` | `number` | Jarak ke belokan berikutnya dalam meter. |
| `st` | `string` | Nama jalan tujuan manuver (maks 28 karakter). |
| `rem` | `number` | Sisa jarak total perjalanan dalam meter. |
| `eta` | `number` | Perkiraan sisa waktu dalam menit. |
| `arr` | `string` | Jam perkiraan tiba lokal format `"HH:MM"` (contoh `"18:20"`), seperti pill atas GNavi. |
| `spd` | `number` | Kecepatan GPS saat ini dalam km/jam. |
| `lim` | `number` | Batas kecepatan jalan dari tag OSM `maxspeed` (atau default kelas jalan: 30/50/60/80 km/jam). Jika `spd > lim`, speedometer jam berubah merah! |
| `nm` | `string` | (Opsional) Kode manuver *berikutnya* setelah belokan saat ini (pratinjau *"Berikutnya"* ala GNavi). |
| `nd` | `number` | (Opsional) Jarak dari belokan saat ini ke belokan berikutnya (meter). |
| `veh` | `number` | Ikon kursor kendaraan di peta: `0` = Panah navigasi, `1` = Mobil (top-down seperti GNavi), `2` = Motor. |
| `rr` | `number` | Status *auto re-route*: `0` = normal di jalur, `1` = keluar jalur & HP sedang menghitung ulang rute OSRM. |
| `vib` | `number` | Trigger getar di jam: `0` = tidak, `1` = pendek (peringatan 100 m), `2` = panjang (belokan ≤ 30 m / *overspeed* / *re-route*). |
| `rt` | `number[]` | Polyline rute aktif `[x0, y0, x1, y1, ...]` dalam koordinat layar `0..408 × 0..480`. Segmen di bawah `u[1]` digambar abu-abu (sudah dilewati) dan di atas `u[1]` biru terang! |
| `rd` | `number[][]` | Daftar jalan sekitar dari OSM Overpass (dipangkas otomatis bila mendekati batas 960 byte). |
| `tp` | `number[]` | Titik belokan `[x, y]` untuk menggambar panah putih di tikungan rute & titik kuning. |
| `u` | `number[]` | Posisi kursor pengguna `[x, y]` (default `[204, 370]`). |

---

## 2. Paket HP → Jam (`t: "cfg"`)

```json
{
  "t": "cfg",
  "mode": 3,
  "veh": 1
}
```
- `mode: 0` → **1. Peta Penuh** (Gelap AMOLED)
- `mode: 1` → **2. Peta Terang** (Siang hari 3000 nits)
- `mode: 2` → **3. Panah Besar** (Khusus naik motor + mini-map)
- `mode: 3` → **4. GNavi Pro** (Pill ETA+jam tiba di atas, widget batas kecepatan + speedometer di kiri, dock gelap + jarak kuning + tombol `×` di bawah)

---

## 3. Paket Jam → HP (`t: "cmd"`)

| Aksi | Payload | Fungsi |
|---|---|---|
| Ganti mode dari layar jam | `{"t":"cmd","act":"mode","mode":3}` | Sinkronkan pilihan mode ke UI Android |
| Hentikan navigasi dari tombol `×` jam | `{"t":"cmd","act":"stop"}` | Menghentikan `NavigationForegroundService` di HP |
| Handshake siap | `{"t":"cmd","act":"ready","w":408,"h":480}` | Memberitahu HP bahwa Watch App aktif |
