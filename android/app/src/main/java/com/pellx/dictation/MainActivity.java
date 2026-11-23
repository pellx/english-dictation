package com.pellx.dictation;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;

public final class MainActivity extends Activity {
    private static final String APP_URL = "https://appassets.androidplatform.net/assets/index.html";
    private WebView webView;
    private SpeechServer speechServer;

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(246, 247, 249));
        getWindow().setNavigationBarColor(Color.rgb(246, 247, 249));
        try {
            speechServer = new SpeechServer();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to start embedded speech service", exception);
        }

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(246, 247, 249));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setUserAgentString(settings.getUserAgentString() + " EnglishDictation/1.0");
        webView.addJavascriptInterface(new AppBridge(), "Android");
        webView.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (!"appassets.androidplatform.net".equals(request.getUrl().getHost())) return null;
                if (!"GET".equals(request.getMethod())) return emptyResponse(405);
                String path = request.getUrl().getPath();
                if ("/".equals(path) || "/assets/index.html".equals(path)) {
                    try {
                        return new WebResourceResponse("text/html", "UTF-8", getAssets().open("index.html"));
                    } catch (IOException exception) {
                        return emptyResponse(404);
                    }
                }
                return emptyResponse(404);
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !APP_URL.equals(request.getUrl().toString());
            }
        });
        setContentView(webView);
        webView.loadUrl(APP_URL);
    }

    private static WebResourceResponse emptyResponse(int status) {
        return new WebResourceResponse("text/plain", "UTF-8", status, "Not Found", null,
            new ByteArrayInputStream(new byte[0]));
    }

    @Override protected void onPause() {
        webView.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        webView.onResume();
    }

    @Override public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.removeJavascriptInterface("Android");
            webView.destroy();
        }
        if (speechServer != null) {
            try {
                speechServer.close();
            } catch (IOException ignored) {}
        }
        super.onDestroy();
    }

    private final class AppBridge {
        @JavascriptInterface public int getSpeechPort() {
            return speechServer.getPort();
        }
    }
}
