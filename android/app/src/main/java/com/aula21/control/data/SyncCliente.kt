package com.aula21.control.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder

interface SyncApi {
    suspend fun pull(desde: Long): RespuestaPull
    suspend fun push(cambios: List<String>): RespuestaPush
}

/**
 * Cliente del servidor de sincronización: `POST /v1/pull` y `POST /v1/push`.
 * No trae librerías: solo `HttpURLConnection` y `org.json`.
 */
class SyncCliente(
    val urlBase: String,
    val clave: String,
    val dispositivo: String,
    val nombreDispositivo: String,
    val transporte: TransporteHttp = HttpUrlConnectionTransporte(urlBase),
) : SyncApi {

    override suspend fun pull(desde: Long): RespuestaPull {
        val cuerpo = JSONObject().put("desde", desde).toString()
        val respuesta = withContext(Dispatchers.IO) { transporte.post("/v1/pull", cuerpo, cabeceras()) }
        if (respuesta.codigo != 200) throw errorDe(respuesta)
        return leerPull(respuesta.cuerpo)
    }

    override suspend fun push(cambios: List<String>): RespuestaPush {
        // Los cambios viajan como los dio la cola, sin volver a armarlos.
        val cuerpo = "{\"cambios\":[" + cambios.joinToString(",") + "]}"
        val respuesta = withContext(Dispatchers.IO) { transporte.post("/v1/push", cuerpo, cabeceras()) }
        // 409 no es un error: los conflictos van en el body para que el usuario decida.
        if (respuesta.codigo == 200 || respuesta.codigo == 409) return leerPush(respuesta.cuerpo)
        throw errorDe(respuesta)
    }

    private fun cabeceras(): Map<String, String> = mapOf(
        "Authorization" to "Bearer $clave",
        "X-Dispositivo" to dispositivo,
        // Percent-encoding: es lo que el servidor decodifica con decodeURIComponent.
        "X-Dispositivo-Nombre" to URLEncoder.encode(nombreDispositivo, "UTF-8").replace("+", "%20"),
        "Content-Type" to "application/json; charset=utf-8",
    )

    private fun errorDe(respuesta: RespuestaHttp): SyncException {
        val mensaje = leerError(respuesta.cuerpo)
        return when (respuesta.codigo) {
            401 -> SyncException(mensaje ?: "clave invalida", respuesta.codigo)
            400 -> SyncException(mensaje ?: "el servidor rechazó el envío", respuesta.codigo)
            else -> SyncException(mensaje ?: "el servidor respondió ${respuesta.codigo}", respuesta.codigo)
        }
    }

    private fun leerError(cuerpo: String): String? {
        return try {
            JSONObject(cuerpo).optString("error").takeIf { it.isNotBlank() }
        } catch (e: JSONException) {
            null
        }
    }

    private fun leerPull(cuerpo: String): RespuestaPull {
        val json = leerJson(cuerpo)
        return RespuestaPull(
            ahora = json.optString("ahora"),
            cursor = json.optLong("cursor", 0),
            personas = leerPersonas(json.optJSONArray("personas")),
            cierres = leerCierres(json.optJSONArray("cierres")),
            lineas = leerLineas(json.optJSONArray("lineas")),
            propuestas = leerPropuestas(json.optJSONArray("propuestas")),
        )
    }

    private fun leerPush(cuerpo: String): RespuestaPush {
        val json = leerJson(cuerpo)
        val aceptados = mutableListOf<Aceptado>()
        val arrayAceptados = json.optJSONArray("aceptados")
        if (arrayAceptados != null) {
            for (i in 0 until arrayAceptados.length()) {
                val o = arrayAceptados.getJSONObject(i)
                aceptados += Aceptado(o.optString("entidad"), o.optString("uuid"), o.optInt("rev", 0))
            }
        }
        val conflictos = mutableListOf<Conflicto>()
        val arrayConflictos = json.optJSONArray("conflictos")
        if (arrayConflictos != null) {
            for (i in 0 until arrayConflictos.length()) {
                val o = arrayConflictos.getJSONObject(i)
                conflictos += Conflicto(
                    entidad = o.optString("entidad"),
                    uuid = o.optString("uuid"),
                    rev = o.optInt("rev", 0),
                    servidor = o.optJSONObject("servidor")?.toString() ?: "{}",
                    tuyo = o.optJSONObject("tuyo")?.toString() ?: "{}",
                )
            }
        }
        val rechazos = mutableListOf<Rechazo>()
        val arrayRechazos = json.optJSONArray("rechazos")
        if (arrayRechazos != null) {
            for (i in 0 until arrayRechazos.length()) {
                val o = arrayRechazos.getJSONObject(i)
                rechazos += Rechazo(o.optString("uuid"), o.optString("motivo"))
            }
        }
        val propuestas = mutableListOf<PropuestaCreada>()
        val arrayPropuestas = json.optJSONArray("propuestas")
        if (arrayPropuestas != null) {
            for (i in 0 until arrayPropuestas.length()) {
                val o = arrayPropuestas.getJSONObject(i)
                propuestas += PropuestaCreada(
                    id = o.optLong("id", 0),
                    entidad = o.optString("entidad"),
                    uuid = o.optString("uuid"),
                    estado = o.optString("estado"),
                )
            }
        }
        return RespuestaPush(
            ahora = json.optString("ahora"),
            aceptados = aceptados,
            conflictos = conflictos,
            rechazos = rechazos,
            propuestas = propuestas,
        )
    }

    private fun leerJson(cuerpo: String): JSONObject {
        return try {
            JSONObject(cuerpo)
        } catch (e: JSONException) {
            throw SyncException("respuesta ilegible del servidor")
        }
    }

    private fun leerPersonas(array: JSONArray?): List<FilaPersonaRemota> {
        if (array == null) return emptyList()
        val lista = mutableListOf<FilaPersonaRemota>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            lista += FilaPersonaRemota(
                uuid = o.optString("uuid"),
                nombre = o.optString("nombre"),
                rol = o.optString("rol"),
                estado = o.optString("estado"),
                alias = o.optString("alias"),
                esPseudo = o.optInt("es_pseudo", 0) != 0,
                rev = o.optInt("rev", 0),
                seq = o.optLong("seq", 0),
                actualizadoEn = o.optString("actualizado_en"),
                actualizadoPor = o.optString("actualizado_por"),
                borrado = o.optInt("borrado", 0) != 0,
            )
        }
        return lista
    }

    private fun leerCierres(array: JSONArray?): List<FilaCierreRemota> {
        if (array == null) return emptyList()
        val lista = mutableListOf<FilaCierreRemota>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            lista += FilaCierreRemota(
                uuid = o.optString("uuid"),
                fechaHoraReal = o.optString("fecha_hora_real"),
                fechaEfectiva = o.optString("fecha_efectiva"),
                totalPlatos = o.optInt("total_platos", 0),
                encargado = o.optString("encargado"),
                estado = o.optString("estado"),
                rev = o.optInt("rev", 0),
                seq = o.optLong("seq", 0),
                actualizadoEn = o.optString("actualizado_en"),
                actualizadoPor = o.optString("actualizado_por"),
                borrado = o.optInt("borrado", 0) != 0,
            )
        }
        return lista
    }

    private fun leerLineas(array: JSONArray?): List<FilaLineaRemota> {
        if (array == null) return emptyList()
        val lista = mutableListOf<FilaLineaRemota>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            lista += FilaLineaRemota(
                cierreUuid = o.optString("cierre_uuid"),
                personaUuid = o.optString("persona_uuid"),
                personaNombre = o.optString("persona_nombre"),
                platos = o.optInt("platos", 0),
                actualizadoEn = o.optString("actualizado_en"),
            )
        }
        return lista
    }

    private fun leerPropuestas(array: JSONArray?): List<FilaPropuestaRemota> {
        if (array == null) return emptyList()
        val lista = mutableListOf<FilaPropuestaRemota>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            lista += FilaPropuestaRemota(
                id = o.optLong("id", 0),
                entidad = o.optString("entidad"),
                entidadUuid = o.optString("entidad_uuid"),
                payload = o.optString("payload"),
                baseRev = o.optInt("base_rev", 0),
                estado = o.optString("estado"),
                creadoEn = o.optString("creado_en"),
            )
        }
        return lista
    }
}
