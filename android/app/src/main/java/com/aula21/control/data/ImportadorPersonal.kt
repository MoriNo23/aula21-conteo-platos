package com.aula21.control.data

import com.aula21.control.domain.ReglasCierre
import java.util.Locale

/** Una persona del archivo CSV, con su turno efectivo y sus días libres por día de semana (1 = lunes … 7 = domingo). */
data class PersonalImportado(
    val nombre: String,
    val rol: String,
    val estado: String,
    val alias: String,
    val turnos: Map<Int, String>,
    val libres: Set<Int>,
)

/** Resultado de leer el CSV de personal: filas válidas o errores por línea (sin mezclar). */
data class ResultadoPersonal(
    val filas: List<PersonalImportado>,
    val errores: List<String>,
)

/** Lo que la importación va a cambiar, calculado sin escribir nada. */
data class VistaPreviaPersonal(
    val altas: List<String>,
    val cambios: List<String>,
    val bajas: List<String>,
    val detalleTurnos: List<String>,
    val detalleLibres: List<String>,
    val sinCambios: Int,
)

/**
 * Lee el CSV de personal (una fila por persona). Si hay errores, devuelve
 * todos con su línea y ninguna fila: el archivo se corrige entero o no se aplica.
 */
object ImportadorPersonal {

    private val DIAS = listOf("lun", "mar", "mie", "jue", "vie", "sab", "dom")

    private val ENCABEZADO = listOf("nombre", "rol", "estado", "alias", "turno") +
        DIAS.map { "turno_$it" } + DIAS.map { "libre_$it" }

    private val SUFIJOS_DIA: Map<String, Int> = mapOf(
        "lun" to 1, "lunes" to 1,
        "mar" to 2, "martes" to 2,
        "mie" to 3, "miercoles" to 3,
        "jue" to 4, "jueves" to 4,
        "vie" to 5, "viernes" to 5,
        "sab" to 6, "sabado" to 6,
        "dom" to 7, "domingo" to 7,
    )

    private val VALORES_LIBRE = setOf("", "x", "1", "si")

    /** Exporta en el formato que lee [leer]: sin pseudo-personas ni turnos/libres en no activos. */
    fun exportar(
        personas: List<Persona>,
        libresPorDia: Map<Int, Set<Long>>,
        turnosPorDia: Map<Int, Map<Long, TurnoDelDia>>,
    ): String {
        val salida = StringBuilder()
        salida.append('\uFEFF')
        salida.append(Csv.linea(ENCABEZADO)).append('\n')
        val ordenadas = personas.filterNot { it.esPseudo }
            .sortedWith(compareBy<Persona> { it.nombre.lowercase(Locale.ROOT) }.thenBy { it.nombre })
        for (persona in ordenadas) {
            val activa = persona.estado == ReglasCierre.ESTADO_ACTIVO
            val turnos = (1..7).map { dia ->
                if (activa) turnosPorDia[dia]?.get(persona.id)?.tipo ?: "ninguno" else ""
            }
            val libres = (1..7).map { dia ->
                if (activa && persona.id in libresPorDia[dia].orEmpty()) "X" else ""
            }
            salida.append(
                Csv.linea(
                    listOf(persona.nombre, persona.rol, persona.estado, persona.alias, "") +
                        turnos + libres,
                ),
            ).append('\n')
        }
        return salida.toString()
    }

    fun leer(texto: String): ResultadoPersonal {
        val filasCsv = Csv.leer(texto).filas
        val errores = mutableListOf<String>()
        val headerFila = filasCsv.firstOrNull { fila -> fila.campos.any { it.isNotBlank() } }
            ?: return ResultadoPersonal(emptyList(), listOf("El archivo está vacío: falta el encabezado"))
        val encabezado = headerFila.campos.map { Csv.normalizarEncabezado(it) }
        val columna = HashMap<String, Int>()
        encabezado.forEachIndexed { indice, nombreColumna ->
            if (nombreColumna.isNotBlank() && columna.put(nombreColumna, indice) != null) {
                errores += "Encabezado: columna duplicada '$nombreColumna'"
            }
        }
        for (obligatoria in listOf("nombre", "rol", "estado")) {
            if (obligatoria !in columna) {
                errores += "Falta la columna obligatoria: $obligatoria"
            }
        }
        if (errores.isNotEmpty()) return ResultadoPersonal(emptyList(), errores)

        fun columnaDe(fila: FilaCsv, nombreColumna: String): String =
            columna[nombreColumna]?.let { indice -> fila.campos.getOrElse(indice) { "" } } ?: ""

        val vistas = mutableListOf<PersonalImportado>()
        val nombresVistos = HashSet<String>()
        for (fila in filasCsv.drop(filasCsv.indexOf(headerFila) + 1)) {
            if (fila.campos.all { it.isBlank() }) continue
            val linea = fila.numeroLinea
            if (fila.campos.size > encabezado.size) {
                errores += "Línea $linea: tiene más columnas que el encabezado"
                continue
            }
            val erroresAntes = errores.size
            val nombre = columnaDe(fila, "nombre").trim()
            if (nombre.isBlank()) {
                errores += "Línea $linea: falta el nombre"
                continue
            }
            val clave = nombre.lowercase(Locale.ROOT)
            if (!nombresVistos.add(clave)) {
                errores += "Línea $linea: nombre duplicado '$nombre'"
                continue
            }
            if (clave == ReglasCierre.NOMBRE_ADMINISTRACION) {
                errores += "Línea $linea: '$nombre' es interna y no se importa"
                continue
            }
            val rol = ReglasCierre.ROLES.firstOrNull { it.equals(columnaDe(fila, "rol").trim(), true) }
            if (rol == null) errores += "Línea $linea: rol inválido '${columnaDe(fila, "rol").trim()}'"
            val estado = ReglasCierre.ESTADOS.firstOrNull { it.equals(columnaDe(fila, "estado").trim(), true) }
            if (estado == null) errores += "Línea $linea: estado inválido '${columnaDe(fila, "estado").trim()}'"

            val turnoBase = columnaDe(fila, "turno").trim().lowercase(Locale.ROOT)
            if (turnoBase !in setOf("", "diurno", "nocturno")) {
                errores += "Línea $linea: turno inválido '$turnoBase'"
            }
            val turnos = mutableMapOf<Int, String>()
            for (dia in 1..7) {
                val override = valorDeDia(fila, columna, "turno", dia).trim().lowercase(Locale.ROOT)
                if (override !in setOf("", "diurno", "nocturno", "ninguno")) {
                    errores += "Línea $linea: turno inválido '$override'"
                }
                val efectivo = override.takeIf { it.isNotEmpty() } ?: turnoBase
                if (efectivo == "diurno" || efectivo == "nocturno") turnos[dia] = efectivo
            }
            val libres = mutableSetOf<Int>()
            for (dia in 1..7) {
                val valor = Csv.normalizarEncabezado(valorDeDia(fila, columna, "libre", dia))
                if (valor.isEmpty()) continue
                if (valor in VALORES_LIBRE) {
                    libres += dia
                } else {
                    errores += "Línea $linea: valor de día libre inválido '${valorDeDia(fila, columna, "libre", dia).trim()}'"
                }
            }
            if (estado != null && estado != ReglasCierre.ESTADO_ACTIVO && (turnos.isNotEmpty() || libres.isNotEmpty())) {
                errores += "Línea $linea: persona no activa ('$nombre') trae turno o días libres"
            }
            if (errores.size == erroresAntes && rol != null && estado != null) {
                vistas += PersonalImportado(
                    nombre = nombre,
                    rol = rol,
                    estado = estado,
                    alias = columnaDe(fila, "alias").trim(),
                    turnos = turnos,
                    libres = libres,
                )
            }
        }
        return if (errores.isEmpty()) {
            ResultadoPersonal(vistas, errores)
        } else {
            ResultadoPersonal(emptyList(), errores)
        }
    }

    private fun valorDeDia(fila: FilaCsv, columna: Map<String, Int>, prefijo: String, dia: Int): String {
        for ((sufijo, numero) in SUFIJOS_DIA) {
            if (numero != dia) continue
            val indice = columna["${prefijo}_$sufijo"] ?: continue
            return fila.campos.getOrElse(indice) { "" }
        }
        return ""
    }
}
