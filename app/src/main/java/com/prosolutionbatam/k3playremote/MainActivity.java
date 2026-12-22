package com.prosolutionbatam.k3playremote;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "k3play_remote_prefs";
    private static final String KEY_LAST_IP = "last_ip";
    private static final String KEY_LAST_MAC = "last_mac";

    private static final int REQ_CAMERA = 1001;
    private static final int REQ_FILE_CHOOSER = 1002;
    private static final int REQ_FILE_CHOOSER_LEGACY = 1003;

    private static final String LOCAL_ASSET_URL = "file:///android_asset/index.html";

    private FrameLayout webviewContainer;
    private ScrollView landingOverlay;
    private SwipeRefreshLayout swipeRefresh;
    private WebView webView;
    private ProgressBar progressBar;
    private TextView btnCloseSession;
    private EditText inputIp;
    private EditText inputMac;
    private TextView tvDeviceInfo;

    private SharedPreferences prefs;
    private ExecutorService netExecutor;
    private Handler mainHandler;

    private ValueCallback<Uri[]> filePathCallbackLollipop;
    private ValueCallback<Uri> filePathCallbackLegacy;
    private boolean sessionActive = false;
    private boolean isExternalWebRemote = false;

    // For compact draggable Close Sesi pill
    private float pillDownX, pillDownY;
    private float pillStartRawX, pillStartRawY;
    private boolean pillDragging = false;

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        netExecutor = Executors.newCachedThreadPool();
        mainHandler = new Handler(Looper.getMainLooper());

        webviewContainer = findViewById(R.id.webviewContainer);
        landingOverlay = findViewById(R.id.landingOverlay);
        swipeRefresh = findViewById(R.id.swipeRefresh);
        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.webProgressBar);
        btnCloseSession = findViewById(R.id.btnCloseSession);
        inputIp = findViewById(R.id.inputIp);
        inputMac = findViewById(R.id.inputMac);
        tvDeviceInfo = findViewById(R.id.tvDeviceInfo);

        Button btnScanQr = findViewById(R.id.btnScanQr);
        Button btnConnectLocal = findViewById(R.id.btnConnectLocal);
        Button btnOpenDemo = findViewById(R.id.btnOpenDemo);

        tvDeviceInfo.setText("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") • Offline LAN + Bridge");

        // Restore previously used values only if user saved them
        String savedIp = prefs.getString(KEY_LAST_IP, "");
        String savedMac = prefs.getString(KEY_LAST_MAC, "");
        if (!TextUtils.isEmpty(savedIp)) inputIp.setText(savedIp);
        if (!TextUtils.isEmpty(savedMac)) inputMac.setText(savedMac);

        configureWebView();
        configureSwipeRefresh();
        configureDraggableCloseButton();

        btnScanQr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestCameraAndScan();
            }
        });

        btnConnectLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String ip = cleanIp(inputIp.getText().toString().trim());
                String mac = inputMac.getText().toString().trim();
                if (TextUtils.isEmpty(ip)) {
                    Toast.makeText(MainActivity.this, "Isi IP STB terlebih dahulu atau gunakan Mode Demo", Toast.LENGTH_SHORT).show();
                    return;
                }
                prefs.edit().putString(KEY_LAST_IP, ip).putString(KEY_LAST_MAC, mac).apply();
                openLocalRemote(ip, mac, "bridge");
            }
        });

        btnOpenDemo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openLocalRemote("", "", "mock");
            }
        });
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void configureWebView() {
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setSupportZoom(false);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);

        try {
            ws.setAllowFileAccessFromFileURLs(true);
            ws.setAllowUniversalAccessFromFileURLs(true);
        } catch (Throwable ignored) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
            try {
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
            } catch (Throwable ignored) {
            }
        }
        CookieManager.getInstance().setAcceptCookie(true);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url == null) return false;
                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("file://")) {
                    return false;
                }
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    startActivity(intent);
                    return true;
                } catch (Exception e) {
                    return true;
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                swipeRefresh.setRefreshing(false);
                progressBar.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                swipeRefresh.setRefreshing(false);
                progressBar.setVisibility(View.GONE);
                Toast.makeText(MainActivity.this, "Gagal memuat halaman: " + description, Toast.LENGTH_SHORT).show();
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                } else {
                    progressBar.setVisibility(View.GONE);
                }
            }

            @Override
            public boolean onJsAlert(WebView view, String url, String message, final JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                result.confirm();
                            }
                        })
                        .setCancelable(false)
                        .show();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView view, String url, String message, final JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("Ya", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                result.confirm();
                            }
                        })
                        .setNegativeButton("Batal", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                result.cancel();
                            }
                        })
                        .setCancelable(false)
                        .show();
                return true;
            }

            // Android 5.0+ file chooser
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams) {
                if (filePathCallbackLollipop != null) {
                    filePathCallbackLollipop.onReceiveValue(null);
                }
                filePathCallbackLollipop = filePathCallback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(intent, "Pilih File CSV/JSON"), REQ_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    filePathCallbackLollipop = null;
                    Toast.makeText(MainActivity.this, "Tidak ada file manager tersedia", Toast.LENGTH_SHORT).show();
                    return false;
                }
                return true;
            }

            // Android 4.4.4 (KitKat API 19) legacy file chooser
            @SuppressWarnings("unused")
            public void openFileChooser(ValueCallback<Uri> uploadMsg, String acceptType, String capture) {
                filePathCallbackLegacy = uploadMsg;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "Pilih File CSV/JSON"), REQ_FILE_CHOOSER_LEGACY);
                } catch (ActivityNotFoundException e) {
                    filePathCallbackLegacy = null;
                    Toast.makeText(MainActivity.this, "Tidak ada file manager tersedia", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void configureSwipeRefresh() {
        swipeRefresh.setColorSchemeColors(0xFF14B8A6, 0xFFF59E0B);
        swipeRefresh.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                webView.reload();
            }
        });
        // Prevent accidental pull-to-refresh while scrolling inside WebView
        webView.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            @Override
            public void onScrollChanged() {
                swipeRefresh.setEnabled(webView.getScrollY() == 0);
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")
    private void configureDraggableCloseButton() {
        btnCloseSession.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                int action = event.getAction();
                if (action == MotionEvent.ACTION_DOWN) {
                    pillDownX = v.getX() - event.getRawX();
                    pillDownY = v.getY() - event.getRawY();
                    pillStartRawX = event.getRawX();
                    pillStartRawY = event.getRawY();
                    pillDragging = false;
                    return true;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    float dx = Math.abs(event.getRawX() - pillStartRawX);
                    float dy = Math.abs(event.getRawY() - pillStartRawY);
                    if (dx > 12 || dy > 12) {
                        pillDragging = true;
                        float newX = event.getRawX() + pillDownX;
                        float newY = event.getRawY() + pillDownY;
                        int maxX = Math.max(0, webviewContainer.getWidth() - v.getWidth());
                        int maxY = Math.max(0, webviewContainer.getHeight() - v.getHeight());
                        if (newX < 0) newX = 0;
                        if (newY < 0) newY = 0;
                        if (newX > maxX) newX = maxX;
                        if (newY > maxY) newY = maxY;
                        v.setX(newX);
                        v.setY(newY);
                    }
                    return true;
                } else if (action == MotionEvent.ACTION_UP) {
                    if (!pillDragging) {
                        confirmCloseSession();
                    }
                    return true;
                }
                return false;
            }
        });
    }

    private void confirmCloseSession() {
        new AlertDialog.Builder(this)
                .setTitle("Tutup Sesi")
                .setMessage("Keluar dari sesi room aktif dan kembali ke layar awal?")
                .setPositiveButton("Close Sesi", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        closeSession();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void closeSession() {
        sessionActive = false;
        isExternalWebRemote = false;
        webView.stopLoading();
        webView.loadUrl("about:blank");
        webView.clearHistory();
        webviewContainer.setVisibility(View.GONE);
        landingOverlay.setVisibility(View.VISIBLE);
    }

    private void openLocalRemote(String ip, String mac, String mode) {
        try {
            StringBuilder url = new StringBuilder(LOCAL_ASSET_URL);
            url.append("?mode=").append(URLEncoder.encode(mode, "UTF-8"));
            if (!TextUtils.isEmpty(ip)) {
                url.append("&ip=").append(URLEncoder.encode(ip, "UTF-8"));
            }
            if (!TextUtils.isEmpty(mac)) {
                url.append("&mac=").append(URLEncoder.encode(mac, "UTF-8"));
            }
            isExternalWebRemote = false;
            sessionActive = true;
            landingOverlay.setVisibility(View.GONE);
            webviewContainer.setVisibility(View.VISIBLE);
            swipeRefresh.setEnabled(true);
            webView.loadUrl(url.toString());
        } catch (Exception e) {
            Toast.makeText(this, "Gagal membuka remote lokal: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void openExternalWebUrl(String url) {
        isExternalWebRemote = true;
        sessionActive = true;
        landingOverlay.setVisibility(View.GONE);
        webviewContainer.setVisibility(View.VISIBLE);
        swipeRefresh.setEnabled(true);
        webView.loadUrl(url);
    }

    private void requestCameraAndScan() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
                return;
            }
        }
        launchQrScanner();
    }

    private void launchQrScanner() {
        IntentIntegrator integrator = new IntentIntegrator(this);
        integrator.setCaptureActivity(PortraitCaptureActivity.class);
        integrator.setDesiredBarcodeFormats(IntentIntegrator.QR_CODE);
        integrator.setPrompt("Arahkan kamera ke QR Code Room KTV");
        integrator.setCameraId(0);
        integrator.setBeepEnabled(true);
        integrator.setOrientationLocked(false);
        integrator.initiateScan();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchQrScanner();
            } else {
                Toast.makeText(this, "Izin kamera diperlukan untuk scan QR", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE_CHOOSER) {
            if (filePathCallbackLollipop != null) {
                Uri[] results = null;
                if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                    results = new Uri[]{data.getData()};
                }
                filePathCallbackLollipop.onReceiveValue(results);
                filePathCallbackLollipop = null;
            }
            return;
        }
        if (requestCode == REQ_FILE_CHOOSER_LEGACY) {
            if (filePathCallbackLegacy != null) {
                Uri result = (resultCode == Activity.RESULT_OK && data != null) ? data.getData() : null;
                filePathCallbackLegacy.onReceiveValue(result);
                filePathCallbackLegacy = null;
            }
            return;
        }

        IntentResult qrResult = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (qrResult != null) {
            if (qrResult.getContents() != null) {
                handleScannedQr(qrResult.getContents().trim());
            } else {
                Toast.makeText(this, "Scan dibatalkan", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void handleScannedQr(final String content) {
        if (TextUtils.isEmpty(content)) return;

        final String extractedIp = extractIp(content);
        final String extractedMac = extractMac(content);
        final boolean isHttpUrl = content.startsWith("http://") || content.startsWith("https://");

        if (isHttpUrl) {
            // Let operator pick between Web Remote URL directly vs STB H81 Local Offline Remote
            AlertDialog.Builder b = new AlertDialog.Builder(this);
            b.setTitle("QR Terdeteksi");
            String msg = "URL: " + content;
            if (!TextUtils.isEmpty(extractedIp)) msg += "\nIP: " + extractedIp;
            if (!TextUtils.isEmpty(extractedMac)) msg += "\nMAC: " + extractedMac;
            b.setMessage(msg);
            b.setPositiveButton("Buka Web Remote", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    if (!TextUtils.isEmpty(extractedIp)) {
                        inputIp.setText(extractedIp);
                        prefs.edit().putString(KEY_LAST_IP, extractedIp).apply();
                    }
                    if (!TextUtils.isEmpty(extractedMac)) {
                        inputMac.setText(extractedMac);
                        prefs.edit().putString(KEY_LAST_MAC, extractedMac).apply();
                    }
                    openExternalWebUrl(content);
                }
            });
            b.setNeutralButton("Remote STB H81", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    String ip = !TextUtils.isEmpty(extractedIp) ? extractedIp : cleanIp(content);
                    inputIp.setText(ip);
                    inputMac.setText(extractedMac);
                    prefs.edit().putString(KEY_LAST_IP, ip).putString(KEY_LAST_MAC, extractedMac).apply();
                    openLocalRemote(ip, extractedMac, "bridge");
                }
            });
            b.setNegativeButton("Batal", null);
            b.show();
            return;
        }

        // JSON or plain text QR containing IP/MAC
        String ip = extractedIp;
        String mac = extractedMac;
        try {
            if (content.startsWith("{")) {
                JSONObject obj = new JSONObject(content);
                if (obj.has("ip")) ip = cleanIp(obj.optString("ip", ip));
                if (obj.has("host")) ip = cleanIp(obj.optString("host", ip));
                if (obj.has("mac")) mac = obj.optString("mac", mac);
                if (obj.has("mac_addr")) mac = obj.optString("mac_addr", mac);
            }
        } catch (Exception ignored) {
        }

        if (!TextUtils.isEmpty(ip)) {
            inputIp.setText(ip);
            inputMac.setText(mac);
            prefs.edit().putString(KEY_LAST_IP, ip).putString(KEY_LAST_MAC, mac).apply();
            Toast.makeText(this, "Terhubung ke " + ip, Toast.LENGTH_SHORT).show();
            openLocalRemote(ip, mac, "bridge");
        } else {
            Toast.makeText(this, "Isi QR tidak berisi IP/URL STB: " + content, Toast.LENGTH_LONG).show();
        }
    }

    private String cleanIp(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        s = s.replaceFirst("^https?://", "");
        int slash = s.indexOf('/');
        if (slash != -1) s = s.substring(0, slash);
        return s.trim();
    }

    private String extractIp(String text) {
        Matcher m = Pattern.compile("(\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d{2,5})?)").matcher(text);
        if (m.find()) return m.group(1);
        return "";
    }

    private String extractMac(String text) {
        Matcher m = Pattern.compile("([0-9A-Fa-f]{2}[:\\-]){5}[0-9A-Fa-f]{2}").matcher(text);
        if (m.find()) return m.group(0).replace('-', ':').toUpperCase();
        return "";
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && sessionActive) {
            if (isExternalWebRemote && webView.canGoBack()) {
                webView.goBack();
                return true;
            }
            confirmCloseSession();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (netExecutor != null) netExecutor.shutdownNow();
        if (webView != null) webView.destroy();
    }

    private void emitBridgeCallback(final String callbackId, final JSONObject payload) {
        final String b64 = Base64.encodeToString(payload.toString().getBytes(Charset.forName("UTF-8")), Base64.NO_WRAP);
        final String safeId = JSONObject.quote(callbackId);
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                String js = "window.__onAndroidHttp && window.__onAndroidHttp(" + safeId + ", '" + b64 + "');";
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    webView.evaluateJavascript(js, null);
                } else {
                    webView.loadUrl("javascript:" + js);
                }
            }
        });
    }

    private class AndroidBridge {

        @JavascriptInterface
        public String getAppInfo() {
            try {
                JSONObject o = new JSONObject();
                o.put("platform", "android");
                o.put("apiLevel", Build.VERSION.SDK_INT);
                o.put("androidVersion", Build.VERSION.RELEASE);
                o.put("appVersion", "1.0.0");
                o.put("nativeHttp", true);
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void openQrScanner() {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    requestCameraAndScan();
                }
            });
        }

        @JavascriptInterface
        public void closeSession() {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    MainActivity.this.closeSession();
                }
            });
        }

        @JavascriptInterface
        public void setSwipeRefreshEnabled(final boolean enabled) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    swipeRefresh.setEnabled(enabled);
                }
            });
        }

        @JavascriptInterface
        public void showToast(final String msg) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                }
            });
        }

        @JavascriptInterface
        public void httpRequest(final String method, final String targetUrl, final String body, final String headersJson, final String callbackId) {
            netExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    long t0 = System.currentTimeMillis();
                    JSONObject res = new JSONObject();
                    HttpURLConnection conn = null;
                    try {
                        URL url = new URL(targetUrl);
                        conn = (HttpURLConnection) url.openConnection();
                        conn.setConnectTimeout(6000);
                        conn.setReadTimeout(8000);
                        String m = (method == null || method.trim().isEmpty()) ? "GET" : method.trim().toUpperCase();
                        conn.setRequestMethod(m);
                        conn.setRequestProperty("Accept", "application/json, text/plain, */*");

                        if (headersJson != null && !headersJson.trim().isEmpty()) {
                            try {
                                JSONObject hObj = new JSONObject(headersJson);
                                Iterator<String> keys = hObj.keys();
                                while (keys.hasNext()) {
                                    String k = keys.next();
                                    conn.setRequestProperty(k, hObj.optString(k, ""));
                                }
                            } catch (Exception ignored) {
                            }
                        }

                        if (("POST".equals(m) || "PUT".equals(m) || "PATCH".equals(m)) && body != null && !body.isEmpty()) {
                            conn.setDoOutput(true);
                            if (conn.getRequestProperty("Content-Type") == null) {
                                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                            }
                            byte[] bytes = body.getBytes(Charset.forName("UTF-8"));
                            OutputStream os = conn.getOutputStream();
                            os.write(bytes);
                            os.flush();
                            os.close();
                        }

                        int code = conn.getResponseCode();
                        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
                        String respText = "";
                        if (is != null) {
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            byte[] buf = new byte[4096];
                            int len;
                            while ((len = is.read(buf)) != -1) {
                                baos.write(buf, 0, len);
                            }
                            is.close();
                            String ct = conn.getContentType();
                            String cs = "UTF-8";
                            if (ct != null && ct.toLowerCase().contains("gbk")) cs = "GBK";
                            else if (ct != null && ct.toLowerCase().contains("gb2312")) cs = "GB2312";
                            try {
                                respText = new String(baos.toByteArray(), Charset.forName(cs));
                            } catch (Exception ex) {
                                respText = new String(baos.toByteArray(), Charset.forName("UTF-8"));
                            }
                        }
                        res.put("ok", code >= 200 && code < 300);
                        res.put("status", code);
                        res.put("body", respText);
                        res.put("latencyMs", System.currentTimeMillis() - t0);
                    } catch (Exception e) {
                        try {
                            res.put("ok", false);
                            res.put("status", 0);
                            res.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
                            res.put("body", "");
                            res.put("latencyMs", System.currentTimeMillis() - t0);
                        } catch (Exception ignored) {
                        }
                    } finally {
                        if (conn != null) conn.disconnect();
                    }
                    emitBridgeCallback(callbackId, res);
                }
            });
        }
    }
}
