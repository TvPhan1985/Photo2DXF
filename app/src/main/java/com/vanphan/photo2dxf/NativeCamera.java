package com.vanphan.photo2dxf;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.ColorSpaceTransform;
import android.hardware.camera2.params.RggbChannelVector;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.SizeF;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Camera gốc (Camera2) cho Photo2DXF, lấy từ app Soi lệch in (InLechApp).
 * Hình camera vẽ bằng TextureView nằm dưới WebView trong suốt. Trang web chỉ vẽ viền và giao diện.
 * Cho phép điều khiển tay: zoom, phơi sáng, ISO, bù sáng, lấy nét, cân bằng trắng, đèn;
 * chụp ảnh JPEG đủ độ phân giải kèm toàn bộ thông số thật lấy từ kết quả của camera.
 */
public class NativeCamera {

    public interface Sink {
        void js(String code);
    }

    private static final int CAP_MANUAL_SENSOR = 1;
    private static final int CAP_MANUAL_POST = 2;

    private final Activity act;
    private final FrameLayout holder;
    private final Sink sink;
    private final File dir;

    private TextureView tv;
    private boolean tvReady = false;
    private CameraManager mgr;
    private CameraDevice dev;
    private CameraCaptureSession sess;
    private CameraCharacteristics cc;
    private HandlerThread ht;
    private Handler h;
    private ImageReader jpeg;
    private Surface pSurface;

    private String camId = "";
    private Size pSize, sSize;
    private double aspect = 16.0 / 9;
    private boolean wantOpen = false, opening = false, frozen = false;
    private int gen = 0;

    // khả năng của camera đang mở
    private boolean manualSensor, manualPost, canMF, hasFlash, hasAfCP;
    private long expMin = 1000000L, expMax = 100000000L;
    private int isoMin = 50, isoMax = 3200;
    private float minFocus = 0, zoomMin = 1, zoomMax = 1;
    private int evMin = 0, evMax = 0;
    private double evStep = 1;
    private int sensorOri = 90;
    private float focalLen = 0, aperture = 0;
    private double sensW = 0, sensH = 0, f35base = 0, sensWa = 0, sensHa = 0;
    private int[] awbModes = new int[0];
    private Rect activeArr;
    private String capsJson = "{}";
    private final List<String> ids = new ArrayList<>();

    // thông số muốn đặt
    private static class Params {
        double zoom = 1;
        boolean aeManual = false;
        long expNs = 10000000L;
        int iso = 100;
        int evIdx = 0;
        boolean afManual = false;
        float focus = 0;
        int awb = 0; // 0 tự động, 1 khóa (AWB lock), 2 mẫu có sẵn, 3 tay (gains)
        int awbPreset = 0;
        float[] gains = null;
        int[] tr = null;
        boolean torch = false;
    }

    private final Params p = new Params();
    private volatile TotalCaptureResult last;
    private volatile String stateJson = "{}";
    private long lastEmit = 0;

    // rect hiện tại (px) của vùng camera trên màn hình
    private float rx, ry, rw, rh;

    private static class Photo {
        String id;
        boolean save;
        JSONObject params;
        byte[] bytes;
    }

    private volatile Photo pending;

    public NativeCamera(Activity act, FrameLayout holder, Sink sink) {
        this.act = act;
        this.holder = holder;
        this.sink = sink;
        this.dir = new File(act.getCacheDir(), "_cam");
        if (!dir.exists()) dir.mkdirs();
        this.mgr = (CameraManager) act.getSystemService(Activity.CAMERA_SERVICE);
    }

    public File fileFor(String name) {
        if (name == null || !name.matches("[A-Za-z0-9_.\\-]+")) return null;
        File f = new File(dir, name);
        return f.isFile() ? f : null;
    }

    /* ---------------- vòng đời ---------------- */

    public void start(String json) {
        try {
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            final String id = o.optString("id", "");
            aspect = o.optDouble("aspect", 16.0 / 9);
            if (aspect < 1) aspect = 1 / aspect;
            if (aspect < 1.05) aspect = 1.0;
            final float x = (float) o.optDouble("x", 0), y = (float) o.optDouble("y", 0),
                    w = (float) o.optDouble("w", 0), hh = (float) o.optDouble("h", 0);
            final boolean wasOpen = wantOpen;
            wantOpen = true;
            frozen = false;
            final int g = ++gen;
            act.runOnUiThread(() -> {
                ensureTexture();
                holder.setVisibility(View.VISIBLE);
                applyRect(x, y, w, hh);
                post(() -> {
                    if (g != gen) return;
                    closeInternal();
                    camId = id;
                    tryOpen();
                });
            });
        } catch (Exception e) {
            err("Không đọc được lệnh bật camera: " + e.getMessage());
        }
    }

    public void stop() {
        wantOpen = false;
        gen++;
        post(this::closeInternal);
        act.runOnUiThread(() -> holder.setVisibility(View.GONE));
    }

    public void pause() {
        post(this::closeInternal);
    }

    public void resume() {
        if (wantOpen) post(this::tryOpen);
    }

    public void permissionGranted() {
        if (wantOpen) post(this::tryOpen);
    }

    public void relayout() {
        act.runOnUiThread(this::layoutPreview);
    }

    public void release() {
        wantOpen = false;
        post(this::closeInternal);
        if (ht != null) ht.quitSafely();
    }

    private void post(Runnable r) {
        if (ht == null) {
            ht = new HandlerThread("cam2");
            ht.start();
            h = new Handler(ht.getLooper());
        }
        h.post(r);
    }

    /* ---------------- vùng hiển thị ---------------- */

    private void ensureTexture() {
        if (tv != null) return;
        tv = new TextureView(act);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int hh) {
                tvReady = true;
                if (wantOpen) post(NativeCamera.this::tryOpen);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int hh) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                tvReady = false;
                post(NativeCamera.this::closeInternal);
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        });
        holder.setClipChildren(true);
        holder.addView(tv, new FrameLayout.LayoutParams(10, 10, Gravity.CENTER));
    }

    public void setRect(final float x, final float y, final float w, final float hh) {
        act.runOnUiThread(() -> applyRect(x, y, w, hh));
    }

    private void applyRect(float x, float y, float w, float hh) {
        if (w < 2 || hh < 2) return;
        rx = x;
        ry = y;
        rw = w;
        rh = hh;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(w), Math.round(hh));
        lp.leftMargin = Math.round(x);
        lp.topMargin = Math.round(y);
        lp.gravity = Gravity.TOP | Gravity.START;
        holder.setLayoutParams(lp);
        layoutPreview();
    }

    private int rotation() {
        int r = act.getWindowManager().getDefaultDisplay().getRotation();
        return r;
    }

    /** kích thước khung hình nhìn thẳng (đã xoay theo màn hình) */
    private int[] uprightDims() {
        Size s = pSize;
        if (s == null) return new int[]{0, 0};
        int rot = rotation();
        if (rot == Surface.ROTATION_0 || rot == Surface.ROTATION_180) return new int[]{s.getHeight(), s.getWidth()};
        return new int[]{s.getWidth(), s.getHeight()};
    }

    private void layoutPreview() {
        if (tv == null || pSize == null || rw < 2 || rh < 2) return;
        int[] u = uprightDims();
        float fw = u[0], fh = u[1];
        float k = Math.max(rw / fw, rh / fh);
        int tw = Math.round(fw * k), th = Math.round(fh * k);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(tw, th, Gravity.CENTER);
        tv.setLayoutParams(lp);
        int rot = rotation();
        Matrix m = new Matrix();
        float cx = tw / 2f, cy = th / 2f;
        if (rot == Surface.ROTATION_90 || rot == Surface.ROTATION_270) {
            RectF viewRect = new RectF(0, 0, tw, th);
            RectF bufRect = new RectF(0, 0, pSize.getHeight(), pSize.getWidth());
            bufRect.offset(cx - bufRect.centerX(), cy - bufRect.centerY());
            m.setRectToRect(viewRect, bufRect, Matrix.ScaleToFit.FILL);
            float sc = Math.max((float) th / pSize.getHeight(), (float) tw / pSize.getWidth());
            m.postScale(sc, sc, cx, cy);
            m.postRotate(90 * (rot - 2), cx, cy);
        } else if (rot == Surface.ROTATION_180) {
            m.postRotate(180, cx, cy);
        }
        tv.setTransform(m);
    }

    /* ---------------- mở camera ---------------- */

    private void tryOpen() {
        if (!wantOpen || dev != null || opening) return;
        if (act.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            err("perm");
            return;
        }
        if (!tvReady || tv.getSurfaceTexture() == null) return;
        try {
            ids.clear();
            String first = null;
            for (String id : mgr.getCameraIdList()) {
                CameraCharacteristics c = mgr.getCameraCharacteristics(id);
                Integer f = c.get(CameraCharacteristics.LENS_FACING);
                if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) {
                    ids.add(id);
                    if (first == null) first = id;
                }
            }
            for (String id : mgr.getCameraIdList()) if (!ids.contains(id)) ids.add(id);
            if (camId == null || camId.isEmpty() || !ids.contains(camId)) camId = first != null ? first : (ids.isEmpty() ? "0" : ids.get(0));
            cc = mgr.getCameraCharacteristics(camId);
            readCaps();
            opening = true;
            mgr.openCamera(camId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice d) {
                    opening = false;
                    if (!wantOpen) {
                        d.close();
                        return;
                    }
                    dev = d;
                    createSession();
                }

                @Override
                public void onDisconnected(CameraDevice d) {
                    opening = false;
                    d.close();
                    if (dev == d) dev = null;
                    sess = null;
                    err("Camera bị ngắt kết nối (có thể ứng dụng khác đang dùng).");
                }

                @Override
                public void onError(CameraDevice d, int code) {
                    opening = false;
                    d.close();
                    if (dev == d) dev = null;
                    sess = null;
                    err("Camera báo lỗi mã " + code + ".");
                }
            }, h);
        } catch (Exception e) {
            opening = false;
            err("Không mở được camera: " + e.getMessage());
        }
    }

    private void readCaps() throws Exception {
        int[] caps = cc.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        manualSensor = false;
        manualPost = false;
        if (caps != null) for (int c : caps) {
            if (c == CAP_MANUAL_SENSOR) manualSensor = true;
            if (c == CAP_MANUAL_POST) manualPost = true;
        }
        Range<Long> er = cc.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
        if (er != null) {
            expMin = er.getLower();
            expMax = er.getUpper();
        }
        Range<Integer> ir = cc.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE);
        if (ir != null) {
            isoMin = ir.getLower();
            isoMax = ir.getUpper();
        }
        Range<Integer> evr = cc.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE);
        Rational evs = cc.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP);
        evMin = evr != null ? evr.getLower() : 0;
        evMax = evr != null ? evr.getUpper() : 0;
        evStep = evs != null ? evs.doubleValue() : 1;
        Float mf = cc.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
        minFocus = mf != null ? mf : 0;
        canMF = minFocus > 0;
        int[] af = cc.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);
        hasAfCP = false;
        if (af != null) for (int m : af) if (m == CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE) hasAfCP = true;
        int[] aw = cc.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES);
        awbModes = aw != null ? aw : new int[0];
        Boolean fl = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
        hasFlash = fl != null && fl;
        zoomMin = 1;
        zoomMax = 1;
        if (Build.VERSION.SDK_INT >= 30) {
            Range<Float> zr = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
            if (zr != null) {
                zoomMin = zr.getLower();
                zoomMax = zr.getUpper();
            }
        }
        if (zoomMax <= 1.001f) {
            Float mz = cc.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM);
            zoomMin = 1;
            zoomMax = mz != null ? mz : 1;
        }
        Integer so = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
        sensorOri = so != null ? so : 90;
        float[] fls = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        focalLen = fls != null && fls.length > 0 ? fls[0] : 0;
        float[] aps = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
        aperture = aps != null && aps.length > 0 ? aps[0] : 0;
        SizeF ps = cc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        sensW = ps != null ? ps.getWidth() : 0;
        sensH = ps != null ? ps.getHeight() : 0;
        f35base = (sensW > 0 && focalLen > 0) ? focalLen * 43.27 / Math.hypot(sensW, sensH) : 0;
        activeArr = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE);
        Size pix = cc.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        sensWa = sensW;
        sensHa = sensH;
        if (activeArr != null && pix != null && pix.getWidth() > 0 && pix.getHeight() > 0) {
            sensWa = sensW * activeArr.width() / pix.getWidth();
            sensHa = sensH * activeArr.height() / pix.getHeight();
        }
        StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        pSize = pick(map == null ? null : map.getOutputSizes(SurfaceTexture.class), aspect, 1920, 2200000L);
        sSize = pick(map == null ? null : map.getOutputSizes(ImageFormat.JPEG), aspect, 4096, 13000000L);
        if (pSize == null) pSize = new Size(1280, 720);
        if (sSize == null) sSize = pSize;
        // đưa zoom hiện tại vào khoảng cho phép
        p.zoom = Math.max(zoomMin, Math.min(zoomMax, p.zoom));
        p.expNs = Math.max(expMin, Math.min(expMax, p.expNs));
        p.iso = Math.max(isoMin, Math.min(isoMax, p.iso));
        if (p.evIdx < evMin) p.evIdx = evMin;
        if (p.evIdx > evMax) p.evIdx = evMax;
        buildCapsJson();
        act.runOnUiThread(this::layoutPreview);
    }

    private static Size pick(Size[] arr, double asp, int maxW, long maxPix) {
        if (arr == null || arr.length == 0) return null;
        Size best = null;
        for (Size s : arr) {
            double a = (double) s.getWidth() / s.getHeight();
            if (Math.abs(a - asp) > 0.02 || s.getWidth() > maxW || (long) s.getWidth() * s.getHeight() > maxPix) continue;
            if (best == null || (long) s.getWidth() * s.getHeight() > (long) best.getWidth() * best.getHeight()) best = s;
        }
        if (best != null) return best;
        double bd = 1e9;
        for (Size s : arr) {
            if (s.getWidth() > maxW || (long) s.getWidth() * s.getHeight() > maxPix) continue;
            double d = Math.abs((double) s.getWidth() / s.getHeight() - asp);
            if (d < bd - 1e-6 || (Math.abs(d - bd) <= 1e-6 && best != null
                    && (long) s.getWidth() * s.getHeight() > (long) best.getWidth() * best.getHeight())) {
                bd = d;
                best = s;
            }
        }
        return best;
    }

    private void buildCapsJson() throws Exception {
        JSONObject o = new JSONObject();
        JSONArray a = new JSONArray();
        for (String s : ids) a.put(s);
        o.put("ids", a);
        o.put("id", camId);
        o.put("make", Build.MANUFACTURER);
        o.put("model", Build.MODEL);
        Integer f = cc.get(CameraCharacteristics.LENS_FACING);
        o.put("facing", f != null && f == CameraCharacteristics.LENS_FACING_BACK ? "sau" : "trước");
        o.put("manualSensor", manualSensor);
        o.put("manualPost", manualPost);
        o.put("manualFocus", canMF);
        o.put("flash", hasFlash);
        o.put("zoomMin", zoomMin);
        o.put("zoomMax", zoomMax);
        o.put("expMin", expMin);
        o.put("expMax", expMax);
        o.put("isoMin", isoMin);
        o.put("isoMax", isoMax);
        o.put("evMin", evMin);
        o.put("evMax", evMax);
        o.put("evStep", evStep);
        o.put("minFocus", minFocus);
        Integer fdc = cc.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION);
        o.put("fdCal", fdc != null ? fdc : 0); // 0 chưa hiệu chuẩn, 1 gần đúng, 2 đã hiệu chuẩn
        o.put("focal", focalLen);
        o.put("aperture", aperture);
        o.put("sensW", sensW);
        o.put("sensH", sensH);
        o.put("sensWa", sensWa);
        o.put("sensHa", sensHa);
        o.put("f35", f35base);
        o.put("sensorOri", sensorOri);
        o.put("pw", pSize.getWidth());
        o.put("ph", pSize.getHeight());
        o.put("sw", sSize.getWidth());
        o.put("sh", sSize.getHeight());
        JSONArray aw = new JSONArray();
        for (int m : awbModes) aw.put(m);
        o.put("awbModes", aw);
        capsJson = o.toString();
    }

    private void createSession() {
        try {
            SurfaceTexture st = tv.getSurfaceTexture();
            if (st == null) {
                closeInternal();
                err("Chưa có mặt phẳng hiển thị camera.");
                return;
            }
            st.setDefaultBufferSize(pSize.getWidth(), pSize.getHeight());
            pSurface = new Surface(st);
            jpeg = ImageReader.newInstance(sSize.getWidth(), sSize.getHeight(), ImageFormat.JPEG, 2);
            jpeg.setOnImageAvailableListener(r -> {
                Image im = null;
                try {
                    im = r.acquireNextImage();
                    if (im == null) return;
                    ByteBuffer buf = im.getPlanes()[0].getBuffer();
                    byte[] b = new byte[buf.remaining()];
                    buf.get(b);
                    Photo ph = pending;
                    if (ph != null) {
                        ph.bytes = b;
                        tryFinishPhoto(ph);
                    }
                } catch (Exception e) {
                    err("Đọc ảnh chụp lỗi: " + e.getMessage());
                } finally {
                    if (im != null) im.close();
                }
            }, h);
            List<Surface> outs = new ArrayList<>();
            outs.add(pSurface);
            outs.add(jpeg.getSurface());
            final CameraDevice d = dev;
            d.createCaptureSession(outs, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    if (dev != d) {
                        s.close();
                        return;
                    }
                    sess = s;
                    applyRepeating();
                    emitCaps();
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    err("Không cấu hình được phiên camera.");
                }
            }, h);
        } catch (Exception e) {
            err("Không tạo được phiên camera: " + e.getMessage());
        }
    }

    private void closeInternal() {
        try {
            if (sess != null) sess.close();
        } catch (Exception ignored) {
        }
        sess = null;
        try {
            if (dev != null) dev.close();
        } catch (Exception ignored) {
        }
        dev = null;
        opening = false;
        if (jpeg != null) {
            try {
                jpeg.close();
            } catch (Exception ignored) {
            }
            jpeg = null;
        }
        if (pSurface != null) {
            pSurface.release();
            pSurface = null;
        }
    }

    /* ---------------- yêu cầu chụp ---------------- */

    private CaptureRequest.Builder newBuilder(boolean still) throws CameraAccessException {
        CaptureRequest.Builder b = dev.createCaptureRequest(still ? CameraDevice.TEMPLATE_STILL_CAPTURE : CameraDevice.TEMPLATE_PREVIEW);
        b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        // Điện thoại đặt cố định trên giá: tắt chống rung để ảnh lần 1 và lần 2 không bị dịch nhẹ
        try { b.set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF); } catch (Exception ignored) { }
        try { b.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF); } catch (Exception ignored) { }
        if (p.aeManual && manualSensor) {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF);
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME, Math.max(expMin, Math.min(expMax, p.expNs)));
            b.set(CaptureRequest.SENSOR_SENSITIVITY, Math.max(isoMin, Math.min(isoMax, p.iso)));
        } else {
            b.set(CaptureRequest.CONTROL_AE_MODE, hasFlash && p.torch ? CaptureRequest.CONTROL_AE_MODE_ON : CaptureRequest.CONTROL_AE_MODE_ON);
            b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, Math.max(evMin, Math.min(evMax, p.evIdx)));
        }
        if (p.afManual && canMF) {
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF);
            b.set(CaptureRequest.LENS_FOCUS_DISTANCE, Math.max(0f, Math.min(minFocus, p.focus)));
        } else {
            b.set(CaptureRequest.CONTROL_AF_MODE, hasAfCP ? CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE : CaptureRequest.CONTROL_AF_MODE_AUTO);
        }
        if (p.awb == 3 && manualPost && p.gains != null && p.tr != null) {
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF);
            b.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX);
            b.set(CaptureRequest.COLOR_CORRECTION_GAINS, new RggbChannelVector(p.gains[0], p.gains[1], p.gains[2], p.gains[3]));
            b.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, new ColorSpaceTransform(p.tr));
        } else if (p.awb == 2 && hasAwb(p.awbPreset)) {
            b.set(CaptureRequest.CONTROL_AWB_MODE, p.awbPreset);
        } else {
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
            if (p.awb == 1) b.set(CaptureRequest.CONTROL_AWB_LOCK, true);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            b.set(CaptureRequest.CONTROL_ZOOM_RATIO, (float) p.zoom);
        } else if (activeArr != null && p.zoom > 1.0001) {
            int cw = (int) (activeArr.width() / p.zoom), ch = (int) (activeArr.height() / p.zoom);
            int cx = activeArr.centerX(), cy = activeArr.centerY();
            b.set(CaptureRequest.SCALER_CROP_REGION, new Rect(cx - cw / 2, cy - ch / 2, cx + cw / 2, cy + ch / 2));
        }
        if (hasFlash) b.set(CaptureRequest.FLASH_MODE, p.torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
        return b;
    }

    private boolean hasAwb(int m) {
        for (int x : awbModes) if (x == m) return true;
        return false;
    }

    private final CameraCaptureSession.CaptureCallback cb = new CameraCaptureSession.CaptureCallback() {
        @Override
        public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest req, TotalCaptureResult r) {
            last = r;
            long now = SystemClock.uptimeMillis();
            if (now - lastEmit > 350) {
                lastEmit = now;
                emitState(r);
            }
        }
    };

    private void applyRepeating() {
        try {
            if (sess == null || dev == null) return;
            if (frozen) return;
            CaptureRequest.Builder b = newBuilder(false);
            b.addTarget(pSurface);
            sess.setRepeatingRequest(b.build(), cb, h);
        } catch (Exception e) {
            err("Đặt thông số camera lỗi: " + e.getMessage());
        }
    }

    /* ---------------- lệnh từ trang ---------------- */

    public void set(final String json) {
        post(() -> {
            try {
                JSONObject o = new JSONObject(json);
                if (o.has("zoom")) p.zoom = Math.max(zoomMin, Math.min(zoomMax, o.getDouble("zoom")));
                if (o.has("ae")) p.aeManual = "manual".equals(o.getString("ae"));
                if (o.has("exp")) p.expNs = (long) o.getDouble("exp");
                if (o.has("iso")) p.iso = (int) Math.round(o.getDouble("iso"));
                if (o.has("evIdx")) p.evIdx = o.getInt("evIdx");
                if (o.has("af")) p.afManual = "manual".equals(o.getString("af"));
                if (o.has("fd")) p.focus = (float) o.getDouble("fd");
                if (o.has("torch")) p.torch = o.getBoolean("torch");
                if (o.has("awb")) {
                    String a = o.getString("awb");
                    if ("auto".equals(a)) p.awb = 0;
                    else if ("lock".equals(a)) lockAwb();
                    else if ("preset".equals(a)) {
                        p.awb = 2;
                        p.awbPreset = o.optInt("awbp", 0);
                    } else if ("manual".equals(a) && o.has("g") && o.has("tr")) {
                        JSONArray g = o.getJSONArray("g"), t = o.getJSONArray("tr");
                        p.gains = new float[]{(float) g.getDouble(0), (float) g.getDouble(1), (float) g.getDouble(2), (float) g.getDouble(3)};
                        int[] tr = new int[18];
                        for (int i = 0; i < 18 && i < t.length(); i++) tr[i] = t.getInt(i);
                        p.tr = tr;
                        p.awb = 3;
                    }
                }
                if (o.optBoolean("lockAll", false)) lockAll();
                if (o.has("freeze")) {
                    boolean f = o.getBoolean("freeze");
                    if (f && !frozen) {
                        frozen = true;
                        if (sess != null) try {
                            sess.stopRepeating();
                        } catch (Exception ignored) {
                        }
                    } else if (!f && frozen) {
                        frozen = false;
                    }
                }
                applyRepeating();
                if (last != null) emitState(last);
            } catch (Exception e) {
                err("Lệnh camera lỗi: " + e.getMessage());
            }
        });
    }

    private void lockAwb() {
        TotalCaptureResult r = last;
        if (manualPost && r != null) {
            RggbChannelVector g = r.get(CaptureResult.COLOR_CORRECTION_GAINS);
            ColorSpaceTransform t = r.get(CaptureResult.COLOR_CORRECTION_TRANSFORM);
            if (g != null && t != null) {
                p.gains = new float[]{g.getRed(), g.getGreenEven(), g.getGreenOdd(), g.getBlue()};
                p.tr = trToInts(t);
                p.awb = 3;
                return;
            }
        }
        p.awb = 1;
    }

    private void lockAll() {
        TotalCaptureResult r = last;
        if (r != null) {
            Long e = r.get(CaptureResult.SENSOR_EXPOSURE_TIME);
            Integer i = r.get(CaptureResult.SENSOR_SENSITIVITY);
            Float f = r.get(CaptureResult.LENS_FOCUS_DISTANCE);
            if (manualSensor && e != null && i != null) {
                p.expNs = e;
                p.iso = i;
                p.aeManual = true;
            }
            if (canMF && f != null) {
                p.focus = f;
                p.afManual = true;
            }
        }
        lockAwb();
    }

    private static int[] trToInts(ColorSpaceTransform t) {
        Rational[] rr = new Rational[9];
        t.copyElements(rr, 0);
        int[] o = new int[18];
        for (int i = 0; i < 9; i++) {
            o[2 * i] = rr[i].getNumerator();
            o[2 * i + 1] = rr[i].getDenominator();
        }
        return o;
    }

    public String stateJson() {
        return stateJson;
    }

    /* ---------------- đọc thông số thật ---------------- */

    private JSONObject describe(TotalCaptureResult r) throws Exception {
        JSONObject s = new JSONObject();
        Long e = r.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        Integer i = r.get(CaptureResult.SENSOR_SENSITIVITY);
        Float f = r.get(CaptureResult.LENS_FOCUS_DISTANCE);
        Float fl = r.get(CaptureResult.LENS_FOCAL_LENGTH);
        Float ap = r.get(CaptureResult.LENS_APERTURE);
        Integer ev = r.get(CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION);
        Integer aes = r.get(CaptureResult.CONTROL_AE_STATE);
        Integer afs = r.get(CaptureResult.CONTROL_AF_STATE);
        Integer aws = r.get(CaptureResult.CONTROL_AWB_STATE);
        double zoom = p.zoom;
        if (Build.VERSION.SDK_INT >= 30) {
            Float z = r.get(CaptureResult.CONTROL_ZOOM_RATIO);
            if (z != null) zoom = z;
        }
        s.put("id", camId);
        s.put("exp", e != null ? e : 0);
        s.put("iso", i != null ? i : 0);
        s.put("fd", f != null ? f : 0);
        s.put("focal", fl != null ? fl : focalLen);
        s.put("ap", ap != null ? ap : aperture);
        s.put("zoom", zoom);
        s.put("evIdx", ev != null ? ev : 0);
        s.put("ev", (ev != null ? ev : 0) * evStep);
        s.put("aeState", aes != null ? aes : -1);
        s.put("afState", afs != null ? afs : -1);
        s.put("awbState", aws != null ? aws : -1);
        RggbChannelVector g = r.get(CaptureResult.COLOR_CORRECTION_GAINS);
        if (g != null) {
            s.put("g", new JSONArray(new double[]{g.getRed(), g.getGreenEven(), g.getGreenOdd(), g.getBlue()}));
        }
        ColorSpaceTransform t = r.get(CaptureResult.COLOR_CORRECTION_TRANSFORM);
        if (t != null) {
            int[] ti = trToInts(t);
            JSONArray ta = new JSONArray();
            for (int x : ti) ta.put(x);
            s.put("tr", ta);
        }
        s.put("aeManual", p.aeManual && manualSensor);
        s.put("afManual", p.afManual && canMF);
        s.put("awbMode", p.awb);
        s.put("torch", p.torch);
        s.put("f35", f35base * zoom);
        return s;
    }

    private void emitState(TotalCaptureResult r) {
        try {
            JSONObject s = describe(r);
            int[] u = uprightDims();
            s.put("fw", u[0]);
            s.put("fh", u[1]);
            s.put("rot", rotation() * 90);
            s.put("frozen", frozen);
            JSONObject o = new JSONObject();
            o.put("t", "state");
            o.put("s", s);
            stateJson = s.toString();
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emitCaps() {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "opened");
            o.put("caps", new JSONObject(capsJson));
            int[] u = uprightDims();
            o.put("fw", u[0]);
            o.put("fh", u[1]);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void err(String m) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "err");
            o.put("m", m);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    private void emit(JSONObject o) {
        final String code = "window.__camEv&&window.__camEv(" + o.toString() + ")";
        sink.js(code);
    }

    /* ---------------- lấy khung hình đang hiện ---------------- */

    public void frame(final String id) {
        act.runOnUiThread(() -> {
            try {
                if (tv == null || pSize == null || !tvReady) {
                    errId(id, "Chưa có hình camera.");
                    return;
                }
                int[] u = uprightDims();
                final Bitmap bm = tv.getBitmap(u[0], u[1]);
                if (bm == null) {
                    errId(id, "Không lấy được khung hình.");
                    return;
                }
                post(() -> {
                    try {
                        String name = "frame_" + id + ".jpg";
                        File f = new File(dir, name);
                        try (OutputStream os = new FileOutputStream(f)) {
                            bm.compress(Bitmap.CompressFormat.JPEG, 92, os);
                        }
                        JSONObject o = new JSONObject();
                        o.put("t", "frame");
                        o.put("id", id);
                        o.put("url", "/_cam/" + name);
                        o.put("w", bm.getWidth());
                        o.put("h", bm.getHeight());
                        emit(o);
                    } catch (Exception e) {
                        errId(id, "Lưu khung hình lỗi: " + e.getMessage());
                    } finally {
                        bm.recycle();
                    }
                });
            } catch (Exception e) {
                errId(id, "Lấy khung hình lỗi: " + e.getMessage());
            }
        });
    }

    private void errId(String id, String m) {
        try {
            JSONObject o = new JSONObject();
            o.put("t", "err");
            o.put("id", id);
            o.put("m", m);
            emit(o);
        } catch (Exception ignored) {
        }
    }

    /* ---------------- chụp ảnh đủ độ phân giải ---------------- */

    public void photo(final String id, final String opts) {
        post(() -> {
            try {
                if (sess == null || dev == null || jpeg == null) {
                    errId(id, "Camera chưa sẵn sàng.");
                    return;
                }
                if (pending != null) {
                    errId(id, "Đang chụp ảnh trước, đợi một chút.");
                    return;
                }
                boolean save = true;
                try {
                    save = new JSONObject(opts).optBoolean("save", true);
                } catch (Exception ignored) {
                }
                Photo ph = new Photo();
                ph.id = id;
                ph.save = save;
                pending = ph;
                CaptureRequest.Builder b = newBuilder(true);
                b.addTarget(jpeg.getSurface());
                b.set(CaptureRequest.JPEG_QUALITY, (byte) 97);
                int rot = rotation() * 90;
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                int jo = (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT)
                        ? (sensorOri + rot) % 360 : (sensorOri - rot + 360) % 360;
                b.set(CaptureRequest.JPEG_ORIENTATION, jo);
                final Photo fph = ph;
                sess.capture(b.build(), new CameraCaptureSession.CaptureCallback() {
                    @Override
                    public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest req, TotalCaptureResult r) {
                        try {
                            JSONObject d = describe(r);
                            d.put("sw", sSize.getWidth());
                            d.put("sh", sSize.getHeight());
                            d.put("pw", pSize.getWidth());
                            d.put("ph", pSize.getHeight());
                            d.put("sensW", sensW);
                            d.put("sensH", sensH);
                            d.put("sensWa", sensWa);
                            d.put("sensHa", sensHa);
                            Integer fdc2 = cc.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION);
                            d.put("fdCal", fdc2 != null ? fdc2 : 0);
                            d.put("make", Build.MANUFACTURER);
                            d.put("model", Build.MODEL);
                            fph.params = d;
                            tryFinishPhoto(fph);
                        } catch (Exception e) {
                            pending = null;
                            errId(id, "Đọc thông số ảnh lỗi: " + e.getMessage());
                        }
                    }

                    @Override
                    public void onCaptureFailed(CameraCaptureSession s, CaptureRequest req, CaptureFailure f) {
                        pending = null;
                        errId(id, "Chụp ảnh thất bại.");
                    }
                }, h);
            } catch (Exception e) {
                pending = null;
                errId(id, "Không chụp được: " + e.getMessage());
            }
        });
    }

    private synchronized void tryFinishPhoto(final Photo ph) {
        if (ph.params == null || ph.bytes == null || pending != ph) return;
        pending = null;
        post(() -> {
            try {
                String name = "photo_" + ph.id + ".jpg";
                File f = new File(dir, name);
                try (OutputStream os = new FileOutputStream(f)) {
                    os.write(ph.bytes);
                }
                boolean saved = false;
                if (ph.save) {
                    try {
                        ContentValues cv = new ContentValues();
                        cv.put(MediaStore.Images.Media.DISPLAY_NAME, "photo2dxf_" + System.currentTimeMillis() + ".jpg");
                        cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                        cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Photo2DXF");
                        Uri u = act.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                        if (u != null) {
                            try (OutputStream os = act.getContentResolver().openOutputStream(u)) {
                                if (os != null) os.write(ph.bytes);
                            }
                            saved = true;
                        }
                    } catch (Exception ignored) {
                    }
                }
                JSONObject o = new JSONObject();
                o.put("t", "photo");
                o.put("id", ph.id);
                o.put("url", "/_cam/" + name);
                o.put("saved", saved);
                o.put("p", ph.params);
                emit(o);
            } catch (Exception e) {
                errId(ph.id, "Lưu ảnh chụp lỗi: " + e.getMessage());
            }
        });
    }
}
