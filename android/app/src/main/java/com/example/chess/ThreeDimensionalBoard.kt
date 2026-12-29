package com.example.chess

import android.view.MotionEvent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.LightManager
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size

/**
 * Filament chess scene. Each chess piece is a dedicated glTF binary asset.
 * Stable sprite IDs let Compose animate pieces between squares.
 */
@Composable
internal fun ThreeDimensionalBoard(
    modifier: Modifier = Modifier,
    squares: String,
    pieces: List<Sprite>,
    captured: List<Sprite> = emptyList(),
    selected: Int?,
    check: Int? = null,
    last: List<Int>,
    targets: List<Int>,
    light: Color,
    dark: Color,
    onSquareTap: (Int) -> Unit
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine)
    // Explicit close three-quarter framing keeps the full board readable.
    val cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 2.2f, 2.7f)
        lookAt(Position(0f, 0f, 0f))
    }

    val lightSquare = androidx.compose.runtime.remember(materialLoader, light) {
        materialLoader.createColorInstance(light, roughness = 0.82f)
    }
    val darkSquare = androidx.compose.runtime.remember(materialLoader, dark) {
        materialLoader.createColorInstance(dark, roughness = 0.82f)
    }
    val selectedMaterial = androidx.compose.runtime.remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFE6B94F), metallic = 0.12f, roughness = 0.5f)
    }
    val recentMaterial = androidx.compose.runtime.remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFB78A35), roughness = 0.65f)
    }
    val targetMaterial = androidx.compose.runtime.remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF4B9D79), roughness = 0.7f)
    }
    val boardBase = androidx.compose.runtime.remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF171B22), roughness = 0.72f)
    }
    val checkMaterial = androidx.compose.runtime.remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFD94343), roughness = 0.58f)
    }

    SceneView(
        modifier = modifier,
        surfaceType = SurfaceType.TextureSurface,
        engine = engine,
        materialLoader = materialLoader,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        renderQuality = RenderQuality.Default,
        autoCenterContent = false,
        onTouchEvent = { event, hit ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                val nodeName = hit?.nodeOrNull?.name
                if (nodeName?.startsWith("square-") == true) {
                    nodeName.removePrefix("square-").toIntOrNull()?.let(onSquareTap)
                }
            }
            false
        }
    ) {
        // Keep real-time shadows disabled for stable frame times on entry-level Android GPUs.
        LightNode(type = LightManager.Type.SUN, intensity = 10_000f, apply = { castShadows(false) })

        CubeNode(
            size = Size(1.82f, 0.10f, 1.82f),
            position = Position(0f, -0.065f, 0f),
            materialInstance = boardBase,
            apply = { isTouchable = false }
        )

        if (check != null) {
            val file = check % 8
            val rank = check / 8
            CubeNode(
                size = Size(0.211f, 0.012f, 0.211f),
                position = Position((file - 3.5f) * 0.21f, 0.018f, (3.5f - rank) * 0.21f),
                materialInstance = checkMaterial,
                apply = { isTouchable = false }
            )
        }

        for (index in 0 until 64) {
            val file = index % 8
            val rank = index / 8
            val x = (file - 3.5f) * 0.21f
            val z = (3.5f - rank) * 0.21f
            val material = when {
                index == selected -> selectedMaterial
                index in targets -> targetMaterial
                index in last -> recentMaterial
                (file + rank) % 2 == 0 -> darkSquare
                else -> lightSquare
            }
            CubeNode(
                size = Size(0.211f, 0.045f, 0.211f),
                position = Position(x, -0.012f, z),
                materialInstance = material,
                apply = { name = "square-$index" }
            )
        }

        captured.forEach { piece ->
            key("captured-" + piece.id) {
                val type = piece.code.lowercaseChar()
                val color = if (piece.code.isUpperCase()) "white" else "black"
                val model = rememberModelInstance(modelLoader, "models/" + type + "_" + color + ".glb")
                var removed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(piece.id) { kotlinx.coroutines.delay(430); removed = true }
                val progress by animateFloatAsState(if (removed) 1f else 0f, tween(430, easing = FastOutSlowInEasing), label = "capture-" + piece.id)
                if (progress < 0.99f) {
                    model?.let {
                        ModelNode(modelInstance = it, scale = Scale(0.32f * (1f - progress).coerceAtLeast(0.04f)),
                            position = Position((piece.at % 8 - 3.5f) * 0.21f, progress * 0.28f - 0.012f, (3.5f - piece.at / 8) * 0.21f),
                            apply = { isTouchable = false })
                    }
                }
            }
        }
        pieces.forEach { piece ->
            key(piece.id) {
                val type = piece.code.lowercaseChar()
                val color = if (piece.code.isUpperCase()) "white" else "black"
                val model = rememberModelInstance(modelLoader, "models/${type}_${color}.glb")
                val targetX = (piece.at % 8 - 3.5f) * 0.21f
                val targetZ = (3.5f - piece.at / 8) * 0.21f
                val x by animateFloatAsState(
                    targetValue = targetX,
                    animationSpec = tween(280, easing = FastOutSlowInEasing),
                    label = "piece-x-${piece.id}"
                )
                val z by animateFloatAsState(
                    targetValue = targetZ,
                    animationSpec = tween(280, easing = FastOutSlowInEasing),
                    label = "piece-z-${piece.id}"
                )
                val lift by animateFloatAsState(
                    targetValue = if (selected == piece.at) 0.10f else 0f,
                    animationSpec = tween(160, easing = FastOutSlowInEasing),
                    label = "piece-lift-${piece.id}"
                )
                model?.let {
                    ModelNode(
                        modelInstance = it,
                        scale = Scale(0.32f),
                        position = Position(x, lift - 0.012f, z),
                        apply = { name = "square-${piece.at}" }
                    )
                }
            }
        }
    }
}
