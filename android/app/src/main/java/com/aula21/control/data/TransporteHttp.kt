package com.aula21.control.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class RespuestaHttp(val codigo: Int, val cuerpo: String)

interface TransporteHttp {
    fun post(ruta: String, cuerpo: String, cabeceras: Map<String, String>): RespuestaHttp
}

class HttpUrlConnectionTransporte(private val urlBase: String) : TransporteHttp {

    override fun post(ruta: String, cuerpo: String, cabeceras: Map<String, String>): RespuestaHttp {
        var conexion: HttpURLConnection? = null
        try {
            conexion = (URL(urlBase.trimEnd('/') + ruta).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                for ((clave, valor) in cabeceras) setRequestProperty(clave, valor)
            }
            conexion.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
            val codigo = conexion.responseCode
            val flujo = if (codigo >= 400) conexion.errorStream else conexion.inputStream
            val texto = flujo?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return RespuestaHttp(codigo, texto)
        } catch (e: IOException) {
            throw SyncException("no hay conexión con el servidor")
        } finally {
            conexion?.disconnect()
        }
    }
}
