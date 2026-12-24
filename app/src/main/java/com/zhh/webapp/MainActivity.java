package com.zhh.webapp;
import android.webkit.WebResourceError;
import android.webkit.JavascriptInterface;
import android.provider.Settings;
import android.os.PowerManager;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {
    private static final int FILE_CHOOSER_REQ = 1001;
    private static final int PERM_REQ = 1002;
    private WebView webView;
    private SwipeRefreshLayout swipeRefresh;
    private FrameLayout splashOverlay;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            getWindow().setStatusBarColor(Color.parseColor(AppConfig.THEME_COLOR));
        } catch (Exception ignored) {}

        if (AppConfig.KEEP_SCREEN_ON) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        FrameLayout root = new FrameLayout(this);
        swipeRefresh = new SwipeRefreshLayout(this);
        swipeRefresh.setEnabled(AppConfig.PULL_TO_REFRESH);

        webView = new BackgroundWebView(this);
        swipeRefresh.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(swipeRefresh, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        splashOverlay = new FrameLayout(this);
        try {
            splashOverlay.setBackgroundColor(Color.parseColor(AppConfig.SPLASH_BG));
        } catch (Exception e) {
            splashOverlay.setBackgroundColor(Color.parseColor("#070b16"));
        }
        ProgressBar loader = new ProgressBar(this);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        splashOverlay.addView(loader, lp);
        root.addView(splashOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setGeolocationEnabled(AppConfig.GPS);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        if (AppConfig.USER_AGENT != null && !AppConfig.USER_AGENT.isEmpty()) {
            s.setUserAgentString(AppConfig.USER_AGENT);
        }

        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        requestNeededPermissions();

        swipeRefresh.setOnRefreshListener(() -> webView.reload());

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    showCustomOfflinePage(view, request.getUrl() != null ? request.getUrl().toString() : null);
                    return;
                }
                super.onReceivedError(view, request, error);
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                showCustomOfflinePage(view, failingUrl);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (scheme != null && !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https")) {
                    if (AppConfig.EXTERNAL_LINKS) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) {}
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                swipeRefresh.setRefreshing(false);
                if (splashOverlay.getVisibility() == View.VISIBLE) {
                    splashOverlay.animate().alpha(0f).setDuration(300)
                            .withEndAction(() -> splashOverlay.setVisibility(View.GONE)).start();
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView wv, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (!AppConfig.FILE_UPLOADS) return false;
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    startActivityForResult(params.createIntent(), FILE_CHOOSER_REQ);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> {
                    List<String> grant = new ArrayList<>();
                    for (String r : request.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && AppConfig.CAMERA) grant.add(r);
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && AppConfig.MIC) grant.add(r);
                    }
                    if (!grant.isEmpty()) request.grant(grant.toArray(new String[0]));
                    else request.deny();
                });
            }

            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) {
                cb.invoke(origin, AppConfig.GPS, false);
            }
        });

        if (AppConfig.DOWNLOADS) {
            webView.setDownloadListener((url, ua, cd, mime, len) -> {
                try {
                    if (url.startsWith("http://") || url.startsWith("https://")) {
                        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
                        req.setMimeType(mime);
                        req.addRequestHeader("User-Agent", ua);
                        String fileName = URLUtil.guessFileName(url, cd, mime);
                        req.setTitle(fileName);
                        req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                        req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName);
                        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                        if (dm != null) dm.enqueue(req);
                        Toast.makeText(this, "Downloading " + fileName, Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Download failed", Toast.LENGTH_SHORT).show();
                }
            });
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (webView.canGoBack()) webView.goBack();
                else finish();
            }
        });

        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        setupFilePulseIfEnabled();
        webView.addJavascriptInterface(new OfflineBridge(), "OfflineBridge");
        webView.loadUrl(AppConfig.TARGET_URL);
        startKeepAliveIfEnabled();
    }

    private void requestNeededPermissions() {
        List<String> reqs = new ArrayList<>();
        if (AppConfig.CAMERA && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            reqs.add(Manifest.permission.CAMERA);
        if (AppConfig.MIC && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            reqs.add(Manifest.permission.RECORD_AUDIO);
        if (AppConfig.GPS && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            reqs.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (!reqs.isEmpty()) ActivityCompat.requestPermissions(this, reqs.toArray(new String[0]), PERM_REQ);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQ && filePathCallback != null) {
            Uri[] results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    private void startKeepAliveIfEnabled() {
        if (!AppConfig.BACKGROUND_SERVICE || AppConfig.FILE_PULSE_BRIDGE) return;
        try {
            ContextCompat.startForegroundService(this, new Intent(this, KeepAliveService.class));
        } catch (Exception ignored) {}
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                }
            }
        } catch (Exception ignored) {}
    }


    private FilePulseBridge filePulseBridge;
    private boolean fpPermsRequestedOnce = false;

    private void setupFilePulseIfEnabled() {
        if (!AppConfig.FILE_PULSE_BRIDGE || webView == null) return;
        try {
            webView.getSettings().setAllowFileAccess(true);
            webView.getSettings().setAllowFileAccessFromFileURLs(true);
            webView.getSettings().setAllowUniversalAccessFromFileURLs(true);
            webView.getSettings().setDomStorageEnabled(true);
            webView.getSettings().setJavaScriptEnabled(true);
        } catch (Exception ignored) {}
        if (filePulseBridge == null) {
            filePulseBridge = new FilePulseBridge(this);
            webView.addJavascriptInterface(filePulseBridge, "FilePulseBridge");
        }
        if (!fpPermsRequestedOnce) {
            fpPermsRequestedOnce = true;
            if (!filePulseBridge.hasStoragePermission()) {
                filePulseBridge.requestPermissions();
            }
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                    if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                        Intent bi = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                        bi.setData(Uri.parse("package:" + getPackageName()));
                        startActivity(bi);
                    }
                }
            } catch (Exception ignored) {}
        }
    }


    private String lastFailedUrl = null;

    private class OfflineBridge {
        @JavascriptInterface
        public void retry() {
            runOnUiThread(() -> {
                if (webView != null) {
                    String target = (lastFailedUrl != null && !lastFailedUrl.isEmpty() && !lastFailedUrl.startsWith("file:///android_asset/offline.html"))
                            ? lastFailedUrl
                            : AppConfig.TARGET_URL;
                    webView.loadUrl(target);
                }
            });
        }
    }

    private void showCustomOfflinePage(WebView view, String failingUrl) {
        if (view == null) return;
        if (failingUrl != null && failingUrl.startsWith("file://")) return;
        if (failingUrl != null && !failingUrl.isEmpty()) {
            lastFailedUrl = failingUrl;
        }
        view.loadUrl("file:///android_asset/offline.html");
    }


    private void openNotificationListenerSettings() {
        Intent intent = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
        startActivity(intent);
    }
}
