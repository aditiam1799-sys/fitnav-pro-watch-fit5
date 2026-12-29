/**
 * FitNav Pro — Wear Engine Wrapper untuk HarmonyOS Lite Wearable (Huawei Watch Fit 5 Pro)
 *
 * CARA AKTIFKAN DI PERANGKAT ASLI:
 * 1. Unduh Huawei Wear Engine SDK (Lite Wearable JS) dari Huawei Developer Portal.
 * 2. Salin file resmi `wearengine.js` ke folder yang sama (`common/wearengine.js`).
 * 3. Ubah `USE_OFFICIAL_SDK = true` dan isi `PEER_PKG_NAME` + `PEER_FINGERPRINT`
 *    sesuai aplikasi Android Companion Anda.
 *
 * Saat `USE_OFFICIAL_SDK = false`, modul ini berjalan dalam mode Previewer/Mock
 * agar aplikasi langsung bisa diuji di DevEco Studio Previewer tanpa error.
 */

// Uncomment baris di bawah setelah menyalin wearengine.js resmi dari Huawei Developer:
// import { P2pClient, Message, Builder } from './wearengine.js';

var USE_OFFICIAL_SDK = false;

// Ganti dengan package name & SHA-256 fingerprint keystore Android Companion Anda
export var WEAR_CONFIG = {
  PEER_PKG_NAME: 'com.fitnav.pro',
  PEER_FINGERPRINT: 'REPLACE_WITH_ANDROID_SHA256_FINGERPRINT_NO_COLONS'
};

export function createWearBridge(callbacks) {
  var p2pClient = null;
  var registered = false;

  function safeLog(msg) {
    console.info('[FitNav-Wear] ' + msg);
  }

  function init() {
    if (!USE_OFFICIAL_SDK) {
      safeLog('Running in Previewer/Demo mode (set USE_OFFICIAL_SDK=true after adding wearengine.js)');
      if (callbacks && callbacks.onReady) {
        callbacks.onReady(false);
      }
      return;
    }

    try {
      // eslint-disable-next-line no-undef
      p2pClient = new P2pClient();
      p2pClient.setPeerPkgName(WEAR_CONFIG.PEER_PKG_NAME);
      p2pClient.setPeerFingerPrint(WEAR_CONFIG.PEER_FINGERPRINT);

      p2pClient.registerReceiver({
        onSuccess: function () {
          registered = true;
          safeLog('Wear Engine receiver registered');
          if (callbacks && callbacks.onReady) {
            callbacks.onReady(true);
          }
        },
        onFailure: function () {
          safeLog('Wear Engine registerReceiver failed');
          if (callbacks && callbacks.onError) {
            callbacks.onError('REGISTER_FAILED');
          }
        },
        onReceiveMessage: function (data) {
          if (!data || !data.message) {
            return;
          }
          try {
            var payload = JSON.parse(data.message);
            if (callbacks && callbacks.onPacket) {
              callbacks.onPacket(payload);
            }
          } catch (err) {
            safeLog('Invalid JSON packet: ' + err);
          }
        }
      });
    } catch (e) {
      safeLog('Wear Engine init error: ' + e);
      if (callbacks && callbacks.onError) {
        callbacks.onError('INIT_ERROR');
      }
    }
  }

  function sendJson(obj) {
    if (!USE_OFFICIAL_SDK || !p2pClient || !registered) {
      return;
    }
    try {
      var text = JSON.stringify(obj);
      // eslint-disable-next-line no-undef
      var msg = new Message();
      // eslint-disable-next-line no-undef
      var builder = new Builder();
      builder.setDescription(text);
      msg.builder = builder;

      p2pClient.send(msg, {
        onSuccess: function () {
          safeLog('Sent cmd to phone: ' + text);
        },
        onFailure: function () {
          safeLog('Failed sending cmd to phone');
        },
        onSendResult: function (res) {
          safeLog('Send result code: ' + (res && res.code));
        }
      });
    } catch (e) {
      safeLog('sendJson exception: ' + e);
    }
  }

  function destroy() {
    if (USE_OFFICIAL_SDK && p2pClient && registered) {
      try {
        p2pClient.unregisterReceiver({
          onSuccess: function () {
            registered = false;
            safeLog('Wear Engine receiver unregistered');
          },
          onFailure: function () {
            safeLog('Failed to unregister receiver');
          }
        });
      } catch (e) {
        safeLog('destroy error: ' + e);
      }
    }
  }

  return {
    init: init,
    sendJson: sendJson,
    destroy: destroy,
    isSdkEnabled: function () {
      return USE_OFFICIAL_SDK;
    }
  };
}
