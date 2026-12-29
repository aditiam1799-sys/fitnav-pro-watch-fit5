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
  formatDistance,
  formatSummary,
  maneuverLabel,
  renderNavFrame
} from '../watch-app/entry/src/main/js/MainAbility/common/nav-renderer.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '..');

// 1. Verifikasi dimensi Watch Fit 5 Pro & batas paket <= 1024 byte Wear Engine
assert.equal(WATCH_W, 408, 'Lebar layar Watch Fit 5 Pro harus 408 px');
assert.equal(WATCH_H, 480, 'Tinggi layar Watch Fit 5 Pro harus 480 px');

const samplesPath = path.join(rootDir, 'protocol', 'sample-packets.json');
const samples = JSON.parse(fs.readFileSync(samplesPath, 'utf8'));

for (const [name, pkt] of Object.entries(samples)) {
  const bytes = Buffer.byteLength(JSON.stringify(pkt), 'utf8');
  assert.ok(bytes <= 1024, `Paket ${name} (${bytes} B) melebihi batas 1024 byte Wear Engine!`);
  console.log(`✓ Sample packet "${name}": ${bytes} / 1024 bytes`);
}

// 2. Verifikasi formatting jarak, jam tiba ala GNavi, dan label manuver
assert.equal(formatDistance(70), '70 m');
assert.equal(formatDistance(1600), '1.6 km');
assert.equal(formatSummary(1600, 6, '18:20'), '6 mnt · 1.6 km · 18:20');
assert.equal(formatSummary(290, 1), '290 m · 1 mnt');
assert.equal(maneuverLabel('R'), 'Belok kanan');
assert.equal(maneuverLabel('RB'), 'Masuk bundaran');
console.log('✓ Distance, GNavi arrival-clock summary, and maneuver labels verified');

// 3. Verifikasi Canvas2D strict ArkUI Lite (tanpa roundRect/shadowBlur)
//    pada semua 4 mode × 10 manuver × 3 ikon kendaraan (Panah/Mobil/Motor) + kondisi overspeed
const ALLOWED_CANVAS_OPS = new Set([
  'clearRect', 'fillRect', 'beginPath', 'closePath', 'moveTo', 'lineTo', 'arc', 'stroke', 'fill'
]);

function createStrictLiteCanvasMock() {
  const ops = [];
  const target = {
    strokeStyle: '',
    fillStyle: '',
    lineWidth: 1,
    lineCap: 'butt',
    lineJoin: 'miter'
  };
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

const modes = [MODE_DARK_FULL, MODE_LIGHT_FULL, MODE_BIG_ARROW, MODE_GNAVI_PRO];
const maneuvers = ['S', 'L', 'R', 'SL', 'SR', 'HL', 'HR', 'U', 'RB', 'ARR'];
let renderCount = 0;

for (const mode of modes) {
  for (const m of maneuvers) {
    for (const veh of [0, 1, 2]) {
      const mock = createStrictLiteCanvasMock();
      const pkt = { ...samples.osm_gnavi_malioboro, m, veh, spd: veh === 2 ? 64 : 37, lim: 50 };
      renderNavFrame(mock.ctx, pkt, mode);
      assert.ok(mock.ops.length > 15, `Mode ${mode} maneuver ${m} veh ${veh} menggambar terlalu sedikit primitif`);
      renderCount++;
    }
  }
}
console.log(`✓ Watch Canvas2D renderer passed strict ArkUI Lite check (${renderCount} combinations: 4 modes × 10 maneuvers × 3 vehicles)`);

// 4. Verifikasi config.json Watch App valid untuk Lite Wearable 408px
const watchConfig = JSON.parse(
  fs.readFileSync(path.join(rootDir, 'watch-app/entry/src/main/config.json'), 'utf8')
);
assert.deepEqual(watchConfig.module.deviceType, ['liteWearable']);
assert.equal(watchConfig.module.js[0].window.designWidth, 408);
console.log('✓ watch-app/entry/src/main/config.json verified (liteWearable, designWidth=408)');

console.log('\nALL v2 GNAVI + EZ MAPS CHECKS PASSED ✓');
