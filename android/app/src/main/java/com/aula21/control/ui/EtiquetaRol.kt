package com.aula21.control.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aula21.control.data.Persona

@Composable
internal fun EtiquetaRol(rol: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50),
    ) {
        Text(
            rol,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}

/** Rol actual de la persona, o `null` si es invitado o un nombre histórico fuera del personal. */
internal fun rolDe(personas: List<Persona>, personaId: Long? = null, nombre: String? = null): String? =
    personas.firstOrNull { persona ->
        (personaId != null && persona.id == personaId) ||
            (nombre != null && persona.nombre.equals(nombre.trim(), ignoreCase = true))
    }?.rol
