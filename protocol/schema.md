# FitNav Pro — Wear Engine P2P Navigation Protocol (v3 Pro)

Protokol komunikasi Bluetooth P2P profesional antara **Android Companion App** dan **Huawei Watch Fit 5 Pro (HarmonyOS Lite Wearable)** melalui **Huawei Wear Engine** (`<= 1024 byte` per pesan).

## Peningkatan v3 Pro (Hasil Riset G Navigation, OsmAnd, & UX Smartwatch)

1. **Lane Guidance (`ln`)**: Penunjuk lajur di persimpangan besar (diambil dari `intersections.lanes` OSRM), format ultra-ringkas `"L|S*|R*"` (`*` = lajur yang disarankan).
2. **Peringatan Kamera ETLE / Speed Camera (`cam`)**: Deteksi kamera tilang elektronik (`highway=speed_camera` dari OSM Overpass) dalam radius 350 m di depan (`[jarakMeter, batasKmh]`).
3. **Pola Getar Arah (*Directional Haptics*, `hap`)**: Pengendara motor bisa membedakan belok kiri vs kanan tanpa melihat layar:
   - `1` = Belok Kiri (2 ketukan pendek cepat: *tik-tik*)
   - `2` = Belok Kanan (3 ketukan pendek cepat: *tik-tik-tik*)
   - `3` = Kamera ETLE / Overspeed (1 getaran panjang)
   - `4` = Sampai Tujuan (pendek + panjang)
   - `5` = Auto Re-Route (2 getaran panjang)
4. **Mode 5: `HUD Minimal` + Auto Day/Night (`nt`)**: Tampilan AMOLED hitam pekat hemat baterai untuk touring jauh, serta peralihan siang/malam otomatis untuk GNavi Pro (`nt: 0` siang, `nt: 1` malam).
5. **Kompas Arah (`hdg`) & Multi-Stop Waypoints (`stp`)**: Kompas 8 arah (`U/TL/T/TG/S/BD/B/BL`) + penghitung titik singgah hingga 5 stop.
6. **Penyimpanan Preferensi Lokal Jam (`@system.storage`)**: Mode tampilan, pola getar, dan preferensi tersimpan permanen di memori jam.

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
  "hdg": 42,
  "nt": 0,
  "ln": "L|S|R*",
  "cam": [180, 50],
  "nm": "L",
  "nd": 130,
  "stp": 2,
  "veh": 2,
  "rr": 0,
  "hap": 2,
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

### Kamus Field v3 Pro (Dijamin `<= 960 byte`)

| Key | Tipe | Keterangan |
|---|---|---|
| `t` | `string` | `"nav"`, `"idle"`, `"cfg"`, `"sum"` (ringkasan perjalanan). |
| `src` | `string` | `"osm"` (OSM Mandiri + Hindari Tol) atau `"gmaps"` (Google Maps Mirror). |
| `m` | `string` | Manuver: `"S"`, `"L"`, `"R"`, `"SL"`, `"SR"`, `"HL"`, `"HR"`, `"U"`, `"RB"`, `"ARR"`. |
| `d` | `number` | Jarak ke belokan berikutnya (meter). |
| `st` | `string` | Nama jalan tujuan (maks 28 karakter). |
| `rem` | `number` | Sisa jarak total (meter). |
| `eta` | `number` | Perkiraan sisa waktu (menit). |
| `arr` | `string` | Jam tiba `"HH:MM"`. |
| `spd` | `number` | Kecepatan GPS saat ini (km/jam). |
| `lim` | `number` | Batas kecepatan jalan dari OSM `maxspeed` (km/jam). |
| `hdg` | `number` | Arah kompas `0..359` derajat (`0=U, 90=T, 180=S, 270=B`). |
| `nt` | `number` | Tema siang/malam otomatis untuk GNavi: `0` = Siang, `1` = Malam (AMOLED gelap). |
| `ln` | `string` | (Opsional) Lane guidance, dipisah `|`, suffix `*` = lajur aktif. Contoh: `"L|S|R*"`, `"SL*|S*|R"`. |
| `cam` | `number[]` | (Opsional) Peringatan Kamera ETLE di depan `[jarakMeter, batasKmh]`. |
| `nm` / `nd` | `string` / `number` | (Opsional) Pratinjau manuver & jarak belokan berikutnya. |
| `stp` | `number` | (Opsional) Jumlah titik singgah (waypoint) tersisa jika rute multi-stop (`> 1`). |
| `veh` | `number` | Kursor peta: `0` = Panah, `1` = Mobil, `2` = Motor. |
| `rr` | `number` | `1` saat Auto Re-Routing berlangsung. |
| `hap` | `number` | Pola getar arah: `0=none, 1=kiri(2x), 2=kanan(3x), 3=ETLE/overspeed(long), 4=sampai, 5=reroute`. |
| `rt` / `rd` / `tp` / `u` | `number[]` | Koordinat vektor layar `408 × 480` (heading-up). |

---

## 2. Paket Ringkasan Perjalanan HP → Jam (`t: "sum"`)

Dikirim saat pengguna sampai tujuan atau menekan Stop:
```json
{
  "t": "sum",
  "dist": 8450,
  "dur": 21,
  "avg": 29,
  "max": 58
}
```

---

## 3. Paket Pengaturan & Perintah 2 Arah

- HP → Jam: `{"t":"cfg","mode":3,"veh":2,"nt":1,"hapMode":1}`
  - `mode`: `0=Peta Penuh`, `1=Peta Terang`, `2=Panah Besar`, `3=GNavi Pro`, `4=HUD Minimal`
  - `hapMode`: `0=Mati`, `1=Arah (Kiri 2x / Kanan 3x)`, `2=Standar`
- Jam → HP:
  - `{"t":"cmd","act":"mode","mode":4}`
  - `{"t":"cmd","act":"stop"}`
  - `{"t":"cmd","act":"mute","muted":1}` (toggle suara TTS HP langsung dari jam!)
  - `{"t":"cmd","act":"ready","w":408,"h":480,"v":3}`
