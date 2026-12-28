package com.aula21.control.domain

import com.aula21.control.data.CenaSeleccion
import com.aula21.control.data.Cierre
import com.aula21.control.data.CierreLinea

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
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

/** El turno nocturno de Puerto Ordaz empieza a las 17:00 y termina de madrugada. */
fun esModoNocturno(ahora: LocalDateTime): Boolean = ahora.hour >= 17 || ahora.hour < 5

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

/** `DatePickerState.selectedDateMillis` es medianoche UTC: convertir en UTC evita correr el día en zonas negativas. */
fun fechaDeMillis(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

fun millisDeFecha(fecha: LocalDate): Long =
    fecha.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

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

/** En la noche solo se oculta el turno diurno; los nocturnos se ven aun si libran. */
fun visiblesCena(seleccion: List<CenaSeleccion>, modoNocturno: Boolean): List<CenaSeleccion> =
    if (modoNocturno) {
        seleccion.filter { it.turno != "diurno" && (!it.libre || it.turno == "nocturno") }
    } else {
        seleccion.filter { !it.libre && it.turno != "diurno" }
    }

fun textoCena(
    fecha: LocalDate,
    seleccion: List<CenaSeleccion>,
    modoNocturno: Boolean = false,
): String {
    val visibles = visiblesCena(seleccion, modoNocturno)
    val incluidas = visibles.filter { it.incluida }
    return buildString {
        append("🍽️ CENA DEL TURNO — AULA 21\n")
        append("🗓️ FECHA: ${formatearFechaTurno(fecha)}\n")
        append("Total para la cena: ${incluidas.size}")
        for (persona in incluidas) {
            append("\n").append(persona.nombre)
        }
    }
}

data class ResumenHistorial(
    val totalMes: Int,
    val totalSemana: Int,
    val diasRegistrados: Int,
    val mejorDelMes: Pair<String, Int>?,
    val sinPlatos: Boolean,
)

fun resumenHistorial(cierres: List<Cierre>, hoy: LocalDate): ResumenHistorial {
    val lunes = hoy.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val domingo = lunes.plusDays(6)
    val enSemana = { fecha: LocalDate -> !fecha.isBefore(lunes) && !fecha.isAfter(domingo) }
    val mes = YearMonth.from(hoy)
    val delMes = cierres.filter {
        YearMonth.from(it.fechaEfectiva) == mes || enSemana(it.fechaEfectiva)
    }
    val mejor = delMes
        .flatMap { it.lineas }
        .groupBy { it.nombre }
        .mapValues { (_, lineas) -> lineas.sumOf { it.platos } }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key.lowercase(Locale.ROOT) },
        )
        .firstOrNull()
        ?.let { it.key to it.value }
    return ResumenHistorial(
        totalMes = delMes.sumOf { it.totalPlatos },
        totalSemana = cierres.filter { enSemana(it.fechaEfectiva) }.sumOf { it.totalPlatos },
        diasRegistrados = delMes.map { it.fechaEfectiva }.distinct().size,
        mejorDelMes = mejor,
        sinPlatos = delMes.isNotEmpty() && mejor == null,
    )
}

fun filtrarCierres(
    cierres: List<Cierre>,
    texto: String,
    desde: LocalDate?,
    hasta: LocalDate?,
    persona: String?,
): List<Cierre> {
    val busqueda = texto.trim().lowercase(Locale.ROOT)
    return cierres.filter { cierre ->
        val coincideTexto = busqueda.isEmpty() ||
            cierre.fechaEfectiva.toString().contains(busqueda) ||
            cierre.lineas.any { it.nombre.lowercase(Locale.ROOT).contains(busqueda) }
        val coincideDesde = desde == null || !cierre.fechaEfectiva.isBefore(desde)
        val coincideHasta = hasta == null || !cierre.fechaEfectiva.isAfter(hasta)
        val coincidePersona = persona.isNullOrBlank() ||
            cierre.lineas.any { it.nombre == persona }
        coincideTexto && coincideDesde && coincideHasta && coincidePersona
    }
}

fun lineasParaCorregir(
    activos: List<com.aula21.control.data.Persona>,
    originales: List<CierreLinea>,
    conteos: Map<Long, String>,
): List<LineaConteo> {
    val editables = activos.mapNotNull { persona ->
        val platos = conteos[persona.id]?.toIntOrNull() ?: 0
        if (platos > 0) LineaConteo(persona.id, persona.nombre, platos) else null
    }
    val conservadas = originales.filter { linea -> activos.none { it.id == linea.personaId } }
        .map { LineaConteo(it.personaId, it.nombre, it.platos) }
    return editables + conservadas
}
