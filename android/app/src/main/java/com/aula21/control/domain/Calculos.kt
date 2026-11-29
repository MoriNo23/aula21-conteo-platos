package com.aula21.control.domain

import com.aula21.control.data.CenaSeleccion

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LOCALE_ES = Locale.forLanguageTag("es-VE")
private val FORMATO_LARGO = DateTimeFormatter.ofPattern("EEEE dd, 'de' MMMM 'de' yyyy", LOCALE_ES)
private val FORMATO_CORTO = DateTimeFormatter.ofPattern("EEE dd MMM", LOCALE_ES)

data class LineaConteo(
    val personaId: Long,
    val nombre: String,
    val platos: Int,
)

data class LineaRanking(
    val personaId: Long,
    val nombre: String,
    val platos: Int,
    val puesto: Int,
)

/**
 * Regla de madrugada: un cierre entre 00:00 y 04:59 pertenece al turno del día anterior.
 */
fun fechaEfectiva(real: LocalDateTime): LocalDate =
    if (real.hour < 5) real.toLocalDate().minusDays(1) else real.toLocalDate()

fun ranking(lineas: List<LineaConteo>): List<LineaRanking> {
    val ordenadas = lineas
        .filter { it.platos > 0 }
        .sortedWith(
            compareByDescending<LineaConteo> { it.platos }
                .thenBy { it.nombre.lowercase(Locale.ROOT) }
                .thenBy { it.nombre },
        )
    val puestos = ordenadas.map { it.platos }.distinct().sortedDescending()
    return ordenadas.map { linea ->
        LineaRanking(linea.personaId, linea.nombre, linea.platos, puestos.indexOf(linea.platos) + 1)
    }
}

fun medalla(puesto: Int): String = when (puesto) {
    1 -> "🥇"
    2 -> "🥈"
    3 -> "🥉"
    else -> "🏅"
}

fun formatearFechaTurno(fecha: LocalDate): String = fecha.format(FORMATO_LARGO)

fun formatearFechaCorta(fecha: LocalDate): String = fecha.format(FORMATO_CORTO)

fun textoCierre(fecha: LocalDate, lineas: List<LineaConteo>): String {
    val total = lineas.sumOf { it.platos }
    val ordenadas = ranking(lineas)

    return buildString {
        append("📊 REPORTE DE CIERRE — AULA 21\n")
        append("🗓️ FECHA: ${formatearFechaTurno(fecha)}\n")
        append("Venta total del día: $total platos 👥\n")
        append("CONTEO FINAL DE PLATOS VENDIDOS")
        for (linea in ordenadas) {
            append("\n")
            append(medalla(linea.puesto)).append(' ')
            append(linea.nombre).append(" : ").append(linea.platos)
            append(if (linea.platos == 1) " plato" else " platos")
        }
    }
}

data class ResumenCena(
    val trabajan: Int,
    val libres: Int,
)

fun resumenCena(seleccion: List<CenaSeleccion>): ResumenCena = ResumenCena(
    trabajan = seleccion.count { it.incluida },
    libres = seleccion.count { !it.incluida },
)

fun textoCena(fecha: LocalDate, seleccion: List<CenaSeleccion>): String {
    val incluidas = seleccion.filter { it.incluida }
    return buildString {
        append("🍽️ CENA DEL TURNO — AULA 21\n")
        append("🗓️ FECHA: ${formatearFechaTurno(fecha)}\n")
        append("Total para la cena: ${incluidas.size}")
        for (persona in incluidas) {
            append("\n").append(persona.nombre)
        }
    }
}
