package com.pockt48.lrc_to_cc_video.obs186guard;

import android.app.Instrumentation;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.os.Bundle;
import android.view.Surface;

/** Diagnostic only. Never draw, swap buffers, or submit an input frame. */
public final class Probe extends Instrumentation {
    @Override public void onCreate(Bundle extras) { start(); }

    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            for (int[] size : new int[][] {{1280,720},{1280,480},{1920,1080}}) {
                results.putString(size[0] + "x" + size[1], measure(size[0], size[1]));
            }
            finish(-1, results);
        } catch (Exception e) {
            results.putString("error", e.toString());
            finish(1, results);
        }
    }

    private String measure(int width, int height) throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat("video/avc", width, height);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        MediaCodec encoder = MediaCodec.createEncoderByType("video/avc");
        try {
            encoder.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            Surface s = encoder.createInputSurface();
            try {
                encoder.start();
                MediaFormat out = encoder.getOutputFormat();
                int[] actual = inspect(s);
                return encoder.getName() + " output=" + out.getInteger(MediaFormat.KEY_WIDTH)
                    + "x" + out.getInteger(MediaFormat.KEY_HEIGHT) + " EGL=" + actual[0] + "x" + actual[1];
            } finally {
                s.release();
            }
        } finally {
            encoder.release();
        }
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalStateException("EGL error " + Integer.toHexString(EGL14.eglGetError()));
    }

    private int[] inspect(Surface input) {
        EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        require(display != EGL14.EGL_NO_DISPLAY && EGL14.eglInitialize(display, null, 0, null, 0));
        try {
            int[] attrs = {
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] count = new int[1];
            require(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0);
            EGLSurface window = EGL14.eglCreateWindowSurface(
                display, configs[0], input, new int[] {EGL14.EGL_NONE}, 0);
            require(window != EGL14.EGL_NO_SURFACE);
            try {
                int[] dims = new int[2];
                require(EGL14.eglQuerySurface(display, window, EGL14.EGL_WIDTH, dims, 0));
                require(EGL14.eglQuerySurface(display, window, EGL14.EGL_HEIGHT, dims, 1));
                return dims;
            } finally {
                require(EGL14.eglDestroySurface(display, window));
            }
        } finally {
            require(EGL14.eglTerminate(display));
        }
    }
}
