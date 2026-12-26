package com.example.aivpnoptimizer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.system.measureTimeMillis

data class CheckResult(val label: String, val detail: String, val ok: Boolean?)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                OptimizerScreen(
                    onOpenProton = {
                        val launch = packageManager.getLaunchIntentForPackage("ch.protonvpn.android")
                        if (launch != null) startActivity(launch)
                        else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://protonvpn.com/download-android")))
                    }
                )
            }
        }
    }
}

@Composable
fun OptimizerScreen(onOpenProton: () -> Unit) {
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(listOf<CheckResult>()) }
    var summary by remember { mutableStateOf("Нажми «Проверить подключение»") }
    val scope = rememberCoroutineScope()

    fun runChecks() {
        if (running) return
        running = true
        summary = "Проверяем сеть…"
        scope.launch {
            val checks = withContext(Dispatchers.IO) {
                val out = mutableListOf<CheckResult>()
                val endpoints = listOf(
                    Triple("DNS / Cloudflare", "1.1.1.1", 443),
                    Triple("Google connectivity", "8.8.8.8", 443),
                    Triple("ChatGPT HTTPS", "chatgpt.com", 443)
                )
                for ((name, host, port) in endpoints) {
                    var elapsed = -1L
                    var success = false
                    try {
                        elapsed = measureTimeMillis {
                            Socket().use { socket ->
                                socket.connect(InetSocketAddress(host, port), 3500)
                            }
                        }
                        success = true
                    } catch (_: Exception) { }
                    out += CheckResult(name, if (success) "Доступен · ${elapsed} мс" else "Нет соединения / тайм-аут", success)
                }
                try {
                    val code = (URL("https://chatgpt.com/").openConnection() as java.net.HttpURLConnection).run {
                        connectTimeout = 4000
                        readTimeout = 4000
                        requestMethod = "HEAD"
                        instanceFollowRedirects = true
                        responseCode.also { disconnect() }
                    }
                    out += CheckResult("ChatGPT веб-проверка", "HTTP $code", code in 200..399 || code == 403)
                } catch (_: Exception) {
                    out += CheckResult("ChatGPT веб-проверка", "Не удалось получить ответ", false)
                }
                out
            }
            results = checks
            val chatOk = checks.any { it.label == "ChatGPT HTTPS" && it.ok == true }
            summary = if (chatOk) "Похоже, соединение с ChatGPT доступно." else "Есть проблемы с доступом. Попробуй переподключить Proton."
            running = false
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("AI VPN Optimizer", style = MaterialTheme.typography.headlineMedium)
            Text("Android 16 · диагностика подключения", style = MaterialTheme.typography.bodyMedium)
            Card {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Текущий режим", style = MaterialTheme.typography.titleMedium)
                    Text("Proton VPN управляет VPN-туннелем. Optimizer проверяет доступность сети и не меняет серверы самостоятельно.")
                    Button(onClick = onOpenProton, modifier = Modifier.fillMaxWidth()) {
                        Text("Открыть Proton VPN")
                    }
                }
            }
            Button(
                onClick = { runChecks() },
                enabled = !running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (running) "Проверяем…" else "Проверить подключение")
            }
            Text(summary, style = MaterialTheme.typography.titleMedium)
            if (results.isNotEmpty()) {
                results.forEach { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.titleSmall)
                                Text(item.detail, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(when(item.ok) { true -> "OK"; false -> "—"; null -> "…" })
                        }
                    }
                }
            }
            Text(
                "Важно: результаты — ориентировочная проверка доступности, а не измерение реальной скорости VPN. " +
                "Приложение не собирает и не отправляет личные данные. Для переключения сервера используй Proton VPN.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}