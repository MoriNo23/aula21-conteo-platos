# Proposal: Sincronización de cierres con soporte offline

## Why

Hoy el conteo de platos se guarda solo en el SQLite de un teléfono. Al compartir
la app con el equipo de cocina (Android e iPhone), cada persona vería un
historial distinto y nadie sabría quién está a cargo del conteo del día. Además
hay cortes de internet y de luz, así que guardar no puede depender de estar en
línea. El objetivo es que un solo cierre por día sea visible para todos, con un
encargado definido, sin pagar tiendas de aplicaciones.

## What Changes

- Servicio central en Firebase/Firestore como fuente de verdad de los cierres.
- Un documento por fecha efectiva con: encargado asignado, estado
  `pendiente → contado`, platos por mesero, y auditoría (`quién`, `cuándo`, valor
  anterior) en cada corrección.
- Elección del encargado mediante un aviso después de las 12:00. Cualquier
  miembro del equipo puede soltar y tomar el turno; la reclamación se resuelve
  con una transacción en la que gana el primero.
- Guardado local primero: SQLite en Android e IndexedDB en la PWA, con una cola
  de escrituras pendientes que se vacía al recuperar conexión.
- Correcciones permitidas sobre cierres ya guardados, con auditoría; los cambios
  llegan a los demás dispositivos mediante listeners en tiempo real.
- Acceso sin contraseña: Firebase Anonymous Auth da un UID por dispositivo y la
  persona elige su nombre de la lista de personal.
- Cliente para iPhone como PWA instalada desde Safari; Android continúa como APK
  sideload. No se publica en App Store ni Play Store.
- El esquema local deberá incorporar encargado, estado y auditoría.

## Capabilities

### New Capabilities

- `cierre-colaborativo`: un cierre por día efectivo con encargado asignado,
  estado del turno, conteo de platos por mesero y correcciones auditadas.
- `sincronizacion-offline`: persistencia local, cola de cambios pendientes,
  resolución de conflictos y propagación en tiempo real entre dispositivos.
- `acceso-anonimo`: identidad por dispositivo sin contraseña, selección del
  nombre del personal y reglas de acceso a los datos compartidos.

### Modified Capabilities

- Ninguna. El proyecto no tiene specs previas registradas.

## Impact

- Android: `MainViewModel`, `Repositorio`, pantallas de Cierre/Historial,
  manifiesto y dependencias de Firebase. Migración de la BD local a una versión
  superior.
- Nuevo cliente web/PWA dentro del contenedor `aula21-productividad`.
- Firebase: Firestore (datos, reglas e índices) y Authentication anónimo.
- Fuera de alcance: iOS nativo, tiendas de aplicaciones, notificaciones push
  fiables en PWA y la requisición de insumos (prevista para v1.1).
