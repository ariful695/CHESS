package com.example.chess

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

/**
 * Filament-rendered chessboard. The 2D Compose board remains the fallback.
 * Square nodes carry stable names so taps still route into the existing Rust-backed game flow.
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
        // A solid plinth under the 64 individually selectable 3D squares.
        CubeNode(
            size = Size(1.78f, 0.09f, 1.78f),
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
            val material = if (code.isUpperCase()) whitePiece else blackPiece
            val bodyHeight = when (code.lowercaseChar()) {
                'p' -> 0.075f
                'n' -> 0.105f
                'b' -> 0.115f
                'r' -> 0.105f
                'q' -> 0.14f
                else -> 0.15f
            }

            // A sculpted low-poly silhouette built from Filament cylinders and spheres.
            CylinderNode(
                radius = 0.066f,
                height = 0.026f,
                sideCount = 16,
                position = Position(x, 0.025f, z),
                materialInstance = material,
                apply = { isTouchable = false }
            )
            CylinderNode(
                radius = if (code.lowercaseChar() == 'p') 0.031f else 0.039f,
                height = bodyHeight,
                sideCount = 14,
                position = Position(x, 0.038f + bodyHeight / 2f, z),
                materialInstance = material,
                apply = { isTouchable = false }
            )
            SphereNode(
                radius = if (code.lowercaseChar() == 'p') 0.036f else 0.043f,
                stacks = 10,
                slices = 12,
                position = Position(x, 0.047f + bodyHeight, z),
                materialInstance = material,
                apply = { isTouchable = false }
            )
        }
    }
}
