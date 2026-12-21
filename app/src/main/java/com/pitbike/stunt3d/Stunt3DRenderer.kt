package com.pitbike.stunt3d

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

class Stunt3DRenderer(
    private val onHudUpdate: (score: Int, best: Int, speedKmh: Int, combo: String, gameOver: Boolean) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile var gasPressed = false
    @Volatile var brakePressed = false
    @Volatile var leanBackPressed = false
    @Volatile var leanFwdPressed = false

    private var program = 0
    private var posHandle = 0
    private var normalHandle = 0
    private var mvpHandle = 0
    private var modelHandle = 0
    private var colorHandle = 0
    private var lightDirHandle = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private lateinit var cubeBuffer: FloatBuffer
    private val cubeVertCount = 36

    private var bikeX = 0f
    private var bikeY = 1.0f
    private var vx = 0f
    private var vy = 0f
    private var pitch = 0f
    private var pitchVel = 0f
    private var wheelSpin = 0f
    private var grounded = true

    private var score = 0
    private var bestScore = 0
    private var comboText = ""
    private var comboTimer = 0f
    private var wheelieTime = 0f
    private var airFlipAccum = 0f
    private var gameOver = false

    private var lastTimeNs = 0L
    private var hudAccum = 0f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.18f, 0.24f, 0.42f, 1.0f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        val vsCode = """
            uniform mat4 uMVP;
            uniform mat4 uModel;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vNormal;
            void main() {
                gl_Position = uMVP * vec4(aPos, 1.0);
                vNormal = mat3(uModel) * aNormal;
            }
        """.trimIndent()

        val fsCode = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLightDir;
            varying vec3 vNormal;
            void main() {
                vec3 n = normalize(vNormal);
                float diff = max(dot(n, normalize(uLightDir)), 0.0);
                float ambient = 0.42;
                vec3 lit = uColor.rgb * (ambient + diff * 0.68);
                gl_FragColor = vec4(lit, uColor.a);
            }
        """.trimIndent()

        program = createProgram(vsCode, fsCode)
        posHandle = GLES20.glGetAttribLocation(program, "aPos")
        normalHandle = GLES20.glGetAttribLocation(program, "aNormal")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        modelHandle = GLES20.glGetUniformLocation(program, "uModel")
        colorHandle = GLES20.glGetUniformLocation(program, "uColor")
        lightDirHandle = GLES20.glGetUniformLocation(program, "uLightDir")

        cubeBuffer = buildUnitCube()
        lastTimeNs = System.nanoTime()
        resetGame()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 58f, ratio, 0.5f, 160f)
    }

    fun resetGame() {
        gameOver = false
        score = 0
        comboText = ""
        comboTimer = 0f
        bikeX = 0f
        bikeY = groundY(0f) + 0.9f
        vx = 0f
        vy = 0f
        pitch = 0f
        pitchVel = 0f
        wheelSpin = 0f
        grounded = true
        wheelieTime = 0f
        airFlipAccum = 0f
    }

    private fun groundY(x: Float): Float {
        if (x < 10f) return 0f
        val d = x - 10f
        val h1 = sin(d * 0.11f) * 1.1f
        val h2 = sin(d * 0.045f) * 0.9f
        val cycle = d % 34f
        val ramp = if (cycle in 20f..26f) {
            val t = (cycle - 20f) / 6f
            sin(t * PI.toFloat() * 0.5f) * 2.8f
        } else if (cycle in 26f..28.5f) {
            val t = (cycle - 26f) / 2.5f
            (1f - t) * 2.8f
        } else {
            0f
        }
        return h1 + h2 + ramp
    }

    private fun groundSlope(x: Float): Float {
        val dx = 0.25f
        val dy = groundY(x + dx) - groundY(x - dx)
        return atan2(dy, dx * 2f)
    }

    private fun update(dt: Float) {
        if (gameOver) return

        val gY = groundY(bikeX)
        val gAng = groundSlope(bikeX)
        val gravity = -26f

        if (grounded) {
            if (gasPressed) {
                vx += 18f * dt
                pitchVel += 3.8f * dt
            }
            if (brakePressed) {
                vx -= 20f * dt
                pitchVel -= 3.2f * dt
            }
            vx -= sin(gAng) * 10f * dt
            vx *= (1f - 0.6f * dt)
            vx = vx.coerceIn(-6f, 24f)

            if (leanBackPressed) pitchVel += 8.2f * dt
            if (leanFwdPressed) pitchVel -= 8.2f * dt

            if (!leanBackPressed && !leanFwdPressed && !gasPressed) {
                pitchVel += (gAng - pitch) * 6.0f * dt
            }
        } else {
            if (leanBackPressed) pitchVel += 11.5f * dt
            if (leanFwdPressed) pitchVel -= 11.5f * dt
            if (gasPressed) pitchVel += 2.6f * dt
        }

        pitchVel *= (1f - 2.4f * dt)
        pitchVel = pitchVel.coerceIn(-8.5f, 8.5f)
        pitch += pitchVel * dt

        vy += gravity * dt
        bikeX += vx * dt
        bikeY += vy * dt
        wheelSpin -= vx * dt * 2.2f

        if (bikeX < -2f) {
            bikeX = -2f
            vx = max(0f, vx)
        }

        val floorY = gY + 0.9f
        if (bikeY <= floorY) {
            if (!grounded) {
                val flips = (abs(airFlipAccum) / (PI.toFloat() * 1.65f)).toInt()
                if (flips >= 1) {
                    val pts = flips * 500
                    score += pts
                    comboText = if (airFlipAccum > 0) "BACKFLIP x$flips! +$pts" else "FRONTFLIP x$flips! +$pts"
                    comboTimer = 1.6f
                }
                airFlipAccum = 0f

                val diff = normalizeAngle(pitch - gAng)
                if (abs(diff) > 1.8f) {
                    gameOver = true
                    comboText = "CRASH! УПАЛ"
                    comboTimer = 99f
                }
            }
            bikeY = floorY
            vy = tan(gAng) * vx
            grounded = true

            val rel = normalizeAngle(pitch - gAng)
            if (rel > 0.35f && rel < 1.45f && vx > 3.5f) {
                wheelieTime += dt
                score += (dt * 140f).toInt()
                if (wheelieTime > 1.0f && comboTimer <= 0.1f) {
                    comboText = "3D WHEELIE! 🔥"
                    comboTimer = 0.8f
                }
            } else {
                wheelieTime = 0f
            }

            if (abs(rel) > 1.95f) {
                gameOver = true
                comboText = "CRASH! УПАЛ"
                comboTimer = 99f
            }
        } else {
            grounded = false
            airFlipAccum += pitchVel * dt
            wheelieTime = 0f
        }

        if (comboTimer > 0f && !gameOver) {
            comboTimer -= dt
            if (comboTimer <= 0f) comboText = ""
        }

        if (score > bestScore) bestScore = score
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a % (2f * PI.toFloat())
        if (r > PI) r -= 2f * PI.toFloat()
        if (r < -PI) r += 2f * PI.toFloat()
        return r
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastTimeNs) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
        lastTimeNs = now

        update(dt)

        hudAccum += dt
        if (hudAccum >= 0.08f) {
            hudAccum = 0f
            val kmh = (abs(vx) * 3.8f).toInt()
            onHudUpdate(score, bestScore, kmh, comboText, gameOver)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        val camX = bikeX - 5.5f
        val camY = bikeY + 4.4f
        val camZ = 12.5f
        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY, camZ,
            bikeX + 2.5f, bikeY + 0.5f, 0f,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glUniform3f(lightDirHandle, 0.45f, 0.85f, 0.55f)

        cubeBuffer.position(0)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, 24, cubeBuffer)
        GLES20.glEnableVertexAttribArray(posHandle)
        cubeBuffer.position(3)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, 24, cubeBuffer)
        GLES20.glEnableVertexAttribArray(normalHandle)

        val segStart = (bikeX / 2f).toInt() * 2 - 14
        val segEnd = segStart + 64
        for (i in segStart..segEnd step 2) {
            val x1 = i.toFloat()
            val x2 = x1 + 2.0f
            val y1 = groundY(x1)
            val y2 = groundY(x2)
            val midX = (x1 + x2) * 0.5f
            val midY = (y1 + y2) * 0.5f
            val len = hypot(x2 - x1, y2 - y1) + 0.12f
            val angDeg = Math.toDegrees(atan2(y2 - y1, x2 - x1).toDouble()).toFloat()

            drawBox(midX, midY - 0.5f, 0f, len, 1.0f, 4.6f, angDeg, 0.48f, 0.34f, 0.22f)
            drawBox(midX, midY - 0.45f, -4.8f, len, 0.9f, 5.0f, angDeg, 0.28f, 0.58f, 0.22f)
            drawBox(midX, midY - 0.45f, 4.8f, len, 0.9f, 5.0f, angDeg, 0.28f, 0.58f, 0.22f)

            if (i % 10 == 0 && i > 0) {
                drawBox(x1, y1 + 1.1f, -2.8f, 0.25f, 2.2f, 0.25f, 0f, 1.0f, 0.45f, 0.05f)
                drawBox(x1, y1 + 1.1f, 2.8f, 0.25f, 2.2f, 0.25f, 0f, 1.0f, 0.45f, 0.05f)
            }
        }

        drawPitbike3D()

        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(normalHandle)
    }

    private fun drawPitbike3D() {
        val pitchDeg = Math.toDegrees(pitch.toDouble()).toFloat()

        fun drawBikePart(lx: Float, ly: Float, lz: Float, sx: Float, sy: Float, sz: Float, rotZ: Float, r: Float, g: Float, b: Float) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bikeX, bikeY, 0f)
            Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
            Matrix.translateM(modelMatrix, 0, lx, ly, lz)
            if (rotZ != 0f) Matrix.rotateM(modelMatrix, 0, rotZ, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
            submitBox(r, g, b)
        }

        val spinDeg = Math.toDegrees(wheelSpin.toDouble()).toFloat()

        drawBikePart(-0.95f, -0.45f, 0f, 0.85f, 0.85f, 0.28f, spinDeg, 0.1f, 0.1f, 0.12f)
        drawBikePart(-0.95f, -0.45f, 0f, 0.42f, 0.42f, 0.34f, spinDeg, 0.85f, 0.88f, 0.92f)
        drawBikePart(1.0f, -0.45f, 0f, 0.85f, 0.85f, 0.26f, spinDeg, 0.1f, 0.1f, 0.12f)
        drawBikePart(1.0f, -0.45f, 0f, 0.42f, 0.42f, 0.32f, spinDeg, 0.85f, 0.88f, 0.92f)

        drawBikePart(-0.35f, -0.1f, 0f, 1.15f, 0.18f, 0.26f, 18f, 0.18f, 0.18f, 0.22f)
        drawBikePart(0.05f, -0.22f, 0f, 0.65f, 0.48f, 0.42f, 0f, 0.68f, 0.72f, 0.78f)
        drawBikePart(-0.65f, -0.02f, 0.24f, 0.85f, 0.14f, 0.14f, 16f, 0.82f, 0.82f, 0.88f)
        drawBikePart(-0.25f, 0.28f, 0f, 1.25f, 0.22f, 0.44f, 0f, 1.0f, 0.42f, 0.02f)
        drawBikePart(0.95f, 0.22f, 0f, 0.65f, 0.1f, 0.26f, -8f, 1.0f, 0.42f, 0.02f)
        drawBikePart(0.75f, 0.15f, 0f, 0.14f, 1.15f, 0.32f, 22f, 0.88f, 0.9f, 0.95f)
        drawBikePart(0.55f, 0.72f, 0f, 0.12f, 0.12f, 1.15f, 0f, 0.12f, 0.12f, 0.14f)

        drawBikePart(-0.15f, 0.78f, 0f, 0.42f, 0.72f, 0.56f, -18f, 0.16f, 0.45f, 0.92f)
        drawBikePart(-0.15f, 0.18f, 0.28f, 0.45f, 0.22f, 0.22f, -32f, 0.16f, 0.18f, 0.22f)
        drawBikePart(-0.15f, 0.18f, -0.28f, 0.45f, 0.22f, 0.22f, -32f, 0.16f, 0.18f, 0.22f)
        drawBikePart(0.05f, 1.32f, 0f, 0.44f, 0.44f, 0.44f, 0f, 0.96f, 0.96f, 0.98f)
        drawBikePart(0.24f, 1.34f, 0f, 0.18f, 0.16f, 0.34f, 0f, 1.0f, 0.35f, 0.0f)
    }

    private fun drawBox(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, rotZDeg: Float, r: Float, g: Float, b: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        if (rotZDeg != 0f) Matrix.rotateM(modelMatrix, 0, rotZDeg, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        submitBox(r, g, b)
    }

    private fun submitBox(r: Float, g: Float, b: Float) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(modelHandle, 1, false, modelMatrix, 0)
        GLES20.glUniform4f(colorHandle, r, g, b, 1.0f)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, cubeVertCount)
    }

    private fun buildUnitCube(): FloatBuffer {
        val v = floatArrayOf(
            -0.5f,-0.5f, 0.5f, 0f,0f,1f,  0.5f,-0.5f, 0.5f, 0f,0f,1f,  0.5f, 0.5f, 0.5f, 0f,0f,1f,
            -0.5f,-0.5f, 0.5f, 0f,0f,1f,  0.5f, 0.5f, 0.5f, 0f,0f,1f, -0.5f, 0.5f, 0.5f, 0f,0f,1f,
             0.5f,-0.5f,-0.5f, 0f,0f,-1f, -0.5f,-0.5f,-0.5f, 0f,0f,-1f, -0.5f, 0.5f,-0.5f, 0f,0f,-1f,
             0.5f,-0.5f,-0.5f, 0f,0f,-1f, -0.5f, 0.5f,-0.5f, 0f,0f,-1f,  0.5f, 0.5f,-0.5f, 0f,0f,-1f,
            -0.5f,-0.5f,-0.5f,-1f,0f,0f, -0.5f,-0.5f, 0.5f,-1f,0f,0f, -0.5f, 0.5f, 0.5f,-1f,0f,0f,
            -0.5f,-0.5f,-0.5f,-1f,0f,0f, -0.5f, 0.5f, 0.5f,-1f,0f,0f, -0.5f, 0.5f,-0.5f,-1f,0f,0f,
             0.5f,-0.5f, 0.5f, 1f,0f,0f,  0.5f,-0.5f,-0.5f, 1f,0f,0f,  0.5f, 0.5f,-0.5f, 1f,0f,0f,
             0.5f,-0.5f, 0.5f, 1f,0f,0f,  0.5f, 0.5f,-0.5f, 1f,0f,0f,  0.5f, 0.5f, 0.5f, 1f,0f,0f,
            -0.5f, 0.5f, 0.5f, 0f,1f,0f,  0.5f, 0.5f, 0.5f, 0f,1f,0f,  0.5f, 0.5f,-0.5f, 0f,1f,0f,
            -0.5f, 0.5f, 0.5f, 0f,1f,0f,  0.5f, 0.5f,-0.5f, 0f,1f,0f, -0.5f, 0.5f,-0.5f, 0f,1f,0f,
            -0.5f,-0.5f,-0.5f, 0f,-1f,0f, 0.5f,-0.5f,-0.5f, 0f,-1f,0f, 0.5f,-0.5f, 0.5f, 0f,-1f,0f,
            -0.5f,-0.5f,-0.5f, 0f,-1f,0f, 0.5f,-0.5f, 0.5f, 0f,-1f,0f,-0.5f,-0.5f, 0.5f, 0f,-1f,0f
        )
        return ByteBuffer.allocateDirect(v.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(v)
            .apply { position(0) }
    }

    private fun createProgram(vsCode: String, fsCode: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsCode)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsCode)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, code: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, code)
        GLES20.glCompileShader(shader)
        return shader
    }
}
