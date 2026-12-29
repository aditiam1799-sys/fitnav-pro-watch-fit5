/**
 * FitNav Pro v3 — Vector Map, Lane Guidance, ETLE Camera, Compass & HUD Renderer
 * Target: Huawei Watch Fit 5 Pro (408 x 480 px AMOLED LTPO)
 * 100% kompatibel dengan ArkUI Lite Canvas2D (JerryScript / ES5.1-safe).
 *
 * 5 Mode Tampilan:
 *   0 = 1. Peta Penuh    (Gelap AMOLED, hemat baterai)
 *   1 = 2. Peta Terang   (Kontras tinggi siang hari 3000 nits)
 *   2 = 3. Panah Besar   (Khusus motor + mini-map)
 *   3 = 4. GNavi Pro     (Otomatis Siang/Malam, ETA+jam tiba, batas kecepatan, lane bar, ETLE, tombol X)
 *   4 = 5. HUD Minimal   (Hitam pekat AMOLED hemat baterai maksimum untuk touring jauh)
 */

export var WATCH_W = 408;
export var WATCH_H = 480;

export var MODE_DARK_FULL = 0;
export var MODE_LIGHT_FULL = 1;
export var MODE_BIG_ARROW = 2;
export var MODE_GNAVI_PRO = 3;
export var MODE_HUD_MINIMAL = 4;

export var MODE_NAMES = [
  '1. Peta Penuh',
  '2. Peta Terang',
  '3. Panah Besar',
  '4. GNavi Pro',
  '5. HUD Minimal'
];

export var THEMES = {
  dark: {
    bg: '#080D16',
    roadCasing: '#131D2E',
    roadFill: '#24344D',
    traveledFill: '#475569',
    routeGlow: '#1D4ED8',
    routeFill: '#3B82F6',
    turnRing: '#080D16',
    turnDot: '#FACC15',
    userOuter: '#FFFFFF',
    userInner: '#2563EB',
    cardBg: '#0D1422',
    cardBorder: '#1E293B',
    arrowColor: '#22C55E',
    divider: '#1E293B'
  },
  light: {
    bg: '#E8EEF6',
    roadCasing: '#CBD5E1',
    roadFill: '#FFFFFF',
    traveledFill: '#94A3B8',
    routeGlow: '#93C5FD',
    routeFill: '#2563EB',
    turnRing: '#FFFFFF',
    turnDot: '#F59E0B',
    userOuter: '#FFFFFF',
    userInner: '#1D4ED8',
    cardBg: '#FFFFFF',
    cardBorder: '#CBD5E1',
    arrowColor: '#2563EB',
    divider: '#CBD5E1'
  },
  bigArrow: {
    topBg: '#000000',
    bg: '#0A101D',
    roadCasing: '#152033',
    roadFill: '#263650',
    traveledFill: '#475569',
    routeGlow: '#1D4ED8',
    routeFill: '#3B82F6',
    turnRing: '#0A101D',
    turnDot: '#FACC15',
    userOuter: '#FFFFFF',
    userInner: '#2563EB',
    arrowColor: '#22C55E',
    divider: '#1E293B'
  },
  gnaviDay: {
    bg: '#ECEFF4',
    roadCasing: '#D1D8E3',
    roadFill: '#FFFFFF',
    traveledFill: '#94A3B8',
    routeGlow: '#1E40AF',
    routeFill: '#2563EB',
    turnRing: '#FFFFFF',
    turnDot: '#FACC15',
    userOuter: '#FFFFFF',
    userInner: '#1D4ED8',
    dockBg: '#11161F',
    dockBorder: '#273142',
    pillBg: '#181E29',
    arrowColor: '#FFFFFF'
  },
  gnaviNight: {
    bg: '#090E1A',
    roadCasing: '#141E30',
    roadFill: '#25354F',
    traveledFill: '#475569',
    routeGlow: '#1D4ED8',
    routeFill: '#3B82F6',
    turnRing: '#090E1A',
    turnDot: '#FACC15',
    userOuter: '#FFFFFF',
    userInner: '#2563EB',
    dockBg: '#0D131E',
    dockBorder: '#233046',
    pillBg: '#111827',
    arrowColor: '#FFFFFF'
  }
};

export function formatDistance(meters) {
  if (typeof meters !== 'number' || meters < 0) {
    return '--';
  }
  if (meters >= 1000) {
    var km = Math.round(meters / 100) / 10;
    return km + ' km';
  }
  return Math.round(meters) + ' m';
}

export function formatSummary(remMeters, etaMin, arrivalClock) {
  var distStr = formatDistance(remMeters);
  var etaVal = (typeof etaMin === 'number' && etaMin >= 0) ? Math.max(1, Math.round(etaMin)) : 1;
  if (arrivalClock && arrivalClock.length >= 4) {
    return etaVal + ' mnt · ' + distStr + ' · ' + arrivalClock;
  }
  return distStr + ' · ' + etaVal + ' mnt';
}

export function headingToCardinal(deg) {
  if (typeof deg !== 'number') {
    return 'U';
  }
  var dirs = ['U', 'TL', 'T', 'TG', 'S', 'BD', 'B', 'BL'];
  var norm = ((deg % 360) + 360) % 360;
  var idx = Math.round(norm / 45) % 8;
  return dirs[idx];
}

export function maneuverLabel(code) {
  var map = {
    S: 'Lurus terus',
    L: 'Belok kiri',
    R: 'Belok kanan',
    SL: 'Agak kiri',
    SR: 'Agak kanan',
    HL: 'Tajam kiri',
    HR: 'Tajam kanan',
    U: 'Putar balik',
    RB: 'Masuk bundaran',
    ARR: 'Sampai tujuan'
  };
  return map[code] || 'Ikuti rute';
}

function drawRoundedRect(ctx, x, y, w, h, r) {
  var radius = r;
  if (w < 2 * radius) { radius = w / 2; }
  if (h < 2 * radius) { radius = h / 2; }
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + w - radius, y);
  ctx.arc(x + w - radius, y + radius, radius, -Math.PI / 2, 0, false);
  ctx.lineTo(x + w, y + h - radius);
  ctx.arc(x + w - radius, y + h - radius, radius, 0, Math.PI / 2, false);
  ctx.lineTo(x + radius, y + h);
  ctx.arc(x + radius, y + h - radius, radius, Math.PI / 2, Math.PI, false);
  ctx.lineTo(x, y + radius);
  ctx.arc(x + radius, y + radius, radius, Math.PI, Math.PI * 1.5, false);
  ctx.closePath();
}

function drawPolyline(ctx, pts, scaleY, offsetY) {
  if (!pts || pts.length < 4) {
    return;
  }
  ctx.beginPath();
  ctx.moveTo(pts[0], pts[1] * scaleY + offsetY);
  for (var i = 2; i < pts.length; i += 2) {
    ctx.lineTo(pts[i], pts[i + 1] * scaleY + offsetY);
  }
  ctx.stroke();
}

function drawArrowHead(ctx, tipX, tipY, angle, headLen) {
  var spread = 0.58;
  ctx.beginPath();
  ctx.moveTo(tipX, tipY);
  ctx.lineTo(tipX - headLen * Math.cos(angle - spread), tipY - headLen * Math.sin(angle - spread));
  ctx.lineTo(tipX - headLen * Math.cos(angle + spread), tipY - headLen * Math.sin(angle + spread));
  ctx.closePath();
  ctx.fill();
}

export function drawManeuverIcon(ctx, code, cx, cy, size, color) {
  var s = size / 2;
  ctx.strokeStyle = color;
  ctx.fillStyle = color;
  ctx.lineWidth = Math.max(3, Math.round(size * 0.16));
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  if (code === 'ARR') {
    ctx.beginPath();
    ctx.arc(cx, cy - s * 0.25, s * 0.45, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.beginPath();
    ctx.moveTo(cx - s * 0.35, cy - s * 0.05);
    ctx.lineTo(cx, cy + s * 0.78);
    ctx.lineTo(cx + s * 0.35, cy - s * 0.05);
    ctx.closePath();
    ctx.fill();
    ctx.fillStyle = '#080D16';
    ctx.beginPath();
    ctx.arc(cx, cy - s * 0.25, s * 0.18, 0, Math.PI * 2, false);
    ctx.fill();
    return;
  }

  if (code === 'RB') {
    ctx.beginPath();
    ctx.arc(cx, cy - s * 0.05, s * 0.42, 0, Math.PI * 2, false);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(cx, cy + s * 0.8);
    ctx.lineTo(cx, cy + s * 0.38);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(cx + s * 0.36, cy - s * 0.36);
    ctx.lineTo(cx + s * 0.72, cy - s * 0.72);
    ctx.stroke();
    drawArrowHead(ctx, cx + s * 0.72, cy - s * 0.72, -Math.PI / 4, s * 0.38);
    return;
  }

  if (code === 'U') {
    ctx.beginPath();
    ctx.moveTo(cx - s * 0.35, cy + s * 0.75);
    ctx.lineTo(cx - s * 0.35, cy - s * 0.2);
    ctx.arc(cx + s * 0.05, cy - s * 0.2, s * 0.4, Math.PI, 0, false);
    ctx.lineTo(cx + s * 0.45, cy + s * 0.45);
    ctx.stroke();
    drawArrowHead(ctx, cx + s * 0.45, cy + s * 0.55, Math.PI / 2, s * 0.42);
    return;
  }

  if (code === 'S') {
    ctx.beginPath();
    ctx.moveTo(cx, cy + s * 0.75);
    ctx.lineTo(cx, cy - s * 0.55);
    ctx.stroke();
    drawArrowHead(ctx, cx, cy - s * 0.68, -Math.PI / 2, s * 0.46);
    return;
  }

  var isLeft = (code === 'L' || code === 'SL' || code === 'HL');
  var dir = isLeft ? -1 : 1;

  if (code === 'SL' || code === 'SR') {
    ctx.beginPath();
    ctx.moveTo(cx - dir * s * 0.2, cy + s * 0.75);
    ctx.lineTo(cx - dir * s * 0.2, cy + s * 0.05);
    ctx.lineTo(cx + dir * s * 0.45, cy - s * 0.55);
    ctx.stroke();
    drawArrowHead(ctx, cx + dir * s * 0.52, cy - s * 0.62, isLeft ? (-3 * Math.PI / 4) : (-Math.PI / 4), s * 0.44);
    return;
  }

  if (code === 'HL' || code === 'HR') {
    ctx.beginPath();
    ctx.moveTo(cx - dir * s * 0.35, cy + s * 0.75);
    ctx.lineTo(cx - dir * s * 0.35, cy - s * 0.35);
    ctx.lineTo(cx + dir * s * 0.48, cy + s * 0.35);
    ctx.stroke();
    drawArrowHead(ctx, cx + dir * s * 0.55, cy + s * 0.42, isLeft ? (3 * Math.PI / 4) : (Math.PI / 4), s * 0.44);
    return;
  }

  ctx.beginPath();
  ctx.moveTo(cx - dir * s * 0.32, cy + s * 0.75);
  ctx.lineTo(cx - dir * s * 0.32, cy - s * 0.12);
  ctx.arc(cx - dir * s * 0.06, cy - s * 0.12, s * 0.26, isLeft ? 0 : Math.PI, -Math.PI / 2, isLeft);
  ctx.lineTo(cx + dir * s * 0.52, cy - s * 0.38);
  ctx.stroke();
  drawArrowHead(ctx, cx + dir * s * 0.62, cy - s * 0.38, isLeft ? Math.PI : 0, s * 0.46);
}

/**
 * Menggambar Lane Guidance Bar (penunjuk lajur) dari string ringkas mis. "L|S|R*".
 * Lajur bertanda '*' menyala hijau terang, lajur lain redup.
 */
export function drawLaneGuidanceBar(ctx, laneStr, centerX, topY) {
  if (!laneStr || typeof laneStr !== 'string') {
    return;
  }
  var parts = laneStr.split('|');
  var count = Math.min(parts.length, 5);
  if (count < 2) {
    return;
  }

  var cellW = 36;
  var padX = 10;
  var boxW = count * cellW + padX * 2;
  var boxH = 38;
  var startX = Math.round(centerX - boxW / 2);

  drawRoundedRect(ctx, startX, topY, boxW, boxH, 12);
  ctx.fillStyle = '#111827';
  ctx.fill();
  ctx.strokeStyle = '#334155';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  for (var i = 0; i < count; i++) {
    var token = parts[i];
    var isActive = token.indexOf('*') >= 0;
    var code = token.replace('*', '');
    var cx = startX + padX + i * cellW + cellW / 2;
    var cy = topY + boxH / 2;

    if (i > 0) {
      ctx.strokeStyle = '#263248';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(startX + padX + i * cellW, topY + 6);
      ctx.lineTo(startX + padX + i * cellW, topY + boxH - 6);
      ctx.stroke();
    }

    drawManeuverIcon(ctx, code || 'S', cx, cy, 20, isActive ? '#22C55E' : '#475569');
  }
}

/**
 * Menggambar indikator kompas bundar kecil di pojok kanan atas peta dengan jarum Utara merah.
 */
function drawCompassBadge(ctx, cx, cy, headingDeg) {
  ctx.fillStyle = '#181E29';
  ctx.beginPath();
  ctx.arc(cx, cy, 21, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = '#334155';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.arc(cx, cy, 21, 0, Math.PI * 2, false);
  ctx.stroke();

  // Jarum Utara (berputar berlawanan heading agar selalu menunjuk Utara sejati)
  var rad = (-(headingDeg || 0) - 90) * Math.PI / 180;
  var nx = cx + Math.cos(rad) * 14;
  var ny = cy + Math.sin(rad) * 14;
  var sx = cx - Math.cos(rad) * 10;
  var sy = cy - Math.sin(rad) * 10;

  ctx.strokeStyle = '#EF4444';
  ctx.lineWidth = 3;
  ctx.lineCap = 'round';
  ctx.beginPath();
  ctx.moveTo(cx, cy);
  ctx.lineTo(nx, ny);
  ctx.stroke();

  ctx.strokeStyle = '#94A3B8';
  ctx.lineWidth = 2.5;
  ctx.beginPath();
  ctx.moveTo(cx, cy);
  ctx.lineTo(sx, sy);
  ctx.stroke();
}

function drawVehicleCursor(ctx, ux, uy, vehType, theme) {
  if (vehType === 1) {
    drawRoundedRect(ctx, ux - 13, uy - 24, 26, 48, 9);
    ctx.fillStyle = '#FFFFFF';
    ctx.fill();
    ctx.strokeStyle = '#334155';
    ctx.lineWidth = 2;
    ctx.stroke();

    drawRoundedRect(ctx, ux - 9, uy - 12, 18, 9, 3);
    ctx.fillStyle = '#1E293B';
    ctx.fill();
    drawRoundedRect(ctx, ux - 8, uy + 8, 16, 7, 3);
    ctx.fillStyle = '#334155';
    ctx.fill();
    return;
  }

  if (vehType === 2) {
    ctx.strokeStyle = '#1E293B';
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(ux - 14, uy - 8);
    ctx.lineTo(ux + 14, uy - 8);
    ctx.stroke();

    drawRoundedRect(ctx, ux - 7, uy - 20, 14, 40, 6);
    ctx.fillStyle = '#FFFFFF';
    ctx.fill();
    ctx.strokeStyle = '#2563EB';
    ctx.lineWidth = 2.5;
    ctx.stroke();

    ctx.fillStyle = '#2563EB';
    ctx.beginPath();
    ctx.arc(ux, uy - 2, 6, 0, Math.PI * 2, false);
    ctx.fill();
    return;
  }

  ctx.fillStyle = theme.userOuter;
  ctx.beginPath();
  ctx.arc(ux, uy, 17, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = theme.userInner;
  ctx.lineWidth = 2.5;
  ctx.beginPath();
  ctx.arc(ux, uy, 17, 0, Math.PI * 2, false);
  ctx.stroke();

  ctx.fillStyle = theme.userInner;
  ctx.beginPath();
  ctx.moveTo(ux, uy - 10);
  ctx.lineTo(ux + 8, uy + 8);
  ctx.lineTo(ux, uy + 4);
  ctx.lineTo(ux - 8, uy + 8);
  ctx.closePath();
  ctx.fill();
}

function drawSpeedLimitWidget(ctx, cx, topY, speedKmh, limitKmh) {
  var isOver = (typeof limitKmh === 'number' && limitKmh > 0 && speedKmh > limitKmh);

  drawRoundedRect(ctx, cx - 36, topY - 36, 72, 146, 36);
  ctx.fillStyle = '#1E2530';
  ctx.fill();
  ctx.strokeStyle = '#334155';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  ctx.fillStyle = '#FFFFFF';
  ctx.beginPath();
  ctx.arc(cx, topY, 29, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = '#DC2626';
  ctx.lineWidth = 6.5;
  ctx.beginPath();
  ctx.arc(cx, topY, 26, 0, Math.PI * 2, false);
  ctx.stroke();

  var spdY = topY + 72;
  ctx.fillStyle = isOver ? '#DC2626' : '#2563EB';
  ctx.beginPath();
  ctx.arc(cx, spdY, 30, 0, Math.PI * 2, false);
  ctx.fill();
}

function drawRouteTurnChevron(ctx, tx, ty, code) {
  if (!code || code === 'S' || code === 'ARR') {
    return;
  }
  var isLeft = (code === 'L' || code === 'SL' || code === 'HL');
  var dir = isLeft ? -1 : 1;
  ctx.strokeStyle = '#FFFFFF';
  ctx.fillStyle = '#FFFFFF';
  ctx.lineWidth = 3.5;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  ctx.beginPath();
  ctx.moveTo(tx, ty + 14);
  ctx.lineTo(tx, ty);
  ctx.lineTo(tx + dir * 16, ty);
  ctx.stroke();
  drawArrowHead(ctx, tx + dir * 20, ty, isLeft ? Math.PI : 0, 8);
}

function drawMapLayer(ctx, navData, theme, mapTopY, mapBottomY, isGnaviStyle) {
  var mapHeight = mapBottomY - mapTopY;
  var scaleY = mapHeight / WATCH_H;
  var offsetY = mapTopY;

  ctx.fillStyle = theme.bg;
  ctx.fillRect(0, mapTopY, WATCH_W, mapHeight);

  var roads = navData.rd || [];
  var i;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  ctx.strokeStyle = theme.roadCasing;
  ctx.lineWidth = mapHeight < 280 ? 11 : 18;
  for (i = 0; i < roads.length; i++) {
    drawPolyline(ctx, roads[i], scaleY, offsetY);
  }

  ctx.strokeStyle = theme.roadFill;
  ctx.lineWidth = mapHeight < 280 ? 7 : 13;
  for (i = 0; i < roads.length; i++) {
    drawPolyline(ctx, roads[i], scaleY, offsetY);
  }

  var u = navData.u || [204, 370];
  var ux = u[0];
  var uy = u[1] * scaleY + offsetY;
  var route = navData.rt || [];

  if (route.length >= 4) {
    ctx.strokeStyle = theme.traveledFill;
    ctx.lineWidth = mapHeight < 280 ? 9 : 13;
    ctx.beginPath();
    ctx.moveTo(route[0], route[1] * scaleY + offsetY);
    ctx.lineTo(ux, uy);
    ctx.stroke();

    var ahead = [ux, (uy - offsetY) / scaleY];
    for (i = 2; i < route.length; i += 2) {
      if (route[i + 1] <= u[1] + 8) {
        ahead.push(route[i], route[i + 1]);
      }
    }
    var activePts = ahead.length >= 4 ? ahead : route;
    ctx.strokeStyle = theme.routeGlow;
    ctx.lineWidth = mapHeight < 280 ? 13 : 19;
    drawPolyline(ctx, activePts, scaleY, offsetY);

    ctx.strokeStyle = theme.routeFill;
    ctx.lineWidth = mapHeight < 280 ? 8 : 13;
    drawPolyline(ctx, activePts, scaleY, offsetY);
  }

  if (navData.tp && navData.tp.length >= 2) {
    var tx = navData.tp[0];
    var ty = navData.tp[1] * scaleY + offsetY;
    if (isGnaviStyle) {
      drawRouteTurnChevron(ctx, tx, ty, navData.m);
    } else {
      ctx.fillStyle = theme.turnRing;
      ctx.beginPath();
      ctx.arc(tx, ty, 11, 0, Math.PI * 2, false);
      ctx.fill();
      ctx.fillStyle = theme.turnDot;
      ctx.beginPath();
      ctx.arc(tx, ty, 7.5, 0, Math.PI * 2, false);
      ctx.fill();
    }
  }

  var vehType = (typeof navData.veh === 'number') ? navData.veh : (isGnaviStyle ? 1 : 0);
  drawVehicleCursor(ctx, ux, uy, vehType, theme);
}

/**
 * Render satu frame penuh layar Watch Fit 5 Pro (408 x 480).
 */
export function renderNavFrame(ctx, navData, mode) {
  if (!ctx) {
    return;
  }
  ctx.clearRect(0, 0, WATCH_W, WATCH_H);

  var activeMode = (typeof mode === 'number') ? mode : MODE_GNAVI_PRO;
  var spd = (typeof navData.spd === 'number') ? navData.spd : 0;
  var lim = (typeof navData.lim === 'number') ? navData.lim : 50;
  var hdg = (typeof navData.hdg === 'number') ? navData.hdg : 0;
  var isNight = (navData.nt === 1);

  // === MODE 4: HUD MINIMAL (AMOLED Hitam Pekat — Hemat Baterai Maksimum) ===
  if (activeMode === MODE_HUD_MINIMAL) {
    ctx.fillStyle = '#000000';
    ctx.fillRect(0, 0, WATCH_W, WATCH_H);

    // Top ETA pill outline
    drawRoundedRect(ctx, 48, 16, 312, 40, 20);
    ctx.fillStyle = '#0D131E';
    ctx.fill();
    ctx.strokeStyle = '#1E293B';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    // Panah manuver raksasa di tengah atas
    drawManeuverIcon(ctx, navData.m || 'R', WATCH_W / 2, 134, 108, '#22C55E');

    // Widget batas kecepatan & speedometer compact di kiri
    drawSpeedLimitWidget(ctx, 52, 148, spd, lim);

    // Kompas di kanan
    drawCompassBadge(ctx, 356, 118, hdg);

    // Lane guidance bar di bawah teks jalan
    if (navData.ln) {
      drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2, 344);
    }

    // Tombol Mute & Stop bulat di pojok bawah
    ctx.fillStyle = '#181E29';
    ctx.beginPath();
    ctx.arc(62, 434, 24, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.beginPath();
    ctx.arc(346, 434, 24, 0, Math.PI * 2, false);
    ctx.fill();
    return;
  }

  // === MODE 3: GNAVI PRO (Auto Siang / Malam) ===
  if (activeMode === MODE_GNAVI_PRO) {
    var gt = isNight ? THEMES.gnaviNight : THEMES.gnaviDay;
    drawMapLayer(ctx, navData, gt, 0, 380, true);

    // Top Floating Pill: ETA · Jarak · Jam Tiba
    drawRoundedRect(ctx, 46, 16, 316, 42, 21);
    ctx.fillStyle = gt.pillBg;
    ctx.fill();

    // Kompas kanan atas
    drawCompassBadge(ctx, 366, 94, hdg);

    // Left Floating Capsule: Rambu Batas Kecepatan + Speedometer
    drawSpeedLimitWidget(ctx, 54, 152, spd, lim);

    // Lane Guidance Bar melayang tepat di atas dock gelap
    if (navData.ln) {
      drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2 + 24, 308);
    }

    // Bottom Solid Dark Dock
    drawRoundedRect(ctx, 0, 354, WATCH_W, 136, 26);
    ctx.fillStyle = gt.dockBg;
    ctx.fill();
    ctx.strokeStyle = gt.dockBorder;
    ctx.lineWidth = 2;
    ctx.stroke();

    // Panah putih di dock bawah
    drawManeuverIcon(ctx, navData.m || 'R', 112, 396, 46, gt.arrowColor);

    // Lingkaran tombol Mute (kiri dock) & tombol X Stop (kanan dock)
    ctx.fillStyle = '#252E3D';
    ctx.beginPath();
    ctx.arc(44, 404, 22, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.beginPath();
    ctx.arc(362, 404, 24, 0, Math.PI * 2, false);
    ctx.fill();
    return;
  }

  // === MODE 2: PANAH BESAR (Motor Quick-Glance) ===
  if (activeMode === MODE_BIG_ARROW) {
    var bt = THEMES.bigArrow;
    ctx.fillStyle = bt.topBg;
    ctx.fillRect(0, 0, WATCH_W, 252);
    drawMapLayer(ctx, navData, bt, 252, WATCH_H, false);
    ctx.fillStyle = bt.divider;
    ctx.fillRect(0, 250, WATCH_W, 2);
    drawManeuverIcon(ctx, navData.m || 'R', WATCH_W / 2, 74, 88, bt.arrowColor);

    if (navData.ln) {
      drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2, 262);
    }

    drawRoundedRect(ctx, 64, 430, 280, 38, 19);
    ctx.fillStyle = '#0B111E';
    ctx.fill();
    ctx.strokeStyle = '#1E293B';
    ctx.lineWidth = 1.5;
    ctx.stroke();
    return;
  }

  // === MODE 0 (Peta Penuh Gelap) & MODE 1 (Peta Terang) ===
  var theme = (activeMode === MODE_LIGHT_FULL) ? THEMES.light : THEMES.dark;
  drawMapLayer(ctx, navData, theme, 0, WATCH_H, false);

  drawRoundedRect(ctx, 18, 16, 372, 114, 24);
  ctx.fillStyle = theme.cardBg;
  ctx.fill();
  ctx.strokeStyle = theme.cardBorder;
  ctx.lineWidth = 2;
  ctx.stroke();
  drawManeuverIcon(ctx, navData.m || 'R', 72, 62, 52, theme.arrowColor);

  drawSpeedLimitWidget(ctx, 54, 204, spd, lim);
  drawCompassBadge(ctx, 366, 164, hdg);

  if (navData.ln) {
    drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2 + 24, 376);
  }

  drawRoundedRect(ctx, 48, 424, 312, 40, 20);
  ctx.fillStyle = theme.cardBg;
  ctx.fill();
  ctx.strokeStyle = theme.cardBorder;
  ctx.lineWidth = 2;
  ctx.stroke();
}
