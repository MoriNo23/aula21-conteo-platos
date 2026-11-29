package com.aula21.control

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainViewModelTest {

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        context.deleteDatabase("aula21.db")
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.bak").delete()
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.old").delete()
        File(context.getDatabasePath("aula21.db").parentFile, "aula21.db.tmp").delete()
    }

    @Test
    fun `la importacion recarga personas y cierres y bloquea una segunda operacion`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val origen = crearRespaldoV2()
        val uri = Uri.parse("content://aula21.test/respaldo-v2.db")
        shadowOf(context.contentResolver).registerInputStream(uri, origen.inputStream())

        vm.seleccionarArchivoImportacion(uri)
        esperar { vm.importacionPendiente != null }
        assertTrue(vm.confirmarImportacion())
        assertFalse(vm.confirmarImportacion())
        esperar { !vm.importacionEnCurso }

        assertEquals("Ana importada", vm.personas.single().nombre)
        assertEquals(9, vm.cierres.single().totalPlatos)
        assertEquals("Base de datos importada", vm.mensaje)
    }

    @Test
    fun `un archivo invalido muestra el error y conserva los datos actuales`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val invalido = File(context.cacheDir, "invalido.db").apply { writeText("no soy SQLite") }
        val uri = Uri.parse("content://aula21.test/invalido.db")
        shadowOf(context.contentResolver).registerInputStream(uri, invalido.inputStream())

        vm.seleccionarArchivoImportacion(uri)
        esperar { vm.importacionPendiente != null }
        assertTrue(vm.confirmarImportacion())
        esperar { !vm.importacionEnCurso }

        assertTrue(vm.mensaje.orEmpty().contains("No se pudo importar"))
        assertTrue(vm.personas.isNotEmpty())
        assertTrue(vm.cierres.isEmpty())
    }

    @Test
    fun `marcar turno persiste y recarga`() {
        val vm = MainViewModel(context)
        esperar { !vm.cargando }
        val id = vm.personas.first().id
        val dia = LocalDate.of(2026, 11, 27)

        vm.marcarTurno(dia, id, true)
        esperar { id in vm.turnoIds }
        val vm2 = MainViewModel(context)
        esperar { !vm2.cargando }
        vm2.cargarTurno(dia)
        esperar { id in vm2.turnoIds }
    }

    private fun esperar(condicion: () -> Boolean) {
        val limite = System.nanoTime() + 5_000_000_000L
        while (!condicion() && System.nanoTime() < limite) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("La condición no se cumplió a tiempo", condicion())
    }

    private fun crearRespaldoV2(): File {
        val archivo = File(context.cacheDir, "respaldo-v2.db")
        archivo.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(archivo, null)
        try {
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
                    total_platos INTEGER NOT NULL,
                    encargado TEXT NOT NULL DEFAULT '',
                    estado TEXT NOT NULL DEFAULT 'contado',
                    sincronizado INTEGER NOT NULL DEFAULT 1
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
            db.execSQL(
                """
                CREATE TABLE operacion_sincronizacion (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    tipo TEXT NOT NULL CHECK (tipo IN ('GUARDAR', 'CORREGIR')),
                    cierre_id INTEGER NOT NULL,
                    creada_en TEXT NOT NULL,
                    estado TEXT NOT NULL DEFAULT 'PENDIENTE'
                        CHECK (estado IN ('PENDIENTE', 'ENVIADA')),
                    FOREIGN KEY (cierre_id) REFERENCES cierre(id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            val personaId = db.insertOrThrow("persona", null, ContentValues().apply {
                put("nombre", "Ana importada")
                put("rol", "Mesero")
                put("estado", "Activo")
                put("alias", "")
            })
            val cierreId = db.insertOrThrow("cierre", null, ContentValues().apply {
                put("fecha_hora_real", "2026-11-22T18:30")
                put("fecha_efectiva", "2026-11-22")
                put("total_platos", 9)
            })
            db.insertOrThrow("cierre_linea", null, ContentValues().apply {
                put("cierre_id", cierreId)
                put("persona_id", personaId)
                put("persona_nombre", "Ana importada")
                put("platos", 9)
            })
            db.version = 2
        } finally {
            db.close()
        }
        return archivo
    }
}
