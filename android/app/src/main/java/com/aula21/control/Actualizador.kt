package com.aula21.control

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Actualizacion(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val tamano: Long,
    val notas: String,
)

sealed interface EstadoActualizacion {
    val actualizacion: Actualizacion
    data class Disponible(override val actualizacion: Actualizacion) : EstadoActualizacion
    data class Descargando(override val actualizacion: Actualizacion, val progreso: Float) : EstadoActualizacion
    data class Lista(override val actualizacion: Actualizacion, val archivo: File) : EstadoActualizacion
    data class Error(override val actualizacion: Actualizacion, val mensaje: String) : EstadoActualizacion
}

internal fun leerActualizacion(json: String, versionCodeActual: Int): Actualizacion? {
    val objeto = JSONObject(json)
    val versionCode = objeto.optInt("versionCode")
    if (versionCode <= versionCodeActual) return null
    val apkUrl = objeto.optString("apkUrl")
    val sha256 = objeto.optString("sha256")
    if (apkUrl.isBlank() || sha256.isBlank()) return null
    return Actualizacion(
        versionCode = versionCode,
        versionName = objeto.optString("versionName"),
        apkUrl = apkUrl,
        sha256 = sha256,
        tamano = objeto.optLong("tamano"),
        notas = objeto.optString("notas"),
    )
}

class Actualizador(context: Context, private val app: String) {
    private val appContext = context.applicationContext
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var consultando = false

    var estado by mutableStateOf<EstadoActualizacion?>(null)
        private set

    fun buscar() {
        if (consultando) return
        consultando = true
        alcance.launch {
            try {
                val actual = consultar()
                withContext(Dispatchers.Main) {
                    if (actual != null && estado == null) estado = EstadoActualizacion.Disponible(actual)
                }
            } catch (_: Exception) {
                // Sin red o servidor caído: no molestar.
            } finally {
                consultando = false
            }
        }
    }

    fun actualizar() {
        iniciarDescarga((estado as? EstadoActualizacion.Disponible)?.actualizacion ?: return)
    }

    fun reintentar() {
        iniciarDescarga((estado as? EstadoActualizacion.Error)?.actualizacion ?: return)
    }

    fun descartar() {
        if (estado !is EstadoActualizacion.Descargando) estado = null
    }

    fun instalarAhora(archivo: File) {
        if (puedeInstalar(appContext)) instalar(appContext, archivo) else pedirPermiso(appContext)
    }

    private fun iniciarDescarga(actual: Actualizacion) {
        estado = EstadoActualizacion.Descargando(actual, 0f)
        alcance.launch {
            try {
                val archivo = descargar(actual)
                withContext(Dispatchers.Main) {
                    estado = EstadoActualizacion.Lista(actual, archivo)
                    instalarAhora(archivo)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    estado = EstadoActualizacion.Error(actual, e.message ?: "error desconocido")
                }
            }
        }
    }

    private fun consultar(): Actualizacion? {
        val conexion = (URL("$SERVIDOR/v1/actualizaciones/$app").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
        }
        try {
            if (conexion.responseCode !in 200..299) return null
            val texto = conexion.inputStream.bufferedReader().use { it.readText() }
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            val versionActual = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
            return leerActualizacion(texto, versionActual)
        } finally {
            conexion.disconnect()
        }
    }

    private suspend fun descargar(actual: Actualizacion): File {
        val directorio = File(appContext.cacheDir, "actualizaciones").apply { mkdirs() }
        val destino = File(directorio, "aula21-$app-${actual.versionName}.apk")
        val parcial = File(directorio, destino.name + ".part")
        val conexion = (URL(actual.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
        }
        try {
            if (conexion.responseCode !in 200..299) error("El servidor respondió ${conexion.responseCode}")
            val total = conexion.contentLengthLong.takeIf { it > 0 } ?: actual.tamano
            val digest = MessageDigest.getInstance("SHA-256")
            var ultimo = -1
            conexion.inputStream.use { entrada ->
                parcial.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    var leidos = 0L
                    while (true) {
                        val n = entrada.read(buffer)
                        if (n < 0) break
                        salida.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        leidos += n
                        if (total > 0) {
                            val porcentaje = ((leidos * 100) / total).toInt()
                            if (porcentaje != ultimo) {
                                ultimo = porcentaje
                                withContext(Dispatchers.Main) {
                                    estado = EstadoActualizacion.Descargando(actual, porcentaje / 100f)
                                }
                            }
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            if (!hash.equals(actual.sha256, ignoreCase = true)) {
                parcial.delete()
                error("El archivo descargado no coincide con la versión publicada")
            }
            if (destino.exists()) destino.delete()
            if (!parcial.renameTo(destino)) {
                parcial.copyTo(destino, overwrite = true)
                parcial.delete()
            }
            return destino
        } finally {
            conexion.disconnect()
        }
    }

    companion object {
        const val SERVIDOR = "https://aula21-sync.aula21.workers.dev"
    }
}

private fun puedeInstalar(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

private fun pedirPermiso(context: Context) {
    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

private fun instalar(context: Context, archivo: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", archivo)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

@Composable
fun DialogoActualizacion(actualizador: Actualizador) {
    val estado = actualizador.estado ?: return
    val actual = estado.actualizacion
    AlertDialog(
        onDismissRequest = { actualizador.descartar() },
        title = { Text("Nueva versión disponible (v${actual.versionName})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (estado) {
                    is EstadoActualizacion.Disponible ->
                        Text(actual.notas.ifBlank { "Hay una actualización lista para instalar." })
                    is EstadoActualizacion.Descargando -> {
                        Text("Descargando… ${(estado.progreso * 100).toInt()}%")
                        LinearProgressIndicator(
                            progress = { estado.progreso },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is EstadoActualizacion.Lista ->
                        Text("Descarga completa. Tocá Instalar para terminar; Android puede pedirte permitir la instalación desde esta app.")
                    is EstadoActualizacion.Error ->
                        Text("No se pudo actualizar: ${estado.mensaje}")
                }
            }
        },
        confirmButton = {
            when (estado) {
                is EstadoActualizacion.Disponible -> TextButton(onClick = actualizador::actualizar) { Text("Actualizar") }
                is EstadoActualizacion.Error -> TextButton(onClick = actualizador::reintentar) { Text("Reintentar") }
                is EstadoActualizacion.Lista -> TextButton(onClick = { actualizador.instalarAhora(estado.archivo) }) { Text("Instalar") }
                is EstadoActualizacion.Descargando -> {}
            }
        },
        dismissButton = {
            if (estado !is EstadoActualizacion.Descargando) {
                TextButton(onClick = actualizador::descartar) {
                    Text(if (estado is EstadoActualizacion.Disponible) "Más tarde" else "Cerrar")
                }
            }
        },
    )
}
