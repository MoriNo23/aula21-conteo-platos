package com.aula21.control.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class Repositorio(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "aula21.db", null, 13) {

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
                alias TEXT NOT NULL DEFAULT '',
                es_pseudo INTEGER NOT NULL DEFAULT 0,
                uuid TEXT,
                rev INTEGER NOT NULL DEFAULT 0,
                actualizado_en TEXT NOT NULL DEFAULT '',
                borrado INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_persona_uuid ON persona(uuid)")
        crearTablaCierre(db)
        crearTablaCierreLinea(db)
        crearTablaAuditoria(db)
        crearTablaCenaSeleccion(db)
        crearTablaTurnoDia(db)
        sembrarPersonal(db)
        crearTablaTurnoSemana(db)
        sembrarDiasLibres(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE cierre ADD COLUMN encargado TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE cierre ADD COLUMN estado TEXT NOT NULL DEFAULT 'contado'")
            db.execSQL("ALTER TABLE cierre ADD COLUMN sincronizado INTEGER NOT NULL DEFAULT 1")
            crearTablaAuditoria(db)
        }
        if (oldVersion < 3) crearTablaCenaSeleccion(db)
        if (oldVersion < 4) crearTablaTurnoDia(db)
        if (oldVersion < 5) {
            crearTablaTurnoSemana(db)
            db.execSQL(
                """
                INSERT OR IGNORE INTO turno_semana (dia_semana, persona_id)
                SELECT CASE WHEN strftime('%w', fecha) = '0' THEN 7
                            ELSE CAST(strftime('%w', fecha) AS INTEGER) END, persona_id
                FROM turno_dia
                """.trimIndent(),
            )
        }
        if (oldVersion < 6) {
            db.delete(
                "cena_seleccion",
                "fecha >= ?",
                arrayOf(fechaEfectiva(LocalDateTime.now()).toString()),
            )
        }
        if (oldVersion < 7) {
            // v6 guardaba quién trabajaba; v7 guarda quién LIBRA. Invertimos el patrón.
            val anteriores = (1..7).associateWith { dia ->
                val ids = mutableSetOf<Long>()
                db.rawQuery(
                    "SELECT persona_id FROM turno_semana WHERE dia_semana = ?",
                    arrayOf(dia.toString()),
                ).use { c -> while (c.moveToNext()) ids += c.getLong(0) }
                ids
            }
            val activos = mutableListOf<Long>()
            db.rawQuery(
                "SELECT id FROM persona WHERE estado = ? AND nombre <> ?",
            arrayOf(ReglasCierre.ESTADO_ACTIVO, ReglasCierre.NOMBRE_ADMINISTRACION),
                null,
            ).use { c -> while (c.moveToNext()) activos += c.getLong(0) }
            db.delete("turno_semana", null, null)
            for (dia in 1..7) {
                for (id in activos) {
                    if (id !in anteriores[dia]!!) {
                        db.insertWithOnConflict(
                            "turno_semana",
                            null,
                            ContentValues().apply {
                                put("dia_semana", dia)
                                put("persona_id", id)
                            },
                            SQLiteDatabase.CONFLICT_IGNORE,
                        )
                    }
                }
            }
            sembrarDiasLibres(db)
        }
        if (oldVersion < 8) {
            db.delete(
                "cena_seleccion",
                "fecha >= ?",
                arrayOf(fechaEfectiva(LocalDateTime.now()).toString()),
            )
        }
        if (oldVersion < 9) {
            // El copy lista quién libra: se repone el patrón y se descartan selecciones viejas.
            db.delete("turno_semana", null, null)
            db.delete(
                "cena_seleccion",
                "fecha >= ?",
                arrayOf(fechaEfectiva(LocalDateTime.now()).toString()),
            )
            sembrarDiasLibres(db)
        }
        if (oldVersion < 10 && "es_pseudo" !in columnas(db, "persona")) {
            // Sin DROP COLUMN en minSdk 26: la columna vieja queda, pero nadie la usa.
            db.execSQL("ALTER TABLE persona ADD COLUMN es_pseudo INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "UPDATE persona SET es_pseudo = 1 WHERE nombre = ?",
                arrayOf(ReglasCierre.NOMBRE_ADMINISTRACION),
            )
        }
        if (oldVersion < 11) {
            // Resto de la sincronización con Firebase, retirada: la tabla quedó vacía.
            db.execSQL("DROP TABLE IF EXISTS operacion_sincronizacion")
        }
        if (oldVersion < 12) {
            // minSdk 26 no tiene DROP COLUMN: se reconstruye cierre y sus hijas sin la columna muerta.
            val conAuditoria = existeTabla(db, "cierre_auditoria")
            db.execSQL("CREATE TABLE cierre_copia AS SELECT * FROM cierre")
            db.execSQL("CREATE TABLE linea_copia AS SELECT * FROM cierre_linea")
            if (conAuditoria) db.execSQL("CREATE TABLE auditoria_copia AS SELECT * FROM cierre_auditoria")
            db.execSQL("DROP TABLE cierre_linea")
            db.execSQL("DROP TABLE IF EXISTS cierre_auditoria")
            db.execSQL("DROP TABLE cierre")
            crearTablaCierre(db)
            crearTablaCierreLinea(db)
            crearTablaAuditoria(db)
            db.execSQL(
                "INSERT INTO cierre (id, fecha_hora_real, fecha_efectiva, total_platos, encargado, estado) " +
                    "SELECT id, fecha_hora_real, fecha_efectiva, total_platos, encargado, estado FROM cierre_copia",
            )
            db.execSQL(
                "INSERT INTO cierre_linea (id, cierre_id, persona_id, persona_nombre, platos) " +
                    "SELECT id, cierre_id, persona_id, persona_nombre, platos FROM linea_copia",
            )
            if (conAuditoria) {
                db.execSQL(
                    "INSERT INTO cierre_auditoria (id, cierre_id, persona_id, valor_anterior, autor, momento) " +
                        "SELECT id, cierre_id, persona_id, valor_anterior, autor, momento FROM auditoria_copia",
                )
            }
            db.execSQL("DROP TABLE cierre_copia")
            db.execSQL("DROP TABLE linea_copia")
            db.execSQL("DROP TABLE IF EXISTS auditoria_copia")
        }
        if (oldVersion < 13) {
            // La migración v12 reconstruye cierre con crearTablaCierre, que ya trae estas columnas:
            // el ALTER solo se aplica cuando la tabla aún no las tiene.
            if ("uuid" !in columnas(db, "persona")) {
                db.execSQL("ALTER TABLE persona ADD COLUMN uuid TEXT")
                db.execSQL("ALTER TABLE persona ADD COLUMN rev INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE persona ADD COLUMN actualizado_en TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE persona ADD COLUMN borrado INTEGER NOT NULL DEFAULT 0")
            }
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_persona_uuid ON persona(uuid)")
            if ("uuid" !in columnas(db, "cierre")) {
                db.execSQL("ALTER TABLE cierre ADD COLUMN uuid TEXT")
                db.execSQL("ALTER TABLE cierre ADD COLUMN rev INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cierre ADD COLUMN actualizado_en TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE cierre ADD COLUMN borrado INTEGER NOT NULL DEFAULT 0")
            }
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_cierre_uuid ON cierre(uuid)")
            asignarUuids(db)
        }
    }

    private fun asignarUuids(db: SQLiteDatabase) {
        for (tabla in listOf("persona", "cierre")) {
            val ids = mutableListOf<Long>()
            db.rawQuery("SELECT id FROM $tabla WHERE uuid IS NULL OR uuid = ''", null).use { c ->
                while (c.moveToNext()) ids += c.getLong(0)
            }
            for (id in ids) {
                db.execSQL(
                    "UPDATE $tabla SET uuid = ? WHERE id = ?",
                    arrayOf(UUID.randomUUID().toString(), id.toString()),
                )
            }
        }
    }

    private fun existeTabla(db: SQLiteDatabase, tabla: String): Boolean {
        return db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(tabla),
        ).use { it.moveToFirst() }
    }

    private fun columnas(db: SQLiteDatabase, tabla: String): Set<String> {
        return db.rawQuery("PRAGMA table_info($tabla)", null).use { c ->
            buildSet {
                val indice = c.getColumnIndexOrThrow("name")
                while (c.moveToNext()) add(c.getString(indice))
            }
        }
    }

    private fun crearTablaTurnoSemana(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE turno_semana (
                dia_semana INTEGER NOT NULL CHECK (dia_semana BETWEEN 1 AND 7),
                persona_id INTEGER NOT NULL,
                PRIMARY KEY (dia_semana, persona_id),
                FOREIGN KEY (persona_id) REFERENCES persona(id)
            )
            """.trimIndent(),
        )
    }

    private fun sembrarDiasLibres(db: SQLiteDatabase) {
        val patron = mapOf(
            1 to listOf("Kelly", "Jeremías", "Sergio", "Jesús", "Ali", "Allan", "Margarito", "Yelimar"),
            2 to listOf("jexciel", "lyceth", "Yesmar", "Sergio", "Jesús", "Carlos", "Gressy", "René", "Yovanka"),
            3 to listOf("Sergio", "María", "lyceth", "Ender", "René", "Anthony", "Majo"),
            4 to listOf("Sergio"),
            5 to listOf("Sergio"),
            6 to listOf("Sergio"),
            7 to listOf("Sergio", "Ender"),
        )
        db.beginTransaction()
        try {
            for ((dia, nombres) in patron) {
                val existe = db.rawQuery(
                    "SELECT 1 FROM turno_semana WHERE dia_semana = ? LIMIT 1",
                    arrayOf(dia.toString()),
                ).use { it.moveToFirst() }
                if (existe) continue
                for (nombre in nombres) {
                    val id = db.rawQuery(
                        "SELECT id FROM persona WHERE nombre = ?",
                        arrayOf(nombre),
                    ).use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: continue
                    db.insertWithOnConflict(
                        "turno_semana",
                        null,
                        ContentValues().apply {
                            put("dia_semana", dia)
                            put("persona_id", id)
                        },
                        SQLiteDatabase.CONFLICT_IGNORE,
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun turnoSemana(): Map<Int, Set<Long>> {
        val resultado = mutableMapOf<Int, MutableSet<Long>>()
        readableDatabase.rawQuery(
            "SELECT dia_semana, persona_id FROM turno_semana ORDER BY dia_semana, persona_id",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                resultado.getOrPut(c.getInt(0)) { mutableSetOf() } += c.getLong(1)
            }
        }
        return resultado.mapValues { it.value.toSet() }
    }

    fun marcarTurnoSemana(
        diaSemana: Int,
        personaId: Long,
        trabaja: Boolean,
        corte: LocalDate = fechaEfectiva(LocalDateTime.now()),
    ) {
        val db = writableDatabase
        db.execSQL(
            """
            DELETE FROM cena_seleccion
            WHERE persona_id = ?
              AND fecha >= ?
              AND CASE WHEN strftime('%w', fecha) = '0' THEN 7
                       ELSE CAST(strftime('%w', fecha) AS INTEGER) END = ?
            """.trimIndent(),
            arrayOf(personaId.toString(), corte.toString(), diaSemana),
        )
        if (trabaja) {
            db.insertWithOnConflict(
                "turno_semana",
                null,
                ContentValues().apply {
                    put("dia_semana", diaSemana)
                    put("persona_id", personaId)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        } else {
            db.delete(
                "turno_semana",
                "dia_semana = ? AND persona_id = ?",
                arrayOf(diaSemana.toString(), personaId.toString()),
            )
        }
    }

    private fun crearTablaTurnoDia(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE turno_dia (
                fecha TEXT NOT NULL,
                persona_id INTEGER NOT NULL,
                PRIMARY KEY (fecha, persona_id),
                FOREIGN KEY (persona_id) REFERENCES persona(id)
            )
            """.trimIndent(),
        )
    }

    fun turnoDelDia(fecha: LocalDate): Set<Long> {
        val resultado = mutableSetOf<Long>()
        readableDatabase.rawQuery(
            "SELECT persona_id FROM turno_dia WHERE fecha = ?",
            arrayOf(fecha.toString()),
        ).use { c ->
            while (c.moveToNext()) resultado += c.getLong(0)
        }
        return resultado
    }

    fun marcarTurno(fecha: LocalDate, personaId: Long, trabaja: Boolean) {
        val db = writableDatabase
        if (trabaja) {
            db.insertWithOnConflict(
                "turno_dia",
                null,
                ContentValues().apply {
                    put("fecha", fecha.toString())
                    put("persona_id", personaId)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        } else {
            val argumentos = arrayOf(fecha.toString(), personaId.toString())
            db.delete("turno_dia", "fecha = ? AND persona_id = ?", argumentos)
            db.delete("cena_seleccion", "fecha = ? AND persona_id = ?", argumentos)
        }
    }

    private fun crearTablaCenaSeleccion(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE cena_seleccion (
                fecha TEXT NOT NULL,
                persona_id INTEGER NOT NULL,
                nombre TEXT NOT NULL,
                incluida INTEGER NOT NULL,
                registrado_en TEXT NOT NULL,
                PRIMARY KEY (fecha, persona_id),
                FOREIGN KEY (persona_id) REFERENCES persona(id)
            )
            """.trimIndent(),
        )
    }

    private fun crearTablaCierre(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE cierre (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                fecha_hora_real TEXT NOT NULL,
                fecha_efectiva TEXT NOT NULL,
                total_platos INTEGER NOT NULL,
                encargado TEXT NOT NULL DEFAULT '',
                estado TEXT NOT NULL DEFAULT 'contado',
                uuid TEXT,
                rev INTEGER NOT NULL DEFAULT 0,
                actualizado_en TEXT NOT NULL DEFAULT '',
                borrado INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_cierre_fecha ON cierre(fecha_efectiva)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_cierre_uuid ON cierre(uuid)")
    }

    private fun crearTablaCierreLinea(db: SQLiteDatabase) {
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
        db.execSQL("CREATE INDEX idx_linea_cierre ON cierre_linea(cierre_id)")
    }

    private fun crearTablaAuditoria(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE cierre_auditoria (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                cierre_id INTEGER NOT NULL,
                persona_id INTEGER NOT NULL,
                valor_anterior INTEGER NOT NULL,
                autor TEXT NOT NULL,
                momento TEXT NOT NULL,
                FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_auditoria_cierre ON cierre_auditoria(cierre_id)")
    }

    fun personas(): List<Persona> {
        val lista = mutableListOf<Persona>()
        readableDatabase.rawQuery(
            "SELECT id, nombre, rol, estado, alias, es_pseudo, uuid, rev, actualizado_en, borrado " +
                "FROM persona WHERE borrado = 0 ORDER BY rol, nombre COLLATE NOCASE",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                lista += Persona(
                    id = c.getLong(0),
                    nombre = c.getString(1),
                    rol = c.getString(2),
                    estado = c.getString(3),
                    alias = c.getString(4),
                    esPseudo = c.getInt(5) != 0,
                    uuid = c.getString(6) ?: "",
                    rev = c.getInt(7),
                    actualizadoEn = c.getString(8),
                    borrado = c.getInt(9) != 0,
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
            values.put("uuid", UUID.randomUUID().toString())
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
        cierreId: Long? = null,
        estado: String = ReglasCierre.ESTADO_CONTADO,
        encargado: String = ReglasCierre.ENCARGADO_TURNO,
    ): Long {
        val db = writableDatabase
        val validas = lineas.filter { it.platos > 0 }
        val total = validas.sumOf { it.platos }

        db.beginTransaction()
        try {
            val fechaEfectivaCierre = (fechaTurno ?: fechaEfectiva(real)).toString()
            val valores = ContentValues().apply {
                put("fecha_hora_real", real.toString())
                put("fecha_efectiva", fechaEfectivaCierre)
                put("total_platos", total)
                put("encargado", encargado)
                put("estado", estado)
            }
            val idCierre = if (cierreId == null) {
                valores.put("uuid", UUID.randomUUID().toString())
                db.insertOrThrow("cierre", null, valores)
            } else {
                registrarAuditoria(db, cierreId, real)
                val filas = db.update("cierre", valores, "id = ?", arrayOf(cierreId.toString()))
                check(filas > 0) { "El cierre $cierreId no existe" }
                db.delete("cierre_linea", "cierre_id = ?", arrayOf(cierreId.toString()))
                cierreId
            }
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

    private fun registrarAuditoria(db: SQLiteDatabase, cierreId: Long, momento: LocalDateTime) {
        val anteriores = mutableListOf<Pair<Long, Int>>()
        db.rawQuery(
            "SELECT persona_id, platos FROM cierre_linea WHERE cierre_id = ?",
            arrayOf(cierreId.toString()),
        ).use { c ->
            while (c.moveToNext()) anteriores += c.getLong(0) to c.getInt(1)
        }
        for ((personaId, platos) in anteriores) {
            db.insertOrThrow(
                "cierre_auditoria",
                null,
                ContentValues().apply {
                    put("cierre_id", cierreId)
                    put("persona_id", personaId)
                    put("valor_anterior", platos)
                    put("autor", ReglasCierre.ENCARGADO_MANUAL)
                    put("momento", momento.toString())
                },
            )
        }
    }

    fun auditoriaCierre(cierreId: Long): List<AuditoriaCierre> {
        val lista = mutableListOf<AuditoriaCierre>()
        readableDatabase.rawQuery(
            """
            SELECT id, cierre_id, persona_id, valor_anterior, autor, momento
            FROM cierre_auditoria WHERE cierre_id = ? ORDER BY id
            """.trimIndent(),
            arrayOf(cierreId.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                lista += AuditoriaCierre(
                    id = c.getLong(0),
                    cierreId = c.getLong(1),
                    personaId = c.getLong(2),
                    valorAnterior = c.getInt(3),
                    autor = c.getString(4),
                    momento = LocalDateTime.parse(c.getString(5)),
                )
            }
        }
        return lista
    }

    fun cenaSeleccion(fecha: LocalDate): List<CenaSeleccion> {
        sembrarCena(fecha)
        val libres = turnoSemana()[fecha.dayOfWeek.value].orEmpty()
        val lista = mutableListOf<CenaSeleccion>()
        readableDatabase.rawQuery(
            """
            SELECT cs.fecha, cs.persona_id, cs.nombre, cs.incluida, cs.registrado_en
            FROM cena_seleccion cs
            JOIN persona p ON p.id = cs.persona_id
            WHERE cs.fecha = ?
              AND p.es_pseudo = 0
            ORDER BY cs.nombre COLLATE NOCASE
            """.trimIndent(),
            arrayOf(fecha.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                lista += CenaSeleccion(
                    fecha = LocalDate.parse(c.getString(0)),
                    personaId = c.getLong(1),
                    nombre = c.getString(2),
                    incluida = c.getInt(3) != 0,
                    registradoEn = LocalDateTime.parse(c.getString(4)),
                    libre = c.getLong(1) in libres,
                )
            }
        }
        return lista
    }

    fun marcarCena(fecha: LocalDate, personaId: Long, incluida: Boolean) {
        val db = writableDatabase
        val nombre = db.rawQuery(
            "SELECT nombre FROM cena_seleccion WHERE fecha = ? AND persona_id = ?",
            arrayOf(fecha.toString(), personaId.toString()),
        ).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: db.rawQuery(
            "SELECT nombre FROM persona WHERE id = ?",
            arrayOf(personaId.toString()),
        ).use { c ->
            check(c.moveToFirst()) { "La persona $personaId no existe" }
            c.getString(0)
        }
        db.insertWithOnConflict(
            "cena_seleccion",
            null,
            ContentValues().apply {
                put("fecha", fecha.toString())
                put("persona_id", personaId)
                put("nombre", nombre)
                put("incluida", if (incluida) 1 else 0)
                put("registrado_en", LocalDateTime.now().toString())
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    private fun sembrarCena(fecha: LocalDate) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                """
                INSERT OR IGNORE INTO cena_seleccion (fecha, persona_id, nombre, incluida, registrado_en)
                SELECT ?, p.id, p.nombre,
                       CASE WHEN ts.persona_id IS NULL THEN 1 ELSE 0 END, ?
                FROM persona p
                LEFT JOIN turno_semana ts
                  ON ts.persona_id = p.id AND ts.dia_semana = ?
                WHERE p.estado = ? AND p.es_pseudo = 0
                """.trimIndent(),
                arrayOf(
                    fecha.toString(),
                    LocalDateTime.now().toString(),
                    fecha.dayOfWeek.value.toString(),
                    ReglasCierre.ESTADO_ACTIVO,
                ),
            )
            db.setTransactionSuccessful()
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
                   c.encargado, c.estado, c.uuid, c.rev, c.actualizado_en, c.borrado,
                   l.persona_id, l.persona_nombre, l.platos
            FROM cierre c
            LEFT JOIN cierre_linea l ON l.cierre_id = c.id
            WHERE c.borrado = 0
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
                    encargado = c.getString(4),
                    estado = c.getString(5),
                    uuid = c.getString(6) ?: "",
                    rev = c.getInt(7),
                    actualizadoEn = c.getString(8),
                    borrado = c.getInt(9) != 0,
                    personaId = if (c.isNull(10)) null else c.getLong(10),
                    personaNombre = if (c.isNull(11)) null else c.getString(11),
                    platos = if (c.isNull(12)) 0 else c.getInt(12),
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
                encargado = primera.encargado,
                estado = primera.estado,
                uuid = primera.uuid,
                rev = primera.rev,
                actualizadoEn = primera.actualizadoEn,
                borrado = primera.borrado,
            )
        }
    }

    private data class FilaCierre(
        val id: Long,
        val fechaHoraReal: LocalDateTime,
        val fechaEfectiva: LocalDate,
        val total: Int,
        val encargado: String,
        val estado: String,
        val uuid: String,
        val rev: Int,
        val actualizadoEn: String,
        val borrado: Boolean,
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
                        put("estado", ReglasCierre.ESTADO_ACTIVO)
                        put("alias", alias)
                        put("es_pseudo", if (nombre == ReglasCierre.NOMBRE_ADMINISTRACION) 1 else 0)
                        put("uuid", UUID.randomUUID().toString())
                    },
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
