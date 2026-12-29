import app from '@system.app';
import brightness from '@system.brightness';
import storage from '@system.storage';
import vibrator from '@system.vibrator';
import { createWearBridge } from '../../common/wearengine-shim.js';
import {
  MODE_GNAVI_PRO,
  MODE_NAMES,
  formatDistance,
  formatSummary,
  headingToCardinal,
  maneuverLabel,
  renderNavFrame
} from '../../common/nav-renderer.js';

var STORAGE_KEY_MODE = 'fitnav_mode_v3';

var DEMO_PACKET = {
  t: 'nav',
  src: 'osm',
  m: 'R',
  d: 70,
  st: 'Jalan Malioboro',
  rem: 1600,
  eta: 6,
  arr: '18:20',
  spd: 37,
  lim: 50,
  hdg: 15,
  nt: 0,
  ln: 'L|S|R*',
  cam: [180, 50],
  nm: 'L',
  nd: 130,
  veh: 2,
  rr: 0,
  hap: 0,
  rt: [204, 460, 204, 370, 204, 240, 388, 240],
  rd: [
    [204, 480, 204, 70],
    [16, 240, 396, 240],
    [16, 345, 396, 345],
    [94, 110, 94, 460],
    [314, 110, 314, 460]
  ],
  tp: [204, 240],
  u: [204, 370]
};

function shortManeuverSymbol(code) {
  var symbols = {
    L: '↰', R: '↱', SL: '↖', SR: '↗', HL: '↰', HR: '↱',
    U: '↺', RB: '↻', S: '↑', ARR: '●'
  };
  return symbols[code] || '→';
}

export default {
  data: {
    mode: MODE_GNAVI_PRO,
    hapMode: 1, // 1 = Directional (Kiri 2x, Kanan 3x)
    isIdle: false,
    isRerouting: false,
    isMuted: false,
    showTripSummary: false,
    connectionStatus: 'Siap menerima rute...',
    distanceText: '70 m',
    streetName: 'Jalan Malioboro',
    maneuverSubText: 'Belok kanan',
    summaryText: '6 mnt · 1.6 km · 18:20',
    sourceBadge: 'OSM',
    speedText: '37',
    speedLimitText: '50',
    compassText: 'U · 15°',
    nextTurnText: 'Lalu ↰ 130 m',
    etleAlertText: 'ETLE 180 m · 50',
    tripDistText: '0 km',
    tripDurText: '0 mnt',
    tripAvgText: '0 km/h',
    tripMaxText: '0 km/h',
    showModeToast: false,
    modeToastText: '4. GNavi Pro',
    navState: null
  },

  onInit: function () {
    this.navState = DEMO_PACKET;
    this.wearBridge = null;
    this.keepAwakeTimer = null;
    this.toastTimer = null;
    this.hapticTimers = [];
    this.canvasCtx = null;
    this.lastHapAt = 0;
    this.lastActionTapMs = 0;
    this.loadSavedMode();
  },

  onShow: function () {
    this.initCanvas();
    this.enableKeepScreenOn();
    this.initWearEngine();
    this.redraw();
  },

  onDestroy: function () {
    if (this.keepAwakeTimer) {
      clearInterval(this.keepAwakeTimer);
      this.keepAwakeTimer = null;
    }
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
      this.toastTimer = null;
    }
    this.clearHapticTimers();
    if (this.wearBridge) {
      this.wearBridge.destroy();
    }
    try {
      brightness.setKeepScreenOn({ keepScreenOn: false });
    } catch (e) {
      console.info('[FitNav] setKeepScreenOn(false) ignored: ' + e);
    }
  },

  loadSavedMode: function () {
    var self = this;
    try {
      storage.get({
        key: STORAGE_KEY_MODE,
        default: String(MODE_GNAVI_PRO),
        success: function (val) {
          var parsed = parseInt(val, 10);
          if (!isNaN(parsed) && parsed >= 0 && parsed <= 4) {
            self.mode = parsed;
            self.redraw();
          }
        }
      });
    } catch (e) {
      // Ignore on previewer
    }
  },

  saveModePreference: function (modeVal) {
    try {
      storage.set({
        key: STORAGE_KEY_MODE,
        value: String(modeVal)
      });
    } catch (e) {
      // Ignore on previewer
    }
  },

  initCanvas: function () {
    var el = this.$refs.mapCanvas;
    if (el && el.getContext) {
      this.canvasCtx = el.getContext('2d');
    }
  },

  enableKeepScreenOn: function () {
    var triggerKeepOn = function () {
      try {
        brightness.setKeepScreenOn({
          keepScreenOn: true,
          success: function () {},
          fail: function () {}
        });
      } catch (e) {}
    };
    triggerKeepOn();
    this.keepAwakeTimer = setInterval(triggerKeepOn, 15000);
  },

  initWearEngine: function () {
    var self = this;
    this.wearBridge = createWearBridge({
      onReady: function (isRealSdk) {
        self.connectionStatus = isRealSdk
          ? 'Terhubung Wear Engine'
          : 'Mode Previewer (Demo)';
        if (isRealSdk) {
          self.isIdle = true;
          self.wearBridge.sendJson({ t: 'cmd', act: 'ready', w: 408, h: 480, v: 3 });
        }
      },
      onPacket: function (pkt) {
        self.handlePacket(pkt);
      },
      onError: function (code) {
        self.connectionStatus = 'Wear Engine: ' + code;
      }
    });
    this.wearBridge.init();
  },

  handlePacket: function (pkt) {
    if (!pkt || !pkt.t) {
      return;
    }

    if (pkt.t === 'cfg') {
      if (typeof pkt.mode === 'number' && pkt.mode >= 0 && pkt.mode <= 4) {
        this.mode = pkt.mode;
        this.saveModePreference(this.mode);
        this.flashModeToast();
      }
      if (typeof pkt.hapMode === 'number') {
        this.hapMode = pkt.hapMode;
      }
      if (typeof pkt.veh === 'number' && this.navState) {
        this.navState.veh = pkt.veh;
      }
      if (typeof pkt.nt === 'number' && this.navState) {
        this.navState.nt = pkt.nt;
      }
      if (typeof pkt.muted === 'number') {
        this.isMuted = (pkt.muted === 1);
      }
      this.redraw();
      return;
    }

    if (pkt.t === 'sum') {
      this.isIdle = true;
      this.isRerouting = false;
      this.showTripSummary = true;
      this.tripDistText = formatDistance(pkt.dist || 0);
      this.tripDurText = Math.max(1, Math.round(pkt.dur || 1)) + ' mnt';
      this.tripAvgText = Math.round(pkt.avg || 0) + ' km/h';
      this.tripMaxText = Math.round(pkt.max || 0) + ' km/h';
      this.playDirectionalHaptic(4);
      return;
    }

    if (pkt.t === 'idle') {
      this.isIdle = true;
      this.isRerouting = false;
      this.connectionStatus = 'Navigasi selesai';
      return;
    }

    if (pkt.t === 'nav') {
      this.isIdle = false;
      this.showTripSummary = false;
      this.navState = pkt;
      this.distanceText = formatDistance(pkt.d);
      this.streetName = pkt.st || 'Ikuti rute';
      this.maneuverSubText = maneuverLabel(pkt.m);
      this.summaryText = formatSummary(pkt.rem, pkt.eta, pkt.arr);
      this.sourceBadge = (pkt.src === 'gmaps') ? 'GMAPS' : 'OSM';
      this.speedText = String(typeof pkt.spd === 'number' ? Math.round(pkt.spd) : 0);
      this.speedLimitText = String(typeof pkt.lim === 'number' && pkt.lim > 0 ? Math.round(pkt.lim) : 50);
      this.isRerouting = (pkt.rr === 1);

      var deg = typeof pkt.hdg === 'number' ? Math.round(pkt.hdg) : 0;
      this.compassText = headingToCardinal(deg) + ' · ' + deg + '°';

      if (pkt.cam && pkt.cam.length >= 2) {
        this.etleAlertText = 'ETLE ' + formatDistance(pkt.cam[0]) + ' · ' + pkt.cam[1];
      } else {
        this.etleAlertText = '';
      }

      if (pkt.nm && typeof pkt.nd === 'number' && pkt.nd > 0) {
        this.nextTurnText = 'Lalu ' + shortManeuverSymbol(pkt.nm) + ' ' + formatDistance(pkt.nd);
      } else {
        this.nextTurnText = '';
      }

      var hapCode = typeof pkt.hap === 'number' ? pkt.hap : (pkt.vib || 0);
      if (hapCode > 0) {
        this.playDirectionalHaptic(hapCode);
      }
      this.redraw();
    }
  },

  clearHapticTimers: function () {
    for (var i = 0; i < this.hapticTimers.length; i++) {
      clearTimeout(this.hapticTimers[i]);
    }
    this.hapticTimers = [];
  },

  vibrateOnce: function (modeStr) {
    try {
      vibrator.vibrate({ mode: modeStr });
    } catch (e) {}
  },

  /**
   * Directional Haptics (membedakan arah tanpa melihat layar saat naik motor):
   *   1 = Kiri (2x short), 2 = Kanan (3x short), 3 = ETLE/Overspeed (1x long),
   *   4 = Sampai (short + long), 5 = Re-route (2x long)
   */
  playDirectionalHaptic: function (hapCode) {
    if (this.hapMode === 0) {
      return;
    }
    var now = Date.now();
    if (now - this.lastHapAt < 4000) {
      return;
    }
    this.lastHapAt = now;
    this.clearHapticTimers();

    var self = this;
    if (this.hapMode === 2) {
      this.vibrateOnce(hapCode >= 3 ? 'long' : 'short');
      return;
    }

    if (hapCode === 1) {
      // Belok Kiri: 2 ketukan cepat
      this.vibrateOnce('short');
      this.hapticTimers.push(setTimeout(function () { self.vibrateOnce('short'); }, 220));
    } else if (hapCode === 2) {
      // Belok Kanan: 3 ketukan cepat
      this.vibrateOnce('short');
      this.hapticTimers.push(setTimeout(function () { self.vibrateOnce('short'); }, 180));
      this.hapticTimers.push(setTimeout(function () { self.vibrateOnce('short'); }, 360));
    } else if (hapCode === 3) {
      // ETLE / Overspeed
      this.vibrateOnce('long');
    } else if (hapCode === 4) {
      // Sampai tujuan
      this.vibrateOnce('short');
      this.hapticTimers.push(setTimeout(function () { self.vibrateOnce('long'); }, 260));
    } else if (hapCode >= 5) {
      // Re-route
      this.vibrateOnce('long');
      this.hapticTimers.push(setTimeout(function () { self.vibrateOnce('long'); }, 450));
    }
  },

  onToggleMute: function () {
    // Guard prevents the parent stack onclick from also cycling display mode.
    this.lastActionTapMs = Date.now();
    this.isMuted = !this.isMuted;
    this.modeToastText = this.isMuted ? 'Suara HP: Bisu' : 'Suara HP: Aktif';
    this.showModeToast = true;
    var self = this;
    if (this.toastTimer) { clearTimeout(this.toastTimer); }
    this.toastTimer = setTimeout(function () { self.showModeToast = false; }, 1400);

    if (this.wearBridge) {
      this.wearBridge.sendJson({ t: 'cmd', act: 'mute', muted: this.isMuted ? 1 : 0 });
    }
  },

  onStopNavigation: function () {
    this.lastActionTapMs = Date.now();
    this.isIdle = true;
    this.isRerouting = false;
    this.connectionStatus = 'Navigasi dihentikan dari jam';
    if (this.wearBridge) {
      this.wearBridge.sendJson({ t: 'cmd', act: 'stop' });
    }
  },

  onTapScreen: function () {
    if (Date.now() - this.lastActionTapMs < 350) {
      return;
    }
    if (this.showTripSummary) {
      this.showTripSummary = false;
      this.isIdle = true;
      return;
    }
    if (this.isIdle) {
      this.isIdle = false;
      this.redraw();
      return;
    }

    // Ketuk layar untuk ganti ke 5 mode: Peta Penuh -> Peta Terang -> Panah Besar -> GNavi Pro -> HUD Minimal
    this.mode = (this.mode + 1) % 5;
    this.saveModePreference(this.mode);
    this.flashModeToast();
    this.redraw();

    if (this.wearBridge) {
      this.wearBridge.sendJson({ t: 'cmd', act: 'mode', mode: this.mode });
    }
  },

  flashModeToast: function () {
    var self = this;
    this.modeToastText = MODE_NAMES[this.mode] || 'Mode Peta';
    this.showModeToast = true;
    if (this.toastTimer) {
      clearTimeout(this.toastTimer);
    }
    this.toastTimer = setTimeout(function () {
      self.showModeToast = false;
    }, 1600);
  },

  onSwipe: function (e) {
    if (e && e.direction === 'right') {
      app.terminate();
    }
  },

  redraw: function () {
    if (!this.canvasCtx) {
      this.initCanvas();
    }
    if (this.canvasCtx && this.navState) {
      renderNavFrame(this.canvasCtx, this.navState, this.mode);
    }
  }
};
