package com.aula21.control.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalDateTime

enum class EstadoSync { NADA, SIN_CONFIGURAR, SIN_CONEXION, OK, CONFLICTO, ERROR }

/** Conflicto esperando que el usuario decida: qué tiene el servidor y qué tenemos nosotros. */
data class ConflictoPendiente(
    val entidad: String,
    val uuid: String,
    val rev: Int,
    val servidor: FilaCierreRemota?,
    val lineas: List<FilaLineaRemota>,
    val tuyo: JSONObject,
    val personaServidor: FilaPersonaRemota? = null,
)

data class ResultadoSync(
    val estado: EstadoSync,
    val enviados: Int = 0,
    val propuestas: Int = 0,
    val conflictos: List<ConflictoPendiente> = emptyList(),
    val rechazos: List<Rechazo> = emptyList(),
    val mensaje: String = "",
    val omitidos: Int = 0,
)

/**
 * Ciclo de sincronización: pull (aplica lo que llega) → push (manda lo pendiente).
 * La cola local manda: una fila con un cambio sin enviar no se pisa.
 */
class Sincronizador(
    private val repositorio: Repositorio,
    private val api: SyncApi,
    private val ajustes: AjustesSync,
    private val mutex: Mutex = Mutex(),
) {

    suspend fun sincronizar(): ResultadoSync {
        if (!ajustes.hayConfiguracion()) {
            return ResultadoSync(EstadoSync.SIN_CONFIGURAR, mensaje = "Falta configurar el servidor")
        }

        var enviados = 0
        var propuestas = 0
        var resueltas = 0
        var omitidos = 0
        var conflictos = emptyList<ConflictoPendiente>()
        var rechazos = emptyList<Rechazo>()

        var rondas = 0
        var seguir = true
        while (seguir && rondas < MAX_RONDAS) {
            rondas++

            val descargado = try {
                api.pull(ajustes.cursor)
            } catch (e: SyncException) {
                ajustes.ultimoError = e.message ?: "No hay conexión con el servidor"
                return ResultadoSync(
                    estadoDeError(e), enviados, propuestas, conflictos, rechazos,
                    ajustes.ultimoError,
                )
            }

            // Las propuestas que el dueño ya resolvió se resuelven ANTES de aplicar el pull:
            // si no, la fila consolidada queda bloqueada por la cola y el cursor la pasa.
            val resueltasRonda = resolverPropuestas(descargado.propuestas)
            val omitidosRonda = mutex.withLock {
                repositorio.aplicarPull(descargado.personas, descargado.cierres, descargado.lineas).omitidos
            }
            resueltas += resueltasRonda
            omitidos += omitidosRonda
            ajustes.cursor = descargado.cursor

            val pendientes = mutex.withLock { repositorio.cambiosPendientes() }
            if (pendientes.isEmpty()) break

            val lotes = pendientes.chunked(LOTE_PUSH)
            val cuerpos = mutex.withLock {
                lotes.map { lote -> lote.map { cambio -> repositorio.rearmarPayload(cambio.payload) } }
            }
            val respuestas = try {
                cuerpos.map { api.push(it) }
            } catch (e: SyncException) {
                ajustes.ultimoError = e.message ?: "No hay conexión con el servidor"
                return ResultadoSync(
                    estadoDeError(e), enviados, propuestas, conflictos, rechazos,
                    ajustes.ultimoError,
                )
            }

            for ((lote, respuesta) in lotes.zip(respuestas)) {
                val porFila = lote.associateBy { cambio -> cambio.entidad to cambio.entidadUuid }
                for (aceptado in respuesta.aceptados) {
                    val cambio = porFila[aceptado.entidad to aceptado.uuid] ?: continue
                    mutex.withLock {
                        repositorio.actualizarRev(aceptado.entidad, aceptado.uuid, aceptado.rev)
                        repositorio.borrarCambio(cambio.id)
                    }
                    enviados++
                }
                for (propuesta in respuesta.propuestas) {
                    val cambio = porFila[propuesta.entidad to propuesta.uuid] ?: continue
                    mutex.withLock { repositorio.marcarCambioPropuesta(cambio.id, propuesta.id) }
                    propuestas++
                }
                for (rechazo in respuesta.rechazos) {
                    val cambio = porFila["cierre" to rechazo.uuid] ?: porFila["persona" to rechazo.uuid] ?: continue
                    mutex.withLock { repositorio.borrarCambio(cambio.id) }
                    rechazos = rechazos + rechazo
                }
                if (respuesta.conflictos.isNotEmpty()) {
                    val completo = try {
                        api.pull(0)
                    } catch (e: SyncException) {
                        null
                    }
                    for (conflicto in respuesta.conflictos) {
                        val cambio = porFila[conflicto.entidad to conflicto.uuid]
                        val fila = completo?.cierres?.firstOrNull { it.uuid == conflicto.uuid }
                        val persona = completo?.personas?.firstOrNull { it.uuid == conflicto.uuid }
                        val lineas = completo?.lineas?.filter { it.cierreUuid == conflicto.uuid } ?: emptyList()
                        val tuyo = try {
                            JSONObject(cambio?.payload ?: "{}").optJSONObject("datos") ?: JSONObject()
                        } catch (e: org.json.JSONException) {
                            JSONObject()
                        }
                        conflictos = conflictos + ConflictoPendiente(
                            entidad = conflicto.entidad,
                            uuid = conflicto.uuid,
                            rev = conflicto.rev,
                            servidor = fila,
                            personaServidor = persona,
                            lineas = lineas,
                            tuyo = tuyo,
                        )
                    }
                }
            }

            // Si una ronda no avanza (el servidor no aceptó nada), se corta: no se entra en bucle.
            val avanzo = respuestas.any {
                it.aceptados.isNotEmpty() || it.propuestas.isNotEmpty() || it.rechazos.isNotEmpty()
            }

            // Con conflictos o rechazos no se sigue: el usuario tiene que resolver.
            seguir = avanzo && conflictos.isEmpty() && rechazos.isEmpty() &&
                mutex.withLock { repositorio.contarCambiosPendientes() > 0 }
        }

        ajustes.ultimoSyncEn = LocalDateTime.now().toString()
        ajustes.ultimoError = ""

        val estado = when {
            conflictos.isNotEmpty() -> EstadoSync.CONFLICTO
            rechazos.isNotEmpty() -> EstadoSync.ERROR
            else -> EstadoSync.OK
        }
        val mensaje = when {
            conflictos.isNotEmpty() -> "Hay ${conflictos.size} conflictos por resolver"
            rechazos.isNotEmpty() -> rechazos.first().motivo
            omitidos > 0 -> "Sincronizado, pero $omitidos cambios del servidor quedaron pendientes"
            resueltas > 0 -> "El dueño resolvió tu propuesta"
            propuestas > 0 -> "Enviado como propuesta: el dueño lo tiene que aprobar"
            else -> "Sincronizado"
        }
        return ResultadoSync(estado, enviados, propuestas, conflictos, rechazos, mensaje, omitidos)
    }

    /**
     * Las propuestas pendientes del propio dispositivo son las que el servidor todavía
     * no resolvió. Cuando el dueño las resuelve:
     * - si aceptó, la fila del servidor manda (se aplica con su rev);
     * - si rechazó, la fila local se descarta.
     */
    private suspend fun resolverPropuestas(propuestasRemotas: List<FilaPropuestaRemota>): Int {
        val idsPendientes = propuestasRemotas.map { it.id }.toSet()
        val items = mutex.withLock {
            repositorio.cambiosBloqueantes().filter {
                it.estado == "propuesta" && it.propuestaId != null && it.propuestaId !in idsPendientes
            }
        }
        if (items.isEmpty()) return 0

        // El pull incremental puede no traer la fila consolidada (si su seq ya quedó atrás).
        val completo = try {
            api.pull(0)
        } catch (e: SyncException) {
            null
        } ?: return 0

        mutex.withLock {
            for (item in items) {
                val cierre = completo.cierres.firstOrNull { it.uuid == item.entidadUuid }
                if (cierre != null) {
                    repositorio.aplicarCierreRemoto(cierre, completo.lineas.filter { it.cierreUuid == item.entidadUuid })
                } else if (item.entidad == "cierre") {
                    // El dueño la rechazó: el cierre local no es verdad.
                    repositorio.descartarCierreLocal(item.entidadUuid)
                }
                repositorio.borrarCambio(item.id)
            }
        }
        return items.size
    }

    companion object {
        const val LOTE_PUSH = 50
        const val MAX_RONDAS = 10

        /** Sin código HTTP es un fallo de conexión; con código, el servidor respondió y fue un error. */
        private fun estadoDeError(e: SyncException): EstadoSync {
            return if (e.codigo == null) EstadoSync.SIN_CONEXION else EstadoSync.ERROR
        }
    }
}
