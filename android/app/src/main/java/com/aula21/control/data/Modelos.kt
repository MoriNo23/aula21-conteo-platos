package com.aula21.control.data

import java.time.LocalDate
import java.time.LocalDateTime

data class Persona(
    val id: Long = 0,
    val nombre: String,
    val rol: String,
    val estado: String,
    val alias: String = "",
    val esPseudo: Boolean = false,
    val uuid: String = "",
    val rev: Int = 0,
    val actualizadoEn: String = "",
    val borrado: Boolean = false,
)

data class CierreLinea(
    val personaId: Long,
    val nombre: String,
    val platos: Int,
)

data class Cierre(
    val id: Long,
    val fechaHoraReal: LocalDateTime,
    val fechaEfectiva: LocalDate,
    val totalPlatos: Int,
    val lineas: List<CierreLinea>,
    val encargado: String = "",
    val estado: String = "contado",
    val uuid: String = "",
    val rev: Int = 0,
    val actualizadoEn: String = "",
    val borrado: Boolean = false,
)

data class AplicacionPull(
    val personas: Int,
    val cierres: Int,
    val lineas: Int,
    val omitidos: Int,
)

data class CambioEnCola(
    val id: Long,
    val entidad: String,
    val entidadUuid: String,
    val operacion: String,
    val payload: String,
    val estado: String,
    val propuestaId: Long?,
    val intentos: Int,
    val creadoEn: String,
)

data class AuditoriaCierre(
    val id: Long,
    val cierreId: Long,
    val personaId: Long,
    val valorAnterior: Int,
    val autor: String,
    val momento: LocalDateTime,
)

data class CenaSeleccion(
    val fecha: LocalDate,
    val personaId: Long,
    val nombre: String,
    val incluida: Boolean,
    val registradoEn: LocalDateTime,
    val libre: Boolean = false,
    val turno: String? = null,
)
