package com.pitbike.stunt3d

import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var glView: GameGLSurfaceView
    private lateinit var scoreText: TextView
    private lateinit var speedText: TextView
    private lateinit var comboText: TextView
    private lateinit var restartBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)

        glView = GameGLSurfaceView(this) { score, best, speedKmh, combo, gameOver ->
            runOnUiThread {
                scoreText.text = "ОЧКИ: $score   РЕКОРД: $best"
                speedText.text = "$speedKmh КМ/Ч"
                if (combo.isNotEmpty()) {
                    comboText.text = combo
                    comboText.visibility = View.VISIBLE
                    comboText.setTextColor(if (gameOver) Color.rgb(255, 80, 80) else Color.rgb(255, 230, 80))
                } else {
                    comboText.visibility = View.GONE
                }
                restartBtn.visibility = if (gameOver) View.VISIBLE else View.GONE
            }
        }
        root.addView(glView)

        val topHud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(48, 28, 48, 0)
        }
        scoreText = TextView(this).apply {
            text = "ОЧКИ: 0   РЕКОРД: 0"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }
        speedText = TextView(this).apply {
            text = "0 КМ/Ч"
            setTextColor(Color.rgb(255, 210, 90))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }
        topHud.addView(scoreText)
        topHud.addView(speedText)
        root.addView(topHud, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        comboText = TextView(this).apply {
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            setShadowLayer(8f, 0f, 3f, Color.BLACK)
        }
        root.addView(comboText, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            bottomMargin = 140
        })

        restartBtn = Button(this).apply {
            text = "ЗАНОВО"
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(Color.argb(230, 255, 105, 0))
            visibility = View.GONE
            setOnClickListener { glView.resetGame() }
        }
        root.addView(restartBtn, FrameLayout.LayoutParams(420, 140, Gravity.CENTER).apply {
            topMargin = 100
        })

        val leftPad = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(36, 0, 0, 36)
        }
        val btnBack = createControlButton("⟲\nНАЗАД", Color.argb(150, 60, 125, 235)) { down ->
            glView.setLeanBack(down)
        }
        val btnFwd = createControlButton("⟳\nВПЕРЁД", Color.argb(150, 60, 125, 235)) { down ->
            glView.setLeanFwd(down)
        }
        leftPad.addView(btnBack, LinearLayout.LayoutParams(190, 160).apply { rightMargin = 20 })
        leftPad.addView(btnFwd, LinearLayout.LayoutParams(190, 160))
        root.addView(leftPad, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))

        val rightPad = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 36, 36)
        }
        val btnBrake = createControlButton("СТОП", Color.argb(150, 220, 60, 60)) { down ->
            glView.setBrake(down)
        }
        val btnGas = createControlButton("ГАЗ", Color.argb(150, 50, 195, 95)) { down ->
            glView.setGas(down)
        }
        rightPad.addView(btnBrake, LinearLayout.LayoutParams(190, 160).apply { rightMargin = 20 })
        rightPad.addView(btnGas, LinearLayout.LayoutParams(190, 160))
        root.addView(rightPad, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END))

        setContentView(root)
        hideSystemUI()
    }

    private fun createControlButton(label: String, bgColor: Int, onState: (Boolean) -> Unit): Button {
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setBackgroundColor(bgColor)
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        v.alpha = 1.0f
                        onState(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                        v.alpha = 0.78f
                        onState(false)
                    }
                }
                true
            }
            alpha = 0.78f
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemUI()
        glView.onResume()
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
    }

    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
        }
    }
}
