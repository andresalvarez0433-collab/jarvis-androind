package com.jarvis.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var readyTts = false
    private var onText: ((String) -> Unit)? = null
    private var onStatus: ((String) -> Unit)? = null
    private var permissionGranted = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionGranted = granted
            onStatus?.invoke(if (granted) "Micrófono listo. Pulsa HABLAR otra vez." else "Permiso de micrófono denegado")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        permissionGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        setContent {
            JarvisScreen(
                speak = { say(it) },
                startListening = { result, status ->
                    onText = result
                    onStatus = status
                    if (!permissionGranted) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else beginListening()
                },
                command = { handleCommand(it) }
            )
        }
    }

    override fun onInit(status: Int) {
        readyTts = status == TextToSpeech.SUCCESS
        if (readyTts) {
            tts?.setLanguage(Locale.UK)
            tts?.setSpeechRate(0.91f)
        }
    }

    private fun say(text: String) {
        if (readyTts) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance")
    }

    private fun beginListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            onStatus?.invoke("No hay servicio de reconocimiento de voz disponible")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onStatus?.invoke("Te escucho…") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onStatus?.invoke("Procesando…") }
            override fun onError(error: Int) { onStatus?.invoke("No te escuché. Inténtalo de nuevo.") }
            override fun onResults(results: Bundle?) {
                val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (words.isNotBlank()) onText?.invoke(words)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer?.startListening(intent)
    }

    private fun handleCommand(raw: String) {
        val q = raw.lowercase(Locale.ROOT).trim()
        when {
            q.contains("hola jarvis") || q == "hola" -> say("A su servicio. ¿En qué puedo ayudarle?")
            q.contains("hora") -> say("Son las " + SimpleDateFormat("h:mm a", Locale("es", "CO")).format(Date()))
            q.contains("fecha") || q.contains("día es") -> say("Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(Date()))
            q.contains("youtube") && (q.contains("abre") || q.contains("abrir")) -> launchPackage("com.google.android.youtube")
            q.contains("whatsapp") && (q.contains("abre") || q.contains("abrir")) -> launchPackage("com.whatsapp")
            q.contains("chrome") && (q.contains("abre") || q.contains("abrir")) -> launchPackage("com.android.chrome")
            q.startsWith("llama a ") || q.startsWith("llamar a ") -> {
                say("Abriendo el marcador para que revises y confirmes la llamada.")
                startActivity(Intent(Intent.ACTION_DIAL))
            }
            q.startsWith("busca ") || q.startsWith("buscar ") || q.startsWith("qué es ") || q.startsWith("quién es ") -> {
                say("Abriendo una búsqueda en Internet.")
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(raw))))
            }
            else -> {
                say("Aún no tengo conectada la inteligencia artificial conversacional. Buscaré tu consulta en Internet.")
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(raw))))
            }
        }
    }

    private fun launchPackage(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) startActivity(intent) else say("No encuentro esa aplicación instalada.")
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}

@Composable
fun JarvisScreen(
    speak: (String) -> Unit,
    startListening: ((String) -> Unit, (String) -> Unit) -> Unit,
    command: (String) -> Unit
) {
    var status by remember { mutableStateOf("Sistema en espera") }
    var lastText by remember { mutableStateOf("¿En qué puedo ayudarle?") }
    val bg = Brush.verticalGradient(listOf(Color(0xFF071321), Color(0xFF02060D)))
    MaterialTheme(colorScheme = darkColorScheme()) {
        Column(
            modifier = Modifier.fillMaxSize().background(bg).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("J.A.R.V.I.S.", color = Color(0xFF63DFFF), fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                Text("ASISTENTE PERSONAL", color = Color(0xFF7C9BAF), fontSize = 11.sp, letterSpacing = 3.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(220.dp).background(
                    Brush.radialGradient(listOf(Color(0xFF1B789D), Color(0xFF0A2940), Color.Transparent)), CircleShape
                ), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(142.dp).background(
                        Brush.radialGradient(listOf(Color(0xFF8DEBFF), Color(0xFF167DA7), Color(0xFF09263D))), CircleShape
                    ), contentAlignment = Alignment.Center) {
                        Text("J", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Light)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Text(status, color = Color(0xFF63DFFF), fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                Surface(color = Color(0xFF0C1D2B), shape = RoundedCornerShape(16.dp)) {
                    Text(lastText, Modifier.padding(18.dp).widthIn(max = 300.dp), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = {
                        status = "Iniciando micrófono…"
                        startListening(
                            { spoken -> lastText = spoken; status = "Comando recibido"; command(spoken) },
                            { s -> status = s }
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(58.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF087FA6))
                ) { Text("🎙  HABLAR CON JARVIS", fontWeight = FontWeight.Bold, letterSpacing = 1.sp) }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { speak("A su servicio. ¿En qué puedo ayudarle?") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Probar voz")
                }
                Spacer(Modifier.height(14.dp))
                Text("Prueba: «Hola JARVIS», «¿qué hora es?», «abre YouTube» o «busca…»",
                    color = Color(0xFF7893A5), fontSize = 11.sp, textAlign = TextAlign.Center)
            }
        }
    }
}
