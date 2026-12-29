package com.example.chess

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("daily", "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(1, Notification.Builder(context, "daily").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Chess Coach").setContentText("Solve one puzzle to keep your streak.")
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

private fun remind(context: Context) {
    val pending = PendingIntent.getBroadcast(context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    context.getSystemService(AlarmManager::class.java).setInexactRepeating(AlarmManager.RTC_WAKEUP,
        System.currentTimeMillis() + AlarmManager.INTERVAL_DAY, AlarmManager.INTERVAL_DAY, pending)
}

@Composable
fun More(today: Long, onOpening: (Int) -> Unit, onRush: () -> Unit, onPuzzles: () -> Unit) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("progress", 0)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) remind(context) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPuzzles, modifier = Modifier.fillMaxWidth()) { Text("Lichess puzzles • Spaced repetition") }
        Button(onClick = onRush, modifier = Modifier.fillMaxWidth()) { Text("Puzzle rush, 60 seconds (best ${prefs.getInt("best", 0)})") }
        Text("Openings", style = MaterialTheme.typography.titleLarge, color = Color.White)
        openings.forEachIndexed { n, o ->
            OutlinedButton(onClick = { onOpening(n) }, modifier = Modifier.fillMaxWidth()) { Text(o.name) }
        }
        Text("Achievements", style = MaterialTheme.typography.titleLarge, color = Color.White)
        listOf("First lesson" to (prefs.getInt("done", 0) >= 1), "Ten lessons" to (prefs.getInt("done", 0) >= 10),
            "3 day streak" to (prefs.getInt("streak", 0) >= 3), "500 XP" to (prefs.getInt("xp", 0) >= 500),
            "Rush score 5" to (prefs.getInt("best", 0) >= 5)).forEach { (title, won) ->
            Text("${if (won) "🏆" else "🔒"} $title", color = Color.White)
        }
        Text("Good moves, last 7 days (%)", color = Color.White)
        val rates = (6 downTo 0).map { d ->
            val moves = prefs.getInt("moves${today - d}", 0)
            if (moves == 0) 0f else (prefs.getInt("good${today - d}", 0).toFloat() / moves).coerceAtMost(1f)
        }
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val w = size.width / 7
            rates.forEachIndexed { n, r ->
                val h = maxOf(6f, size.height * r)
                drawRoundRect(Color(0xFFFFD166), Offset(n * w + w * 0.15f, size.height - h), Size(w * 0.7f, h), CornerRadius(12f))
            }
        }
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else remind(context)
        }) { Text("Turn on daily reminder") }
    }
}
