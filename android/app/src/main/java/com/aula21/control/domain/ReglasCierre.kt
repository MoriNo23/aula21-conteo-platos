package com.aula21.control.domain

object ReglasCierre {
    const val ROL_MESERO = "Mesero"
    const val ESTADO_ACTIVO = "Activo"
    const val ESTADO_LIBRE = "Libre"
    const val ESTADO_INACTIVO = "Inactivo"
    const val ESTADO_CONTADO = "contado"
    const val ESTADO_CORREGIDO = "corregido"
    const val ENCARGADO_TURNO = "turno"
    const val ENCARGADO_MANUAL = "manual"
    const val NOMBRE_ADMINISTRACION = "administración"

    val ROLES = listOf(
        ROL_MESERO,
        "Barra",
        "Cocina",
        "Caja",
        "Gerencia",
        "Seguridad",
        "Mantenimiento",
        "Otro",
    )
    val ESTADOS = listOf(ESTADO_ACTIVO, ESTADO_LIBRE, ESTADO_INACTIVO)
}
