package com.aula21.control

import android.app.Application
import android.database.sqlite.SQLiteConstraintException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aula21.control.data.Cierre
import com.aula21.control.data.CierreLinea
import com.aula21.control.data.Persona
import com.aula21.control.data.Repositorio
import com.aula21.control.domain.LineaConteo
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.textoCierre
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repositorio = Repositorio(application)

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
        val listaPersonas = withContext(Dispatchers.IO) { repositorio.personas() }
        val listaCierres = withContext(Dispatchers.IO) { repositorio.cierres() }
        personas = listaPersonas
        cierres = listaCierres
        cargando = false
    }

    fun guardarCierre(lineas: List<LineaConteo>, alGuardar: (String) -> Unit) {
        val real = LocalDateTime.now()
        ahora = real
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    repositorio.guardarCierre(
                        real,
                        lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                    )
                }
                cargarTodo()
                conteos.clear()
                mensaje = "Cierre guardado localmente; pendiente de sincronización"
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
                withContext(Dispatchers.IO) {
                    repositorio.guardarCierre(
                        real,
                        lineas.map { CierreLinea(it.personaId, it.nombre, it.platos) },
                        fecha,
                    )
                }
                cargarTodo()
                mensaje = "Cierre guardado localmente; pendiente de sincronización"
                alCompartir?.invoke(textoCierre(fecha, lineas))
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun guardarPersona(persona: Persona) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { repositorio.guardarPersona(persona) }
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
                withContext(Dispatchers.IO) { repositorio.reiniciarCierres() }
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
                val archivo = withContext(Dispatchers.IO) {
                    val nombre = "aula21-" +
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")) + ".db"
                    val destino = File(getApplication<Application>().cacheDir, nombre)
                    repositorio.archivoBaseDatos().copyTo(destino, overwrite = true)
                    destino
                }
                alCompartir(archivo)
            } catch (e: Exception) {
                mensaje = "No se pudo exportar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun limpiarMensaje() {
        mensaje = null
    }
}
