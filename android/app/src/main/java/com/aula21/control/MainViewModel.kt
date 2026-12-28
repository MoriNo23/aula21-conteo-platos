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
import com.aula21.control.data.ConflictoPendiente
import com.aula21.control.data.DecisionConflicto
import com.aula21.control.data.EstadoSync
import com.aula21.control.data.FilaCierreRemota
import com.aula21.control.data.CierreImportado
import com.aula21.control.data.ImportadorBaseDatos
import com.aula21.control.data.ImportadorConteo
import com.aula21.control.data.ImportadorPersonal
import com.aula21.control.data.PersonalImportado
import com.aula21.control.data.Persona
import com.aula21.control.data.VistaPreviaConteo
import com.aula21.control.data.VistaPreviaPersonal
import com.aula21.control.data.Repositorio
import com.aula21.control.data.ResultadoSync
import com.aula21.control.data.TurnoDelDia
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.textoCierre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainViewModel(
    application: Application,
    val recursos: Aula21Container = Aula21Container(application),
) : AndroidViewModel(application) {

    private val importador = ImportadorBaseDatos(application)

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
    var vistaPersonal by mutableStateOf<VistaPreviaPersonal?>(null)
        private set
    var erroresPersonal by mutableStateOf<List<String>>(emptyList())
        private set
    var importacionPersonalEnCurso by mutableStateOf(false)
        private set
    private var personalPendiente: List<PersonalImportado>? = null
    var vistaConteo by mutableStateOf<VistaPreviaConteo?>(null)
        private set
    var erroresConteo by mutableStateOf<List<String>>(emptyList())
        private set
    var importacionConteoEnCurso by mutableStateOf(false)
        private set
    private var conteoPendiente: List<CierreImportado>? = null
    var turnoPorDia by mutableStateOf<Map<Int, Set<Long>>>(emptyMap())
        private set
    var turnosPorDia by mutableStateOf<Map<Int, Map<Long, TurnoDelDia>>>(emptyMap())
        private set
    var estadoSync by mutableStateOf(EstadoSync.NADA)
        private set
    var pendientesSync by mutableStateOf(0)
        private set
    var ultimoSync by mutableStateOf<String?>(null)
        private set
    var sincronizando by mutableStateOf(false)
        private set
    var urlServidor by mutableStateOf("")
        private set
    var clave by mutableStateOf("")
        private set
    var nombreDispositivo by mutableStateOf("")
        private set
    var ultimoErrorSync by mutableStateOf("")
        private set
    var conflicto by mutableStateOf<ConflictoPendiente?>(null)

    val conteos = mutableStateMapOf<Long, String>()

    init {
        urlServidor = recursos.ajustesSync.urlServidor
        clave = recursos.ajustesSync.clave
        nombreDispositivo = recursos.ajustesSync.nombreDispositivo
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

    fun sincronizar() {
        if (sincronizando) return
        sincronizando = true
        viewModelScope.launch {
            try {
                val resultado = withContext(Dispatchers.IO) {
                    recursos.sincronizador().sincronizar()
                }
                estadoSync = resultado.estado
                conflicto = resultado.conflictos.firstOrNull()
                ultimoSync = recursos.ajustesSync.ultimoSyncEn
                pendientesSync = withContext(Dispatchers.IO) {
                    recursos.mutex.withLock { recursos.repositorio.contarCambiosPendientes() }
                }
                mensaje = mensajeDeSync(resultado)
                ultimoErrorSync = when (resultado.estado) {
                    EstadoSync.SIN_CONEXION -> resultado.mensaje
                    EstadoSync.ERROR -> resultado.rechazos.firstOrNull()?.motivo ?: resultado.mensaje
                    else -> ""
                }
            } catch (e: Exception) {
                estadoSync = EstadoSync.ERROR
                mensaje = "No se pudo sincronizar: ${e.message ?: "error desconocido"}"
            } finally {
                sincronizando = false
            }
        }
    }

    fun guardarConfiguracionSync(url: String, clave: String, nombre: String) {
        val ajustes = recursos.ajustesSync
        ajustes.urlServidor = url
        ajustes.clave = clave
        ajustes.nombreDispositivo = nombre
        urlServidor = ajustes.urlServidor
        this.clave = ajustes.clave
        nombreDispositivo = ajustes.nombreDispositivo
        sincronizar()
    }

    /**
     * El usuario decide el conflicto: tomar la versión del servidor o dejar lo nuestro
     * (que se vuelve a mandar con la `base_rev` del servidor).
     */
    fun resolverConflicto(decision: DecisionConflicto) {
        val actual = conflicto ?: return
        viewModelScope.launch {
            try {
                val cambio = withContext(Dispatchers.IO) {
                    recursos.mutex.withLock {
                        recursos.repositorio.cambioBloqueanteDe(actual.entidad, actual.uuid)
                    }
                }
                if (cambio == null) {
                    conflicto = null
                    return@launch
                }
                when (decision) {
                    DecisionConflicto.TOMAR_SERVIDOR -> {
                        val servidor = actual.servidor
                        val personaServidor = actual.personaServidor
                        if (servidor == null && personaServidor == null) {
                            mensaje = "No se pudo leer la versión del servidor: el cambio sigue en la cola"
                            return@launch
                        }
                        withContext(Dispatchers.IO) {
                            recursos.mutex.withLock {
                                if (servidor != null) {
                                    recursos.repositorio.aplicarCierreRemoto(servidor, actual.lineas)
                                }
                                if (personaServidor != null) {
                                    recursos.repositorio.aplicarPersonaServidor(personaServidor)
                                }
                                recursos.repositorio.borrarCambio(cambio.id)
                            }
                        }
                    }
                    DecisionConflicto.MANTENER_MIO -> {
                        val payload = JSONObject(cambio.payload).put("base_rev", actual.rev).toString()
                        withContext(Dispatchers.IO) {
                            recursos.mutex.withLock {
                                recursos.repositorio.actualizarPayload(cambio.id, payload, actual.rev)
                                // La fila local queda en la rev del servidor: el próximo push usa esa base.
                                recursos.repositorio.actualizarRev(actual.entidad, actual.uuid, actual.rev)
                            }
                        }
                    }
                }
                conflicto = null
                cargarTodo()
            } catch (e: Exception) {
                mensaje = "No se pudo resolver el conflicto: ${e.message ?: "error desconocido"}"
            }
        }
    }

    /** Cierra el diálogo del conflicto sin decidir: el cambio sigue en la cola. */
    fun cerrarConflicto() {
        conflicto = null
    }

    private fun mensajeDeSync(resultado: ResultadoSync): String? {
        return when (resultado.estado) {
            EstadoSync.SIN_CONFIGURAR, EstadoSync.NADA -> mensaje
            EstadoSync.SIN_CONEXION -> "Sin conexión: ${resultado.mensaje}"
            EstadoSync.ERROR -> "El servidor rechazó: ${resultado.mensaje}"
            else -> resultado.mensaje
        }
    }

    private suspend fun cargarTodo() {
        val (listaPersonas, listaCierres) = recursos.mutex.withLock {
            withContext(Dispatchers.IO) {
                recursos.repositorio.personas() to recursos.repositorio.cierres()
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
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.guardarCierre(
                            real,
                            lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                        )
                    }
                }
                cargarTodo()
                conteos.clear()
                mensaje = "Cierre guardado localmente"
                alGuardar(textoCierre(fechaEfectiva(real), lineas))
                sincronizar()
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
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.guardarCierre(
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
                sincronizar()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun corregirCierre(id: Long, fecha: LocalDate, lineas: List<LineaConteo>) {
        val real = LocalDateTime.now()
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.guardarCierre(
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
                sincronizar()
            } catch (e: Exception) {
                mensaje = "No se pudo corregir: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun cargarTurnoSemana() {
        viewModelScope.launch {
            try {
                cargarTurnoSemanaAhora()
            } catch (e: Exception) {
                mensaje = "No se pudo cargar los turnos: ${e.message ?: "error desconocido"}"
            }
        }
    }

    private suspend fun cargarTurnoSemanaAhora() {
        turnoPorDia = recursos.mutex.withLock {
            withContext(Dispatchers.IO) { recursos.repositorio.turnoSemana() }
        }
    }

    fun cargarTurnos() {
        viewModelScope.launch {
            try {
                cargarTurnosAhora()
            } catch (e: Exception) {
                mensaje = "No se pudo cargar los turnos: ${e.message ?: "error desconocido"}"
            }
        }
    }

    private suspend fun cargarTurnosAhora() {
        turnosPorDia = recursos.mutex.withLock {
            withContext(Dispatchers.IO) {
                (1..7).associateWith { recursos.repositorio.turnosDelDia(it) }
            }
        }
    }

    fun marcarTurno(dia: Int, personaId: Long, tipo: String?) {
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.marcarTurno(dia, personaId, tipo)
                    }
                }
                cargarTurnos()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar el turno: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun marcarTurnoSemana(diaSemana: Int, personaId: Long, trabaja: Boolean) {
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.marcarTurnoSemana(diaSemana, personaId, trabaja)
                    }
                }
                cargarTurnoSemana()
                cargarTurnos()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar el turno: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun guardarPersona(persona: Persona) {
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) { recursos.repositorio.guardarPersona(persona) }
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
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) { recursos.repositorio.reiniciarCierres() }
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
                val archivo = recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val nombre = "aula21-" +
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".db"
                        val destino = File(getApplication<Application>().cacheDir, nombre)
                        recursos.repositorio.archivoBaseDatos().copyTo(destino, overwrite = true)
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
                    recursos.mutex.withLock {
                        withContext(Dispatchers.IO) {
                            importador.importar(archivo, recursos.repositorio)
                        }.also { recursos.repositorio = it }
                    }
                } catch (e: Exception) {
                    recursos.mutex.withLock {
                        recursos.repositorio.close()
                        recursos.repositorio = Repositorio(getApplication())
                    }
                    runCatching { cargarTodo() }
                    val detalle = e.message?.takeIf { it.isNotBlank() } ?: "error desconocido"
                    mensaje = "No se pudo importar: $detalle"
                    return@launch
                }

                conteos.clear()
                try {
                    cargarTodo()
                    cargarTurnoSemanaAhora()
                    cargarTurnosAhora()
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

    fun seleccionarPersonalCsv(uri: Uri) {
        if (importacionPersonalEnCurso || personalPendiente != null) return
        importacionPersonalEnCurso = true
        viewModelScope.launch {
            try {
                val texto = withContext(Dispatchers.IO) {
                    val archivo = copiarArchivo(uri, 2L * 1024 * 1024, "personal")
                    try {
                        archivo.readText(Charsets.UTF_8)
                    } finally {
                        archivo.delete()
                    }
                }
                val resultado = ImportadorPersonal.leer(texto)
                if (resultado.errores.isNotEmpty()) {
                    erroresPersonal = resultado.errores
                    vistaPersonal = null
                    personalPendiente = null
                } else {
                    val previa = recursos.mutex.withLock {
                        withContext(Dispatchers.IO) { recursos.repositorio.vistaPreviaPersonal(resultado.filas) }
                    }
                    personalPendiente = resultado.filas
                    vistaPersonal = previa
                    erroresPersonal = emptyList()
                }
            } catch (e: Exception) {
                mensaje = "No se pudo preparar la importación de personal: ${e.message ?: "error desconocido"}"
            } finally {
                importacionPersonalEnCurso = false
            }
        }
    }

    fun confirmarImportacionPersonal() {
        val filas = personalPendiente ?: return
        if (importacionPersonalEnCurso) return
        importacionPersonalEnCurso = true
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) { recursos.repositorio.importarPersonal(filas) }
                }
                personalPendiente = null
                vistaPersonal = null
                erroresPersonal = emptyList()
                cargarTodo()
                cargarTurnoSemanaAhora()
                cargarTurnosAhora()
                mensaje = "Personal importado"
            } catch (e: Exception) {
                mensaje = "No se pudo importar el personal: ${e.message ?: "error desconocido"}"
            } finally {
                importacionPersonalEnCurso = false
            }
        }
    }

    fun cancelarImportacionPersonal() {
        if (importacionPersonalEnCurso) return
        personalPendiente = null
        vistaPersonal = null
        erroresPersonal = emptyList()
    }

    fun seleccionarConteoCsv(uri: Uri) {
        if (importacionConteoEnCurso || conteoPendiente != null) return
        importacionConteoEnCurso = true
        viewModelScope.launch {
            try {
                val texto = withContext(Dispatchers.IO) {
                    val archivo = copiarArchivo(uri, 10L * 1024 * 1024, "conteo")
                    try {
                        archivo.readText(Charsets.UTF_8)
                    } finally {
                        archivo.delete()
                    }
                }
                val resultado = ImportadorConteo.leer(texto)
                if (resultado.errores.isNotEmpty()) {
                    erroresConteo = resultado.errores
                    vistaConteo = null
                    conteoPendiente = null
                } else {
                    val previa = recursos.mutex.withLock {
                        withContext(Dispatchers.IO) { recursos.repositorio.vistaPreviaConteo(resultado.cierres) }
                    }
                    conteoPendiente = resultado.cierres
                    vistaConteo = previa.copy(advertencias = (resultado.advertencias + previa.advertencias).distinct())
                    erroresConteo = emptyList()
                }
            } catch (e: Exception) {
                mensaje = "No se pudo preparar la importación del conteo: ${e.message ?: "error desconocido"}"
            } finally {
                importacionConteoEnCurso = false
            }
        }
    }

    fun confirmarImportacionConteo() {
        val filas = conteoPendiente ?: return
        if (importacionConteoEnCurso) return
        if (erroresConteo.isNotEmpty() || vistaConteo?.errores?.isNotEmpty() == true) return
        importacionConteoEnCurso = true
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) { recursos.repositorio.importarCierres(filas) }
                }
                conteoPendiente = null
                vistaConteo = null
                erroresConteo = emptyList()
                cargarTodo()
                mensaje = "Conteo importado"
            } catch (e: Exception) {
                mensaje = "No se pudo importar el conteo: ${e.message ?: "error desconocido"}"
            } finally {
                importacionConteoEnCurso = false
            }
        }
    }

    fun cancelarImportacionConteo() {
        if (importacionConteoEnCurso) return
        conteoPendiente = null
        vistaConteo = null
        erroresConteo = emptyList()
    }

    fun exportarConteoCsv(alCompartir: (File) -> Unit) {
        viewModelScope.launch {
            try {
                val archivo = recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val nombre = "aula21-conteo-" +
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".csv"
                        val destino = File(getApplication<Application>().cacheDir, nombre)
                        val uuids = recursos.repositorio.personas().associate { it.id to it.uuid }
                        val texto = ImportadorConteo.exportar(recursos.repositorio.cierres()) { uuids[it] }
                        destino.writeText(texto, Charsets.UTF_8)
                        destino
                    }
                }
                alCompartir(archivo)
            } catch (e: Exception) {
                mensaje = "No se pudo exportar el conteo: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun exportarPersonalCsv(alCompartir: (File) -> Unit) {
        viewModelScope.launch {
            try {
                val archivo = recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val nombre = "aula21-personal-" +
                            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".csv"
                        val destino = File(getApplication<Application>().cacheDir, nombre)
                        val personas = recursos.repositorio.personas()
                        val libres = recursos.repositorio.turnoSemana()
                        val turnos = (1..7).associateWith { recursos.repositorio.turnosDelDia(it) }
                        destino.writeText(ImportadorPersonal.exportar(personas, libres, turnos), Charsets.UTF_8)
                        destino
                    }
                }
                alCompartir(archivo)
            } catch (e: Exception) {
                mensaje = "No se pudo exportar el personal: ${e.message ?: "error desconocido"}"
            }
        }
    }

    private fun copiarRespaldo(uri: Uri): File =
        copiarArchivo(uri, ImportadorBaseDatos.MAX_SIZE_BYTES, "importacion")

    private fun copiarArchivo(uri: Uri, maxBytes: Long, prefijo: String): File {
        val destino = File(
            getApplication<Application>().cacheDir,
            "$prefijo-${System.currentTimeMillis()}.db",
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
                        if (total > maxBytes) {
                            throw IOException("El archivo supera el límite de ${maxBytes / 1024 / 1024} MB")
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
