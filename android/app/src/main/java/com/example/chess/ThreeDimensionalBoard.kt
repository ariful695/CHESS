package com.example.chess

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

/**
 * Filament 3D chessboard. SceneView's orbit camera supports drag-to-rotate,
 * pinch-to-zoom and two-finger pan. The existing Compose 2D board is the
 * guaranteed fallback for devices that cannot sustain 3D rendering.
 */
@Composable
fun ThreeDimensionalBoard(
    modifier: Modifier = Modifier,
    squares: String,
    selected: Int?,
    last: List<Int>,
    targets: List<Int>,
    light: Color,
    dark: Color,
    onSquareTap: (Int) -> Unit
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)

    val lightSquare = remember(materialLoader, light) {
        materialLoader.createColorInstance(light, roughness = 0.82f)
    }
    val darkSquare = remember(materialLoader, dark) {
        materialLoader.createColorInstance(dark, roughness = 0.82f)
    }
    val selectedMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFE6B94F), metallic = 0.12f, roughness = 0.5f)
    }
    val recentMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFB78A35), roughness = 0.65f)
    }
    val targetMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF4B9D79), roughness = 0.7f)
    }
    val whitePiece = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFF2E9D7), metallic = 0.08f, roughness = 0.34f)
    }
    val blackPiece = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF242A35), metallic = 0.18f, roughness = 0.3f)
    }
    val goldAccent = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFC89B45), metallic = 0.58f, roughness = 0.27f)
    }
    val boardBase = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF171B22), roughness = 0.72f)
    }

    SceneView(
        modifier = modifier,
        surfaceType = SurfaceType.TextureSurface,
        engine = engine,
        materialLoader = materialLoader,
        renderQuality = RenderQuality.Performance,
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
        CubeNode(
            size = Size(1.82f, 0.10f, 1.82f),
            position = Position(0f, -0.065f, 0f),
            materialInstance = boardBase,
            apply = { isTouchable = false }
        )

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

        for (index in 0 until minOf(64, squares.length)) {
            val code = squares[index]
            if (code == '.') continue

            val file = index % 8
            val rank = index / 8
            val x = (file - 3.5f) * 0.21f
            val z = (3.5f - rank) * 0.21f
            val piece = code.lowercaseChar()
            val material = if (code.isUpperCase()) whitePiece else blackPiece
            val accent = if (code.isUpperCase()) goldAccent else goldAccent

            // Three stepped base rings give every piece a readable chess silhouette.
            CylinderNode(
                radius = 0.071f, height = 0.018f, sideCount = 24,
                position = Position(x, 0.020f, z), materialInstance = accent,
                apply = { isTouchable = false }
            )
            CylinderNode(
                radius = 0.063f, height = 0.025f, sideCount = 24,
                position = Position(x, 0.040f, z), materialInstance = material,
                apply = { isTouchable = false }
            )
            CylinderNode(
                radius = 0.048f, height = 0.018f, sideCount = 20,
                position = Position(x, 0.061f, z), materialInstance = accent,
                apply = { isTouchable = false }
            )

            when (piece) {
                'p' -> {
                    CylinderNode(
                        radius = 0.030f, height = 0.070f, sideCount = 18,
                        position = Position(x, 0.105f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.039f, stacks = 12, slices = 16,
                        position = Position(x, 0.157f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                }
                'r' -> {
                    CylinderNode(
                        radius = 0.043f, height = 0.105f, sideCount = 20,
                        position = Position(x, 0.122f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    CylinderNode(
                        radius = 0.060f, height = 0.018f, sideCount = 20,
                        position = Position(x, 0.180f, z), materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                    // Four corner merlons make the rook unmistakable.
                    for (dx in listOf(-0.037f, 0.037f)) {
                        for (dz in listOf(-0.037f, 0.037f)) {
                            CubeNode(
                                size = Size(0.025f, 0.035f, 0.025f),
                                position = Position(x + dx, 0.204f, z + dz),
                                materialInstance = material,
                                apply = { isTouchable = false }
                            )
                        }
                    }
                }
                'n' -> {
                    CylinderNode(
                        radius = 0.043f, height = 0.055f, sideCount = 18,
                        position = Position(x, 0.105f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.043f, stacks = 12, slices = 16,
                        position = Position(x, 0.151f, z - 0.008f), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.030f, stacks = 10, slices = 12,
                        position = Position(x, 0.185f, z - 0.025f), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.012f, stacks = 8, slices = 10,
                        position = Position(x, 0.181f, z - 0.052f), materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                }
                'b' -> {
                    CylinderNode(
                        radius = 0.034f, height = 0.095f, sideCount = 18,
                        position = Position(x, 0.125f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.045f, stacks = 12, slices = 16,
                        position = Position(x, 0.184f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.012f, stacks = 8, slices = 10,
                        position = Position(x, 0.224f, z), materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                }
                'q' -> {
                    CylinderNode(
                        radius = 0.040f, height = 0.115f, sideCount = 20,
                        position = Position(x, 0.135f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.052f, stacks = 12, slices = 18,
                        position = Position(x, 0.202f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    CylinderNode(
                        radius = 0.055f, height = 0.014f, sideCount = 20,
                        position = Position(x, 0.238f, z), materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                    for (n in 0 until 5) {
                        val a = n * 1.2566f
                        SphereNode(
                            radius = 0.014f, stacks = 8, slices = 10,
                            position = Position(x + kotlin.math.cos(a) * 0.047f, 0.265f,
                                z + kotlin.math.sin(a) * 0.047f),
                            materialInstance = accent,
                            apply = { isTouchable = false }
                        )
                    }
                }
                else -> {
                    CylinderNode(
                        radius = 0.043f, height = 0.125f, sideCount = 20,
                        position = Position(x, 0.140f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    SphereNode(
                        radius = 0.052f, stacks = 12, slices = 18,
                        position = Position(x, 0.216f, z), materialInstance = material,
                        apply = { isTouchable = false }
                    )
                    CylinderNode(
                        radius = 0.058f, height = 0.014f, sideCount = 20,
                        position = Position(x, 0.251f, z), materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                    // Crown cross: vertical stem and horizontal arms.
                    CubeNode(
                        size = Size(0.018f, 0.075f, 0.018f),
                        position = Position(x, 0.294f, z),
                        materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                    CubeNode(
                        size = Size(0.064f, 0.018f, 0.018f),
                        position = Position(x, 0.306f, z),
                        materialInstance = accent,
                        apply = { isTouchable = false }
                    )
                }
            }
        }
    }
}
