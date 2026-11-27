# Design

## Context

Ver `proposal.md` para la motivación. Estado actual: app Android Kotlin/Compose
con SQLite local v1, sin permiso `INTERNET` y sin dependencias de red. El
contenedor `aula21-productividad` hoy es un único repositorio; la separación en
repos por app se trata fuera de este change. No hay specs previas.

## Goals / Non-Goals

**Goals:**

- Un cierre por fecha efectiva, compartido y visible en Android y iPhone.
- Registro local primero, con envío diferido cuando no hay conexión.
- Encargado del día explícito, con reasignación inmediata por cualquier miembro.
- Correcciones con auditoría y propagación automática a los demás dispositivos.

**Non-Goals:**

- Publicar en Play Store ni App Store; iOS nativo; notificaciones push fiables.
- Reestructurar el contenedor en varios repos (trabajo separado).
- Requisición de insumos (v1.1).

## Decisions

**1. Firebase/Firestore como servicio central, con Anonymous Auth.**
Alternativas: servidor en la laptop (se cae con la luz), Supabase (SDK Android
de la comunidad). Se elige Firestore por SDK oficial en Android y web, datos en
tiempo real y cuenta Google existente. La identidad es por dispositivo, sin
contraseña; el nombre se elige del personal configurado.

**2. iPhone como PWA, no app nativa.**
Sin Apple Developer de pago no hay TestFlight ni IPA distribuible. La PWA se
instala desde Safari y usa el mismo servicio central. Se aceptan sus límites de
notificaciones y uso compartido limitado.

**3. Arquitectura local-first con cola de escrituras.**
Alternativa: modo online-only, descartado por los cortes de luz e internet.
Cada cliente guarda en su almacenamiento local (SQLite en Android, IndexedDB en
la PWA) y marca el cambio como pendiente; al volver la red, lo envía.

**4. Un documento por día, con encargado, estado y platos por mesero.**
Alternativas: un registro por mesero o por evento, descartadas porque generan
duplicados y totales ambiguos. Forma: `cierres/{yyyy-MM-dd}` con `encargado`,
`estado` (`pendiente`/`contado`), `platos` por nombre, y lista de auditoría con
autor, momento y valor anterior.

**5. Reclamación del turno con transacción first-wins y takeover inmediato.**
Alternativa: esperar 30 minutos para liberar, descartada porque puede trabar el
día si nadie responde. La transacción evita que dos dispositivos se adjudiquen
el mismo turno.

**6. Correcciones permitidas con auditoría.**
Alternativa: cierre congelado, descartada por el incidente de conteo previo
registrado en el cuaderno. El valor viejo no se destruye: queda en la auditoría.

**7. Divergencias entre dispositivos: gana el cambio confirmado más reciente.**
Alternativa: combinar por mesero, descartada porque dos dispositivos offline
podrían duplicar platos. La auditoría conserva todos los autores.

## Risks / Trade-offs

- Safari puede limpiar IndexedDB de la PWA → la cola se reconstruye al iniciar y
  se valida que los cambios pendientes sigan presentes.
- Cupo del plan gratuito de Firestore → exportación local y control de tamaño de
  la auditoría.
- PWA sin push fiable → el aviso de las 12:00 es dentro de la app, no depende de
  notificación del sistema.
- Migración de SQLite v1 a v2 → transacción y copia de seguridad previa.
- Un solo cambio por día reduce colisiones, pero un takeover offline tardío
  puede sobrescribir → resolución por timestamp confirmado y auditoría.

## Migration Plan

1. Añadir permiso `INTERNET`, dependencias de Firebase y `versionCode` nuevo.
2. Migrar la BD local v1 → v2 conservando los cierres existentes.
3. Crear reglas de seguridad, índices y estructura de datos en Firestore.
4. Desplegar APK y PWA; probar con dos dispositivos: uno offline y otro online,
   luego verificar convergencia y auditoría.
5. Rollback: desactivar el flag de sincronización deja los clientes en modo
   local; conservar copia de la BD previa antes de migrar.

## Open Questions

- Nombre exacto del repositorio de la PWA dentro del contenedor.
- Si la PWA será la "app futura" o la misma app de platos en versión web.
