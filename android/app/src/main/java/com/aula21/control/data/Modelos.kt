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
)
