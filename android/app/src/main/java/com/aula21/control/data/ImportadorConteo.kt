package com.aula21.control.data

import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** Una línea de cierre del archivo: persona tal como viene (se resuelve contra Personal al importar). */
data class LineaImportada(
    val persona: String,
    val platos: Int,
    val uuidPersona: String?,
)

/** Un cierre completo del archivo, listo para comparar/aplicar contra la base. */
data class CierreImportado(
    val uuid: String?,
    val fechaHoraReal: LocalDateTime,
    val fechaEfectiva: LocalDate,
    val encargado: String,
    val estado: String,
    val lineas: List<LineaImportada>,
)

/** Resultado de leer el CSV de conteo: cierres agrupados, errores y advertencias por línea. */
data class ResultadoConteo(
    val cierres: List<CierreImportado>,
    val errores: List<String>,
    val advertencias: List<String>,
)

/** Lo que la importación de conteo va a cambiar, sin escribir nada. */
data class VistaPreviaConteo(
    val nuevos: List<String>,
    val reemplazos: List<String>,
    val sinCambios: Int,
    val errores: List<String>,
    val advertencias: List<String>,
)

/**
 * Exporta e importa los cierres en CSV largo (una fila por línea de cierre).
 * El total guardado es informativo: al importar se recalcula desde las líneas.
 */
object ImportadorConteo {

    private val ENCABEZADO = listOf(
        "uuid_cierre", "fecha_hora_real", "fecha_efectiva", "encargado", "estado",
        "persona", "platos", "total_cierre", "uuid_persona",
    )

    fun exportar(cierres: List<Cierre>, uuidPersona: (Long) -> String?): String {
        val salida = StringBuilder()
        salida.append('\uFEFF')
        salida.append(Csv.linea(ENCABEZADO)).append('\n')
        val ordenados = cierres.sortedWith(
            compareByDescending<Cierre> { it.fechaEfectiva }.thenByDescending { it.fechaHoraReal }
        )
        for (cierre in ordenados) {
            val base = listOf(
                cierre.uuid,
                cierre.fechaHoraReal.toString(),
                cierre.fechaEfectiva.toString(),
                cierre.encargado,
                cierre.estado,
            )
            if (cierre.lineas.isEmpty()) {
                salida.append(Csv.linea(base + listOf("", "0", cierre.totalPlatos.toString(), ""))).append('\n')
            } else {
                for (linea in cierre.lineas.sortedBy { it.nombre.lowercase(Locale.ROOT) }) {
                    salida.append(
                        Csv.linea(
                            base + listOf(
                                linea.nombre,
                                linea.platos.toString(),
                                cierre.totalPlatos.toString(),
                                uuidPersona(linea.personaId).orEmpty(),
                            )
                        )
                    ).append('\n')
                }
            }
        }
        return salida.toString()
    }

    fun leer(texto: String): ResultadoConteo {
        val filasCsv = Csv.leer(texto).filas
        val errores = mutableListOf<String>()
        val advertencias = mutableListOf<String>()
        val headerFila = filasCsv.firstOrNull { fila -> fila.campos.any { it.isNotBlank() } }
            ?: return ResultadoConteo(emptyList(), listOf("El archivo está vacío: falta el encabezado"), advertencias)
        val encabezado = headerFila.campos.map { Csv.normalizarEncabezado(it) }
        val columna = HashMap<String, Int>()
        encabezado.forEachIndexed { indice, nombreColumna ->
            if (nombreColumna.isNotBlank() && columna.put(nombreColumna, indice) != null) {
                errores += "Encabezado: columna duplicada '$nombreColumna'"
            }
        }
        for (obligatoria in listOf("fecha_hora_real", "persona", "platos")) {
            if (obligatoria !in columna) errores += "Falta la columna obligatoria: $obligatoria"
        }
        if (errores.isNotEmpty()) return ResultadoConteo(emptyList(), errores, advertencias)

        fun valor(fila: FilaCsv, nombreColumna: String): String =
            columna[nombreColumna]?.let { indice -> fila.campos.getOrElse(indice) { "" } } ?: ""

        val grupos = LinkedHashMap<String, MutableList<FilaCsv>>()
        for (fila in filasCsv.drop(filasCsv.indexOf(headerFila) + 1)) {
            if (fila.campos.all { it.isBlank() }) continue
            if (fila.campos.size > encabezado.size) {
                errores += "Línea ${fila.numeroLinea}: tiene más columnas que el encabezado"
                continue
            }
            val uuid = valor(fila, "uuid_cierre").trim()
            val clave = if (uuid.isNotEmpty()) {
                "uuid:$uuid"
            } else {
                "nat:${valor(fila, "fecha_hora_real").trim()}|${valor(fila, "fecha_efectiva").trim()}|" +
                    "${valor(fila, "encargado").trim()}|${valor(fila, "estado").trim()}"
            }
            grupos.getOrPut(clave) { mutableListOf() } += fila
        }

        val cierres = mutableListOf<CierreImportado>()
        for ((clave, filas) in grupos) {
            val erroresAntes = errores.size
            val primera = filas.first()
            val lineaBase = primera.numeroLinea
            val fechaHoraReal = parseFechaHora(valor(primera, "fecha_hora_real"))
            if (fechaHoraReal == null) {
                errores += "Línea $lineaBase: fecha_hora_real inválida '${valor(primera, "fecha_hora_real").trim()}'"
                continue
            }
            val fechaEfectivaTexto = valor(primera, "fecha_efectiva").trim()
            val fechaEfectiva = if (fechaEfectivaTexto.isEmpty()) {
                fechaEfectiva(fechaHoraReal)
            } else {
                runCatching { LocalDate.parse(fechaEfectivaTexto) }.getOrElse {
                    errores += "Línea $lineaBase: fecha_efectiva inválida '$fechaEfectivaTexto'"
                    null
                }
            }
            if (fechaEfectiva == null) continue
            val encargado = valor(primera, "encargado").trim()
            val estadoTexto = valor(primera, "estado").trim()
            val estado = when {
                estadoTexto.isEmpty() -> ReglasCierre.ESTADO_CONTADO
                estadoTexto.equals(ReglasCierre.ESTADO_CONTADO, true) -> ReglasCierre.ESTADO_CONTADO
                estadoTexto.equals(ReglasCierre.ESTADO_CORREGIDO, true) -> ReglasCierre.ESTADO_CORREGIDO
                else -> {
                    errores += "Línea $lineaBase: estado inválido '$estadoTexto'"
                    null
                }
            }
            if (estado == null) continue

            val esPorUuid = clave.startsWith("uuid:")
            var marcadorVacio = false
            val lineas = mutableListOf<LineaImportada>()
            val personasVistas = HashSet<String>()
            for (fila in filas) {
                val linea = fila.numeroLinea
                // En grupos por uuid, los datos del cierre deben repetirse iguales.
                if (esPorUuid && fila !== primera) {
                    val otraFecha = parseFechaHora(valor(fila, "fecha_hora_real"))
                    if (otraFecha != fechaHoraReal) {
                        errores += "Línea $linea: fecha_hora_real distinta dentro del mismo uuid_cierre"
                    }
                    val otraEfectiva = valor(fila, "fecha_efectiva").trim()
                        .let { if (it.isEmpty()) null else runCatching { LocalDate.parse(it) }.getOrNull() }
                    if (otraEfectiva != null && otraEfectiva != fechaEfectiva) {
                        errores += "Línea $linea: fecha_efectiva distinta dentro del mismo uuid_cierre"
                    }
                }
                val persona = valor(fila, "persona").trim()
                val platos = valor(fila, "platos").trim().toIntOrNull()
                if (persona.isEmpty()) {
                    if (platos == 0) {
                        marcadorVacio = true
                    } else {
                        errores += "Línea $linea: sin persona, los platos deben ser 0"
                    }
                    continue
                }
                if (platos == null || platos <= 0) {
                    errores += "Línea $linea: platos inválido '${valor(fila, "platos").trim()}'"
                    continue
                }
                if (!personasVistas.add(persona.lowercase(Locale.ROOT))) {
                    errores += "Línea $linea: persona duplicada en el mismo cierre: '$persona'"
                    continue
                }
                val uuidPersona = valor(fila, "uuid_persona").trim().takeIf { it.isNotEmpty() }
                lineas += LineaImportada(persona, platos, uuidPersona)
            }
            if (marcadorVacio && lineas.isNotEmpty()) {
                errores += "Línea $lineaBase: cierre vacío mezclado con líneas de platos"
            }
            val totalDeclarado = valor(primera, "total_cierre").trim().toIntOrNull()
            if (totalDeclarado != null && totalDeclarado != lineas.sumOf { it.platos }) {
                advertencias += "Línea $lineaBase: total_cierre declarado $totalDeclarado, " +
                    "la suma real es ${lineas.sumOf { it.platos }} (se recalcula)"
            }
            if (errores.size == erroresAntes) {
                val uuid = valor(primera, "uuid_cierre").trim().takeIf { it.isNotEmpty() }
                cierres += CierreImportado(
                    uuid = uuid,
                    fechaHoraReal = fechaHoraReal,
                    fechaEfectiva = fechaEfectiva,
                    encargado = encargado,
                    estado = estado,
                    lineas = lineas,
                )
            }
        }
        return ResultadoConteo(cierres, errores, advertencias)
    }

    private fun parseFechaHora(texto: String): LocalDateTime? {
        val limpio = texto.trim().replace(' ', 'T')
        return runCatching { LocalDateTime.parse(limpio) }.getOrNull()
    }
}
