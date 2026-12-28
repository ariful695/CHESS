package com.example.chess

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uniffi.chesscore.MoveReview
import kotlin.math.abs

private fun reviewAccuracy(items: List<MoveReview>, white: Boolean): Int {
    val side = items.filter { it.whiteMove == white }
    if (side.isEmpty()) return 0
    val averageLoss = side.map { it.winChanceLoss }.average()
    return (100.0 - averageLoss * 2.4).toInt().coerceIn(0, 100)
}

@Composable
fun GameReviewScreen(
    reviews: List<MoveReview>,
    onClose: () -> Unit,
    onPractice: (String) -> Unit
) {
    var selected by remember(reviews) { mutableIntStateOf(-1) }
    val whiteAccuracy = reviewAccuracy(reviews, true)
    val blackAccuracy = reviewAccuracy(reviews, false)
    val counts = reviews.groupingBy { it.classification }.eachCount()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()) {
            Text("Game Review", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            TextButton(onClick = onClose) { Text("Close") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AccuracyCard("White accuracy", whiteAccuracy, Modifier.weight(1f))
            AccuracyCard("Black accuracy", blackAccuracy, Modifier.weight(1f))
        }
        Text("Move evaluation", style = MaterialTheme.typography.titleMedium, color = Color.White)
        EvaluationGraph(reviews, Modifier.fillMaxWidth().height(112.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("Brilliant", "Great", "Best", "Excellent", "Good", "Inaccuracy", "Mistake", "Blunder").forEach { label ->
                val count = counts[label] ?: 0
                if (count > 0) Surface(color = Color.White.copy(alpha = 0.08f), shape = RoundedCornerShape(10.dp)) {
                    Text("$label $count", Modifier.padding(horizontal = 7.dp, vertical = 5.dp), color = Color.White, fontSize = 11.sp)
                }
            }
        }
        Text("Move-by-move analysis", style = MaterialTheme.typography.titleMedium, color = Color.White)
        if (reviews.isEmpty()) {
            Text("Play a few moves to generate a review.", color = Color.LightGray)
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(reviews) { index, item ->
                    val active = selected == index
                    Surface(
                        color = if (active) Color(0xFF344B42) else Color.White.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { selected = if (active) -1 else index }
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${item.moveNumber}. ${if (item.whiteMove) "White" else "Black"}  ${item.played}",
                                    color = Color.White, modifier = Modifier.weight(1f))
                                Text(item.classification, color = when(item.classification) {
                                    "Brilliant" -> Color(0xFF45D6C0)
                                    "Great", "Best", "Excellent" -> Color(0xFF7BCB86)
                                    "Inaccuracy" -> Color(0xFFE8C75A)
                                    "Mistake" -> Color(0xFFE99A4B)
                                    "Blunder" -> Color(0xFFFF6868)
                                    else -> Color.LightGray
                                })
                            }
                            if (active) {
                                Text(item.explanation, color = Color.White.copy(alpha = 0.85f))
                                Text("Best move: ${item.best}  •  Win chance lost: ${item.winChanceLoss}%",
                                    color = Color.LightGray, fontSize = 12.sp)
                                OutlinedButton(onClick = { onPractice(item.fen) }) { Text("Practice this position") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccuracyCard(label: String, accuracy: Int, modifier: Modifier = Modifier) {
    Surface(modifier, color = Color.White.copy(alpha = 0.07f), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, color = Color.LightGray, fontSize = 12.sp)
            Text("$accuracy%", color = Color(0xFFFFD166), style = MaterialTheme.typography.headlineMedium)
            LinearProgressIndicator(progress = { accuracy / 100f }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EvaluationGraph(items: List<MoveReview>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))) {
        val mid = size.height / 2f
        drawLine(Color.White.copy(alpha = 0.25f), androidx.compose.ui.geometry.Offset(0f, mid),
            androidx.compose.ui.geometry.Offset(size.width, mid), 1.dp.toPx())
        if (items.isEmpty()) return@Canvas
        val points = items.mapIndexed { index, item ->
            val x = if (items.size == 1) size.width / 2f else index * size.width / (items.size - 1)
            val score = item.evalAfter.coerceIn(-900, 900) / 900f
            androidx.compose.ui.geometry.Offset(x, mid - score * (mid - 8.dp.toPx()))
        }
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, Color(0xFFFFD166), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
        points.forEach { drawCircle(Color(0xFFFFD166), 3.dp.toPx(), it) }
    }
}
