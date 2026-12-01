package com.aula21.control

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aula21.control.data.Cierre
import com.aula21.control.data.CierreLinea
import com.aula21.control.data.ImportadorBaseDatos
import com.aula21.control.data.Persona
import com.aula21.control.data.Repositorio
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.textoCierre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private var repositorio = Repositorio(application)
    private val importador = ImportadorBaseDatos(application)
    private val mutex = Mutex()

    var personas by mutableStateOf<List<Persona>>(emptyList())
        private set
    var cierres by mutableStateOf<List<Cierre>>(emptyList())
        private set
    var cargando by mutableStateOf(true)
        private set
    var mensaje by mutableStateOf<String?>(null)
        private set
    var ahora by mutableStateOf(LocalDateTime.now())
        private set
    var importacionEnCurso by mutableStateOf(false)
        private set
    var importacionPendiente by mutableStateOf<File?>(null)
        private set
    var turnoPorDia by mutableStateOf<Map<Int, Set<Long>>>(emptyMap())
        private set

    val conteos = mutableStateMapOf<Long, String>()

    init {
        recargar()
    }

    fun refrescarAhora() {
        ahora = LocalDateTime.now()
    }

    fun recargar() {
        viewModelScope.launch {
            cargarTodo()
        }
    }

    private suspend fun cargarTodo() {
        val (listaPersonas, listaCierres) = mutex.withLock {
            withContext(Dispatchers.IO) {
                repositorio.personas() to repositorio.cierres()
            }
        }
        personas = listaPersonas
        cierres = listaCierres
        cargando = false
    }

    fun guardarCierre(lineas: List<LineaConteo>, alGuardar: (String) -> Unit) {
        val real = LocalDateTime.now()
        ahora = real
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) {
                        repositorio.guardarCierre(
                            real,
                            lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                        )
                    }
                }
                cargarTodo()
                conteos.clear()
                mensaje = "Cierre guardado localmente"
                alGuardar(textoCierre(fechaEfectiva(real), lineas))
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun guardarCierreManual(
        fecha: LocalDate,
        lineas: List<LineaConteo>,
        alCompartir: ((String) -> Unit)?,
    ) {
        val real = LocalDateTime.now()
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) {
                        repositorio.guardarCierre(
                            real,
                            lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                            fecha,
                            encargado = ReglasCierre.ENCARGADO_MANUAL,
                        )
                    }
                }
                cargarTodo()
                mensaje = "Cierre guardado localmente"
                alCompartir?.invoke(textoCierre(fecha, lineas))
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun corregirCierre(id: Long, fecha: LocalDate, lineas: List<LineaConteo>) {
        val real = LocalDateTime.now()
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) {
                        repositorio.guardarCierre(
                            real,
                            lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                            fechaTurno = fecha,
                            cierreId = id,
                            estado = ReglasCierre.ESTADO_CORREGIDO,
                        )
                    }
                }
                cargarTodo()
                mensaje = "Cierre corregido"
            } catch (e: Exception) {
                mensaje = "No se pudo corregir: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun cargarTurnoSemana() {
        viewModelScope.launch {
            try {
                val turnos = mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val repo = Repositorio(getApplication())
                        try {
                            repo.turnoSemana()
                        } finally {
                            repo.close()
                        }
                    }
                }
                turnoPorDia = turnos
            } catch (e: Exception) {
                mensaje = "No se pudo cargar los turnos: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun marcarTurnoSemana(diaSemana: Int, personaId: Long, trabaja: Boolean) {
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val repo = Repositorio(getApplication())
                        try {
                            repo.marcarTurnoSemana(diaSemana, personaId, trabaja)
                        } finally {
                            repo.close()
                        }
                    }
                }
                cargarTurnoSemana()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar el turno: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun guardarPersona(persona: Persona) {
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) { repositorio.guardarPersona(persona) }
                }
                cargarTodo()
                mensaje = "Personal actualizado"
            } catch (e: SQLiteConstraintException) {
                mensaje = "Ese nombre ya existe"
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun reiniciarCierres() {
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) { repositorio.reiniciarCierres() }
                }
                cargarTodo()
                conteos.clear()
                mensaje = "Cierres eliminados"
            } catch (e: Exception) {
                mensaje = "No se pudo reiniciar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun exportarBaseDatos(alCompartir: (File) -> Unit) {
        viewModelScope.launch {
            try {
                val archivo = mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val nombre = "aula21-" +
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".db"
                        val destino = File(getApplication<Application>().cacheDir, nombre)
                        repositorio.archivoBaseDatos().copyTo(destino, overwrite = true)
                        destino
                    }
                }
                alCompartir(archivo)
            } catch (e: Exception) {
                mensaje = "No se pudo exportar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun seleccionarArchivoImportacion(uri: Uri) {
        if (importacionEnCurso || importacionPendiente != null) return
        importacionEnCurso = true
        viewModelScope.launch {
            try {
                val archivo = withContext(Dispatchers.IO) { copiarRespaldo(uri) }
                importacionPendiente = archivo
            } catch (e: Exception) {
                mensaje = "No se pudo preparar la importación: ${e.message ?: "error desconocido"}"
            } finally {
                importacionEnCurso = false
            }
        }
    }

    fun confirmarImportacion(): Boolean {
        val archivo = importacionPendiente ?: return false
        if (importacionEnCurso) return false
        importacionEnCurso = true
        viewModelScope.launch {
            try {
                try {
                    mutex.withLock {
                        withContext(Dispatchers.IO) {
                            importador.importar(archivo, repositorio)
                        }.also { repositorio = it }
                    }
                } catch (e: Exception) {
                    mutex.withLock {
                        repositorio.close()
                        repositorio = Repositorio(getApplication())
                    }
                    runCatching { cargarTodo() }
                    val detalle = e.message?.takeIf { it.isNotBlank() } ?: "error desconocido"
                    mensaje = "No se pudo importar: $detalle"
                    return@launch
                }

                conteos.clear()
                try {
                    cargarTodo()
                    mensaje = "Base de datos importada"
                } catch (e: Exception) {
                    val detalle = e.message?.takeIf { it.isNotBlank() } ?: "error desconocido"
                    mensaje = "Base importada, pero no se pudo recargar: $detalle"
                }
            } finally {
                importacionPendiente = null
                importacionEnCurso = false
                archivo.delete()
            }
        }
        return true
    }

    fun cancelarImportacion() {
        if (importacionEnCurso) return
        importacionPendiente?.delete()
        importacionPendiente = null
    }

    private fun copiarRespaldo(uri: Uri): File {
        val destino = File(
            getApplication<Application>().cacheDir,
            "importacion-${System.currentTimeMillis()}.db",
        )
        try {
            val entrada = getApplication<Application>().contentResolver.openInputStream(uri)
                ?: throw IOException("No se pudo abrir el archivo seleccionado")
            entrada.use { origen ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val leidos = origen.read(buffer)
                        if (leidos < 0) break
                        total += leidos
                        if (total > ImportadorBaseDatos.MAX_SIZE_BYTES) {
                            throw IOException("El archivo supera el límite de 100 MB")
                        }
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
            return destino
        } catch (e: Exception) {
            destino.delete()
            throw e
        }
    }

    fun limpiarMensaje() {
        mensaje = null
    }
}
