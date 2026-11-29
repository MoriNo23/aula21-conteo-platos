package com.aula21.control.data

import java.time.LocalDate
import java.time.LocalDateTime

data class Persona(
    val id: Long = 0,
    val nombre: String,
    val rol: String,
    val estado: String,
    val alias: String = "",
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
    val sincronizado: Boolean = true,
)

enum class TipoOperacion {
    GUARDAR,
    CORREGIR,
}

enum class EstadoOperacion {
    PENDIENTE,
    ENVIADA,
}

data class OperacionSincronizacion(
    val id: Long,
    val tipo: TipoOperacion,
    val cierreId: Long,
    val creadaEn: LocalDateTime,
    val estado: EstadoOperacion,
)

data class CenaSeleccion(
    val fecha: LocalDate,
    val personaId: Long,
    val nombre: String,
    val incluida: Boolean,
    val registradoEn: LocalDateTime,
)
