import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  WATCH_W,
  WATCH_H,
  MODE_DARK_FULL,
  MODE_LIGHT_FULL,
  MODE_BIG_ARROW,
  MODE_GNAVI_PRO,
  MODE_HUD_MINIMAL,
  formatDistance,
  formatSummary,
  headingToCardinal,
  maneuverLabel,
  renderNavFrame
} from '../watch-app/entry/src/main/js/MainAbility/common/nav-renderer.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');

// 1. Verifikasi dimensi Watch Fit 5 Pro & batas paket <= 1024 byte Wear Engine
assert.equal(WATCH_W, 408);
assert.equal(WATCH_H, 480);

const samplesPath = path.join(rootDir, 'protocol', 'sample-packets.json');
const samples = JSON.parse(fs.readFileSync(samplesPath, 'utf8'));

for (const [name, pkt] of Object.entries(samples)) {
  const bytes = Buffer.byteLength(JSON.stringify(pkt), 'utf8');
  assert.ok(bytes <= 1024, `Paket ${name} (${bytes} B) melebihi batas 1024 byte Wear Engine!`);
  console.log(`✓ Sample packet "${name}": ${bytes} / 1024 bytes`);
}

// 2. Verifikasi helper jarak, jam tiba, kompas 8-arah, dan label manuver
assert.equal(formatDistance(70), '70 m');
assert.equal(formatDistance(1600), '1.6 km');
assert.equal(formatSummary(1600, 6, '18:20'), '6 mnt · 1.6 km · 18:20');
assert.equal(headingToCardinal(0), 'U');
assert.equal(headingToCardinal(90), 'T');
assert.equal(headingToCardinal(225), 'BD');
assert.equal(maneuverLabel('R'), 'Belok kanan');
console.log('✓ Distance, ETA clock, 8-wind Indonesian compass, and maneuver labels verified');

// 3. Verifikasi strict ArkUI Lite Canvas2D API pada:
//    5 modes × 10 maneuvers × 3 vehicles × 2 day/night states = 300 combinations!
const ALLOWED_CANVAS_OPS = new Set([
  'clearRect', 'fillRect', 'beginPath', 'closePath', 'moveTo', 'lineTo', 'arc', 'stroke', 'fill'
]);

function createStrictLiteCanvasMock() {
  const ops = [];
  const target = { strokeStyle: '', fillStyle: '', lineWidth: 1, lineCap: 'butt', lineJoin: 'miter' };
  for (const op of ALLOWED_CANVAS_OPS) {
    target[op] = (...args) => ops.push({ op, args });
  }
  return {
    ops,
    ctx: new Proxy(target, {
      get(obj, prop) {
        if (!(prop in obj)) {
          throw new Error(`Unsupported ArkUI Lite Canvas2D API called: "${String(prop)}"`);
        }
        return obj[prop];
      }
    })
  };
}

const modes = [MODE_DARK_FULL, MODE_LIGHT_FULL, MODE_BIG_ARROW, MODE_GNAVI_PRO, MODE_HUD_MINIMAL];
const maneuvers = ['S', 'L', 'R', 'SL', 'SR', 'HL', 'HR', 'U', 'RB', 'ARR'];
let renderCount = 0;

for (const mode of modes) {
  for (const m of maneuvers) {
    for (const veh of [0, 1, 2]) {
      for (const nt of [0, 1]) {
        const mock = createStrictLiteCanvasMock();
        const pkt = { ...samples.osm_gnavi_pro_v3_etle_lanes, m, veh, nt, spd: nt ? 64 : 37 };
        renderNavFrame(mock.ctx, pkt, mode);
        assert.ok(mock.ops.length > 15, `Mode ${mode} m=${m} veh=${veh} nt=${nt} drew too few ops`);
        renderCount++;
      }
    }
  }
}
console.log(`✓ Watch Canvas2D renderer passed strict ArkUI Lite check (${renderCount} combinations: 5 modes × 10 maneuvers × 3 vehicles × Day/Night)`);

// 4. Verifikasi config.json Watch App valid untuk Lite Wearable 408px
const watchConfig = JSON.parse(
  fs.readFileSync(path.join(rootDir, 'watch-app/entry/src/main/config.json'), 'utf8')
);
assert.deepEqual(watchConfig.module.deviceType, ['liteWearable']);
assert.equal(watchConfig.module.js[0].window.designWidth, 408);
console.log('✓ watch-app/entry/src/main/config.json verified (liteWearable, designWidth=408)');

// 5. Verifikasi kompatibilitas ArkUI Lite CSS/HML & guard event bubbling di Watch App
const watchCss = fs.readFileSync(
  path.join(rootDir, 'watch-app/entry/src/main/js/MainAbility/pages/index/index.css'),
  'utf8'
);
assert.ok(
  !/position\s*:\s*absolute/i.test(watchCss),
  'index.css tidak boleh memakai position: absolute (tidak didukung ArkUI Lite)'
);

const watchHml = fs.readFileSync(
  path.join(rootDir, 'watch-app/entry/src/main/js/MainAbility/pages/index/index.hml'),
  'utf8'
);
assert.ok(
  watchHml.includes("etleAlertText === '' && !isRerouting"),
  'gnavi-next-chip harus disembunyikan saat banner ETLE atau re-routing tampil agar tidak bertumpuk'
);

const watchJs = fs.readFileSync(
  path.join(rootDir, 'watch-app/entry/src/main/js/MainAbility/pages/index/index.js'),
  'utf8'
);
assert.ok(
  watchJs.includes('lastActionTapMs'),
  'Watch index.js wajib memiliki guard event bubbling untuk tombol Mute/Stop'
);
assert.ok(
  watchJs.includes('typeof pkt.muted === \'number\''),
  'Watch index.js wajib menyinkronkan status mute dari paket cfg HP'
);
console.log('✓ Watch App ArkUI Lite layout, overlap prevention, and click-bubbling guard verified');

// 6. Verifikasi regresi Android Companion (Overpass encoding, singleton WearEngine, GMaps parser, OSRM fallback)
const overpassKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/maps/OverpassRoadFetcher.kt'),
  'utf8'
);
const quickPoiKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/maps/QuickPoiFinder.kt'),
  'utf8'
);
assert.ok(overpassKt.includes('FormBody.Builder()') && !overpassKt.includes('"data=$query"'));
assert.ok(quickPoiKt.includes('FormBody.Builder()') && !quickPoiKt.includes('"data=$query"'));

const gmapsKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/gmaps/GoogleMapsNotificationListener.kt'),
  'utf8'
);
assert.ok(gmapsKt.includes('ARRIVAL_CLOCK_REGEX'), 'GMaps parser wajib membersihkan "Tiba HH.MM" sebelum inferManeuver');

const osrmKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/maps/OsrmRouter.kt'),
  'utf8'
);
assert.ok(osrmKt.includes('tollExclusionApplied = false'), 'OsrmRouter wajib memiliki fallback jika exclude=motorway ditolak');

const wearKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/wear/WearEngineBridge.kt'),
  'utf8'
);
assert.ok(wearKt.includes('fun getInstance(context: Context)'), 'WearEngineBridge wajib singleton');

const navSvcKt = fs.readFileSync(
  path.join(rootDir, 'android-companion/app/src/main/java/com/fitnav/pro/service/NavigationForegroundService.kt'),
  'utf8'
);
assert.ok(navSvcKt.includes('lastValidHeadingDeg'), 'Service wajib mempertahankan heading saat kendaraan berhenti');
assert.ok(navSvcKt.includes('GoogleMapsNotificationListener.liveNavState.collect'), 'Service wajib push update GMaps saat diam');
console.log('✓ Android Companion regression checks verified (Overpass FormBody, GMaps parser, OSRM fallback, Singleton WearEngine, Heading lock)');

console.log('\nALL v3 PRO CHECKS PASSED ✓');
