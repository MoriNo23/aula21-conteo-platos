package com.aula21.control.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.aula21.control.domain.ReglasCierre
import com.aula21.control.domain.fechaEfectiva
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** Tipo efectivo de turno de una persona en un día; `manual` marca un override del usuario. */
data class TurnoDelDia(val personaId: Long, val tipo: String, val manual: Boolean)

class Repositorio(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "aula21.db", null, 15) {

    private val appContext = context.applicationContext

    private val SELECCION_CAMBIO =
        "SELECT id, entidad, entidad_uuid, operacion, payload, estado, propuesta_id, intentos, creado_en FROM cola_sync"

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
        crearTablaColaSync(db)
        crearTablaCenaSeleccion(db)
        crearTablaTurnoDia(db)
        sembrarPersonal(db)
        crearTablaTurnoSemana(db)
        sembrarDiasLibres(db)
        crearTablaTurno(db)
        sembrarTurnos(db)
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
            crearTablaColaSync(db)
            asignarUuids(db)
            encolarCargaInicial(db)
        }
        if (oldVersion < 14) {
            // El mensaje vigente cambia quién descansa y agrega el tipo de turno por día.
            // Bases viejas sintéticas pueden no traer estas tablas: las creamos antes de sembrar.
            if (!existeTabla(db, "turno_semana")) crearTablaTurnoSemana(db)
            if (!existeTabla(db, "cena_seleccion")) crearTablaCenaSeleccion(db)
            db.delete("turno_semana", null, null)
            db.delete(
                "cena_seleccion",
                "fecha >= ?",
                arrayOf(fechaEfectiva(LocalDateTime.now()).toString()),
            )
            crearTablaTurno(db)
            sembrarDiasLibres(db)
            sembrarTurnos(db)
        }
        if (oldVersion < 15) {
            // Allan y lyceth renunciaron: quedan Inactivo, sin turnos ni libres,
            // y el cambio se encola para que la sincronización no los reactive.
            val afectados = mutableListOf<Persona>()
            db.rawQuery(
                "SELECT id, nombre, rol, estado, alias, es_pseudo, uuid, rev, actualizado_en, borrado FROM persona " +
                    "WHERE (nombre = ? COLLATE NOCASE OR nombre = ? COLLATE NOCASE) AND es_pseudo = 0 AND borrado = 0",
                arrayOf("Allan", "lyceth"),
            ).use { c ->
                while (c.moveToNext()) {
                    afectados += Persona(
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
            val desde = fechaEfectiva(LocalDateTime.now()).toString()
            for (persona in afectados) {
                if (persona.estado != ReglasCierre.ESTADO_INACTIVO) {
                    db.execSQL(
                        "UPDATE persona SET estado = ? WHERE id = ?",
                        arrayOf(ReglasCierre.ESTADO_INACTIVO, persona.id.toString()),
                    )
                    if (persona.uuid.isNotBlank()) {
                        val inactiva = persona.copy(estado = ReglasCierre.ESTADO_INACTIVO)
                        encolarEn(
                            db, "persona", persona.uuid, "guardar",
                            Payloads.persona(
                                persona.uuid, persona.rev.takeIf { it > 0 }, false,
                                Payloads.datosPersona(inactiva),
                            ),
                            persona.rev.takeIf { it > 0 },
                        )
                    }
                }
                db.delete("turno", "persona_id = ?", arrayOf(persona.id.toString()))
                db.delete("turno_semana", "persona_id = ?", arrayOf(persona.id.toString()))
                db.delete(
                    "cena_seleccion",
                    "persona_id = ? AND fecha >= ?",
                    arrayOf(persona.id.toString(), desde),
                )
            }
        }
    }

    /**
     * El dueño sube su base una sola vez: cada persona y cada cierre de la base v12
     * quedan en la cola con su uuid y sin `base_rev` (para el servidor son filas nuevas).
     */
    private fun encolarCargaInicial(db: SQLiteDatabase) {
        db.rawQuery("SELECT id, uuid, nombre, rol, estado, alias, es_pseudo FROM persona", null).use { c ->
            while (c.moveToNext()) {
                val uuid = c.getString(1) ?: ""
                val persona = Persona(
                    id = c.getLong(0),
                    nombre = c.getString(2),
                    rol = c.getString(3),
                    estado = c.getString(4),
                    alias = c.getString(5),
                    esPseudo = c.getInt(6) != 0,
                    uuid = uuid,
                )
                encolarEn(
                    db, "persona", uuid, "carga_inicial",
                    Payloads.persona(uuid, null, false, Payloads.datosPersona(persona)), null,
                )
            }
        }
        db.rawQuery(
            "SELECT id, uuid, fecha_hora_real, fecha_efectiva, total_platos, encargado, estado FROM cierre WHERE borrado = 0",
            null,
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val uuid = c.getString(1) ?: ""
                val lineas = leerLineas(db, id)
                val cierre = Cierre(
                    id = id,
                    fechaHoraReal = LocalDateTime.parse(c.getString(2)),
                    fechaEfectiva = LocalDate.parse(c.getString(3)),
                    totalPlatos = c.getInt(4),
                    lineas = lineas,
                    encargado = c.getString(5),
                    estado = c.getString(6),
                    uuid = uuid,
                )
                encolarEn(
                    db, "cierre", uuid, "carga_inicial",
                    Payloads.cierre(
                        uuid, null, false,
                        Payloads.datosCierre(cierre, lineas) { personaId -> uuidDePersona(db, personaId) },
                    ), null,
                )
            }
        }
    }

    private fun leerLineas(db: SQLiteDatabase, cierreId: Long): List<CierreLinea> {
        val lineas = mutableListOf<CierreLinea>()
        db.rawQuery(
            "SELECT persona_id, persona_nombre, platos FROM cierre_linea WHERE cierre_id = ? ORDER BY id",
            arrayOf(cierreId.toString()),
        ).use { c -> while (c.moveToNext()) lineas += CierreLinea(c.getLong(0), c.getString(1), c.getInt(2)) }
        return lineas
    }

    private fun crearTablaColaSync(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cola_sync (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entidad TEXT NOT NULL,
                entidad_uuid TEXT NOT NULL,
                operacion TEXT NOT NULL,
                payload TEXT NOT NULL,
                base_rev INTEGER,
                estado TEXT NOT NULL DEFAULT 'pendiente',
                propuesta_id INTEGER,
                intentos INTEGER NOT NULL DEFAULT 0,
                creado_en TEXT NOT NULL
            )
            """.trimIndent(),
        )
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
            1 to listOf("Jeremías", "Sergio", "Jesús", "Ali", "Margarito", "Yelimar"),
            2 to listOf("jexciel", "Yesmar", "Jesús", "Carlos", "Majo", "René", "Yovanka"),
            3 to listOf("María", "Kelly", "Ender", "René", "Anthony", "Gressy"),
            4 to emptyList(),
            5 to emptyList(),
            6 to emptyList(),
            7 to listOf("Ender"),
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

    private fun crearTablaTurno(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS turno (
                dia_semana INTEGER NOT NULL,
                persona_id INTEGER NOT NULL,
                tipo TEXT NOT NULL CHECK (tipo IN ('diurno', 'nocturno')),
                manual INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (dia_semana, persona_id)
            )
            """.trimIndent(),
        )
    }

    private fun sembrarTurnos(db: SQLiteDatabase) {
        val diurnos = mapOf(
            1 to listOf("jexciel", "Gressy", "Ali", "René", "Yovanka"),
            2 to listOf("Sergio", "Gressy", "Ali", "René"),
            3 to listOf("Sergio", "Gressy", "Ali", "René", "Yovanka"),
            4 to listOf("Sergio", "Gressy", "Ali", "René", "Yovanka"),
            5 to listOf("Sergio", "Gressy", "Ali", "René", "Yovanka"),
            6 to listOf("Sergio", "Gressy", "Ali", "René", "Yovanka"),
            7 to listOf("Sergio", "Gressy", "Ali", "René", "Yovanka"),
        )
        val nocturnos = (1..7).associateWith { listOf("Yelimar", "Anthony", "Carlos") }
        db.beginTransaction()
        try {
            for ((dia, nombres) in diurnos) insertarTurnos(db, dia, "diurno", nombres)
            for ((dia, nombres) in nocturnos) insertarTurnos(db, dia, "nocturno", nombres)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertarTurnos(db: SQLiteDatabase, dia: Int, tipo: String, nombres: List<String>) {
        for (nombre in nombres) {
            val id = db.rawQuery(
                "SELECT id FROM persona WHERE nombre = ?",
                arrayOf(nombre),
            ).use { c -> if (c.moveToFirst()) c.getLong(0) else null } ?: continue
            db.insertWithOnConflict(
                "turno",
                null,
                ContentValues().apply {
                    put("dia_semana", dia)
                    put("persona_id", id)
                    put("tipo", tipo)
                    put("manual", 0)
                },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
    }

    private fun idDePersona(nombre: String): Long? =
        readableDatabase.rawQuery(
            "SELECT id FROM persona WHERE nombre = ?",
            arrayOf(nombre),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    /** Turnos del día ya resueltos: Gressy suple el nocturno si Majo o Alexandra está libre. */
    fun turnosDelDia(dia: Int): Map<Long, TurnoDelDia> {
        val resultado = mutableMapOf<Long, TurnoDelDia>()
        readableDatabase.rawQuery(
            "SELECT persona_id, tipo, manual FROM turno WHERE dia_semana = ?",
            arrayOf(dia.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                resultado[id] = TurnoDelDia(id, c.getString(1), c.getInt(2) != 0)
            }
        }
        val libres = turnoSemana()[dia].orEmpty()
        fun libre(nombre: String): Boolean = idDePersona(nombre) in libres
        val gressy = idDePersona("Gressy")
        if (gressy != null && (libre("majo") || libre(ReglasCierre.NOMBRE_ADMINISTRACION))) {
            val actual = resultado[gressy]
            if (actual != null && !actual.manual) resultado[gressy] = actual.copy(tipo = "nocturno")
        }
        return resultado
    }

    /** `null` quita el turno; si no, lo graba como override manual. */
    fun marcarTurno(dia: Int, personaId: Long, tipo: String?) {
        val db = writableDatabase
        if (tipo == null) {
            db.delete(
                "turno",
                "dia_semana = ? AND persona_id = ?",
                arrayOf(dia.toString(), personaId.toString()),
            )
            return
        }
        db.insertWithOnConflict(
            "turno",
            null,
            ContentValues().apply {
                put("dia_semana", dia)
                put("persona_id", personaId)
                put("tipo", tipo)
                put("manual", 1)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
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
        val db = writableDatabase
        if (persona.id == 0L) {
            val uuid = UUID.randomUUID().toString()
            values.put("uuid", uuid)
            val id = db.insertOrThrow("persona", null, values)
            encolarCambio(
                entidad = "persona",
                entidadUuid = uuid,
                operacion = "guardar",
                payload = Payloads.persona(uuid, null, false, Payloads.datosPersona(persona)),
                baseRev = null,
            )
            return id
        }
        db.update("persona", values, "id = ?", arrayOf(persona.id.toString()))
        val uuid = uuidDe(db, "persona", persona.id)
        val rev = revDe(db, "persona", persona.id)
        encolarCambio(
            entidad = "persona",
            entidadUuid = uuid,
            operacion = "guardar",
            payload = Payloads.persona(uuid, rev.takeIf { it > 0 }, false, Payloads.datosPersona(persona)),
            baseRev = rev.takeIf { it > 0 },
        )
        return persona.id
    }

    private fun uuidDe(db: SQLiteDatabase, tabla: String, id: Long): String {
        db.rawQuery("SELECT uuid FROM $tabla WHERE id = ?", arrayOf(id.toString())).use { c ->
            c.moveToFirst()
            return c.getString(0) ?: ""
        }
    }

    private fun revDe(db: SQLiteDatabase, tabla: String, id: Long): Int {
        db.rawQuery("SELECT rev FROM $tabla WHERE id = ?", arrayOf(id.toString())).use { c ->
            c.moveToFirst()
            return c.getInt(0)
        }
    }

    private fun uuidDePersona(db: SQLiteDatabase, personaId: Long): String? {
        db.rawQuery("SELECT uuid FROM persona WHERE id = ?", arrayOf(personaId.toString())).use { c ->
            if (c.moveToFirst()) {
                val uuid = c.getString(0)
                if (!uuid.isNullOrBlank()) return uuid
            }
        }
        return null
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
            val uuidCierre: String
            val revCierre: Int
            val idCierre = if (cierreId == null) {
                uuidCierre = UUID.randomUUID().toString()
                revCierre = 0
                valores.put("uuid", uuidCierre)
                db.insertOrThrow("cierre", null, valores)
            } else {
                uuidCierre = uuidDe(db, "cierre", cierreId)
                revCierre = revDe(db, "cierre", cierreId)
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
            encolarCambio(
                entidad = "cierre",
                entidadUuid = uuidCierre,
                operacion = "guardar",
                payload = Payloads.cierre(
                    uuid = uuidCierre,
                    baseRev = revCierre.takeIf { it > 0 },
                    borrado = false,
                    datos = Payloads.datosCierre(
                        cierre = Cierre(
                            id = idCierre,
                            fechaHoraReal = real,
                            fechaEfectiva = LocalDate.parse(fechaEfectivaCierre),
                            totalPlatos = total,
                            lineas = validas,
                            encargado = encargado,
                            estado = estado,
                            uuid = uuidCierre,
                            rev = revCierre,
                        ),
                        lineas = validas,
                        uuidPersona = { personaId -> uuidDePersona(db, personaId) },
                    ),
                ),
                baseRev = revCierre.takeIf { it > 0 },
            )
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
        val turnos = turnosDelDia(fecha.dayOfWeek.value)
        val lista = mutableListOf<CenaSeleccion>()
        readableDatabase.rawQuery(
            """
            SELECT cs.fecha, cs.persona_id, cs.nombre, cs.incluida, cs.registrado_en
            FROM cena_seleccion cs
            JOIN persona p ON p.id = cs.persona_id
            WHERE cs.fecha = ?
              AND (p.es_pseudo = 0 OR p.nombre = ?)
            ORDER BY cs.nombre COLLATE NOCASE
            """.trimIndent(),
            arrayOf(fecha.toString(), ReglasCierre.NOMBRE_ADMINISTRACION),
        ).use { c ->
            while (c.moveToNext()) {
                lista += CenaSeleccion(
                    fecha = LocalDate.parse(c.getString(0)),
                    personaId = c.getLong(1),
                    nombre = c.getString(2),
                    incluida = c.getInt(3) != 0,
                    registradoEn = LocalDateTime.parse(c.getString(4)),
                    libre = c.getLong(1) in libres,
                    turno = turnos[c.getLong(1)]?.tipo,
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
                WHERE p.estado = ?
                  AND (p.es_pseudo = 0 OR p.nombre = ?)
                """.trimIndent(),
                arrayOf(
                    fecha.toString(),
                    LocalDateTime.now().toString(),
                    fecha.dayOfWeek.value.toString(),
                    ReglasCierre.ESTADO_ACTIVO,
                    ReglasCierre.NOMBRE_ADMINISTRACION,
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
            // Borrado suave: la fila queda como lápida para que el servidor la sepa.
            val cierres = mutableListOf<Triple<Long, String, Int>>()
            db.rawQuery("SELECT id, uuid, rev FROM cierre WHERE borrado = 0", null).use { c ->
                while (c.moveToNext()) {
                    cierres += Triple(c.getLong(0), c.getString(1) ?: "", c.getInt(2))
                }
            }
            for ((id, uuid, rev) in cierres) {
                db.execSQL("UPDATE cierre SET borrado = 1 WHERE id = ?", arrayOf(id.toString()))
                encolarCambio(
                    entidad = "cierre",
                    entidadUuid = uuid,
                    operacion = "borrado",
                    payload = Payloads.cierre(uuid, rev.takeIf { it > 0 }, true, null),
                    baseRev = rev.takeIf { it > 0 },
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Aplica lo que llegó del servidor. Una fila con un cambio local sin enviar no se pisa:
     * se cuenta como omitida para que el usuario decida.
     */
    fun aplicarPull(
        personas: List<FilaPersonaRemota>,
        cierres: List<FilaCierreRemota>,
        lineas: List<FilaLineaRemota>,
    ): AplicacionPull {
        val db = writableDatabase
        var aplicadasPersonas = 0
        var aplicadosCierres = 0
        var aplicadasLineas = 0
        var omitidos = 0
        db.beginTransaction()
        try {
            for (persona in personas) {
                if (aplicarPersonaRemota(db, persona)) aplicadasPersonas++ else omitidos++
            }
            for (cierre in cierres) {
                if (cambioBloqueanteDe("cierre", cierre.uuid) != null) {
                    omitidos++
                    continue
                }
                val (id, lineasAplicadas) = aplicarCierreRemotoEn(db, cierre, lineas.filter { it.cierreUuid == cierre.uuid })
                aplicadosCierres++
                aplicadasLineas += lineasAplicadas
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return AplicacionPull(aplicadasPersonas, aplicadosCierres, aplicadasLineas, omitidos)
    }

    private fun aplicarPersonaRemota(
        db: SQLiteDatabase,
        persona: FilaPersonaRemota,
        ignorarBloqueo: Boolean = false,
    ): Boolean {
        if (!ignorarBloqueo && cambioBloqueanteDe("persona", persona.uuid) != null) return false
        val id = idDePersonaPorUuid(db, persona.uuid) ?: idDePersonaPorNombre(db, persona.nombre)
        val values = ContentValues().apply {
            put("nombre", persona.nombre)
            put("rol", persona.rol)
            put("estado", persona.estado)
            put("alias", persona.alias)
            put("es_pseudo", if (persona.esPseudo) 1 else 0)
            put("uuid", persona.uuid)
            put("rev", persona.rev)
            put("actualizado_en", persona.actualizadoEn)
            put("borrado", if (persona.borrado) 1 else 0)
        }
        return try {
            if (id != null) {
                db.update("persona", values, "id = ?", arrayOf(id.toString()))
            } else {
                db.insertOrThrow("persona", null, values)
            }
            true
        } catch (e: SQLiteConstraintException) {
            // Dos personas remotas con el mismo nombre: no se pisa la local.
            false
        }
    }

    private fun idDePersonaPorUuid(db: SQLiteDatabase, uuid: String): Long? {
        db.rawQuery("SELECT id FROM persona WHERE uuid = ?", arrayOf(uuid)).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return null
    }

    private fun idDePersonaPorNombre(db: SQLiteDatabase, nombre: String): Long? {
        db.rawQuery("SELECT id FROM persona WHERE nombre = ? COLLATE NOCASE", arrayOf(nombre)).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return null
    }

    /**
     * Escribe un cierre del servidor y reemplaza sus líneas en bloque.
     * Lo usa también la resolución de conflictos.
     */
    fun aplicarCierreRemoto(cierre: FilaCierreRemota, lineas: List<FilaLineaRemota>): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = aplicarCierreRemotoEn(db, cierre, lineas).first
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    private fun aplicarCierreRemotoEn(
        db: SQLiteDatabase,
        cierre: FilaCierreRemota,
        lineas: List<FilaLineaRemota>,
    ): Pair<Long, Int> {
        var id = idDeCierrePorUuid(db, cierre.uuid)
        val values = ContentValues().apply {
            put("fecha_hora_real", cierre.fechaHoraReal)
            put("fecha_efectiva", cierre.fechaEfectiva)
            put("total_platos", cierre.totalPlatos)
            put("encargado", cierre.encargado)
            put("estado", cierre.estado)
            put("uuid", cierre.uuid)
            put("rev", cierre.rev)
            put("actualizado_en", cierre.actualizadoEn)
            put("borrado", if (cierre.borrado) 1 else 0)
        }
        if (id == null) {
            id = db.insertOrThrow("cierre", null, values)
        } else {
            db.update("cierre", values, "id = ?", arrayOf(id.toString()))
        }
        db.delete("cierre_linea", "cierre_id = ?", arrayOf(id.toString()))
        var aplicadas = 0
        for (linea in lineas) {
            val personaId = idDePersonaPorUuid(db, linea.personaUuid)
                ?: idDePersonaPorNombre(db, linea.personaNombre)
                ?: continue
            db.insertOrThrow(
                "cierre_linea",
                null,
                ContentValues().apply {
                    put("cierre_id", id)
                    put("persona_id", personaId)
                    put("persona_nombre", linea.personaNombre)
                    put("platos", linea.platos)
                },
            )
            aplicadas++
        }
        return id to aplicadas
    }

    private fun idDeCierrePorUuid(db: SQLiteDatabase, uuid: String): Long? {
        db.rawQuery("SELECT id FROM cierre WHERE uuid = ?", arrayOf(uuid)).use { c ->
            if (c.moveToFirst()) return c.getLong(0)
        }
        return null
    }

    fun actualizarRev(entidad: String, uuid: String, rev: Int) {
        writableDatabase.update(
            entidad,
            ContentValues().apply { put("rev", rev) },
            "uuid = ?",
            arrayOf(uuid),
        )
    }

    /**
     * Un cierre que el dueño rechazó: queda como lápida local y no se manda al servidor.
     */
    fun descartarCierreLocal(uuid: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE cierre SET borrado = 1 WHERE uuid = ?", arrayOf(uuid))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Escribe una persona del servidor. Lo usa la resolución de conflictos.
     */
    fun aplicarPersonaServidor(persona: FilaPersonaRemota) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            aplicarPersonaRemota(db, persona, ignorarBloqueo = true)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * El pull puede cambiar el uuid de una persona (la adopta por nombre): el payload en cola
     * se repara para que el servidor reciba el uuid que ahora conoce.
     */
    fun rearmarPayload(payload: String): String {
        val raiz = try {
            JSONObject(payload)
        } catch (e: org.json.JSONException) {
            return payload
        }
        val datos = raiz.optJSONObject("datos") ?: return payload
        val lineas = datos.optJSONArray("lineas") ?: return payload
        var reparado = false
        for (i in 0 until lineas.length()) {
            val linea = lineas.optJSONObject(i) ?: continue
            val uuid = linea.optString("persona_uuid")
            val nombre = linea.optString("persona_nombre")
            if (uuid.isBlank() || nombre.isBlank()) continue
            val db = readableDatabase
            if (idDePersonaPorUuid(db, uuid) != null) continue
            val personaId = idDePersonaPorNombre(db, nombre) ?: continue
            val uuidActual = uuidDePersona(db, personaId) ?: continue
            linea.put("persona_uuid", uuidActual)
            reparado = true
        }
        return if (reparado) raiz.put("datos", datos).toString() else payload
    }

    fun encolarCambio(
        entidad: String,
        entidadUuid: String,
        operacion: String,
        payload: String,
        baseRev: Int?,
    ): Long {
        return encolarEn(writableDatabase, entidad, entidadUuid, operacion, payload, baseRev)
    }

    private fun encolarEn(
        db: SQLiteDatabase,
        entidad: String,
        entidadUuid: String,
        operacion: String,
        payload: String,
        baseRev: Int?,
    ): Long {
        val existente = bloqueanteEn(db, entidad, entidadUuid)
        if (existente != null) {
            db.update(
                "cola_sync",
                ContentValues().apply {
                    put("operacion", operacion)
                    put("payload", payload)
                    if (baseRev == null) putNull("base_rev") else put("base_rev", baseRev)
                    // Si el cambio estaba esperando al dueño, vuelve a la cola: se manda el dato nuevo.
                    put("estado", "pendiente")
                    putNull("propuesta_id")
                },
                "id = ?",
                arrayOf(existente.id.toString()),
            )
            return existente.id
        }
        return db.insertOrThrow(
            "cola_sync",
            null,
            ContentValues().apply {
                put("entidad", entidad)
                put("entidad_uuid", entidadUuid)
                put("operacion", operacion)
                put("payload", payload)
                if (baseRev == null) putNull("base_rev") else put("base_rev", baseRev)
                put("estado", "pendiente")
                put("creado_en", LocalDateTime.now().toString())
            },
        )
    }

    fun cambiosPendientes(): List<CambioEnCola> = cambiosDonde("estado = 'pendiente'")

    fun cambiosBloqueantes(): List<CambioEnCola> = cambiosDonde("estado IN ('pendiente', 'propuesta')")

    fun cambioBloqueanteDe(entidad: String, entidadUuid: String): CambioEnCola? {
        readableDatabase.rawQuery(
            "$SELECCION_CAMBIO WHERE entidad = ? AND entidad_uuid = ? AND estado IN ('pendiente', 'propuesta') ORDER BY id LIMIT 1",
            arrayOf(entidad, entidadUuid),
        ).use { c -> if (c.moveToFirst()) return leerCambio(c) }
        return null
    }

    fun marcarCambioPropuesta(id: Long, propuestaId: Long) {
        writableDatabase.update(
            "cola_sync",
            ContentValues().apply {
                put("estado", "propuesta")
                put("propuesta_id", propuestaId)
            },
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun actualizarPayload(id: Long, payload: String, baseRev: Int?) {
        writableDatabase.update(
            "cola_sync",
            ContentValues().apply {
                put("payload", payload)
                if (baseRev == null) putNull("base_rev") else put("base_rev", baseRev)
            },
            "id = ?",
            arrayOf(id.toString()),
        )
    }

    fun borrarCambio(id: Long) {
        writableDatabase.delete("cola_sync", "id = ?", arrayOf(id.toString()))
    }

    fun contarCambiosPendientes(): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM cola_sync WHERE estado = 'pendiente'",
            null,
        ).use { c ->
            c.moveToFirst()
            return c.getInt(0)
        }
    }

    /** Un cambio en cola bloquea la fila, esté pendiente de envío o esperando al dueño. */
    private fun bloqueanteEn(db: SQLiteDatabase, entidad: String, entidadUuid: String): CambioEnCola? {
        db.rawQuery(
            "$SELECCION_CAMBIO WHERE entidad = ? AND entidad_uuid = ? AND estado IN ('pendiente', 'propuesta') ORDER BY id LIMIT 1",
            arrayOf(entidad, entidadUuid),
        ).use { c -> if (c.moveToFirst()) return leerCambio(c) }
        return null
    }

    private fun cambiosDonde(condicion: String): List<CambioEnCola> {
        val lista = mutableListOf<CambioEnCola>()
        readableDatabase.rawQuery(
            "$SELECCION_CAMBIO WHERE $condicion ORDER BY id",
            null,
        ).use { c -> while (c.moveToNext()) lista += leerCambio(c) }
        return lista
    }

    private fun leerCambio(c: Cursor): CambioEnCola {
        return CambioEnCola(
            id = c.getLong(0),
            entidad = c.getString(1),
            entidadUuid = c.getString(2),
            operacion = c.getString(3),
            payload = c.getString(4),
            estado = c.getString(5),
            propuestaId = if (c.isNull(6)) null else c.getLong(6),
            intentos = c.getInt(7),
            creadoEn = c.getString(8),
        )
    }

    /** Turnos tal como están guardados (sin la suplencia automática de Gressy). */
    private fun turnosGuardados(): Map<Int, Map<Long, String>> {
        val resultado = mutableMapOf<Int, MutableMap<Long, String>>()
        readableDatabase.rawQuery("SELECT dia_semana, persona_id, tipo FROM turno", null).use { c ->
            while (c.moveToNext()) {
                resultado.getOrPut(c.getInt(0)) { mutableMapOf() }[c.getLong(1)] = c.getString(2)
            }
        }
        return resultado
    }

    private fun validarFilasPersonal(filas: List<PersonalImportado>) {
        val vistos = HashSet<String>()
        for (fila in filas) {
            val nombre = fila.nombre.trim()
            require(nombre.isNotBlank()) { "El personal importado tiene un nombre vacío" }
            require(fila.nombre.lowercase() != ReglasCierre.NOMBRE_ADMINISTRACION) {
                "'${fila.nombre}' es interna y no se importa"
            }
            require(vistos.add(nombre.lowercase())) { "Nombre duplicado en el archivo: '$nombre'" }
            require(fila.rol in ReglasCierre.ROLES) { "Rol inválido para '$nombre': '${fila.rol}'" }
            require(fila.estado in ReglasCierre.ESTADOS) { "Estado inválido para '$nombre': '${fila.estado}'" }
            require(fila.turnos.keys.all { it in 1..7 } && fila.turnos.values.all { it in setOf("diurno", "nocturno") }) {
                "Turno inválido para '$nombre'"
            }
            require(fila.libres.all { it in 1..7 }) { "Día libre inválido para '$nombre'" }
            require(fila.estado == ReglasCierre.ESTADO_ACTIVO || (fila.turnos.isEmpty() && fila.libres.isEmpty())) {
                "La persona no activa '$nombre' trae turno o días libres"
            }
        }
    }

    /**
     * Calcula qué cambiaría importar [filas] (la nómina completa del archivo)
     * sin escribir nada. Quien no esté en el archivo y no sea pseudo sale como baja.
     */
    fun vistaPreviaPersonal(filas: List<PersonalImportado>): VistaPreviaPersonal {
        validarFilasPersonal(filas)
        val existentes = personas().associateBy { it.nombre.lowercase() }
        val enArchivo = filas.mapTo(HashSet()) { it.nombre.lowercase() }
        val libresPorDia = turnoSemana()
        val turnosPorDia = turnosGuardados()
        val dias = listOf("lun", "mar", "mie", "jue", "vie", "sab", "dom")

        val altas = mutableListOf<String>()
        val cambios = mutableListOf<String>()
        val detalleTurnos = mutableListOf<String>()
        val detalleLibres = mutableListOf<String>()
        var sinCambios = 0

        for (fila in filas) {
            val actual = existentes[fila.nombre.lowercase()]
            val libresActuales = if (actual == null) {
                emptySet()
            } else {
                (1..7).filterTo(HashSet()) { dia -> actual.id in libresPorDia[dia].orEmpty() }
            }
            val turnosActuales = if (actual == null) {
                emptyMap()
            } else {
                (1..7).mapNotNull { dia -> turnosPorDia[dia]?.get(actual.id)?.let { dia to it } }.toMap()
            }
            val cambiaPersona = actual != null &&
                (actual.rol != fila.rol || actual.estado != fila.estado || actual.alias != fila.alias)
            val cambiaTurnos = turnosActuales != fila.turnos
            val cambiaLibres = libresActuales != fila.libres
            if (actual == null) {
                altas += fila.nombre
            } else if (!cambiaPersona && !cambiaTurnos && !cambiaLibres) {
                sinCambios++
            } else {
                cambios += fila.nombre
            }
            if (cambiaTurnos) {
                detalleTurnos += fila.turnos.entries.sortedBy { it.key }
                    .joinToString(", ", prefix = "${fila.nombre}: ") { (dia, tipo) -> "${dias[dia - 1]} $tipo" }
                    .takeIf { fila.turnos.isNotEmpty() } ?: "${fila.nombre}: sin turno"
            }
            if (cambiaLibres) {
                detalleLibres += fila.libres.sorted()
                    .joinToString(", ", prefix = "${fila.nombre}: libra ") { dias[it - 1] }
                    .takeIf { fila.libres.isNotEmpty() } ?: "${fila.nombre}: no libra ningún día"
            }
        }
        val bajas = existentes.values
            .filter { !it.esPseudo && it.nombre.lowercase() !in enArchivo && it.estado != ReglasCierre.ESTADO_INACTIVO }
            .map { it.nombre }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        return VistaPreviaPersonal(
            altas = altas.sortedWith(String.CASE_INSENSITIVE_ORDER),
            cambios = cambios.sortedWith(String.CASE_INSENSITIVE_ORDER),
            bajas = bajas,
            detalleTurnos = detalleTurnos,
            detalleLibres = detalleLibres,
            sinCambios = sinCambios,
        )
    }

    /**
     * Aplica la nómina completa del archivo en una sola transacción: upsert de
     * personas, reemplazo exacto de turnos y días libres, baja por ausencia y
     * borrado de cenas futuras de las personas tocadas. Solo encola sync para
     * personas insertadas o con rol/estado/alias distinto.
     */
    fun importarPersonal(filas: List<PersonalImportado>) {
        validarFilasPersonal(filas)
        val existentes = personas().associateBy { it.nombre.lowercase() }
        val enArchivo = filas.mapTo(HashSet()) { it.nombre.lowercase() }
        val libresPorDia = turnoSemana()
        val turnosPorDia = turnosGuardados()
        val db = writableDatabase
        val desde = fechaEfectiva(LocalDateTime.now()).toString()
        val tocados = HashSet<Long>()

        db.beginTransaction()
        try {
            for (fila in filas) {
                val actual = existentes[fila.nombre.lowercase()]
                val id: Long
                if (actual == null) {
                    val uuid = UUID.randomUUID().toString()
                    id = db.insertOrThrow(
                        "persona",
                        null,
                        ContentValues().apply {
                            put("nombre", fila.nombre.trim())
                            put("rol", fila.rol)
                            put("estado", fila.estado)
                            put("alias", fila.alias.trim())
                            put("es_pseudo", 0)
                            put("uuid", uuid)
                        },
                    )
                    encolarEn(
                        db, "persona", uuid, "guardar",
                        Payloads.persona(uuid, null, false, Payloads.datosPersona(
                            Persona(id = id, nombre = fila.nombre.trim(), rol = fila.rol, estado = fila.estado, alias = fila.alias.trim(), uuid = uuid)
                        )),
                        null,
                    )
                    tocados += id
                } else {
                    id = actual.id
                    val libresActuales = (1..7).filterTo(HashSet()) { dia -> actual.id in libresPorDia[dia].orEmpty() }
                    val turnosActuales = (1..7).mapNotNull { dia -> turnosPorDia[dia]?.get(actual.id)?.let { dia to it } }.toMap()
                    val cambiaPersona = actual.rol != fila.rol || actual.estado != fila.estado || actual.alias != fila.alias
                    if (cambiaPersona) {
                        db.update(
                            "persona",
                            ContentValues().apply {
                                put("rol", fila.rol)
                                put("estado", fila.estado)
                                put("alias", fila.alias.trim())
                            },
                            "id = ?",
                            arrayOf(actual.id.toString()),
                        )
                        val uuid = uuidDe(db, "persona", actual.id)
                        encolarEn(
                            db, "persona", uuid, "guardar",
                            Payloads.persona(uuid, actual.rev.takeIf { it > 0 }, false, Payloads.datosPersona(
                                actual.copy(rol = fila.rol, estado = fila.estado, alias = fila.alias.trim())
                            )),
                            actual.rev.takeIf { it > 0 },
                        )
                    }
                    if (cambiaPersona || turnosActuales != fila.turnos || libresActuales != fila.libres) tocados += id
                }
                db.delete("turno", "persona_id = ?", arrayOf(id.toString()))
                for ((dia, tipo) in fila.turnos) {
                    db.insertWithOnConflict(
                        "turno",
                        null,
                        ContentValues().apply {
                            put("dia_semana", dia)
                            put("persona_id", id)
                            put("tipo", tipo)
                            put("manual", 0)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                db.delete("turno_semana", "persona_id = ?", arrayOf(id.toString()))
                for (dia in fila.libres) {
                    db.insertWithOnConflict(
                        "turno_semana",
                        null,
                        ContentValues().apply {
                            put("dia_semana", dia)
                            put("persona_id", id)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
            }
            for (persona in existentes.values) {
                if (persona.esPseudo || persona.nombre.lowercase() in enArchivo) continue
                if (persona.estado != ReglasCierre.ESTADO_INACTIVO) {
                    db.execSQL(
                        "UPDATE persona SET estado = ? WHERE id = ?",
                        arrayOf(ReglasCierre.ESTADO_INACTIVO, persona.id.toString()),
                    )
                    val uuid = uuidDe(db, "persona", persona.id)
                    if (uuid.isNotBlank()) {
                        encolarEn(
                            db, "persona", uuid, "guardar",
                            Payloads.persona(uuid, persona.rev.takeIf { it > 0 }, false, Payloads.datosPersona(
                                persona.copy(estado = ReglasCierre.ESTADO_INACTIVO)
                            )),
                            persona.rev.takeIf { it > 0 },
                        )
                    }
                    tocados += persona.id
                }
                db.delete("turno", "persona_id = ?", arrayOf(persona.id.toString()))
                db.delete("turno_semana", "persona_id = ?", arrayOf(persona.id.toString()))
            }
            for (id in tocados) {
                db.delete(
                    "cena_seleccion",
                    "persona_id = ? AND fecha >= ?",
                    arrayOf(id.toString(), desde),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private data class CierreGuardado(
        val id: Long,
        val uuid: String,
        val rev: Int,
        val fechaHoraReal: LocalDateTime,
        val fechaEfectiva: LocalDate,
        val encargado: String,
        val estado: String,
        val lineas: List<CierreLinea>,
    )

    private fun personaDesdeCursor(c: Cursor): Persona = Persona(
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

    private fun buscarPersonaImportacion(db: SQLiteDatabase, uuidPersona: String?, nombre: String): Persona? {
        val columnas = "id, nombre, rol, estado, alias, es_pseudo, uuid, rev, actualizado_en, borrado"
        if (!uuidPersona.isNullOrBlank()) {
            db.rawQuery(
                "SELECT $columnas FROM persona WHERE uuid = ? AND borrado = 0",
                arrayOf(uuidPersona),
            ).use { c -> if (c.moveToFirst()) return personaDesdeCursor(c) }
        }
        db.rawQuery(
            "SELECT $columnas FROM persona WHERE nombre = ? COLLATE NOCASE AND borrado = 0",
            arrayOf(nombre.trim()),
        ).use { c -> if (c.moveToFirst()) return personaDesdeCursor(c) }
        return null
    }

    private fun cierreGuardado(db: SQLiteDatabase, id: Long): CierreGuardado? {
        db.rawQuery(
            "SELECT uuid, rev, fecha_hora_real, fecha_efectiva, encargado, estado FROM cierre WHERE id = ?",
            arrayOf(id.toString()),
        ).use { c ->
            if (!c.moveToFirst()) return null
            return CierreGuardado(
                id = id,
                uuid = c.getString(0) ?: "",
                rev = c.getInt(1),
                fechaHoraReal = LocalDateTime.parse(c.getString(2)),
                fechaEfectiva = LocalDate.parse(c.getString(3)),
                encargado = c.getString(4),
                estado = c.getString(5),
                lineas = leerLineas(db, id),
            )
        }
    }

    /** Empareja un cierre del archivo con uno guardado; devuelve el guardado o el error. */
    private fun emparejarCierre(db: SQLiteDatabase, cierre: CierreImportado): Pair<CierreGuardado?, String?> {
        val uuid = cierre.uuid?.trim().takeUnless { it.isNullOrEmpty() }
        if (uuid != null) {
            db.rawQuery(
                "SELECT id, borrado FROM cierre WHERE uuid = ?",
                arrayOf(uuid),
            ).use { c ->
                if (!c.moveToFirst()) return null to null
                if (c.getInt(1) != 0) {
                    return null to "El cierre $uuid está borrado en este teléfono: exportá el conteo de nuevo"
                }
                return cierreGuardado(db, c.getLong(0)) to null
            }
        }
        val ids = mutableListOf<Long>()
        db.rawQuery(
            "SELECT id FROM cierre WHERE borrado = 0 AND fecha_hora_real = ? AND fecha_efectiva = ?",
            arrayOf(cierre.fechaHoraReal.toString(), cierre.fechaEfectiva.toString()),
        ).use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        return when (ids.size) {
            0 -> null to null
            1 -> cierreGuardado(db, ids.single()) to null
            else -> null to "Hay varios cierres con la misma fecha y hora: agregá el uuid_cierre para distinguirlos"
        }
    }

    private fun mismoCierre(
        guardado: CierreGuardado,
        cierre: CierreImportado,
        resueltas: List<Pair<Persona, Int>>,
    ): Boolean {
        if (guardado.fechaHoraReal != cierre.fechaHoraReal || guardado.fechaEfectiva != cierre.fechaEfectiva) return false
        if (guardado.encargado != cierre.encargado || guardado.estado != cierre.estado) return false
        val actuales = guardado.lineas.map { it.personaId to it.platos }.toMap()
        val nuevas = resueltas.map { (persona, platos) -> persona.id to platos }.toMap()
        return actuales.size == guardado.lineas.size && actuales == nuevas
    }

    /**
     * Calcula qué cambiaría importar [cierres] sin escribir nada: resuelve
     * personas (uuid primero, nombre después) y empareja cada cierre.
     */
    fun vistaPreviaConteo(cierres: List<CierreImportado>): VistaPreviaConteo {
        val db = readableDatabase
        val errores = mutableListOf<String>()
        val advertencias = mutableListOf<String>()
        val nuevos = mutableListOf<String>()
        val reemplazos = mutableListOf<String>()
        var sinCambios = 0
        val uuidsVistos = HashSet<String>()
        val personasPorNombre = HashSet<String>()

        for (cierre in cierres) {
            val etiqueta = "${cierre.fechaEfectiva} · ${cierre.lineas.sumOf { it.platos }} platos"
            val uuid = cierre.uuid?.trim().takeUnless { it.isNullOrEmpty() }
            if (uuid != null && !uuidsVistos.add(uuid)) {
                errores += "uuid_cierre duplicado en el archivo: $uuid"
                continue
            }
            val erroresAntes = errores.size
            val resueltas = mutableListOf<Pair<Persona, Int>>()
            val idsResueltos = HashSet<Long>()
            for (linea in cierre.lineas) {
                val persona = buscarPersonaImportacion(db, linea.uuidPersona, linea.persona)
                if (persona == null) {
                    errores += "Persona desconocida: '${linea.persona}' en el cierre del $etiqueta"
                    continue
                }
                if (!idsResueltos.add(persona.id)) {
                    errores += "Persona duplicada al resolver: '${linea.persona}' en el cierre del $etiqueta"
                    continue
                }
                if (linea.uuidPersona.isNullOrBlank() && personasPorNombre.add(persona.nombre.lowercase())) {
                    advertencias += "'${persona.nombre}' se resolvió por nombre (sin uuid_persona)"
                }
                resueltas += persona to linea.platos
            }
            val (guardado, errorEmparejar) = emparejarCierre(db, cierre)
            if (errorEmparejar != null) errores += errorEmparejar
            if (errores.size != erroresAntes || errorEmparejar != null) continue
            when {
                guardado == null -> nuevos += etiqueta
                mismoCierre(guardado, cierre, resueltas) -> sinCambios++
                else -> reemplazos += etiqueta
            }
        }
        return VistaPreviaConteo(nuevos, reemplazos, sinCambios, errores, advertencias.distinct())
    }

    /**
     * Aplica los cierres del archivo en una sola transacción: inserta los nuevos
     * y reemplaza las líneas de los existentes con auditoría, encolando solo los
     * que cambian. Los cierres ausentes del archivo no se tocan.
     */
    fun importarCierres(cierres: List<CierreImportado>): Int {
        val previa = vistaPreviaConteo(cierres)
        require(previa.errores.isEmpty()) { previa.errores.joinToString("\n") }
        val db = writableDatabase
        var aplicados = 0
        db.beginTransaction()
        try {
            for (cierre in cierres) {
                val resueltas = cierre.lineas.map { linea ->
                    val persona = buscarPersonaImportacion(db, linea.uuidPersona, linea.persona)
                        ?: throw IllegalArgumentException("Persona desconocida: '${linea.persona}'")
                    persona to linea.platos
                }
                val (guardado, errorEmparejar) = emparejarCierre(db, cierre)
                if (errorEmparejar != null) throw IllegalArgumentException(errorEmparejar)
                if (guardado != null && mismoCierre(guardado, cierre, resueltas)) continue

                val total = resueltas.sumOf { it.second }
                val lineasNuevas = resueltas.map { (persona, platos) -> CierreLinea(persona.id, persona.nombre, platos) }
                val uuidFinal = guardado?.uuid?.takeIf { it.isNotBlank() }
                    ?: cierre.uuid?.trim()?.takeIf { it.isNotEmpty() }
                    ?: UUID.randomUUID().toString()
                val idCierre: Long
                val revBase: Int
                if (guardado != null) {
                    registrarAuditoria(db, guardado.id, LocalDateTime.now())
                    db.update(
                        "cierre",
                        ContentValues().apply {
                            put("fecha_hora_real", cierre.fechaHoraReal.toString())
                            put("fecha_efectiva", cierre.fechaEfectiva.toString())
                            put("total_platos", total)
                            put("encargado", cierre.encargado)
                            put("estado", cierre.estado)
                        },
                        "id = ?",
                        arrayOf(guardado.id.toString()),
                    )
                    db.delete("cierre_linea", "cierre_id = ?", arrayOf(guardado.id.toString()))
                    idCierre = guardado.id
                    revBase = guardado.rev
                } else {
                    idCierre = db.insertOrThrow(
                        "cierre",
                        null,
                        ContentValues().apply {
                            put("fecha_hora_real", cierre.fechaHoraReal.toString())
                            put("fecha_efectiva", cierre.fechaEfectiva.toString())
                            put("total_platos", total)
                            put("encargado", cierre.encargado)
                            put("estado", cierre.estado)
                            put("uuid", uuidFinal)
                        },
                    )
                    revBase = 0
                }
                for (linea in lineasNuevas) {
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
                encolarCambio(
                    entidad = "cierre",
                    entidadUuid = uuidFinal,
                    operacion = "guardar",
                    payload = Payloads.cierre(
                        uuid = uuidFinal,
                        baseRev = revBase.takeIf { it > 0 },
                        borrado = false,
                        datos = Payloads.datosCierre(
                            cierre = Cierre(
                                id = idCierre,
                                fechaHoraReal = cierre.fechaHoraReal,
                                fechaEfectiva = cierre.fechaEfectiva,
                                totalPlatos = total,
                                lineas = lineasNuevas,
                                encargado = cierre.encargado,
                                estado = cierre.estado,
                                uuid = uuidFinal,
                                rev = revBase,
                            ),
                            lineas = lineasNuevas,
                            uuidPersona = { personaId -> uuidDePersona(db, personaId) },
                        ),
                    ),
                    baseRev = revBase.takeIf { it > 0 },
                )
                aplicados++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return aplicados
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
            Triple("Sergio", "Mesero", ""),
            Triple("administración", "Mesero", ""),
            Triple("Kelly", "Mesero", "Kely"),
            Triple("Jeremías", "Mesero", ""),
            Triple("jexciel", "Mesero", "Jegciel"),
            Triple("Yesmar", "Mesero", ""),
            Triple("Jesús", "Barra", ""),
            Triple("Ender", "Barra", ""),
            Triple("Ali", "Cocina", ""),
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
