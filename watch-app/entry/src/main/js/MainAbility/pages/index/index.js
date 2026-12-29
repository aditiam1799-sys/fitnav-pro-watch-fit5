import app from '@system.app';
import brightness from '@system.brightness';
import vibrator from '@system.vibrator';
import { createWearBridge } from '../../common/wearengine-shim.js';
import {
  MODE_GNAVI_PRO,
  MODE_NAMES,
  formatDistance,
  formatSummary,
  maneuverLabel,
  renderNavFrame
} from '../../common/nav-renderer.js';

// Paket demo bawaan GNavi + EZ Maps untuk pengujian di DevEco Studio Previewer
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
  nm: 'L',
  nd: 130,
  veh: 1,
  rr: 0,
  vib: 0,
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
    L: '↰',
    R: '↱',
    SL: '↖',
    SR: '↗',
    HL: '↰',
    HR: '↱',
    U: '↺',
    RB: '↻',
    S: '↑',
    ARR: '●'
  };
  return symbols[code] || '→';
}

export default {
  data: {
    mode: MODE_GNAVI_PRO,
    isIdle: false,
    isRerouting: false,
    connectionStatus: 'Siap menerima rute...',
    distanceText: '70 m',
    streetName: 'Jalan Malioboro',
    maneuverSubText: 'Belok kanan',
    summaryText: '6 mnt · 1.6 km · 18:20',
    sourceBadge: 'OSM',
    speedText: '37',
    speedLimitText: '50',
    nextTurnText: 'Lalu ↰ 130 m',
    showModeToast: false,
    modeToastText: '4. GNavi Pro',
    navState: null
  },

  onInit: function () {
    this.navState = DEMO_PACKET;
    this.wearBridge = null;
    this.keepAwakeTimer = null;
    this.toastTimer = null;
    this.canvasCtx = null;
    this.lastVibAt = 0;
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
    if (this.wearBridge) {
      this.wearBridge.destroy();
    }
    try {
      brightness.setKeepScreenOn({ keepScreenOn: false });
    } catch (e) {
      console.info('[FitNav] setKeepScreenOn(false) ignored: ' + e);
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
      } catch (e) {
        // Ignore on previewer
      }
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
          self.wearBridge.sendJson({ t: 'cmd', act: 'ready', w: 408, h: 480 });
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
      if (typeof pkt.mode === 'number' && pkt.mode >= 0 && pkt.mode <= 3) {
        this.mode = pkt.mode;
        this.flashModeToast();
      }
      if (typeof pkt.veh === 'number' && this.navState) {
        this.navState.veh = pkt.veh;
      }
      this.redraw();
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
      this.navState = pkt;
      this.distanceText = formatDistance(pkt.d);
      this.streetName = pkt.st || 'Ikuti rute';
      this.maneuverSubText = maneuverLabel(pkt.m);
      this.summaryText = formatSummary(pkt.rem, pkt.eta, pkt.arr);
      this.sourceBadge = (pkt.src === 'gmaps') ? 'GMAPS' : 'OSM';
      this.speedText = String(typeof pkt.spd === 'number' ? Math.round(pkt.spd) : 0);
      this.speedLimitText = String(typeof pkt.lim === 'number' && pkt.lim > 0 ? Math.round(pkt.lim) : 50);
      this.isRerouting = (pkt.rr === 1);

      if (pkt.nm && typeof pkt.nd === 'number' && pkt.nd > 0) {
        this.nextTurnText = 'Lalu ' + shortManeuverSymbol(pkt.nm) + ' ' + formatDistance(pkt.nd);
      } else {
        this.nextTurnText = '';
      }

      if (pkt.vib && pkt.vib > 0) {
        this.triggerTurnVibration(pkt.vib);
      }
      this.redraw();
    }
  },

  triggerTurnVibration: function (level) {
    var now = Date.now();
    if (now - this.lastVibAt < 4000) {
      return;
    }
    this.lastVibAt = now;
    try {
      vibrator.vibrate({
        mode: level >= 2 ? 'long' : 'short'
      });
    } catch (e) {
      console.info('[FitNav] vibrator skipped: ' + e);
    }
  },

  onStopNavigation: function () {
    this.isIdle = true;
    this.isRerouting = false;
    this.connectionStatus = 'Navigasi dihentikan dari jam';
    if (this.wearBridge) {
      this.wearBridge.sendJson({ t: 'cmd', act: 'stop' });
    }
  },

  onTapScreen: function () {
    if (this.isIdle) {
      this.isIdle = false;
      this.redraw();
      return;
    }

    // Ketuk layar untuk ganti ke 4 mode: Peta Penuh -> Peta Terang -> Panah Besar -> GNavi Pro
    this.mode = (this.mode + 1) % 4;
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
