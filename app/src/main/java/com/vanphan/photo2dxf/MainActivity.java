package com.vanphan.photo2dxf;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Vỏ Android cho tool Photo2DXF (bản web: Ảnh sang DXF).
 * Trang HTML nằm trong assets, được phục vụ tại địa chỉ https giả https://appassets.androidplatform.net/
 * Dựa theo vỏ của app Soi lệch in (InLechApp), kể cả camera gốc Camera2 (NativeCamera):
 * hình camera vẽ bằng TextureView nằm dưới WebView trong suốt, khóa được phơi sáng, nét, màu,
 * và trả về tiêu cự, kích thước cảm biến thật để đổi pixel ra mm. Ảnh có sẵn lấy từ Thư viện.
 */
public class MainActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String FOLDER = "Photo2DXF";
    private static final int REQ_FILE = 12;
    private static final int REQ_CAMERA = 11;

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private Uri captureUri;
    private Uri lastSaved;
    private String lastSavedMime;
    private Uri sharedUri;
    private boolean pageReady;
    private NativeCamera nc;
    private boolean pickAny;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(0xFF0F141A);
        getWindow().setNavigationBarColor(0xFF0F141A);

        // chỉ bản debug: cho phép gỡ lỗi trang qua chrome://inspect
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0F141A);
        FrameLayout holder = new FrameLayout(this);
        holder.setVisibility(android.view.View.GONE);
        root.addView(holder, new FrameLayout.LayoutParams(10, 10));
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        nc = new NativeCamera(this, holder, code -> runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript(code, null);
        }));

        WebSettings st = web.getSettings();
        st.setJavaScriptEnabled(true);
        st.setDomStorageEnabled(true);
        st.setAllowFileAccess(false);
        st.setAllowContentAccess(true);
        st.setSupportZoom(false);
        st.setBuiltInZoomControls(false);

        web.addJavascriptInterface(new Bridge(), "AndroidApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (!HOST.equals(u.getHost())) {
                    // Không có mạng và không cần mạng: chặn mọi địa chỉ bên ngoài (vd. Google Fonts)
                    return notFound();
                }
                String path = u.getPath();
                if (path != null && path.startsWith("/_cam/")) {
                    File cf = nc.fileFor(path.substring(6));
                    if (cf != null) {
                        try {
                            HashMap<String, String> hd = new HashMap<String, String>();
                            hd.put("Cache-Control", "no-store");
                            return new WebResourceResponse("image/jpeg", null, 200, "OK", hd, new FileInputStream(cf));
                        } catch (IOException ignored) {
                        }
                    }
                    return notFound();
                }
                if (path != null && path.startsWith("/_shared/")) {
                    Uri su = sharedUri;
                    if (su != null) {
                        try {
                            InputStream in = getContentResolver().openInputStream(su);
                            if (in != null) {
                                HashMap<String, String> hd = new HashMap<String, String>();
                                hd.put("Cache-Control", "no-store");
                                String mime = getContentResolver().getType(su);
                                return new WebResourceResponse(mime != null ? mime : "image/jpeg", null, 200, "OK", hd, in);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    return notFound();
                }
                if (path == null || path.equals("/") || path.isEmpty()) path = "/index.html";
                try {
                    InputStream in = getAssets().open(path.substring(1));
                    return new WebResourceResponse(mimeOf(path), "utf-8", in);
                } catch (IOException e) {
                    return notFound();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !HOST.equals(request.getUrl().getHost());
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (sharedUri != null) notifyShared();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                boolean any = false;
                String[] acc = params != null ? params.getAcceptTypes() : null;
                if (acc != null) for (String a : acc) {
                    if (a != null && !a.trim().isEmpty() && !a.trim().startsWith("image/")) any = true;
                }
                pickAny = any;
                openChooser(false);
                return true;
            }
        });

        handleIntent(getIntent());
        web.loadUrl("https://" + HOST + "/index.html");
    }

    /** Nút "Chụp ảnh" (input có capture): mở thẳng app Camera của máy. Nút "Mở ảnh": mở Thư viện. */
    private void openChooser(boolean camera) {
        captureUri = null;
        ArrayList<Intent> extra = new ArrayList<Intent>();
        if (camera) try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "photo2dxf_" + System.currentTimeMillis() + ".jpg");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER);
            captureUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (captureUri != null) {
                Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                cam.putExtra(MediaStore.EXTRA_OUTPUT, captureUri);
                cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                extra.add(cam);
            }
        } catch (Exception e) {
            captureUri = null;
        }
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType(pickAny ? "*/*" : "image/*");
        Intent chooser = !extra.isEmpty() ? extra.get(0) : Intent.createChooser(pick, pickAny ? "Chọn file dự án (.p2d)" : "Chọn ảnh");
        try {
            startActivityForResult(chooser, REQ_FILE);
        } catch (Exception e) {
            dropCapture();
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = null;
        }
    }

    private void dropCapture() {
        if (captureUri != null) {
            try {
                getContentResolver().delete(captureUri, null, null);
            } catch (Exception ignored) {
            }
        }
        captureUri = null;
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeOf(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    /** Nhận ảnh chia sẻ từ app khác. */
    private void handleIntent(Intent it) {
        if (it == null || !Intent.ACTION_SEND.equals(it.getAction())) return;
        @SuppressWarnings("deprecation") Uri u = it.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null) return;
        sharedUri = u;
        if (pageReady) notifyShared();
    }

    private void notifyShared() {
        if (web != null) web.evaluateJavascript("window.p2dShared&&window.p2dShared()", null);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        }
        return "anh_chia_se.jpg";
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_FILE || fileCallback == null) return;
        Uri[] result = null;
        Uri picked = data != null ? data.getData() : null;
        if (resultCode == RESULT_OK && picked != null && !picked.equals(captureUri)) {
            // chọn từ Thư viện: bỏ file trống đã tạo sẵn cho camera
            result = new Uri[]{picked};
            dropCapture();
        } else if (resultCode == RESULT_OK && captureUri != null) {
            result = new Uri[]{captureUri};
            captureUri = null;
        } else {
            dropCapture();
        }
        fileCallback.onReceiveValue(result);
        fileCallback = null;
    }

    @Override
    public void onBackPressed() {
        if (web != null) {
            web.evaluateJavascript("window.p2dBack?String(window.p2dBack()):'false'", r -> {
                if (!"\"true\"".equals(r)) askExit();
            });
            return;
        }
        askExit();
    }

    private void askExit() {
        new AlertDialog.Builder(this)
                .setTitle("Thoát Photo2DXF?")
                .setMessage("Các vùng đã chọn mà chưa xuất file sẽ bị mất.")
                .setNegativeButton("Ở lại", null)
                .setPositiveButton("Thoát", (d, w) -> finish())
                .show();
    }

    @Override
    protected void onPause() {
        if (web != null) web.onPause();
        if (nc != null) nc.pause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
        if (nc != null) nc.resume();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (nc != null) nc.relayout();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED && nc != null) {
            nc.permissionGranted();
        }
    }

    @Override
    protected void onDestroy() {
        if (nc != null) nc.release();
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Cầu nối cho trang: lưu file vào Download/Photo2DXF, chia sẻ, chép clipboard, nhận ảnh chia sẻ. */
    public class Bridge {
        /* ---- camera gốc (giống app Soi lệch in) ---- */
        @JavascriptInterface
        public void camStart(String json) {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA));
            }
            nc.start(json);
        }

        @JavascriptInterface
        public void camStop() {
            nc.stop();
        }

        @JavascriptInterface
        public void camRect(float x, float y, float w, float h) {
            nc.setRect(x, y, w, h);
        }

        @JavascriptInterface
        public void camSet(String json) {
            nc.set(json);
        }

        @JavascriptInterface
        public void camPhoto(String id, String opts) {
            nc.photo(id, opts);
        }

        @JavascriptInterface
        public String camState() {
            return nc.stateJson();
        }

        @JavascriptInterface
        public String saveFile(String name, String mime, String base64) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return "không tạo được file";
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os == null) return "không mở được file";
                    os.write(bytes);
                }
                lastSaved = uri;
                lastSavedMime = mime;
                return "ok:" + nameOf(uri);
            } catch (Exception e) {
                return String.valueOf(e.getMessage());
            }
        }

        @JavascriptInterface
        public String shareLast() {
            final Uri u = lastSaved;
            if (u == null) return "chưa có file";
            runOnUiThread(() -> {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType(lastSavedMime != null ? lastSavedMime : "application/octet-stream");
                s.putExtra(Intent.EXTRA_STREAM, u);
                s.setClipData(ClipData.newRawUri("", u));
                s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(s, "Gửi file"));
                } catch (Exception ignored) {
                }
            });
            return "ok";
        }

        @JavascriptInterface
        public boolean copyText(String text) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("DXF", text));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Tên ảnh được chia sẻ vào app, rỗng nếu không có. Trang tải ảnh ở /_shared/img */
        @JavascriptInterface
        public String sharedName() {
            Uri u = sharedUri;
            return u == null ? "" : nameOf(u);
        }

        @JavascriptInterface
        public void sharedDone() {
            sharedUri = null;
        }
    }
}
