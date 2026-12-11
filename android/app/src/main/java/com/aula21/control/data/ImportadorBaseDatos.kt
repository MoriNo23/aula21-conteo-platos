package com.aula21.control.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File

class ImportacionBaseDatosException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

class ImportadorBaseDatos(context: Context) {

    private val appContext = context.applicationContext
    private val archivoBase = appContext.getDatabasePath("aula21.db")
    private val archivoTemporal = File(archivoBase.parentFile, "aula21.db.tmp")
    private val archivoViejo = File(archivoBase.parentFile, "aula21.db.old")
    private val archivoRespaldo = File(archivoBase.parentFile, "aula21.db.bak")
    private val archivoRespaldoTemporal = File(archivoBase.parentFile, "aula21.db.bak.tmp")

    fun validar(archivo: File) {
        if (!archivo.isFile) {
            throw ImportacionBaseDatosException("El archivo seleccionado no existe")
        }
        if (archivo.length() > MAX_SIZE_BYTES) {
            throw ImportacionBaseDatosException("El archivo supera el límite de 100 MB")
        }
        if (!tieneCabeceraSqlite(archivo)) {
            throw ImportacionBaseDatosException("El archivo no es una base de datos SQLite válida")
        }

        try {
            abrirEnSoloLectura(archivo).use { db ->
                if (!integridadEsCorrecta(db)) {
                    throw ImportacionBaseDatosException("La base de datos está dañada")
                }
                val tablas = tablas(db)
                val faltantes = TABLAS_REQUERIDAS.filterNot { it in tablas }
                if (faltantes.isNotEmpty()) {
                    throw ImportacionBaseDatosException(
                        "La base de datos no tiene las tablas requeridas: ${faltantes.joinToString()}",
                    )
                }

                val versionBase = versionEsquema(db)
                if (versionBase > VERSION_ACTUAL) {
                    throw ImportacionBaseDatosException(
                        "Esta base usa una versión más nueva. Actualiza la app para importarla",
                    )
                }
                if (versionBase !in VERSION_MINIMA..VERSION_ACTUAL) {
                    throw ImportacionBaseDatosException("La versión de la base de datos no es compatible")
                }
                if (versionBase in 2..9) {
                    val faltantesV2 = TABLAS_V2.filterNot { it in tablas }
                    if (faltantesV2.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos no tiene las tablas requeridas: ${faltantesV2.joinToString()}",
                        )
                    }
                }
                if (versionBase in 3..9) {
                    val faltantesV3 = TABLAS_V3.filterNot { it in tablas }
                    if (faltantesV3.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v3 no tiene las tablas requeridas: ${faltantesV3.joinToString()}",
                        )
                    }
                }
                if (versionBase == 4) {
                    val faltantesV4 = TABLAS_V4.filterNot { it in tablas }
                    if (faltantesV4.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v4 no tiene las tablas requeridas: ${faltantesV4.joinToString()}",
                        )
                    }
                }
                if (versionBase == 5) {
                    val faltantesV5 = TABLAS_V5.filterNot { it in tablas }
                    if (faltantesV5.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v5 no tiene las tablas requeridas: ${faltantesV5.joinToString()}",
                        )
                    }
                }
                if (versionBase == 6) {
                    val faltantesV6 = TABLAS_V6.filterNot { it in tablas }
                    if (faltantesV6.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v6 no tiene las tablas requeridas: ${faltantesV6.joinToString()}",
                        )
                    }
                }
                if (versionBase == 7) {
                    val faltantesV7 = TABLAS_V7.filterNot { it in tablas }
                    if (faltantesV7.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v7 no tiene las tablas requeridas: ${faltantesV7.joinToString()}",
                        )
                    }
                }
                if (versionBase == 8) {
                    val faltantesV8 = TABLAS_V8.filterNot { it in tablas }
                    if (faltantesV8.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v8 no tiene las tablas requeridas: ${faltantesV8.joinToString()}",
                        )
                    }
                }
                if (versionBase == 9) {
                    val faltantesV9 = TABLAS_V9.filterNot { it in tablas }
                    if (faltantesV9.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v9 no tiene las tablas requeridas: ${faltantesV9.joinToString()}",
                        )
                    }
                }
                if (versionBase >= 10) {
                    val requeridas = if (versionBase >= 14) TABLAS_ACTUAL + "turno" else TABLAS_ACTUAL
                    val faltantes = requeridas.filterNot { it in tablas }
                    if (faltantes.isNotEmpty()) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v$versionBase no tiene las tablas requeridas: ${faltantes.joinToString()}",
                        )
                    }
                    if ("es_pseudo" !in columnas(db, "persona")) {
                        throw ImportacionBaseDatosException(
                            "La base de datos v$versionBase no tiene la columna es_pseudo",
                        )
                    }
                }
                versionBase
            }
        } catch (e: ImportacionBaseDatosException) {
            throw e
        } catch (e: Exception) {
            throw ImportacionBaseDatosException("El archivo no es una base de datos SQLite válida", e)
        }
    }

    fun importar(archivo: File, repositorioActual: Repositorio): Repositorio {
        validar(archivo)

        var baseActualMovida = false
        var baseImportadaMovida = false
        var repositorioNuevo: Repositorio? = null
        try {
            hacerCheckpointYCerrar(repositorioActual)
            crearRespaldo(archivoBase, archivoRespaldo, archivoRespaldoTemporal)
            archivoTemporal.delete()
            archivo.copyTo(archivoTemporal, overwrite = true)

            archivoViejo.delete()
            if (archivoBase.exists()) {
                if (!archivoBase.renameTo(archivoViejo)) {
                    throw ImportacionBaseDatosException("No se pudo preparar el reemplazo de la base")
                }
                baseActualMovida = true
            }
            if (!archivoTemporal.renameTo(archivoBase)) {
                throw ImportacionBaseDatosException("No se pudo reemplazar la base de datos")
            }
            baseImportadaMovida = true
            borrarArchivosWal()

            repositorioNuevo = Repositorio(appContext)
            repositorioNuevo.readableDatabase
            repositorioNuevo.personas()
            repositorioNuevo.cierres()

            if (archivoViejo.exists() && !archivoViejo.delete()) {
                throw ImportacionBaseDatosException("No se pudo limpiar el respaldo temporal")
            }
            return repositorioNuevo
        } catch (e: Exception) {
            repositorioNuevo?.close()
            try {
                restaurarBase(baseActualMovida, baseImportadaMovida)
            } catch (restauracion: Exception) {
                throw ImportacionBaseDatosException(
                    "No se pudo restaurar la base anterior. Conserva aula21.db.old; ${restauracion.message}",
                    e,
                )
            }
            val detalle = e.message?.takeIf { it.isNotBlank() } ?: "error desconocido"
            if (e is ImportacionBaseDatosException) throw e
            throw ImportacionBaseDatosException("No se pudo importar la base de datos: $detalle", e)
        } finally {
            archivoTemporal.delete()
            archivoRespaldoTemporal.delete()
        }
    }

    private fun hacerCheckpointYCerrar(repositorio: Repositorio) {
        try {
            val db = repositorio.writableDatabase
            db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { c ->
                if (c.moveToFirst() && c.getInt(0) != 0) {
                    throw ImportacionBaseDatosException("No se pudo guardar los cambios pendientes")
                }
            }
        } finally {
            repositorio.close()
        }
    }

    private fun crearRespaldo(origen: File, destino: File, temporal: File) {
        if (!origen.exists()) {
            destino.delete()
            return
        }
        temporal.delete()
        origen.copyTo(temporal, overwrite = true)
        destino.delete()
        if (!temporal.renameTo(destino)) {
            throw ImportacionBaseDatosException("No se pudo crear el respaldo de la base actual")
        }
    }

    private fun restaurarBase(baseActualMovida: Boolean, baseImportadaMovida: Boolean) {
        if (baseImportadaMovida) {
            archivoBase.delete()
            borrarArchivosWal()
        }
        if (baseActualMovida && archivoViejo.exists()) {
            if (!archivoViejo.renameTo(archivoBase)) {
                throw ImportacionBaseDatosException("No se pudo restaurar aula21.db.old")
            }
        }
        borrarArchivosWal()
    }

    private fun borrarArchivosWal() {
        File(archivoBase.parentFile, "aula21.db-wal").delete()
        File(archivoBase.parentFile, "aula21.db-shm").delete()
    }

    private fun tieneCabeceraSqlite(archivo: File): Boolean {
        return archivo.inputStream().use { entrada ->
            val cabecera = ByteArray(CABECERA_SQLITE.size)
            if (entrada.read(cabecera) != cabecera.size) {
                false
            } else {
                cabecera.contentEquals(CABECERA_SQLITE)
            }
        }
    }

    private fun abrirEnSoloLectura(archivo: File): SQLiteDatabase {
        return SQLiteDatabase.openDatabase(
            archivo.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY,
        )
    }

    private fun integridadEsCorrecta(db: SQLiteDatabase): Boolean {
        return db.rawQuery("PRAGMA integrity_check", null).use { c ->
            c.moveToFirst() && c.getString(0) == "ok" && !c.moveToNext()
        }
    }

    private fun tablas(db: SQLiteDatabase): Set<String> {
        val resultado = mutableSetOf<String>()
        db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
            while (c.moveToNext()) resultado += c.getString(0)
        }
        return resultado
    }

    private fun columnas(db: SQLiteDatabase, tabla: String): Set<String> {
        val resultado = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($tabla)", null).use { c ->
            val indice = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) resultado += c.getString(indice)
        }
        return resultado
    }

    private fun versionEsquema(db: SQLiteDatabase): Int {
        return db.rawQuery("PRAGMA user_version", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    companion object {
        const val MAX_SIZE_BYTES = 100L * 1024L * 1024L
        private const val VERSION_MINIMA = 1
        private const val VERSION_ACTUAL = 15
        private val CABECERA_SQLITE = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        private val TABLAS_REQUERIDAS = setOf("persona", "cierre", "cierre_linea")
        private val TABLAS_V2 = setOf("cierre_auditoria", "operacion_sincronizacion")
        private val TABLAS_V3 = TABLAS_V2 + "cena_seleccion"
        private val TABLAS_V4 = TABLAS_V3 + "turno_dia"
        private val TABLAS_V5 = TABLAS_V4 + "turno_semana"
        private val TABLAS_V6 = TABLAS_V5
        private val TABLAS_V7 = TABLAS_V6
        private val TABLAS_V8 = TABLAS_V7
        private val TABLAS_V9 = TABLAS_V8
        private val TABLAS_ACTUAL = TABLAS_REQUERIDAS + setOf("cena_seleccion", "turno_dia", "turno_semana")
    }
}
