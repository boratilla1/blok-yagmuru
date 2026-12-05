# Blok Yağmuru – Android

The game (`app/src/main/assets/www/index.html`) runs in a fullscreen WebView with AdMob interstitials.

* `BlokYagmuru-test-reklam.apk`: Google's test ads, safe to tap.
* `BlokYagmuru.apk` and `BlokYagmuru-playstore.aab`: real ads. Never tap your own real ads.

Every push to `main` builds all three (Actions → latest run → Artifacts).
Needs repository secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD`.
