# Estado de trabajo - Dungeons (2026-04-09)

## Objetivo activo

Estamos cerrando el **tipo 1 de mazmorras** para que sea jugable sin friccion:
- portal visible y claro,
- entrada fiable para jugador/party,
- runs legibles y sin comportamientos confusos.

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

Estamos concentrados en cerrar el bloque de **aislamiento de instancias y limpieza de sesiones**:
- al terminar una mazmorra, la siguiente no debe heredar drops ni estado residual,
- el slot/instancia debe quedar limpio al reutilizarse,
- ningun jugador fuera del grupo inicial debe poder colarse ni permanecer dentro.

En paralelo seguimos con **layout/carga de mapa** del tipo 1:
- evitar plataformas planas o mapas mal pegados,
- validar spawn de jugador y mobs dentro del recorrido jugable.

## Ownership

Este frente de trabajo de mazmorras tipo 1 lo estamos llevando **nosotros** (ivilimon + soporte tecnico Codex).

Nos ocupamos especificamente de:
- reglas de acceso por party,
- ciclo de vida de sesion (crear, reservar, limpiar, liberar),
- estabilidad de experiencia de jugador (spawn/entrada/salida).
