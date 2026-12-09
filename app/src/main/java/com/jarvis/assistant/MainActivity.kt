package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import java.util.Locale

private val Cyan = Color(0xFF55DFFF)
private val Muted = Color(0xFF8AA9BC)
private val Panel = Color(0xFF0B1D2B)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var readyTts = false
    private var fridayMode = false
    private var permissionGranted = false
    private var continuous = false
    private var resultCallback: ((String) -> Unit)? = null
    private var statusCallback: ((String) -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
        if (granted) startRecognition() else statusCallback?.invoke("Permiso de micrófono denegado")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        permissionGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setContent {
            JarvisHome(
                onListen = { result, status ->
                    resultCallback = result
                    statusCallback = status
                    continuous = true
                    if (!permissionGranted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else startRecognition()
                },
                onStop = { stopRecognition() },
                onCommand = { command, reply -> executeCommand(command, reply) },
                onSpeak = { speak(it) },
                onVoiceSettings = { openVoiceSettings() },
                onPersonality = { friday ->
                    fridayMode = friday
                    tts?.setSpeechRate(if (friday) 0.98f else 0.88f)
                    tts?.setPitch(if (friday) 1.02f else 0.82f)
                }
            )
        }
    }

    override fun onInit(status: Int) {
        readyTts = status == TextToSpeech.SUCCESS
        if (readyTts) {
            val engine = tts
            val british = engine?.voices.orEmpty().filter { it.locale.language == "en" && it.locale.country.equals("GB", true) }
            val preferred = british.sortedByDescending { voice ->
                val n = voice.name.lowercase(Locale.ROOT)
                if (listOf("male", "daniel", "george", "james", "oliver", "arthur").any { n.contains(it) }) 3 else 1
            }.firstOrNull()
            if (preferred != null) engine?.voice = preferred else {
                val result = engine?.setLanguage(Locale.UK)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) engine?.setLanguage(Locale("es", "CO"))
            }
            engine?.setSpeechRate(0.88f)
            engine?.setPitch(0.82f)
        }
    }

    private fun speak(text: String) {
        if (readyTts) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun openVoiceSettings() {
        try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
        catch (_: Exception) { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }

    private fun startRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusCallback?.invoke("No hay reconocimiento de voz disponible en este dispositivo")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { statusCallback?.invoke(if (continuous) "ESCUCHANDO · conversación activa" else "Te escucho") }
            override fun onBeginningOfSpeech() { statusCallback?.invoke("Te escucho…") }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { statusCallback?.invoke("Analizando tu solicitud…") }
            override fun onError(error: Int) {
                if (continuous && error != SpeechRecognizer.ERROR_CLIENT) {
                    handler.postDelayed({ if (continuous) startRecognition() }, 900)
                } else if (continuous) {
                    statusCallback?.invoke("Escucha pausada. Pulsa reanudar.")
                } else statusCallback?.invoke("No te escuché. Inténtalo otra vez.")
            }
            override fun onResults(results: Bundle?) {
                val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (words.isNotBlank()) resultCallback?.invoke(words)
                if (continuous) handler.postDelayed({ if (continuous) startRecognition() }, 1700)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-CO")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try { recognizer?.startListening(intent) } catch (_: Exception) {
            statusCallback?.invoke("No se pudo iniciar el micrófono")
        }
    }

    private fun stopRecognition() {
        continuous = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        statusCallback?.invoke("Sistema en espera")
    }

    private fun executeCommand(raw: String, onAiReply: (String) -> Unit) {
        val q = raw.lowercase(Locale.ROOT).trim()
        when {
            q.contains("hora") -> speak("Son las " + SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date()))
            q.contains("fecha") || q.contains("qué día") -> speak("Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(Date()))
            q.contains("batería") -> {
                val battery = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra("level", -1) ?: -1
                speak(if (level >= 0) "La batería está al $level por ciento." else "No pude consultar la batería.")
            }
            q.contains("abre") || q.contains("abrir") || q.contains("inicia") -> {
                when {
                    q.contains("youtube") -> launchPackage("com.google.android.youtube", "YouTube")
                    q.contains("whatsapp") -> launchPackage("com.whatsapp", "WhatsApp")
                    q.contains("chrome") -> launchPackage("com.android.chrome", "Chrome")
                    q.contains("cámara") || q.contains("camara") -> openIntent(Intent("android.media.action.IMAGE_CAPTURE"), "la cámara")
                    q.contains("ajustes") || q.contains("configuración") -> openIntent(Intent(android.provider.Settings.ACTION_SETTINGS), "los ajustes")
                    q.contains("bluetooth") -> openIntent(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth")
                    q.contains("wifi") -> openIntent(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS), "Wi-Fi")
                    q.contains("mapas") || q.contains("maps") -> openIntent(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")), "Maps")
                    else -> speak("Dime qué aplicación deseas abrir.")
                }
            }
            q.startsWith("llama a ") || q.startsWith("llamar a ") -> {
                speak("Abriendo el marcador. Revisa el número y confirma la llamada.")
                startActivity(Intent(Intent.ACTION_DIAL))
            }
            q.contains("mensaje") && q.contains("whatsapp") -> {
                speak("Abriendo WhatsApp para que revises y envíes tu mensaje.")
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, raw)
                    setPackage("com.whatsapp")
                }
                openIntent(send, "WhatsApp")
            }
            q.startsWith("busca ") || q.startsWith("buscar ") -> {
                val query = raw.replaceFirst(Regex("^(busca|buscar)\\s+", RegexOption.IGNORE_CASE), "")
                speak("Voy a buscarlo en Internet.")
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
            }
            q.contains("hola jarvis") || q == "hola" -> speak("A su servicio. ¿En qué puedo ayudarle?")
            else -> askGemini(raw, onAiReply)
        }
    }

    private fun askGemini(message: String, onReply: (String) -> Unit) {
        Thread {
            var connection: HttpURLConnection? = null
            val answer = try {
                connection = (URL("https://jarvisia.andresalvarez0433.workers.dev").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("User-Agent", "JARVIS-Android/2.2")
                }
                val payload = JSONObject().put("message", message)
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val responseCode = connection.responseCode
                val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
                val responseText = stream.bufferedReader().use { it.readText() }
                val json = JSONObject(responseText)
                if (responseCode in 200..299) {
                    json.optString("reply").ifBlank { "Gemini no devolvió una respuesta." }
                } else {
                    "No pude conectar con Gemini: " + json.optString("error", "Error HTTP " + responseCode)
                }
            } catch (e: Exception) {
                "Error de conexión ( ${e.javaClass.simpleName} ): ${e.message ?: "sin detalles"}. Comprueba Internet e inténtalo de nuevo."
            } finally {
                connection?.disconnect()
            }
            runOnUiThread { onReply(answer) }
        }.start()
    }

    private fun launchPackage(pkg: String, label: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) startActivity(intent) else speak("No encuentro $label instalado.")
    }

    private fun openIntent(intent: Intent, label: String) {
        try { startActivity(intent) } catch (_: Exception) { speak("No pude abrir $label.") }
    }

    override fun onDestroy() {
        stopRecognition()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

private data class ChatLine(val text: String, val fromUser: Boolean)

@Composable
private fun JarvisHome(
    onListen: ((String) -> Unit, (String) -> Unit) -> Unit,
    onStop: () -> Unit,
    onCommand: (String, (String) -> Unit) -> Unit,
    onSpeak: (String) -> Unit,
    onVoiceSettings: () -> Unit,
    onPersonality: (Boolean) -> Unit
) {
    var status by remember { mutableStateOf("SISTEMA EN ESPERA") }
    var listening by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var friday by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "corePulse")
    val haloScale by pulse.animateFloat(initialValue = 0.94f, targetValue = 1.07f, animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "halo")
    val chat = remember { mutableStateListOf(ChatLine("A su servicio. ¿En qué puedo ayudarle?", false)) }
    val background = Brush.verticalGradient(listOf(Color(0xFF071827), Color(0xFF02060C)))
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Color(0xFF02060C))) {
        Column(
            Modifier.fillMaxSize().background(background).padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("J.A.R.V.I.S.", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                    Text("PERSONAL INTELLIGENCE SYSTEM", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                }
                Surface(color = Color(0xFF103449), shape = RoundedCornerShape(30.dp)) {
                    Text("● ONLINE LOCAL", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = Cyan, fontSize = 9.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.size((168f * haloScale).dp).background(Brush.radialGradient(listOf(Color(0x5539DFFF), Color(0x22168BB2), Color.Transparent)), CircleShape)
                .border(1.dp, Color(0x6655DFFF), CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(142.dp).border(1.dp, Color(0x8855DFFF), CircleShape).padding(8.dp)
                    .border(1.dp, Color(0x4455DFFF), CircleShape).padding(8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0xFFE2FCFF), Color(0xFF168BB2), Color(0xFF06233A))), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text(if (friday) "F" else "J", color = Color.White, fontSize = 58.sp, fontWeight = FontWeight.Light)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(status, color = Cyan, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusCard("VOZ", if (friday) "FRIDAY" else "JARVIS", Modifier.weight(1f))
                StatusCard("MODO", if (listening) "Escuchando" else "En espera", Modifier.weight(1f))
                StatusCard("IA", "Gemini", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            Surface(Modifier.weight(1f).fillMaxWidth(), color = Color(0xAA091725), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x3355DFFF))) {
                LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(chat) { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                            Surface(color = if (line.fromUser) Color(0xFF10445C) else Panel, shape = RoundedCornerShape(14.dp)) {
                                Text(line.text, Modifier.widthIn(max = 270.dp).padding(12.dp), color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    friday = !friday
                    onPersonality(friday)
                    onSpeak(if (friday) "FRIDAY activada. ¿En qué puedo ayudarle?" else "JARVIS activado. A su servicio.")
                }, modifier = Modifier.weight(1f), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan)) {
                    Text(if (friday) "MODO FRIDAY" else "MODO JARVIS", color = Cyan, fontSize = 11.sp)
                }
                OutlinedButton(onClick = onVoiceSettings, modifier = Modifier.weight(1f), border = androidx.compose.foundation.BorderStroke(1.dp, Cyan)) {
                    Text("AJUSTAR VOZ", color = Cyan, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                    placeholder = { Text("Escribe un comando…", color = Muted) }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Color(0xFF315064), focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                Button(onClick = {
                    val text = input.trim()
                    if (text.isNotEmpty()) {
                        chat.add(ChatLine(text, true))
                        onCommand(text) { answer ->
                            chat.add(ChatLine(answer, false))
                            onSpeak(answer)
                        }
                        input = ""
                    }
                }, contentPadding = PaddingValues(horizontal = 16.dp)) { Text("ENVIAR") }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (listening) {
                        onStop(); listening = false; status = "SISTEMA EN ESPERA"
                    } else {
                        listening = true; status = "ACTIVANDO MICRÓFONO…"
                        onListen(
                            { words ->
                                chat.add(ChatLine(words, true))
                                onCommand(words) { answer ->
                                    chat.add(ChatLine(answer, false))
                                    onSpeak(answer)
                                }
                            },
                            { newStatus -> status = newStatus.uppercase(Locale.ROOT) }
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (listening) Color(0xFF8D3543) else Color(0xFF087FA6))
            ) { Text(if (listening) "■  DETENER ESCUCHA" else "🎙  ACTIVAR CONVERSACIÓN", fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
            Spacer(Modifier.height(8.dp))
            Text("*La voz depende de las voces instaladas en Android. La escucha continua funciona mientras la app permanece abierta.",
                color = Muted, fontSize = 9.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun StatusCard(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Panel, shape = RoundedCornerShape(12.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x2239C8EE))) {
        Column(Modifier.padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(3.dp))
            Text(value, color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}
