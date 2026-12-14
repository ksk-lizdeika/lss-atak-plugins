package com.lizdeika.atak.lss.qr;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Camera2 preview in a TextureView plus ZXing QR decoding of the Y plane.
 * The camera permission belongs to ATAK (the plugin runs in ATAK's process).
 */
public class QrScanner {

    public interface Callback {
        /** Main thread. Called at most once per start(). */
        void onQr(String text);

        /** Main thread. */
        void onError(String message, Throwable t);

        /** Main thread. */
        void onCameraOpened();
    }

    private static final int TARGET_W = 1280;
    private static final int TARGET_H = 720;

    private final Context context;
    private final TextureView textureView;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final QRCodeReader reader = new QRCodeReader();
    private final Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);

    private HandlerThread thread;
    private Handler bg;
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader imageReader;
    private Size previewSize;
    private volatile boolean done;
    private volatile boolean stopped = true;

    public QrScanner(Context atakContext, TextureView textureView, Callback callback) {
        this.context = atakContext;
        this.textureView = textureView;
        this.callback = callback;
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    }

    public void start() {
        stopped = false;
        done = false;
        thread = new HandlerThread("LSS-QR");
        thread.start();
        bg = new Handler(thread.getLooper());
        // always listen: the view is resized when the screen rotates to portrait
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
                open();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
                configureTransform(w, h);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
                stop();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture s) {
            }
        });
        if (textureView.isAvailable()) {
            open();
        }
    }

    public void stop() {
        stopped = true;
        try {
            if (session != null)
                session.close();
        } catch (Exception ignored) {
        }
        session = null;
        try {
            if (camera != null)
                camera.close();
        } catch (Exception ignored) {
        }
        camera = null;
        try {
            if (imageReader != null)
                imageReader.close();
        } catch (Exception ignored) {
        }
        imageReader = null;
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
    }

    @SuppressLint("MissingPermission") // ATAK holds CAMERA; checked by the caller
    private void open() {
        if (stopped)
            return;
        try {
            CameraManager cm = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null)
                throw new IllegalStateException("No camera service");
            String id = backCamera(cm);
            CameraCharacteristics cc = cm.getCameraCharacteristics(id);
            StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null)
                throw new IllegalStateException("Camera has no stream configuration");
            Size yuv = choose(map.getOutputSizes(ImageFormat.YUV_420_888));
            previewSize = choose(map.getOutputSizes(SurfaceTexture.class));
            imageReader = ImageReader.newInstance(yuv.getWidth(), yuv.getHeight(),
                    ImageFormat.YUV_420_888, 2);
            imageReader.setOnImageAvailableListener(this::onFrame, bg);
            configureTransform(textureView.getWidth(), textureView.getHeight());

            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice c) {
                    if (stopped) {
                        c.close();
                        return;
                    }
                    camera = c;
                    createSession();
                }

                @Override
                public void onDisconnected(CameraDevice c) {
                    c.close();
                    camera = null;
                }

                @Override
                public void onError(CameraDevice c, int error) {
                    c.close();
                    camera = null;
                    fail("Camera error " + error, null);
                }
            }, bg);
        } catch (SecurityException e) {
            fail("Camera permission is not granted to ATAK", e);
        } catch (Exception e) {
            fail("Camera could not be opened", e);
        }
    }

    private void createSession() {
        try {
            SurfaceTexture st = textureView.getSurfaceTexture();
            if (st == null || camera == null)
                return;
            st.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            final Surface preview = new Surface(st);
            final Surface frames = imageReader.getSurface();
            camera.createCaptureSession(Arrays.asList(preview, frames),
                    new CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(CameraCaptureSession s) {
                            if (camera == null || stopped) {
                                s.close();
                                return;
                            }
                            session = s;
                            try {
                                CaptureRequest.Builder b = camera.createCaptureRequest(
                                        CameraDevice.TEMPLATE_PREVIEW);
                                b.addTarget(preview);
                                b.addTarget(frames);
                                b.set(CaptureRequest.CONTROL_AF_MODE,
                                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                                s.setRepeatingRequest(b.build(), null, bg);
                                main.post(callback::onCameraOpened);
                            } catch (CameraAccessException | IllegalStateException e) {
                                fail("Camera preview failed", e);
                            }
                        }

                        @Override
                        public void onConfigureFailed(CameraCaptureSession s) {
                            fail("Camera session could not be configured", null);
                        }
                    }, bg);
        } catch (Exception e) {
            fail("Camera preview failed", e);
        }
    }

    private void onFrame(ImageReader r) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null || done || stopped)
                return;
            int w = img.getWidth();
            int h = img.getHeight();
            Image.Plane y = img.getPlanes()[0];
            ByteBuffer buf = y.getBuffer();
            int rowStride = y.getRowStride();
            byte[] data = new byte[w * h];
            if (rowStride == w) {
                buf.get(data, 0, Math.min(data.length, buf.remaining()));
            } else {
                for (int row = 0; row < h; row++) {
                    buf.position(row * rowStride);
                    buf.get(data, row * w, Math.min(w, buf.remaining()));
                }
            }
            img.close();
            img = null;

            String text = decode(new PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false));
            if (text != null && !done) {
                done = true;
                main.post(() -> callback.onQr(text));
            }
        } catch (Exception ignored) {
            // a bad frame is not an error; keep scanning
        } finally {
            if (img != null)
                img.close();
        }
    }

    private String decode(LuminanceSource src) {
        try {
            Result res = reader.decode(new BinaryBitmap(new HybridBinarizer(src)), hints);
            return res.getText();
        } catch (Exception e) {
            reader.reset();
        }
        try {
            Result res = reader.decode(new BinaryBitmap(new HybridBinarizer(src.invert())), hints);
            return res.getText();
        } catch (Exception e) {
            reader.reset();
            return null;
        }
    }

    private void fail(String msg, Throwable t) {
        if (stopped)
            return;
        main.post(() -> callback.onError(msg, t));
    }

    private static String backCamera(CameraManager cm) throws CameraAccessException {
        String[] ids = cm.getCameraIdList();
        for (String id : ids) {
            Integer facing = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK)
                return id;
        }
        if (ids.length == 0)
            throw new IllegalStateException("No camera found");
        return ids[0];
    }

    /** Size closest to 1280x720 (landscape sensor orientation). */
    private static Size choose(Size[] sizes) {
        if (sizes == null || sizes.length == 0)
            return new Size(TARGET_W, TARGET_H);
        Size best = sizes[0];
        long bestScore = Long.MAX_VALUE;
        for (Size s : sizes) {
            long score = Math.abs((long) s.getWidth() * s.getHeight() - (long) TARGET_W * TARGET_H)
                    + Math.abs(s.getWidth() * 9L - s.getHeight() * 16L) * 100;
            if (s.getWidth() <= 1920 && score < bestScore) {
                best = s;
                bestScore = score;
            }
        }
        return best;
    }

    /** Fixes rotation in landscape and keeps the aspect ratio (center crop). */
    private void configureTransform(int viewW, int viewH) {
        if (previewSize == null || viewW == 0 || viewH == 0)
            return;
        final int vw = viewW;
        final int vh = viewH;
        main.post(() -> {
            int rotation = Surface.ROTATION_0;
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null)
                rotation = wm.getDefaultDisplay().getRotation();
            Matrix m = new Matrix();
            float cx = vw / 2f;
            float cy = vh / 2f;
            float pw = previewSize.getWidth();
            float ph = previewSize.getHeight();
            if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) {
                android.graphics.RectF view = new android.graphics.RectF(0, 0, vw, vh);
                android.graphics.RectF buffer = new android.graphics.RectF(0, 0, ph, pw);
                buffer.offset(cx - buffer.centerX(), cy - buffer.centerY());
                m.setRectToRect(view, buffer, Matrix.ScaleToFit.FILL);
                float scale = Math.max(vh / ph, vw / pw);
                m.postScale(scale, scale, cx, cy);
                m.postRotate(90 * (rotation - 2), cx, cy);
            } else {
                // portrait: buffer is shown rotated, i.e. ph x pw
                float bufAspect = ph / pw;
                float viewAspect = (float) vw / vh;
                if (viewAspect > bufAspect)
                    m.setScale(1f, viewAspect / bufAspect, cx, cy);
                else
                    m.setScale(bufAspect / viewAspect, 1f, cx, cy);
                if (rotation == Surface.ROTATION_180)
                    m.postRotate(180, cx, cy);
            }
            textureView.setTransform(m);
        });
    }
}
