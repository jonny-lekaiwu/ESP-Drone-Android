package se.bitcraze.crazyfliecontrol2;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.util.AttributeSet;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Fullscreen OpenGL ES 2.0 video renderer running the exact Web UI 8x8 JPEG block-boundary
 * deblocking + AMD CAS contrast-adaptive sharpening + sub-LSB dithering fragment shader.
 */
public class GlVideoSurfaceView extends GLSurfaceView implements GLSurfaceView.Renderer {

    private static final String TAG = "GlVideoSurfaceView";

    private static final String VERTEX_SHADER =
            "attribute vec2 aPos;\n"
            + "varying vec2 vScreenUv;\n"
            + "void main() {\n"
            + "  vScreenUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5);\n"
            + "  gl_Position = vec4(aPos, 0.0, 1.0);\n"
            + "}\n";

    private static final String FRAGMENT_SHADER =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "varying vec2 vScreenUv;\n"
            + "uniform sampler2D uTex;\n"
            + "uniform vec2 uTexSize;\n"
            + "uniform vec2 uInvTexSize;\n"
            + "uniform vec2 uUvScale;\n"
            + "uniform vec2 uFlip;\n"
            + "uniform float uSharpness;\n"
            + "\n"
            + "float luma(vec3 c) {\n"
            + "  return dot(c, vec3(0.299, 0.587, 0.114));\n"
            + "}\n"
            + "\n"
            + "vec3 sampleDeblocked(vec2 uv) {\n"
            + "  vec2 lo = uInvTexSize * 0.5;\n"
            + "  vec2 hi = vec2(1.0) - lo;\n"
            + "  vec2 cuv = clamp(uv, lo, hi);\n"
            + "  vec3 c = texture2D(uTex, cuv).rgb;\n"
            + "  vec2 texelPos = cuv * uTexSize;\n"
            + "  vec2 blkPhase = mod(texelPos, 8.0);\n"
            + "\n"
            + "  float distX = min(blkPhase.x, 8.0 - blkPhase.x);\n"
            + "  if (distX < 1.35) {\n"
            + "    float dirX = (blkPhase.x < 4.0) ? -1.0 : 1.0;\n"
            + "    vec3 acrossX = texture2D(uTex, clamp(cuv + vec2(dirX * uInvTexSize.x, 0.0), lo, hi)).rgb;\n"
            + "    float edgeGuardX = smoothstep(0.085, 0.014, abs(luma(c) - luma(acrossX)));\n"
            + "    c = mix(c, acrossX, (1.0 - distX / 1.35) * 0.35 * edgeGuardX);\n"
            + "  }\n"
            + "\n"
            + "  float distY = min(blkPhase.y, 8.0 - blkPhase.y);\n"
            + "  if (distY < 1.35) {\n"
            + "    float dirY = (blkPhase.y < 4.0) ? -1.0 : 1.0;\n"
            + "    vec3 acrossY = texture2D(uTex, clamp(cuv + vec2(0.0, dirY * uInvTexSize.y), lo, hi)).rgb;\n"
            + "    float edgeGuardY = smoothstep(0.085, 0.014, abs(luma(c) - luma(acrossY)));\n"
            + "    c = mix(c, acrossY, (1.0 - distY / 1.35) * 0.35 * edgeGuardY);\n"
            + "  }\n"
            + "  return c;\n"
            + "}\n"
            + "\n"
            + "void main() {\n"
            + "  vec2 fUv = vec2(uFlip.x < 0.0 ? (1.0 - vScreenUv.x) : vScreenUv.x,\n"
            + "                  uFlip.y < 0.0 ? (1.0 - vScreenUv.y) : vScreenUv.y);\n"
            + "  vec2 uv = (fUv - 0.5) * uUvScale + 0.5;\n"
            + "  if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {\n"
            + "    gl_FragColor = vec4(0.043, 0.055, 0.071, 1.0);\n"
            + "    return;\n"
            + "  }\n"
            + "  vec2 lo = uInvTexSize * 0.5;\n"
            + "  vec2 hi = vec2(1.0) - lo;\n"
            + "  vec3 e = sampleDeblocked(uv);\n"
            + "  vec2 stepUv = uInvTexSize * 0.85;\n"
            + "  vec3 n  = texture2D(uTex, clamp(uv - vec2(0.0, stepUv.y), lo, hi)).rgb;\n"
            + "  vec3 s  = texture2D(uTex, clamp(uv + vec2(0.0, stepUv.y), lo, hi)).rgb;\n"
            + "  vec3 w  = texture2D(uTex, clamp(uv - vec2(stepUv.x, 0.0), lo, hi)).rgb;\n"
            + "  vec3 ea = texture2D(uTex, clamp(uv + vec2(stepUv.x, 0.0), lo, hi)).rgb;\n"
            + "\n"
            + "  vec3 minRGB = min(e, min(min(n, s), min(w, ea)));\n"
            + "  vec3 maxRGB = max(e, max(max(n, s), max(w, ea)));\n"
            + "  float minL = luma(minRGB);\n"
            + "  float maxL = luma(maxRGB);\n"
            + "  float amp = sqrt(clamp(min(minL, 1.0 - maxL) / max(maxL, 0.0001), 0.0, 1.0));\n"
            + "  float wCas = -amp * uSharpness;\n"
            + "  vec3 cas = (e + (n + s + w + ea) * wCas) / (1.0 + 4.0 * wCas);\n"
            + "  cas = clamp(cas, minRGB * 0.96, min(vec3(1.0), maxRGB * 1.04));\n"
            + "\n"
            + "  float dither = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;\n"
            + "  gl_FragColor = vec4(clamp(cas + dither / 255.0, 0.0, 1.0), 1.0);\n"
            + "}\n";

    private final FloatBuffer mTriangleVertices;
    private final Object mFrameLock = new Object();
    private Bitmap mPendingBitmap;
    private volatile boolean mClearRequested = false;

    private volatile boolean mCoverMode = true;
    private volatile boolean mPortraitMode = false;
    private volatile boolean mFlipHorizontal = false;
    private volatile boolean mFlipVertical = false;
    private volatile int mLastFrameWidth = 0;
    private volatile int mLastFrameHeight = 0;

    // GL-thread state
    private int mProgram = 0;
    private int mTextureId = 0;
    private int mAttrPos = -1;
    private int mUniTex = -1;
    private int mUniTexSize = -1;
    private int mUniInvTexSize = -1;
    private int mUniUvScale = -1;
    private int mUniFlip = -1;
    private int mUniSharpness = -1;
    private int mSurfaceWidth = 1;
    private int mSurfaceHeight = 1;
    private int mTexWidth = 0;
    private int mTexHeight = 0;
    private boolean mHasValidTexture = false;

    public GlVideoSurfaceView(Context context) {
        super(context);
        mTriangleVertices = createFullscreenTriangleBuffer();
        initGlSurface();
    }

    public GlVideoSurfaceView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTriangleVertices = createFullscreenTriangleBuffer();
        initGlSurface();
    }

    private static FloatBuffer createFullscreenTriangleBuffer() {
        float[] coords = new float[]{
                -1.0f, -1.0f,
                 3.0f, -1.0f,
                -1.0f,  3.0f
        };
        ByteBuffer bb = ByteBuffer.allocateDirect(coords.length * 4)
                .order(ByteOrder.nativeOrder());
        FloatBuffer fb = bb.asFloatBuffer();
        fb.put(coords);
        fb.position(0);
        return fb;
    }

    private void initGlSurface() {
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 0, 0, 0);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    public void submitFrame(Bitmap frame) {
        if (frame == null || frame.isRecycled()) {
            return;
        }
        mLastFrameWidth = frame.getWidth();
        mLastFrameHeight = frame.getHeight();
        Bitmap superseded = null;
        synchronized (mFrameLock) {
            if (mPendingBitmap != null && mPendingBitmap != frame) {
                superseded = mPendingBitmap;
            }
            mPendingBitmap = frame;
            mClearRequested = false;
        }
        if (superseded != null) {
            VideoBitmapPool.release(superseded);
        }
        requestRender();
    }

    public void clearVideoStage() {
        mLastFrameWidth = 0;
        mLastFrameHeight = 0;
        Bitmap dropped = null;
        synchronized (mFrameLock) {
            dropped = mPendingBitmap;
            mPendingBitmap = null;
            mClearRequested = true;
        }
        if (dropped != null) {
            VideoBitmapPool.release(dropped);
        }
        requestRender();
    }

    public void setVideoFitCover(boolean cover) {
        if (mCoverMode != cover) {
            mCoverMode = cover;
            requestRender();
        }
    }

    public void setPortraitMode(boolean portrait) {
        if (mPortraitMode != portrait) {
            mPortraitMode = portrait;
            requestRender();
        }
    }

    public void setCameraFlip(boolean flipHorizontal, boolean flipVertical) {
        if (mFlipHorizontal != flipHorizontal || mFlipVertical != flipVertical) {
            mFlipHorizontal = flipHorizontal;
            mFlipVertical = flipVertical;
            requestRender();
        }
    }

    public int getLastFrameWidth() {
        return mLastFrameWidth;
    }

    public int getLastFrameHeight() {
        return mLastFrameHeight;
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glClearColor(0.055f, 0.071f, 0.094f, 1.0f);

        mTexWidth = 0;
        mTexHeight = 0;
        mHasValidTexture = false;

        int vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER);
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER);
        if (vs == 0 || fs == 0) {
            mProgram = 0;
            return;
        }
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);

        int[] linkStatus = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linkStatus, 0);
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link failed: " + GLES20.glGetProgramInfoLog(prog));
            GLES20.glDeleteProgram(prog);
            mProgram = 0;
            return;
        }
        mProgram = prog;
        mAttrPos = GLES20.glGetAttribLocation(prog, "aPos");
        mUniTex = GLES20.glGetUniformLocation(prog, "uTex");
        mUniTexSize = GLES20.glGetUniformLocation(prog, "uTexSize");
        mUniInvTexSize = GLES20.glGetUniformLocation(prog, "uInvTexSize");
        mUniUvScale = GLES20.glGetUniformLocation(prog, "uUvScale");
        mUniFlip = GLES20.glGetUniformLocation(prog, "uFlip");
        mUniSharpness = GLES20.glGetUniformLocation(prog, "uSharpness");

        int[] texIds = new int[1];
        GLES20.glGenTextures(1, texIds, 0);
        mTextureId = texIds[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        mSurfaceWidth = Math.max(1, width);
        mSurfaceHeight = Math.max(1, height);
        GLES20.glViewport(0, 0, mSurfaceWidth, mSurfaceHeight);
        requestRender();
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        Bitmap nextBitmap = null;
        boolean doClear = false;
        synchronized (mFrameLock) {
            if (mClearRequested) {
                doClear = true;
                mClearRequested = false;
            }
            if (mPendingBitmap != null) {
                nextBitmap = mPendingBitmap;
                mPendingBitmap = null;
            }
        }

        if (doClear) {
            mHasValidTexture = false;
            mTexWidth = 0;
            mTexHeight = 0;
        }

        if (nextBitmap != null && !nextBitmap.isRecycled()) {
            int w = nextBitmap.getWidth();
            int h = nextBitmap.getHeight();
            if (w > 0 && h > 0 && mTextureId != 0) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);
                if (!mHasValidTexture || w != mTexWidth || h != mTexHeight) {
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, nextBitmap, 0);
                    mTexWidth = w;
                    mTexHeight = h;
                    mHasValidTexture = true;
                } else {
                    GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, nextBitmap);
                }
            }
            VideoBitmapPool.release(nextBitmap);
        }

        GLES20.glViewport(0, 0, mSurfaceWidth, mSurfaceHeight);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);

        if (!mHasValidTexture || mProgram == 0 || mTexWidth <= 0 || mTexHeight <= 0) {
            return;
        }

        boolean useCover = mCoverMode && !mPortraitMode;
        float canvasAspect = (float) mSurfaceWidth / (float) mSurfaceHeight;
        float srcAspect = (float) mTexWidth / (float) mTexHeight;
        float uvScaleX = 1.0f;
        float uvScaleY = 1.0f;
        if (useCover) {
            if (canvasAspect > srcAspect) {
                uvScaleY = srcAspect / canvasAspect;
            } else {
                uvScaleX = canvasAspect / srcAspect;
            }
        } else {
            if (canvasAspect > srcAspect) {
                uvScaleX = canvasAspect / srcAspect;
            } else {
                uvScaleY = srcAspect / canvasAspect;
            }
        }

        GLES20.glUseProgram(mProgram);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, mTextureId);

        GLES20.glUniform1i(mUniTex, 0);
        GLES20.glUniform2f(mUniTexSize, (float) mTexWidth, (float) mTexHeight);
        GLES20.glUniform2f(mUniInvTexSize, 1.0f / (float) mTexWidth, 1.0f / (float) mTexHeight);
        GLES20.glUniform2f(mUniUvScale, uvScaleX, uvScaleY);
        GLES20.glUniform2f(mUniFlip, mFlipHorizontal ? -1.0f : 1.0f, mFlipVertical ? -1.0f : 1.0f);
        GLES20.glUniform1f(mUniSharpness, 0.21f);

        mTriangleVertices.position(0);
        GLES20.glEnableVertexAttribArray(mAttrPos);
        GLES20.glVertexAttribPointer(mAttrPos, 2, GLES20.GL_FLOAT, false, 0, mTriangleVertices);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3);
        GLES20.glDisableVertexAttribArray(mAttrPos);
    }

    private static int compileShader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        if (shader == 0) return 0;
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] compiled = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0);
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }
}
