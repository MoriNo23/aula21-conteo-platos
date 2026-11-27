# Spec Delta

## Purpose

Define un cierre compartido por fecha efectiva con un encargado visible para todo el equipo, estado del turno, platos por mesero y correcciones auditadas.

## ADDED Requirements

### Requirement: Un cierre por fecha efectiva

El sistema SHALL mantener como máximo un registro de cierre por fecha efectiva, compartido entre todos los dispositivos autorizados.

#### Scenario: Dos dispositivos consultan el mismo día

- **WHEN** dos dispositivos consultan la fecha efectiva 2026-11-22
- **THEN** ambos reciben el mismo registro de cierre

### Requirement: Encargado asignado del día

El sistema SHALL permitir elegir un encargado para la fecha efectiva y SHALL mostrar ese nombre en todos los dispositivos del equipo.

#### Scenario: Elección después del mediodía

- **WHEN** un miembro confirma su elección como encargado después de las 12:00
- **THEN** el registro del día queda con ese encargado y los demás dispositivos lo ven

#### Scenario: Encargado no disponible

- **WHEN** el encargado asignado no realiza el conteo
- **THEN** cualquier miembro puede liberar el turno y asignarse a sí mismo

### Requirement: Estado del turno

El sistema SHALL registrar el estado del cierre como pendiente hasta que el encargado guarde los platos, y como contado después.

#### Scenario: Guardado del conteo

- **WHEN** el encargado guarda al menos un plato con valor positivo
- **THEN** el estado cambia a contado y el total queda disponible para todos

### Requirement: Reclamación simultánea del turno

El sistema SHALL admitir una sola reclamación válida por día cuando dos miembros intentan asignarse al mismo tiempo.

#### Scenario: Dos reclamaciones concurrentes

- **WHEN** dos miembros reclaman el mismo día casi al mismo tiempo
- **THEN** solo la primera reclamación queda asignada y la otra recibe el estado actualizado

### Requirement: Corrección auditada

El sistema SHALL permitir corregir un cierre contado y SHALL conservar quién corrigió, cuándo y el valor anterior.

#### Scenario: Corrección de platos

- **WHEN** un miembro cambia el plato de un mesero en un cierre contado
- **THEN** el nuevo valor se propaga y el registro guarda autor, momento y valor anterior
