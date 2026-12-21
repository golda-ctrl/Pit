package com.pitbike.stunt3d

import android.content.Context
import android.opengl.GLSurfaceView

class GameGLSurfaceView(
    context: Context,
    onHudUpdate: (score: Int, best: Int, speedKmh: Int, combo: String, gameOver: Boolean) -> Unit
) : GLSurfaceView(context) {

    private val renderer: Stunt3DRenderer

    init {
        setEGLContextClientVersion(2)
        renderer = Stunt3DRenderer(onHudUpdate)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun setGas(pressed: Boolean) { renderer.gasPressed = pressed }
    fun setBrake(pressed: Boolean) { renderer.brakePressed = pressed }
    fun setLeanBack(pressed: Boolean) { renderer.leanBackPressed = pressed }
    fun setLeanFwd(pressed: Boolean) { renderer.leanFwdPressed = pressed }
    fun resetGame() { queueEvent { renderer.resetGame() } }
}
