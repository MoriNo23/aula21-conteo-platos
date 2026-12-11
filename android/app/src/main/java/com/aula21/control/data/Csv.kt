package com.aula21.control.data

import java.text.Normalizer
import java.util.Locale

/** Una fila leída del CSV, con su línea de inicio (1 = encabezado). */
data class FilaCsv(val numeroLinea: Int, val campos: List<String>)

/** Resultado de leer un CSV completo. */
data class ResultadoCsv(val separador: Char, val filas: List<FilaCsv>)

/**
 * Lector/escritor CSV mínimo, sin dependencias: detecta el separador por el
 * encabezado, soporta campos entrecomillados y quita el BOM inicial.
 * No valida contenido; eso es de cada importador.
 */
object Csv {

    private val CANDIDATOS = listOf(';', ',', '\t')

    fun leer(texto: String): ResultadoCsv {
        val limpio = texto.removePrefix("\uFEFF")
        if (limpio.isBlank()) return ResultadoCsv(';', emptyList())
        val separador = detectarSeparador(limpio)

        val filas = mutableListOf<FilaCsv>()
        val campos = mutableListOf<String>()
        val campo = StringBuilder()
        var enComillas = false
        var linea = 1
        var lineaInicio = 1
        var hayRegistro = false

        fun cerrarCampo() {
            campos += campo.toString()
            campo.clear()
        }

        fun cerrarRegistro() {
            cerrarCampo()
            filas += FilaCsv(lineaInicio, campos.toList())
            campos.clear()
            hayRegistro = false
        }

        var i = 0
        while (i < limpio.length) {
            val c = limpio[i]
            hayRegistro = true
            when {
                enComillas -> {
                    if (c == '"') {
                        if (i + 1 < limpio.length && limpio[i + 1] == '"') {
                            campo.append('"')
                            i++
                        } else {
                            enComillas = false
                        }
                    } else {
                        if (c == '\n') linea++
                        campo.append(c)
                    }
                }
                c == '"' && campo.isEmpty() -> enComillas = true
                c == separador -> cerrarCampo()
                c == '\r' -> {
                    cerrarRegistro()
                    if (i + 1 < limpio.length && limpio[i + 1] == '\n') i++
                    linea++
                    lineaInicio = linea
                }
                c == '\n' -> {
                    cerrarRegistro()
                    linea++
                    lineaInicio = linea
                }
                else -> campo.append(c)
            }
            i++
        }
        if (hayRegistro || campos.isNotEmpty() || campo.isNotEmpty()) {
            if (campos.isNotEmpty() || campo.isNotEmpty()) cerrarRegistro()
        }
        return ResultadoCsv(separador, filas)
    }

    /** `María ` → `maria`; `Libre Mar` → `libre_mar`. */
    fun normalizarEncabezado(valor: String): String {
        val sinTildes = Normalizer.normalize(valor.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return sinTildes.replace(Regex("\\s+"), "_").replace(Regex("[^a-z0-9_]"), "_")
            .trim('_')
    }

    /** Serializa una fila, entrecomillando solo cuando hace falta. */
    fun linea(campos: List<String>, separador: Char = ';'): String =
        campos.joinToString(separador.toString()) { campo ->
            if (campo.any { it == separador || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + campo.replace("\"", "\"\"") + "\""
            } else {
                campo
            }
        }

    private fun detectarSeparador(texto: String): Char {
        val primera = texto.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return CANDIDATOS.maxByOrNull { candidato -> primera.count { it == candidato } } ?: ';'
    }
}
