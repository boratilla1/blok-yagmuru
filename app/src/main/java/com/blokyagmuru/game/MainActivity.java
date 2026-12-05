package com.blokyagmuru.game;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fullscreen portrait WebView running the game from assets/www, plus AdMob.
 * The game calls window.AndroidAds.isReady() / showInterstitial(); when the ad closes
 * (or can't be shown) we call window.__adDone() so the game shows its game-over screen.
 */
public class MainActivity extends Activity {
    private static final long RETRY_MS = 30_000;

    private WebView web;
    private ConsentInformation consent;
    private final AtomicBoolean adsStarted = new AtomicBoolean(false);
    private volatile InterstitialAd interstitial;
    private boolean loading;
    private final Runnable retryLoad = this::loadAd;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);                 // coins, costumes, drawing
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient());
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setBackgroundColor(0xFFEEF2EC);
        web.addJavascriptInterface(new AdsBridge(), "AndroidAds");
        setContentView(web);
        hideBars();
        web.loadUrl("file:///android_asset/www/index.html");

        // Privacy consent (Google UMP). Shows a form only where the law requires it.
        consent = UserMessagingPlatform.getConsentInformation(this);
        ConsentRequestParameters params = new ConsentRequestParameters.Builder().build();
        consent.requestConsentInfoUpdate(this, params,
                () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, formError -> {
                    notifyPrivacy();
                    if (consent.canRequestAds()) startAds();
                }),
                requestError -> {
                    if (consent.canRequestAds()) startAds();
                });
        if (consent.canRequestAds()) startAds();      // consent already given in an earlier session
    }

    /** Lets the game redraw its menu once we know whether the privacy button is needed. */
    private void notifyPrivacy() {
        if (web != null) web.evaluateJavascript("window.__privacyChanged&&window.__privacyChanged()", null);
    }

    private void startAds() {
        if (adsStarted.getAndSet(true)) return;
        new Thread(() -> MobileAds.initialize(this, status -> runOnUiThread(this::loadAd))).start();
    }

    private void loadAd() {
        if (loading || interstitial != null || isFinishing()) return;
        loading = true;
        InterstitialAd.load(this, BuildConfig.AD_UNIT_INTERSTITIAL, new AdRequest.Builder().build(),
                new InterstitialAdLoadCallback() {
                    @Override
                    public void onAdLoaded(InterstitialAd ad) {
                        loading = false;
                        interstitial = ad;
                    }

                    @Override
                    public void onAdFailedToLoad(LoadAdError error) {
                        loading = false;
                        interstitial = null;
                        if (web != null) web.postDelayed(retryLoad, RETRY_MS);
                    }
                });
    }

    private void adFinished() {
        if (web != null) web.evaluateJavascript("window.__adDone&&window.__adDone()", null);
        loadAd();                                      // get the next one ready
    }

    /** Methods the game can call from JavaScript (they arrive on a background thread). */
    private class AdsBridge {
        /** True where the law requires a way to change ad consent (EEA, UK, Switzerland). */
        @JavascriptInterface
        public boolean privacyRequired() {
            return consent != null && consent.getPrivacyOptionsRequirementStatus()
                    == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
        }

        @JavascriptInterface
        public void showPrivacy() {
            runOnUiThread(() -> UserMessagingPlatform.showPrivacyOptionsForm(MainActivity.this, formError -> hideBars()));
        }

        @JavascriptInterface
        public boolean isReady() {
            return interstitial != null;
        }

        @JavascriptInterface
        public void showInterstitial() {
            runOnUiThread(() -> {
                InterstitialAd ad = interstitial;
                if (ad == null) { adFinished(); return; }
                interstitial = null;
                ad.setFullScreenContentCallback(new FullScreenContentCallback() {
                    @Override
                    public void onAdDismissedFullScreenContent() {
                        hideBars();
                        adFinished();
                    }

                    @Override
                    public void onAdFailedToShowFullScreenContent(AdError error) {
                        adFinished();
                    }
                });
                ad.show(MainActivity.this);
            });
        }
    }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) hideBars();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeCallbacks(retryLoad);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
