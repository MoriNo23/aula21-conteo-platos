package com.aula21.control

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aula21.control.data.CenaSeleccion
import com.aula21.control.data.Repositorio
import com.aula21.control.domain.fechaEfectiva
import com.aula21.control.domain.textoCena
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class CenaViewModel(
    application: Application,
    private val abrirRepositorio: () -> Repositorio = { Repositorio(application) },
) : AndroidViewModel(application) {

    constructor(application: Application) : this(application, { Repositorio(application) })

    private val mutex = Mutex()

    var fecha by mutableStateOf(fechaEfectiva(LocalDateTime.now()))
        private set
    var seleccion by mutableStateOf<List<CenaSeleccion>>(emptyList())
        private set
    var cargando by mutableStateOf(true)
        private set
    var mensaje by mutableStateOf<String?>(null)
        private set

    val totalIncluidos: Int
        get() = seleccion.count { it.incluida }

    init {
        recargar()
    }

    fun recargar() {
        viewModelScope.launch { cargar() }
    }

    private suspend fun cargar() {
        cargando = true
        try {
            val lista = mutex.withLock {
                withContext(Dispatchers.IO) {
                    val repo = abrirRepositorio()
                    try {
                        repo.cenaSeleccion(fecha)
                    } finally {
                        repo.close()
                    }
                }
            }
            seleccion = lista
        } catch (e: Exception) {
            mensaje = "No se pudo cargar la cena: ${e.message ?: "error desconocido"}"
        } finally {
            cargando = false
        }
    }

    fun marcar(personaId: Long, incluida: Boolean) {
        val fechaActual = fecha
        viewModelScope.launch {
            try {
                mutex.withLock {
                    withContext(Dispatchers.IO) {
                        val repo = abrirRepositorio()
                        try {
                            repo.marcarCena(fecha = fechaActual, personaId = personaId, incluida = incluida)
                        } finally {
                            repo.close()
                        }
                    }
                }
                cargar()
            } catch (e: Exception) {
                mensaje = "No se pudo guardar: ${e.message ?: "error desconocido"}"
            }
        }
    }

    fun textoCena(): String = textoCena(fecha, seleccion)

    fun limpiarMensaje() {
        mensaje = null
    }

}
