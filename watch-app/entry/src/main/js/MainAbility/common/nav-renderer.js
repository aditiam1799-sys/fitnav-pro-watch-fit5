/**
 * FitNav Pro v3: Vector Map, Lane Guidance, ETLE Camera, Compass & HUD Renderer
 * Target: Huawei Watch Fit 5 Pro (408 x 480 px AMOLED LTPO)
 * Compatible with ArkUI Lite Canvas2D (JerryScript / ES5.1-safe).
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
    bg: '#070B12',
    roadCasing: '#121B2B',
    roadFill: '#223149',
    traveledFill: '#475569',
    routeGlow: '#1742B8',
    routeFill: '#2E7BFF',
    turnRing: '#070B12',
    turnDot: '#FFB020',
    userOuter: '#FFFFFF',
    userInner: '#1E5EFF',
    cardBg: '#0E141F',
    cardBorder: '#243044',
    arrowColor: '#12D678',
    divider: '#222F42'
  },
  light: {
    bg: '#EAEFF5',
    roadCasing: '#C7D2E0',
    roadFill: '#FFFFFF',
    traveledFill: '#94A3B8',
    routeGlow: '#93C5FD',
    routeFill: '#1A56DB',
    turnRing: '#FFFFFF',
    turnDot: '#D97706',
    userOuter: '#FFFFFF',
    userInner: '#1A56DB',
    cardBg: '#FFFFFF',
    cardBorder: '#CBD5E1',
    arrowColor: '#1A56DB',
    divider: '#CBD5E1'
  },
  bigArrow: {
    topBg: '#000000',
    bg: '#080C14',
    roadCasing: '#141E30',
    roadFill: '#25354E',
    traveledFill: '#475569',
    routeGlow: '#1742B8',
    routeFill: '#2E7BFF',
    turnRing: '#080C14',
    turnDot: '#FFB020',
    userOuter: '#FFFFFF',
    userInner: '#1E5EFF',
    arrowColor: '#12D678',
    divider: '#1F2C3F'
  },
  gnaviDay: {
    bg: '#EEF2F7',
    roadCasing: '#CBD5E1',
    roadFill: '#FFFFFF',
    traveledFill: '#94A3B8',
    routeGlow: '#1D4ED8',
    routeFill: '#1E5EFF',
    turnRing: '#FFFFFF',
    turnDot: '#FFB020',
    userOuter: '#FFFFFF',
    userInner: '#1A56DB',
    dockBg: '#0E131B',
    dockBorder: '#273449',
    pillBg: '#121822',
    arrowColor: '#FFFFFF'
  },
  gnaviNight: {
    bg: '#070B12',
    roadCasing: '#131D2E',
    roadFill: '#23334B',
    traveledFill: '#475569',
    routeGlow: '#1742B8',
    routeFill: '#2E7BFF',
    turnRing: '#070B12',
    turnDot: '#FFB020',
    userOuter: '#FFFFFF',
    userInner: '#1E5EFF',
    dockBg: '#0B1018',
    dockBorder: '#233046',
    pillBg: '#101620',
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
  var spread = 0.56;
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
    ctx.fillStyle = '#070B12';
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
 * Renders Lane Guidance pill from compact tokens like "L|S|R*".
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

  var cellW = 38;
  var padX = 10;
  var boxW = count * cellW + padX * 2;
  var boxH = 40;
  var startX = Math.round(centerX - boxW / 2);

  drawRoundedRect(ctx, startX, topY, boxW, boxH, 14);
  ctx.fillStyle = '#0D131C';
  ctx.fill();
  ctx.strokeStyle = '#2A374C';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  for (var i = 0; i < count; i++) {
    var token = parts[i];
    var isActive = token.indexOf('*') >= 0;
    var code = token.replace('*', '');
    var cx = startX + padX + i * cellW + cellW / 2;
    var cy = topY + boxH / 2;

    if (i > 0) {
      ctx.strokeStyle = '#212D40';
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(startX + padX + i * cellW, topY + 7);
      ctx.lineTo(startX + padX + i * cellW, topY + boxH - 7);
      ctx.stroke();
    }

    drawManeuverIcon(ctx, code || 'S', cx, cy, 21, isActive ? '#12D678' : '#4B5B73');
  }
}

/**
 * Renders precision dial compass with cardinal ticks and dual-tone North/South needle.
 */
function drawCompassBadge(ctx, cx, cy, headingDeg) {
  ctx.fillStyle = '#111722';
  ctx.beginPath();
  ctx.arc(cx, cy, 22, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = '#2B3A50';
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.arc(cx, cy, 22, 0, Math.PI * 2, false);
  ctx.stroke();

  // Four subtle cardinal ticks around inner bezel
  ctx.strokeStyle = '#3B4C66';
  ctx.lineWidth = 1.5;
  var t;
  for (t = 0; t < 4; t++) {
    var a = t * Math.PI / 2;
    ctx.beginPath();
    ctx.moveTo(cx + Math.cos(a) * 16, cy + Math.sin(a) * 16);
    ctx.lineTo(cx + Math.cos(a) * 20, cy + Math.sin(a) * 20);
    ctx.stroke();
  }

  // North needle rotates counter to heading so it points true North
  var rad = (-(headingDeg || 0) - 90) * Math.PI / 180;
  var nx = cx + Math.cos(rad) * 13;
  var ny = cy + Math.sin(rad) * 13;
  var sx = cx - Math.cos(rad) * 10;
  var sy = cy - Math.sin(rad) * 10;

  ctx.strokeStyle = '#E53935';
  ctx.lineWidth = 3;
  ctx.lineCap = 'round';
  ctx.beginPath();
  ctx.moveTo(cx, cy);
  ctx.lineTo(nx, ny);
  ctx.stroke();

  ctx.strokeStyle = '#8A9BB3';
  ctx.lineWidth = 2.5;
  ctx.beginPath();
  ctx.moveTo(cx, cy);
  ctx.lineTo(sx, sy);
  ctx.stroke();

  ctx.fillStyle = '#F3F6FA';
  ctx.beginPath();
  ctx.arc(cx, cy, 2.5, 0, Math.PI * 2, false);
  ctx.fill();
}

function drawVehicleCursor(ctx, ux, uy, vehType, theme) {
  if (vehType === 1) {
    // Car silhouette with windshield, roof, and tail light strip
    drawRoundedRect(ctx, ux - 13, uy - 24, 26, 48, 9);
    ctx.fillStyle = '#FFFFFF';
    ctx.fill();
    ctx.strokeStyle = '#263244';
    ctx.lineWidth = 2;
    ctx.stroke();

    drawRoundedRect(ctx, ux - 9, uy - 12, 18, 9, 3);
    ctx.fillStyle = '#182232';
    ctx.fill();
    drawRoundedRect(ctx, ux - 8, uy + 7, 16, 6, 3);
    ctx.fillStyle = '#334155';
    ctx.fill();
    ctx.fillStyle = '#E53935';
    ctx.fillRect(ux - 9, uy + 19, 18, 3);
    return;
  }

  if (vehType === 2) {
    // Motorcycle silhouette with handlebars, fairing body, headlight, and rider helmet
    ctx.strokeStyle = '#182232';
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(ux - 15, uy - 8);
    ctx.lineTo(ux + 15, uy - 8);
    ctx.stroke();

    drawRoundedRect(ctx, ux - 7, uy - 21, 14, 42, 6);
    ctx.fillStyle = '#FFFFFF';
    ctx.fill();
    ctx.strokeStyle = '#1E5EFF';
    ctx.lineWidth = 2.5;
    ctx.stroke();

    ctx.fillStyle = '#FFB020';
    ctx.beginPath();
    ctx.arc(ux, uy - 16, 3, 0, Math.PI * 2, false);
    ctx.fill();

    ctx.fillStyle = '#1E5EFF';
    ctx.beginPath();
    ctx.arc(ux, uy - 1, 6, 0, Math.PI * 2, false);
    ctx.fill();
    return;
  }

  ctx.fillStyle = theme.userOuter;
  ctx.beginPath();
  ctx.arc(ux, uy, 18, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = theme.userInner;
  ctx.lineWidth = 2.5;
  ctx.beginPath();
  ctx.arc(ux, uy, 18, 0, Math.PI * 2, false);
  ctx.stroke();

  ctx.fillStyle = theme.userInner;
  ctx.beginPath();
  ctx.moveTo(ux, uy - 11);
  ctx.lineTo(ux + 8, uy + 8);
  ctx.lineTo(ux, uy + 4);
  ctx.lineTo(ux - 8, uy + 8);
  ctx.closePath();
  ctx.fill();
}

function drawSpeedLimitWidget(ctx, cx, topY, speedKmh, limitKmh) {
  var isOver = (typeof limitKmh === 'number' && limitKmh > 0 && speedKmh > limitKmh);

  drawRoundedRect(ctx, cx - 36, topY - 36, 72, 146, 36);
  ctx.fillStyle = '#111722';
  ctx.fill();
  ctx.strokeStyle = isOver ? '#D92D20' : '#293548';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  ctx.fillStyle = '#FFFFFF';
  ctx.beginPath();
  ctx.arc(cx, topY, 29, 0, Math.PI * 2, false);
  ctx.fill();
  ctx.strokeStyle = '#D92D20';
  ctx.lineWidth = 6;
  ctx.beginPath();
  ctx.arc(cx, topY, 26, 0, Math.PI * 2, false);
  ctx.stroke();

  var spdY = topY + 72;
  ctx.fillStyle = isOver ? '#D92D20' : '#1E5EFF';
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
  ctx.lineWidth = mapHeight < 280 ? 11 : 19;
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
    ctx.lineWidth = mapHeight < 280 ? 13 : 20;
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
 * Renders one full frame for Watch Fit 5 Pro (408 x 480).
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

  // Mode 4: HUD Minimal (Pitch-black AMOLED for maximum touring battery life)
  if (activeMode === MODE_HUD_MINIMAL) {
    ctx.fillStyle = '#000000';
    ctx.fillRect(0, 0, WATCH_W, WATCH_H);

    drawRoundedRect(ctx, 48, 16, 312, 40, 20);
    ctx.fillStyle = '#0D131C';
    ctx.fill();
    ctx.strokeStyle = '#243044';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    drawManeuverIcon(ctx, navData.m || 'R', WATCH_W / 2, 134, 108, '#12D678');
    drawSpeedLimitWidget(ctx, 52, 148, spd, lim);
    drawCompassBadge(ctx, 356, 118, hdg);

    if (navData.ln) {
      drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2, 344);
    }

    ctx.fillStyle = '#151D2B';
    ctx.beginPath();
    ctx.arc(62, 434, 24, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.strokeStyle = '#2A374C';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.arc(62, 434, 24, 0, Math.PI * 2, false);
    ctx.stroke();

    ctx.fillStyle = '#151D2B';
    ctx.beginPath();
    ctx.arc(346, 434, 24, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.strokeStyle = '#2A374C';
    ctx.beginPath();
    ctx.arc(346, 434, 24, 0, Math.PI * 2, false);
    ctx.stroke();
    return;
  }

  // Mode 3: GNavi Pro (Auto Day / Night)
  if (activeMode === MODE_GNAVI_PRO) {
    var gt = isNight ? THEMES.gnaviNight : THEMES.gnaviDay;
    drawMapLayer(ctx, navData, gt, 0, 380, true);

    drawRoundedRect(ctx, 46, 16, 316, 42, 21);
    ctx.fillStyle = gt.pillBg;
    ctx.fill();
    ctx.strokeStyle = '#263244';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    drawCompassBadge(ctx, 366, 94, hdg);
    drawSpeedLimitWidget(ctx, 54, 152, spd, lim);

    if (navData.ln) {
      drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2 + 24, 306);
    }

    drawRoundedRect(ctx, 0, 354, WATCH_W, 136, 26);
    ctx.fillStyle = gt.dockBg;
    ctx.fill();
    ctx.strokeStyle = gt.dockBorder;
    ctx.lineWidth = 2;
    ctx.stroke();

    drawManeuverIcon(ctx, navData.m || 'R', 112, 396, 46, gt.arrowColor);

    ctx.fillStyle = '#1A2332';
    ctx.beginPath();
    ctx.arc(44, 404, 22, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.strokeStyle = '#2E3C52';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.arc(44, 404, 22, 0, Math.PI * 2, false);
    ctx.stroke();

    ctx.fillStyle = '#1A2332';
    ctx.beginPath();
    ctx.arc(362, 404, 24, 0, Math.PI * 2, false);
    ctx.fill();
    ctx.strokeStyle = '#2E3C52';
    ctx.beginPath();
    ctx.arc(362, 404, 24, 0, Math.PI * 2, false);
    ctx.stroke();
    return;
  }

  // Mode 2: Big Arrow (Rider Quick-Glance)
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
    ctx.fillStyle = '#0B1018';
    ctx.fill();
    ctx.strokeStyle = '#243044';
    ctx.lineWidth = 1.5;
    ctx.stroke();
    return;
  }

  // Mode 0 (Dark Full) & Mode 1 (Light Full)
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
    drawLaneGuidanceBar(ctx, navData.ln, WATCH_W / 2 + 24, 374);
  }

  drawRoundedRect(ctx, 48, 424, 312, 40, 20);
  ctx.fillStyle = theme.cardBg;
  ctx.fill();
  ctx.strokeStyle = theme.cardBorder;
  ctx.lineWidth = 2;
  ctx.stroke();
}
