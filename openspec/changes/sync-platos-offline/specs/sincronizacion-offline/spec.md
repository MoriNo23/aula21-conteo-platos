# Spec Delta

## Purpose

Garantiza que el conteo se pueda registrar sin conexión, que los cambios pendientes se envíen automáticamente al recuperarse la red y que todos los dispositivos terminen en el mismo estado.

## ADDED Requirements

### Requirement: Guardado sin conexión

El sistema SHALL guardar el cierre en el dispositivo antes de intentar enviarlo al servicio central, incluso cuando no hay conexión.

#### Scenario: Cierre con internet caído

- **WHEN** el encargado guarda un conteo sin conexión
- **THEN** el cierre queda disponible en su dispositivo y queda marcado como pendiente de envío

#### Scenario: Reinicio de la aplicación

- **WHEN** se cierra y vuelve a abrir la aplicación con cambios pendientes
- **THEN** los cambios siguen presentes en el dispositivo

### Requirement: Envío automático al recuperar conexión

El sistema SHALL enviar los cambios pendientes al servicio central en cuanto la conexión vuelva a estar disponible.

#### Scenario: Vuelve el internet

- **WHEN** el dispositivo recupera conexión con cambios pendientes
- **THEN** los cambios se envían sin intervención del usuario y dejan de estar pendientes

### Requirement: Propagación a otros dispositivos

El sistema SHALL entregar los cambios confirmados a los demás dispositivos autorizados sin exigir una acción manual de actualización.

#### Scenario: Otro compañero ve el cierre

- **WHEN** un dispositivo recibe la confirmación de un cierre guardado por otro
- **THEN** su historial y totales reflejan el cambio

### Requirement: Resolución de versiones divergentes

El sistema SHALL aceptar la versión con cambio confirmado más reciente cuando dos dispositivos presenten estados distintos del mismo día, conservando la auditoría.

#### Scenario: Dos dispositivos se sincronizan tarde

- **WHEN** dos dispositivos que estuvieron offline se conectan con versiones distintas del mismo día
- **THEN** prevalece el cambio confirmado más reciente y el historial de auditoría conserva ambos autores
