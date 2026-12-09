package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.opengl.EGL14.EGL_BLUE_SIZE
import android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION
import android.opengl.EGL14.EGL_DEFAULT_DISPLAY
import android.opengl.EGL14.EGL_GREEN_SIZE
import android.opengl.EGL14.EGL_NONE
import android.opengl.EGL14.EGL_NO_CONTEXT
import android.opengl.EGL14.EGL_NO_DISPLAY
import android.opengl.EGL14.EGL_NO_SURFACE
import android.opengl.EGL14.EGL_OPENGL_ES2_BIT
import android.opengl.EGL14.EGL_RED_SIZE
import android.opengl.EGL14.EGL_RENDERABLE_TYPE
import android.opengl.EGL14.EGL_SURFACE_TYPE
import android.opengl.EGL14.EGL_WINDOW_BIT
import android.opengl.EGL14.eglChooseConfig
import android.opengl.EGL14.eglCreateContext
import android.opengl.EGL14.eglCreateWindowSurface
import android.opengl.EGL14.eglDestroyContext
import android.opengl.EGL14.eglDestroySurface
import android.opengl.EGL14.eglGetCurrentContext
import android.opengl.EGL14.eglGetDisplay
import android.opengl.EGL14.eglGetError
import android.opengl.EGL14.eglInitialize
import android.opengl.EGL14.eglMakeCurrent
import android.opengl.EGL14.eglReleaseThread
import android.opengl.EGL14.eglSwapBuffers
import android.opengl.EGL14.eglTerminate
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES20.GL_BLEND
import android.opengl.GLES20.GL_ONE
import android.opengl.GLES20.GL_ONE_MINUS_SRC_ALPHA
import android.opengl.GLES20.GL_CLAMP_TO_EDGE
import android.opengl.GLES20.GL_COMPILE_STATUS
import android.opengl.GLES20.GL_FLOAT
import android.opengl.GLES20.GL_FRAGMENT_SHADER
import android.opengl.GLES20.GL_LINK_STATUS
import android.opengl.GLES20.GL_NEAREST
import android.opengl.GLES20.GL_NO_ERROR
import android.opengl.GLES20.GL_RGBA
import android.opengl.GLES20.GL_TEXTURE0
import android.opengl.GLES20.GL_TEXTURE_2D
import android.opengl.GLES20.GL_TEXTURE_MAG_FILTER
import android.opengl.GLES20.GL_TEXTURE_MIN_FILTER
import android.opengl.GLES20.GL_TEXTURE_WRAP_S
import android.opengl.GLES20.GL_TEXTURE_WRAP_T
import android.opengl.GLES20.GL_TRIANGLE_STRIP
import android.opengl.GLES20.GL_TRUE
import android.opengl.GLES20.GL_UNSIGNED_BYTE
import android.opengl.GLES20.GL_VERTEX_SHADER
import android.opengl.GLES20.glActiveTexture
import android.opengl.GLES20.glAttachShader
import android.opengl.GLES20.glBindTexture
import android.opengl.GLES20.glBlendFunc
import android.opengl.GLES20.glDisable
import android.opengl.GLES20.glEnable
import android.opengl.GLES20.glCompileShader
import android.opengl.GLES20.glCreateProgram
import android.opengl.GLES20.glCreateShader
import android.opengl.GLES20.glDeleteProgram
import android.opengl.GLES20.glDeleteShader
import android.opengl.GLES20.glDeleteTextures
import android.opengl.GLES20.glDrawArrays
import android.opengl.GLES20.glEnableVertexAttribArray
import android.opengl.GLES20.glGenTextures
import android.opengl.GLES20.glGetAttribLocation
import android.opengl.GLES20.glGetError
import android.opengl.GLES20.glGetProgramInfoLog
import android.opengl.GLES20.glGetProgramiv
import android.opengl.GLES20.glGetShaderInfoLog
import android.opengl.GLES20.glGetShaderiv
import android.opengl.GLES20.glGetUniformLocation
import android.opengl.GLES20.glLinkProgram
import android.opengl.GLES20.glShaderSource
import android.opengl.GLES20.glTexImage2D
import android.opengl.GLES20.glTexParameteri
import android.opengl.GLES20.glUniform1i
import android.opengl.GLES20.glUseProgram
import android.opengl.GLES20.glVertexAttribPointer
import android.opengl.GLES20.glViewport
import android.opengl.GLUtils
import android.util.Log
import android.view.Surface
import com.pockt48.lrc_to_cc_video.domain.model.PixelBounds
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class EncoderSurface(
    surface: Surface,
    private val width: Int,
    private val height: Int,
    private val region: PixelBounds? = null,
) : Closeable {
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private var context = EGL_NO_CONTEXT
    private var window = EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private var backgroundTexture = 0
    private var hasLayer = false
    private var initialized = false
    private var closed = false
    private var position = 0
    private var uv = 0
    private val vertices = quad(-1f, -1f, 1f, 1f)
    private val regionVertices = region?.takeIf { it.width > 0 && it.height > 0 }?.let {
        quad(
            2f * it.left / width - 1,
            1 - 2f * it.bottom / height,
            2f * it.right / width - 1,
            1 - 2f * it.top / height,
        )
    }

    init {
        try {
            eglCheck(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0), "初始化")
            initialized = true
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val attributes = intArrayOf(
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT, EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL_NONE,
            )
            eglCheck(eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0, "选择配置")
            context = eglCreateContext(
                display, configs[0], EGL_NO_CONTEXT,
                intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE), 0,
            )
            eglCheck(context != EGL_NO_CONTEXT, "创建上下文")
            window = eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL_NONE), 0)
            eglCheck(window != EGL_NO_SURFACE, "创建编码画布")
            eglCheck(eglMakeCurrent(display, window, window, context), "绑定编码画布")

            val vertex = shader(
                GL_VERTEX_SHADER,
                "attribute vec2 p; attribute vec2 t; varying vec2 uv; void main(){gl_Position=vec4(p,0.,1.);uv=t;}",
            )
            val fragment = shader(
                GL_FRAGMENT_SHADER,
                "precision mediump float; uniform sampler2D tex; varying vec2 uv; void main(){gl_FragColor=texture2D(tex,uv);}",
            )
            program = glCreateProgram()
            glAttachShader(program, vertex)
            glAttachShader(program, fragment)
            glLinkProgram(program)
            glDeleteShader(vertex)
            glDeleteShader(fragment)
            val linked = IntArray(1)
            glGetProgramiv(program, GL_LINK_STATUS, linked, 0)
            check(linked[0] == GL_TRUE) { "着色器链接失败：${glGetProgramInfoLog(program)}" }
            position = glGetAttribLocation(program, "p")
            uv = glGetAttribLocation(program, "t")
            glActiveTexture(GL_TEXTURE0)
            if (region != null) backgroundTexture = allocateTexture(width, height)
            if (region == null || regionVertices != null) {
                texture = allocateTexture(region?.width ?: width, region?.height ?: height)
            }
            glUseProgram(program)
            glUniform1i(glGetUniformLocation(program, "tex"), 0)
            glViewport(0, 0, width, height)
            glEnableVertexAttribArray(position)
            glEnableVertexAttribArray(uv)
            glCheck()
        } catch (failure: Throwable) {
            try {
                close()
            } catch (cleanup: Throwable) {
                if (cleanup !== failure) failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    fun setBackground(bitmap: Bitmap) {
        check(backgroundTexture != 0)
        glBindTexture(GL_TEXTURE_2D, backgroundTexture)
        GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, bitmap)
        glCheck()
    }

    fun submit(bitmap: Bitmap?, timeUs: Long) {
        if (backgroundTexture != 0) {
            glBindTexture(GL_TEXTURE_2D, backgroundTexture)
            draw(vertices)
        }
        if (texture != 0) {
            glBindTexture(GL_TEXTURE_2D, texture)
            if (bitmap != null) {
                GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, bitmap)
                hasLayer = true
            }
            if (region == null) {
                draw(vertices)
            } else if (hasLayer && regionVertices != null) {
                glEnable(GL_BLEND)
                glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
                draw(regionVertices)
                glDisable(GL_BLEND)
            }
        }
        glCheck()
        eglCheck(EGLExt.eglPresentationTimeANDROID(display, window, timeUs * 1000), "设置帧时间")
        eglCheck(eglSwapBuffers(display, window), "提交编码帧")
    }

    private fun quad(left: Float, bottom: Float, right: Float, top: Float) =
        ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(left, bottom, 0f, 1f, right, bottom, 1f, 1f,
                left, top, 0f, 0f, right, top, 1f, 0f))
            rewind()
        }

    private fun draw(buffer: java.nio.FloatBuffer) {
        glVertexAttribPointer(position, 2, GL_FLOAT, false, 16, buffer.position(0))
        glVertexAttribPointer(uv, 2, GL_FLOAT, false, 16, buffer.position(2))
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun allocateTexture(width: Int, height: Int): Int {
        val textures = IntArray(1)
        glGenTextures(1, textures, 0)
        glBindTexture(GL_TEXTURE_2D, textures[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        return textures[0]
    }

    private fun shader(type: Int, source: String): Int {
        val shader = glCreateShader(type)
        glShaderSource(shader, source)
        glCompileShader(shader)
        val compiled = IntArray(1)
        glGetShaderiv(shader, GL_COMPILE_STATUS, compiled, 0)
        check(compiled[0] == GL_TRUE) { "着色器编译失败：${glGetShaderInfoLog(shader)}" }
        return shader
    }

    private fun glCheck() {
        val code = glGetError()
        check(code == GL_NO_ERROR) { "OpenGL 绘制失败（0x${code.toString(16)}）" }
    }

    private fun eglCheck(success: Boolean, action: String) {
        check(success) { "EGL $action 失败（0x${eglGetError().toString(16)}）" }
    }

    override fun close() {
        if (closed || !initialized) return
        closed = true
        if (eglGetCurrentContext() == context && context != EGL_NO_CONTEXT) {
            if (program != 0) glDeleteProgram(program)
            if (texture != 0) glDeleteTextures(1, intArrayOf(texture), 0)
            if (backgroundTexture != 0) glDeleteTextures(1, intArrayOf(backgroundTexture), 0)
            logCleanup(eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT), "detach context")
        }
        if (window != EGL_NO_SURFACE) logCleanup(eglDestroySurface(display, window), "destroy surface")
        if (context != EGL_NO_CONTEXT) logCleanup(eglDestroyContext(display, context), "destroy context")
        logCleanup(eglReleaseThread(), "release thread")
        logCleanup(eglTerminate(display), "terminate display")
    }

    private fun logCleanup(success: Boolean, operation: String) {
        if (!success) Log.w("EncoderSurface", "Could not $operation (0x${eglGetError().toString(16)})")
    }
}
