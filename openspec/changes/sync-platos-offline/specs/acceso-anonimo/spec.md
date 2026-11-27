# Spec Delta

## Purpose

Permite que cada compañero use la app desde su propio dispositivo sin crear contraseña, manteniendo una identidad identifiable y evitando acceso público a los cierres.

## ADDED Requirements

### Requirement: Identidad sin contraseña

El sistema SHALL asignar una identidad única por dispositivo sin exigir correo ni contraseña.

#### Scenario: Primer ingreso desde un dispositivo

- **WHEN** una persona abre la app por primera vez en su dispositivo
- **THEN** el sistema crea una identidad local para ese dispositivo y le permite continuar

### Requirement: Nombre del personal

El sistema SHALL pedir al usuario que elija su nombre de la lista de personal configurada antes de cargar o corregir un cierre.

#### Scenario: Elección del nombre

- **WHEN** un dispositivo nuevo intenta guardar un conteo
- **THEN** debe elegir un nombre de la lista y ese nombre queda asociado al cambio

#### Scenario: Nombre no configurado

- **WHEN** el nombre elegido no está en la lista de personal
- **THEN** el sistema rechaza la acción y pide otro nombre

### Requirement: Acceso restringido

El sistema SHALL permitir leer y escribir cierres solo a dispositivos con identidad válida, y SHALL rechazar accesos anónimos sin identidad asignada.

#### Scenario: Dispositivo sin identidad

- **WHEN** un dispositivo sin identidad intenta consultar el historial compartido
- **THEN** el sistema deniega el acceso y solicita completar la identificación

### Requirement: Identidad por plataforma

El sistema SHALL soportar identidades independientes en el cliente Android y en la PWA de iPhone, ambas con los mismos permisos sobre los cierres.

#### Scenario: Compañero con iPhone

- **WHEN** un compañero instala la PWA en Safari y se identifica
- **THEN** puede consultar y cargar cierres con los mismos permisos que un dispositivo Android
