package com.topbasketball.incheon;

import android.annotation.SuppressLint;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {

    private WebView webView;
    // ★ PC 크롬 주소창 끝자리가 MZRgbLhw와 다르면 아래 따옴표 안의 주소를 PC 주소로 교체하세요
    private static final String WEB_APP_URL = "https://script.google.com/macros/s/AKfycbw6Jz6lhCtzz_25Lnr3tiQX8THMqUy1wVzFAIlEtCGgH0ak7AsRlv2YhAz0Y_MZRgbLhw/exec";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.parseColor("#090d16"));
        window.setNavigationBarColor(Color.parseColor("#030712"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#090d16"));
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        String defaultUA = settings.getUserAgentString();
        settings.setUserAgentString(defaultUA.replace("; wv", ""));

        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        // ★ 갤러리(Pictures/TOP배차표) 원버튼 직통 저장 브릿지 등록
        webView.addJavascriptInterface(new AndroidDownloader(this), "AndroidDownloader");

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String url = uri.toString();

                if (url.startsWith("http://") || url.startsWith("https://")) {
                    if (url.contains("open.kakao.com")) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, uri));
                        } catch (Exception ignored) {}
                        return true;
                    }
                    return false;
                }

                // 카카오톡 앱 호출(kakaotalk:// 또는 intent://) 연결
                try {
                    Intent intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                    startActivity(intent);
                } catch (Exception ignored) {}
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                // 출석부 본문(warning-bar-table)은 건드리지 않고 상단 배너(warning)만 안전하게 숨김
                view.evaluateJavascript(
                    "(function(){" +
                    "  var w = document.getElementById('warning');" +
                    "  if(w) w.style.display='none';" +
                    "})();", null
                );
            }
        });

        webView.clearCache(true);
        webView.loadUrl(WEB_APP_URL);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                webView.evaluateJavascript(
                    "if(typeof window.dispatchEvent === 'function') { window.dispatchEvent(new PopStateEvent('popstate')); }",
                    null
                );
            }
        });
    }

    public static class AndroidDownloader {
        private final Context context;

        public AndroidDownloader(Context context) {
            this.context = context.getApplicationContext();
        }

        @JavascriptInterface
        public String saveDataUrlToPhone(String dataUrl, String fileName) {
            try {
                if (dataUrl == null || dataUrl.isEmpty()) {
                    return "ERR:이미지 데이터가 비어 있습니다.";
                }
                int commaIdx = dataUrl.indexOf(',');
                if (commaIdx < 0 || commaIdx + 1 >= dataUrl.length()) {
                    return "ERR:이미지 데이터 형식이 올바르지 않습니다.";
                }
                String base64Part = dataUrl.substring(commaIdx + 1);
                byte[] bytes = Base64.decode(base64Part, Base64.DEFAULT);

                String rawName = (fileName == null || fileName.trim().isEmpty())
                        ? ("TOP_배차표_" + System.currentTimeMillis() + ".png")
                        : fileName.trim();
                String safeName = rawName.replaceAll("[\\\\/:*?\"<>|]", "_");
                if (!safeName.toLowerCase(Locale.ROOT).endsWith(".png")) {
                    safeName = safeName + ".png";
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.Images.Media.DISPLAY_NAME, safeName);
                    values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                    values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TOP배차표");
                    values.put(MediaStore.Images.Media.IS_PENDING, 1);

                    Uri uri = context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) {
                        return "ERR:갤러리 저장 경로 생성 실패";
                    }

                    OutputStream out = null;
                    try {
                        out = context.getContentResolver().openOutputStream(uri);
                        if (out == null) {
                            context.getContentResolver().delete(uri, null, null);
                            return "ERR:파일 쓰기 실패";
                        }
                        out.write(bytes);
                        out.flush();
                    } finally {
                        if (out != null) {
                            try { out.close(); } catch (Exception ignored) {}
                        }
                    }

                    ContentValues doneValues = new ContentValues();
                    doneValues.put(MediaStore.Images.Media.IS_PENDING, 0);
                    context.getContentResolver().update(uri, doneValues, null, null);
                } else {
                    File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
                    File dir = new File(picturesDir, "TOP배차표");
                    if (!dir.exists()) {
                        dir.mkdirs();
                    }
                    File outFile = new File(dir, safeName);
                    FileOutputStream fos = null;
                    try {
                        fos = new FileOutputStream(outFile);
                        fos.write(bytes);
                        fos.flush();
                    } finally {
                        if (fos != null) {
                            try { fos.close(); } catch (Exception ignored) {}
                        }
                    }
                    MediaScannerConnection.scanFile(
                            context,
                            new String[]{ outFile.getAbsolutePath() },
                            new String[]{ "image/png" },
                            null
                    );
                }
                return "OK";
            } catch (Exception e) {
                String msg = (e.getMessage() != null) ? e.getMessage() : e.getClass().getSimpleName();
                return "ERR:" + msg;
            }
        }
    }
}
