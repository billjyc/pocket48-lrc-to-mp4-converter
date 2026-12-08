package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.opengl.EGL14.*
import android.opengl.EGLExt
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.view.Surface
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class EncoderSurface(
    surface: Surface,
    private val width: Int,
    private val height: Int,
) : Closeable {
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private var context = EGL_NO_CONTEXT
    private var window = EGL_NO_SURFACE
    private var program = 0
    private var texture = 0
    private var position = 0
    private var uv = 0
    private val vertices = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder())
        .asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f))
            rewind()
        }

    init {
        try {
            eglCheck(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0), "初始化")
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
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
            val textures = IntArray(1)
            glGenTextures(1, textures, 0)
            texture = textures[0]
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, texture)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            glUseProgram(program)
            glUniform1i(glGetUniformLocation(program, "tex"), 0)
            glViewport(0, 0, width, height)
            glEnableVertexAttribArray(position)
            glEnableVertexAttribArray(uv)
            glVertexAttribPointer(position, 2, GL_FLOAT, false, 16, vertices.position(0))
            glVertexAttribPointer(uv, 2, GL_FLOAT, false, 16, vertices.position(2))
            glCheck()
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    fun submit(bitmap: Bitmap?, timeUs: Long) {
        if (bitmap != null) GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, bitmap)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glCheck()
        eglCheck(EGLExt.eglPresentationTimeANDROID(display, window, timeUs * 1000), "设置帧时间")
        eglCheck(eglSwapBuffers(display, window), "提交编码帧")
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
        if (display == EGL_NO_DISPLAY) return
        if (eglGetCurrentContext() == context && context != EGL_NO_CONTEXT) {
            if (program != 0) glDeleteProgram(program)
            if (texture != 0) glDeleteTextures(1, intArrayOf(texture), 0)
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
        }
        if (window != EGL_NO_SURFACE) eglDestroySurface(display, window)
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
        eglReleaseThread()
        eglTerminate(display)
    }
}
