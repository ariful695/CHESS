package com.example.chess

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView

/** Rive-backed Owl when owl_coach.riv is supplied; animated AGSL aura with a legacy fallback. */
@Composable
fun OwlMascot(mood: OwlMood, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val riveView = remember(context) { createRiveOwlView(context) }
    val face = when (mood) {
        OwlMood.THINKING -> R.drawable.owl_think
        OwlMood.SAD -> R.drawable.owl_sad
        OwlMood.VICTORY, OwlMood.HAPPY, OwlMood.NEUTRAL -> R.drawable.owl_happy
    }
    Box(modifier) {
        AndroidView(factory = { OwlAuraView(it) }, modifier = Modifier.matchParentSize())
        if (riveView != null) AndroidView(factory = { riveView }, modifier = Modifier.matchParentSize())
        else Image(painterResource(face), "Chess coach owl", Modifier.matchParentSize(), contentScale = ContentScale.Fit)
    }
}

private fun createRiveOwlView(context: Context): View? {
    val id = context.resources.getIdentifier("owl_coach", "raw", context.packageName)
    if (id == 0) return null
    return runCatching {
        val type = Class.forName("app.rive.runtime.kotlin.RiveAnimationView")
        val view = type.getConstructor(Context::class.java).newInstance(context) as View
        val setter = type.methods.firstOrNull {
            it.name == "setRiveResource" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType
        } ?: error("Rive resource loader API was not found")
        setter.invoke(view, id)
        view
    }.getOrNull()
}

/** AGSL is discovered reflectively so Android 10 can load this class and use its fallback. */
private class OwlAuraView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val startedAt = SystemClock.uptimeMillis()
    private val runtimeShader: Shader? = createRuntimeShader()
    init {
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private fun createRuntimeShader(): Shader? {
        if (Build.VERSION.SDK_INT < 33) return null
        return runCatching {
            Class.forName("android.graphics.RuntimeShader")
                .getConstructor(String::class.java).newInstance(SOURCE) as Shader
        }.getOrNull()
    }
    private fun updateRuntimeShader(shader: Shader) {
        val type = shader.javaClass
        type.getMethod("setFloatUniform", String::class.java, Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
            .invoke(shader, "resolution", width.toFloat(), height.toFloat())
        type.getMethod("setFloatUniform", String::class.java, Float::class.javaPrimitiveType)
            .invoke(shader, "time", (SystemClock.uptimeMillis() - startedAt) / 1000f)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val shader = runtimeShader
        if (shader != null) runCatching { updateRuntimeShader(shader); paint.shader = shader }
            .onFailure { paint.shader = fallbackShader() }
        else paint.shader = fallbackShader()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        if (isAttachedToWindow) postInvalidateDelayed(48)
    }
    private fun fallbackShader(): Shader = LinearGradient(
        0f, 0f, width.toFloat(), height.toFloat(),
        intArrayOf(0x0026C6DA, 0x443B82F6, 0x0026C6DA),
        floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )
    override fun onDetachedFromWindow() {
        paint.shader = null
        super.onDetachedFromWindow()
    }
    private companion object {
        const val SOURCE = """
            uniform float2 resolution;
            uniform float time;
            half4 main(float2 fragCoord) {
                float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
                float2 p = (uv - float2(0.5, 0.5)) * float2(1.0, 1.25);
                float glow = exp(-dot(p, p) * 5.0);
                float wave = 0.5 + 0.5 * sin(time * 1.25);
                half3 tint = half3(0.05, 0.22, 0.28) + half3(0.02, 0.28, 0.36) * glow * wave;
                return half4(tint, 0.22 * glow);
            }
        """
    }
}
