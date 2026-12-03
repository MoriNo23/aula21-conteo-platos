package com.aula21.control.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Arma el JSON de un cambio con la forma que espera el servidor:
 * `{"entidad":"cierre","uuid":"...","base_rev":null,"borrado":false,"datos":{...}}`.
 */
object Payloads {

    fun cierre(uuid: String, baseRev: Int?, borrado: Boolean, datos: JSONObject?): String {
        return cambio("cierre", uuid, baseRev, borrado, datos)
    }

    fun persona(uuid: String, baseRev: Int?, borrado: Boolean, datos: JSONObject?): String {
        return cambio("persona", uuid, baseRev, borrado, datos)
    }

    private fun cambio(entidad: String, uuid: String, baseRev: Int?, borrado: Boolean, datos: JSONObject?): String {
        val cambio = JSONObject()
        cambio.put("entidad", entidad)
        cambio.put("uuid", uuid)
        cambio.put("base_rev", baseRev ?: JSONObject.NULL)
        cambio.put("borrado", borrado)
        if (!borrado && datos != null) cambio.put("datos", datos)
        return cambio.toString()
    }

    fun datosCierre(cierre: Cierre, lineas: List<CierreLinea>, uuidPersona: (Long) -> String?): JSONObject {
        val datos = JSONObject()
        datos.put("fecha_hora_real", cierre.fechaHoraReal.toString())
        datos.put("fecha_efectiva", cierre.fechaEfectiva.toString())
        datos.put("total_platos", cierre.totalPlatos)
        datos.put("encargado", cierre.encargado)
        datos.put("estado", cierre.estado)
        val lista = JSONArray()
        for (linea in lineas) {
            val uuid = uuidPersona(linea.personaId) ?: continue
            val item = JSONObject()
            item.put("persona_uuid", uuid)
            item.put("persona_nombre", linea.nombre)
            item.put("platos", linea.platos)
            lista.put(item)
        }
        datos.put("lineas", lista)
        return datos
    }

    fun datosPersona(persona: Persona): JSONObject {
        val datos = JSONObject()
        datos.put("nombre", persona.nombre)
        datos.put("rol", persona.rol)
        datos.put("estado", persona.estado)
        datos.put("alias", persona.alias)
        datos.put("es_pseudo", if (persona.esPseudo) 1 else 0)
        return datos
    }
}
