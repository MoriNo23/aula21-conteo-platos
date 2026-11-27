package com.aula21.control.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.aula21.control.domain.fechaEfectiva
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

class Repositorio(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "aula21.db", null, 1) {

    private val appContext = context.applicationContext

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE persona (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                nombre TEXT NOT NULL COLLATE NOCASE UNIQUE,
                rol TEXT NOT NULL,
                estado TEXT NOT NULL,
                alias TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE cierre (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha_hora_real TEXT NOT NULL,
                fecha_efectiva TEXT NOT NULL,
                total_platos INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE cierre_linea (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                cierre_id INTEGER NOT NULL,
                persona_id INTEGER NOT NULL,
                persona_nombre TEXT NOT NULL,
                platos INTEGER NOT NULL,
                FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_cierre_fecha ON cierre(fecha_efectiva)")
        db.execSQL("CREATE INDEX idx_linea_cierre ON cierre_linea(cierre_id)")
        sembrarPersonal(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versión 1: sin migraciones. Al cambiar el esquema, subir version y migrar aquí.
    }

    fun personas(): List<Persona> {
        val lista = mutableListOf<Persona>()
        readableDatabase.rawQuery(
            "SELECT id, nombre, rol, estado, alias FROM persona ORDER BY rol, nombre COLLATE NOCASE",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                lista += Persona(
                    id = c.getLong(0),
                    nombre = c.getString(1),
                    rol = c.getString(2),
                    estado = c.getString(3),
                    alias = c.getString(4),
                )
            }
        }
        return lista
    }

    fun guardarPersona(persona: Persona): Long {
        val values = ContentValues().apply {
            put("nombre", persona.nombre.trim())
            put("rol", persona.rol)
            put("estado", persona.estado)
            put("alias", persona.alias.trim())
        }
        return if (persona.id == 0L) {
            writableDatabase.insertOrThrow("persona", null, values)
        } else {
            writableDatabase.update("persona", values, "id = ?", arrayOf(persona.id.toString()))
            persona.id
        }
    }

    fun guardarCierre(
        real: LocalDateTime,
        lineas: List<CierreLinea>,
        fechaTurno: LocalDate? = null,
    ): Long {
        val db = writableDatabase
        val validas = lineas.filter { it.platos > 0 }
        val total = validas.sumOf { it.platos }

        db.beginTransaction()
        try {
            val idCierre = db.insertOrThrow(
                "cierre",
                null,
                ContentValues().apply {
                    put("fecha_hora_real", real.toString())
                    put("fecha_efectiva", (fechaTurno ?: fechaEfectiva(real)).toString())
                    put("total_platos", total)
                },
            )
            for (linea in validas) {
                db.insertOrThrow(
                    "cierre_linea",
                    null,
                    ContentValues().apply {
                        put("cierre_id", idCierre)
                        put("persona_id", linea.personaId)
                        put("persona_nombre", linea.nombre)
                        put("platos", linea.platos)
                    },
                )
            }
            db.setTransactionSuccessful()
            return idCierre
        } finally {
            db.endTransaction()
        }
    }

    fun reiniciarCierres() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // ON DELETE CASCADE ya elimina las líneas de cada cierre.
            db.execSQL("DELETE FROM cierre")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun archivoBaseDatos(): File = appContext.getDatabasePath("aula21.db")

    fun cierres(): List<Cierre> {
        val filas = mutableListOf<FilaCierre>()
        readableDatabase.rawQuery(
            """
            SELECT c.id, c.fecha_hora_real, c.fecha_efectiva, c.total_platos,
                   l.persona_id, l.persona_nombre, l.platos
            FROM cierre c
            LEFT JOIN cierre_linea l ON l.cierre_id = c.id
            ORDER BY c.fecha_efectiva DESC, c.id DESC, l.id ASC
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                filas += FilaCierre(
                    id = c.getLong(0),
                    fechaHoraReal = LocalDateTime.parse(c.getString(1)),
                    fechaEfectiva = LocalDate.parse(c.getString(2)),
                    total = c.getInt(3),
                    personaId = if (c.isNull(4)) null else c.getLong(4),
                    personaNombre = if (c.isNull(5)) null else c.getString(5),
                    platos = if (c.isNull(6)) 0 else c.getInt(6),
                )
            }
        }

        return filas.groupBy { it.id }.map { (id, grupo) ->
            val primera = grupo.first()
            Cierre(
                id = id,
                fechaHoraReal = primera.fechaHoraReal,
                fechaEfectiva = primera.fechaEfectiva,
                totalPlatos = primera.total,
                lineas = grupo.mapNotNull { fila ->
                    if (fila.personaId == null || fila.personaNombre == null) {
                        null
                    } else {
                        CierreLinea(fila.personaId, fila.personaNombre, fila.platos)
                    }
                },
            )
        }
    }

    private data class FilaCierre(
        val id: Long,
        val fechaHoraReal: LocalDateTime,
        val fechaEfectiva: LocalDate,
        val total: Int,
        val personaId: Long?,
        val personaNombre: String?,
        val platos: Int,
    )

    private fun sembrarPersonal(db: SQLiteDatabase) {
        val personal = listOf(
            Triple("María", "Mesero", ""),
            Triple("lyceth", "Mesero", "Liseth"),
            Triple("Sergio", "Mesero", ""),
            Triple("administración", "Mesero", ""),
            Triple("Kelly", "Mesero", "Kely"),
            Triple("Jeremías", "Mesero", ""),
            Triple("jexciel", "Mesero", "Jegciel"),
            Triple("Yesmar", "Mesero", ""),
            Triple("Jesús", "Barra", ""),
            Triple("Ender", "Barra", ""),
            Triple("Ali", "Cocina", ""),
            Triple("Allan", "Cocina", ""),
            Triple("Carlos", "Cocina", ""),
            Triple("René", "Cocina", ""),
            Triple("Anthony", "Cocina", ""),
            Triple("Gressy", "Caja", ""),
            Triple("Majo", "Caja", ""),
            Triple("Margarito", "Seguridad", ""),
            Triple("Yelimar", "Mantenimiento", ""),
            Triple("Yovanka", "Mantenimiento", ""),
        )

        db.beginTransaction()
        try {
            for ((nombre, rol, alias) in personal) {
                db.insertOrThrow(
                    "persona",
                    null,
                    ContentValues().apply {
                        put("nombre", nombre)
                        put("rol", rol)
                        put("estado", "Activo")
                        put("alias", alias)
                    },
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
