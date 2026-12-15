package com.aptechagency.hub;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

public final class HubActivity extends Activity {
    private static final String HOST = "manage.aptechagency.com";
    private static final String START = "https://" + HOST + "/login";
    private static final int PICK_FILES = 1;
    private WebView web;
    private ProgressBar progress;
    private View error;
    private ValueCallback<Uri[]> upload;
    private String retryUrl;

    private static boolean isHub(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
                && HOST.equalsIgnoreCase(uri.getHost()) && uri.getUserInfo() == null
                && (uri.getPort() == -1 || uri.getPort() == 443);
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.hub);
        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                var safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        web = findViewById(R.id.web);
        progress = findViewById(R.id.progress);
        error = findViewById(R.id.error);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.setWebViewClient(new HubClient());
        web.setWebChromeClient(new Chrome());
        web.setDownloadListener((url, agent, disposition, mime, size) ->
                download(Uri.parse(url), agent, disposition, mime));
        findViewById(R.id.refresh).setOnClickListener(v -> {
            if (retryUrl != null) web.loadUrl(retryUrl);
            else if (web.getUrl() == null) web.loadUrl(START);
            else web.reload();
        });
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        if (state == null || web.restoreState(state) == null) web.loadUrl(START);
    }

    private void goBack() {
        if (web.canGoBack()) web.goBack();
        else finish();
    }

    // Legacy Android only. API 33+ uses the registered gesture callback above.
    @SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { goBack(); }

    private boolean navigate(Uri uri) {
        if (isHub(uri)) return false;
        String scheme = uri.getScheme();
        if ("https".equals(scheme) || "mailto".equals(scheme) || "tel".equals(scheme)) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (ActivityNotFoundException missing) {
                Toast.makeText(this, R.string.no_app, Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }

    private final class HubClient extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return request.isForMainFrame() && navigate(request.getUrl());
        }

        @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return navigate(Uri.parse(url));
        }

        @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
            retryUrl = null;
            error.setVisibility(View.GONE);
            progress.setVisibility(View.VISIBLE);
        }

        private void failed(String url) {
            retryUrl = isHub(Uri.parse(url)) ? url : START;
            progress.setVisibility(View.GONE);
            error.setVisibility(View.VISIBLE);
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError problem) {
            if (req.isForMainFrame()) failed(req.getUrl().toString());
        }

        @Override public void onReceivedError(WebView view, int code, String description, String url) {
            if (Build.VERSION.SDK_INT < 23) failed(url);
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override public void onProgressChanged(WebView view, int percent) {
            progress.setProgress(percent);
            if (percent >= 100) progress.setVisibility(View.GONE);
        }

        @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> result,
                                                   FileChooserParams params) {
            if (upload != null) upload.onReceiveValue(null);
            upload = result;
            try {
                startActivityForResult(params.createIntent(), PICK_FILES);
            } catch (ActivityNotFoundException missing) {
                upload.onReceiveValue(null);
                upload = null;
                Toast.makeText(HubActivity.this, R.string.no_app, Toast.LENGTH_SHORT).show();
            }
            return true;
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request, result, intent);
        if (request == PICK_FILES && upload != null) {
            Uri[] files = WebChromeClient.FileChooserParams.parseResult(result, intent);
            if (files != null) {
                for (Uri file : files) {
                    if (file == null || !"content".equals(file.getScheme())) {
                        files = null;
                        break;
                    }
                }
            }
            upload.onReceiveValue(files);
            upload = null;
        }
    }

    private void download(Uri uri, String agent, String disposition, String mime) {
        if (!isHub(uri)) {
            Toast.makeText(this, R.string.download_error, Toast.LENGTH_SHORT).show();
            return;
        }
        String url = uri.toString();
        String name = URLUtil.guessFileName(url, disposition, mime).replace('/', '_').replace('\\', '_');
        try {
            DownloadManager.Request req = new DownloadManager.Request(uri)
                    .setTitle(name).setMimeType(mime)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            if (Build.VERSION.SDK_INT >= 29) {
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
            }
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null) req.addRequestHeader("Cookie", cookies);
            if (agent != null) req.addRequestHeader("User-Agent", agent);
            ((DownloadManager)getSystemService(DOWNLOAD_SERVICE)).enqueue(req);
            Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show();
        } catch (RuntimeException failure) {
            Toast.makeText(this, R.string.download_error, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (retryUrl == null) web.saveState(state);
    }

    @Override protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (upload != null) upload.onReceiveValue(null);
        ((ViewGroup)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
