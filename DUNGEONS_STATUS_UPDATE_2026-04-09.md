# Estado de trabajo - Dungeons (2026-04-09)

## Objetivo activo

Estamos cerrando el **tipo 1 de mazmorras** para que sea jugable sin friccion:
- portal visible y claro,
- entrada fiable para jugador/party,
- runs mas legibles y sin comportamientos confusos.

## Lo que ya subimos en esta rama

Archivos:
- `WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonPortalManager.java`
- `WalhallaMMO/WalhallaDungeons/src/main/java/walhalla/mmo/dungeons/DungeonListener.java`

Cambios funcionales:
- Rediseño del portal world-rift a formato **vertical tipo cueva** (mas visible).
- Entrada por click izquierdo/derecho y tambien por **proximidad** (aire/cercania).
- Cooldown de entrada para evitar dobles activaciones.
- Efectos visuales/sonoros de portal y anuncio local al aparecer un rift.
- Reserva de portal ligada a sesion activa para evitar entradas inconsistentes.

## Foco actual inmediato

Estamos iterando ahora sobre la parte de **layout/carga de mapa** del tipo 1:
- evitar que salga siempre el mismo mapa,
- evitar plataformas planas o mapas mal pegados,
- validar spawn de jugador y mobs dentro del recorrido jugable.

## Ownership

Este frente de trabajo de mazmorras tipo 1 lo estamos llevando **nosotros** (ivilimon + soporte tecnico Codex) y centralizamos aqui las decisiones para mantener alineacion con el resto del equipo.

