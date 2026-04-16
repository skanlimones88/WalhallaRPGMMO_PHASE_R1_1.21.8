# Estado de trabajo - Dungeons (2026-04-16)

## Objetivo activo

Cerrar la mazmorra **Tipo 3 (Torre)** con comportamiento MMO estable:
- entrada por portal en ciudad,
- corrida por salas/oleadas con decision continuar o salir,
- soporte de varios jugadores a la vez sin mezclarse entre grupos.

## Cambios ya aplicados en master

Bloque principal completado:
- Torre Tipo 3 en modo **instanciado** por defecto (`instanced-runs: true`).
- Cada jugador/grupo entra en su propio slot de instancia (sin mezclar runs).
- Flujo por **stages** (salas) con mapas `.schem` configurables por stage.
- Teleport a sala de instancia al entrar (no se pelea en el mundo de ciudad).
- Votacion de salida/continuar tras boss y item de abandono con confirmacion.
- Limpieza de run al salir/terminar y liberacion de slot.

Comandos admin nuevos para configuracion fina:
- `setinstanced`
- `stagelist`
- `stagesetmap`
- `stagesetorigin`
- `stagesetspawn`
- `stagesetboss`
- `stagesetdoor`
- `stagesetradius`
- `stagemobspawn <add|list|remove|clear>`

## Punto de operacion para el socio

Tenemos ya base funcional para operar **1 torre por ciudad**:
- 1 `tower_id` por ciudad
- 1 `dungeon_id` por ciudad
- 1 configuracion de stages por ciudad

Guia operativa completa publicada en:
- `TYPE3_TOWER_ADMIN_SETUP_ES.md`

## Nota operativa

Para evitar congelamientos por pegados grandes de WorldEdit:
- `type3.paste-on-reload` queda en `false`.
- El pegado manual de preview se hace con:
  - `/dungeon tower pastemap <tower_id>`

Fix adicional anti-watchdog en runtime (entrada de torre):
- `type3.stage-paste-ignore-air: true` por defecto para stages.
- Guardia de volumen `type3.stage-paste-volume-hard-limit` para forzar modo liviano en `.schem` gigantes.
