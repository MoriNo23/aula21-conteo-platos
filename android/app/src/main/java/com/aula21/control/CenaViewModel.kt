package com.aula21.control

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aula21.control.data.CenaSeleccion
import com.aula21.control.domain.esModoNocturno
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.textoCena
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class CenaViewModel(
    application: Application,
    val recursos: Aula21Container = Aula21Container(application),
    private val ahora: () -> LocalDateTime = { LocalDateTime.now() },
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, Aula21Container(application))

    private var invitados: List<CenaSeleccion> = emptyList()

    var fecha by mutableStateOf(fechaEfectiva(ahora()))
        private set
    var seleccion by mutableStateOf<List<CenaSeleccion>>(emptyList())
        private set
    var modoNocturno by mutableStateOf(esModoNocturno(ahora()))
        private set
    var cargando by mutableStateOf(true)
        private set
    var mensaje by mutableStateOf<String?>(null)
        private set

    val visibles: List<CenaSeleccion>
        get() = if (modoNocturno) {
            seleccion.filter { it.turno == "nocturno" || it.personaId < 0 }
        } else {
            seleccion.filter { !it.libre && it.turno != "diurno" }
        }

    val totalIncluidos: Int
        get() = visibles.count { it.incluida }

    init {
        recargar()
    }

    fun recargar() {
        viewModelScope.launch { cargar() }
    }

    private suspend fun cargar() {
        cargando = true
        fecha = fechaEfectiva(ahora())
        modoNocturno = esModoNocturno(ahora())
        try {
            val lista = recursos.mutex.withLock {
                withContext(Dispatchers.IO) { recursos.repositorio.cenaSeleccion(fecha) }
            }
            seleccion = lista + invitados.filter { it.fecha == fecha }
        } catch (e: Exception) {
            mensaje = "No se pudo cargar la cena: ${e.message ?: "error desconocido"}"
        } finally {
            cargando = false
        }
    }

    fun agregarInvitado(nombre: String) {
        val nombreLimpio = nombre.trim()
        if (nombreLimpio.isEmpty()) return
        val idTemporal = -(invitados.size + 1).toLong()
        val invitado = CenaSeleccion(
            fecha = fecha,
            personaId = idTemporal,
            nombre = nombreLimpio,
            incluida = true,
            registradoEn = LocalDateTime.now(),
            libre = false,
        )
        invitados = invitados + invitado
        seleccion = seleccion + invitado
    }

    fun marcar(personaId: Long, incluida: Boolean) {
        if (personaId < 0) {
            invitados = invitados.map {
                if (it.personaId == personaId) it.copy(incluida = incluida) else it
            }
            seleccion = seleccion.map {
                if (it.personaId == personaId) it.copy(incluida = incluida) else it
            }
            return
        }
        val fechaActual = fecha
        viewModelScope.launch {
            try {
                recursos.mutex.withLock {
                    withContext(Dispatchers.IO) {
                        recursos.repositorio.marcarCena(
                            fecha = fechaActual,
                            personaId = personaId,
                            incluida = incluida,
                        )
                    }
                }
                cargar()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun textoCena(): String = textoCena(fecha, seleccion, modoNocturno)

    fun limpiarMensaje() {
        mensaje = null
    }
}
