package com.reaprojects.poc

import android.app.Activity
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Scaffold activity: fullscreen landscape GLSurfaceView backed by the native
 * library. The real game screens (title, duel, deck editor) replace this
 * renderer in later tasks (S6).
 */
class MainActivity : Activity() {

    private lateinit var glView: PocGLView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        glView = PocGLView(this)
        setContentView(glView)
        Log.i(TAG, "native library version: ${nativeVersion()}")
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
    }

    private external fun nativeVersion(): String

    companion object {
        private const val TAG = "PoC"

        init {
            System.loadLibrary("poc")
        }
    }
}

class PocGLView(activity: Activity) : GLSurfaceView(activity) {
    init {
        setEGLContextClientVersion(2)
        setRenderer(PocRenderer())
        renderMode = RENDERMODE_CONTINUOUSLY
        keepScreenOn = true
    }
}

class PocRenderer : GLSurfaceView.Renderer {
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Deep purple placeholder background; replaced by real UI in S6.
        gl?.glClearColor(0.16f, 0.08f, 0.24f, 1.0f)
        Log.i("PoC", "GL version: ${gl?.glGetString(GL10.GL_VERSION)}")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        gl?.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        gl?.glClear(GL10.GL_COLOR_BUFFER_BIT)
    }
}
