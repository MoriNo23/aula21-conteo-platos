package com.aula21.control.data

/** Fila de persona como la devuelve el servidor. */
data class FilaPersonaRemota(
    val uuid: String,
    val nombre: String,
    val rol: String,
    val estado: String,
    val alias: String,
    val esPseudo: Boolean,
    val rev: Int,
    val seq: Long,
    val actualizadoEn: String,
    val actualizadoPor: String,
    val borrado: Boolean,
)

/** Fila de cierre como la devuelve el servidor. */
data class FilaCierreRemota(
    val uuid: String,
    val fechaHoraReal: String,
    val fechaEfectiva: String,
    val totalPlatos: Int,
    val encargado: String,
    val estado: String,
    val rev: Int,
    val seq: Long,
    val actualizadoEn: String,
    val actualizadoPor: String,
    val borrado: Boolean,
)

/** Línea de un cierre como la devuelve el servidor. */
data class FilaLineaRemota(
    val cierreUuid: String,
    val personaUuid: String,
    val personaNombre: String,
    val platos: Int,
    val actualizadoEn: String,
)

/** Propuesta pendiente del propio dispositivo. */
data class FilaPropuestaRemota(
    val id: Long,
    val entidad: String,
    val entidadUuid: String,
    val payload: String,
    val baseRev: Int,
    val estado: String,
    val creadoEn: String,
)

data class RespuestaPull(
    val ahora: String,
    val cursor: Long,
    val personas: List<FilaPersonaRemota>,
    val cierres: List<FilaCierreRemota>,
    val lineas: List<FilaLineaRemota>,
    val propuestas: List<FilaPropuestaRemota>,
)

data class Aceptado(val entidad: String, val uuid: String, val rev: Int)

data class Rechazo(val uuid: String, val motivo: String)

data class PropuestaCreada(val id: Long, val entidad: String, val uuid: String, val estado: String)

data class Conflicto(val entidad: String, val uuid: String, val rev: Int, val servidor: String, val tuyo: String)

data class RespuestaPush(
    val ahora: String,
    val aceptados: List<Aceptado>,
    val conflictos: List<Conflicto>,
    val rechazos: List<Rechazo>,
    val propuestas: List<PropuestaCreada>,
)

/** `codigo` es el código HTTP del servidor, cuando la respuesta llegó y fue un error. */
class SyncException(message: String, val codigo: Int? = null) : Exception(message)
