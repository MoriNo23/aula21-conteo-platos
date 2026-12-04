package com.aula21.control.data

import org.json.JSONObject

data class DiferenciaCampo(val etiqueta: String, val antes: String, val despues: String)

data class DiferenciaLinea(val nombre: String, val antes: Int?, val despues: Int?)

data class DiffConflicto(val campos: List<DiferenciaCampo>, val lineas: List<DiferenciaLinea>)

/** Qué decide el usuario con el conflicto. */
enum class DecisionConflicto { TOMAR_SERVIDOR, MANTENER_MIO }

/**
 * El diff entre lo que tiene el servidor y lo que tenemos nosotros.
 * Las etiquetas son las mismas que las del panel del servidor.
 */
object Diffs {

    fun calcular(
        servidor: FilaCierreRemota?,
        lineasServidor: List<FilaLineaRemota>,
        tuyo: JSONObject,
    ): DiffConflicto {
        if (servidor == null) return DiffConflicto(emptyList(), emptyList())
        val campos = listOf(
            Triple("Platos", servidor.totalPlatos.toString(), tuyo.opt("total_platos")?.toString() ?: "—"),
            Triple("Fecha", servidor.fechaEfectiva, tuyo.optString("fecha_efectiva", "—")),
            Triple("Encargado", servidor.encargado, tuyo.optString("encargado", "—")),
            Triple("Estado", servidor.estado, tuyo.optString("estado", "—")),
        ).filter { it.second != it.third }.map { DiferenciaCampo(it.first, it.second, it.third) }
        return DiffConflicto(campos, lineas(lineasServidor, tuyo))
    }

    /** El diff de una persona: nombre, rol, estado y alias. */
    fun calcularPersona(servidor: FilaPersonaRemota?, tuyo: JSONObject): DiffConflicto {
        if (servidor == null) return DiffConflicto(emptyList(), emptyList())
        val campos = listOf(
            Triple("Nombre", servidor.nombre, tuyo.optString("nombre", "—")),
            Triple("Rol", servidor.rol, tuyo.optString("rol", "—")),
            Triple("Estado", servidor.estado, tuyo.optString("estado", "—")),
            Triple("Alias", servidor.alias, tuyo.optString("alias", "—")),
        ).filter { it.second != it.third }.map { DiferenciaCampo(it.first, it.second, it.third) }
        return DiffConflicto(campos, emptyList())
    }

    /** Las líneas se emparejan por `persona_uuid`; si el payload no trae líneas, se usan las del servidor. */
    private fun lineas(lineasServidor: List<FilaLineaRemota>, tuyo: JSONObject): List<DiferenciaLinea> {
        val tuyas = mutableListOf<Pair<String, Pair<String, Int>>>()
        val array = tuyo.optJSONArray("lineas")
        if (array != null) {
            for (indice in 0 until array.length()) {
                val linea = array.optJSONObject(indice) ?: continue
                val uuid = linea.optString("persona_uuid")
                if (uuid.isBlank()) continue
                tuyas += uuid to (linea.optString("persona_nombre") to linea.optInt("platos"))
            }
        }
        val porUuid = tuyas.toMap()
        val resultado = mutableListOf<DiferenciaLinea>()
        for (linea in lineasServidor) {
            val mio = porUuid[linea.personaUuid]?.second
            if (mio != linea.platos) {
                resultado += DiferenciaLinea(linea.personaNombre, linea.platos, mio)
            }
        }
        for ((uuid, par) in tuyas) {
            if (lineasServidor.none { it.personaUuid == uuid }) {
                resultado += DiferenciaLinea(par.first, null, par.second)
            }
        }
        return resultado
    }
}
