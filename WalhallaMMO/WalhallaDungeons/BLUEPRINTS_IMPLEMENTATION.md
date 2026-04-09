# Walhalla Dungeons Blueprint Layer (V3)

## Objetivo
Esta capa desacopla la configuracion de gameplay de la libreria de mapas `.schem` para poder iterar mazmorras por pack/version sin romper comandos ni definiciones de dungeon existentes.

## Que incluye
- `src/main/resources/blueprints.yml`
  - catalogo de blueprints
  - alias legacy para presets previos (`crypt_frost`, `grotto_swamp`, etc.)
- `src/main/resources/blueprints/v3/*.schem`
  - 8 mapas estaticos por bioma/tier (tipo 4)
  - 5 pisos de torre (tipo 3)
- `DungeonBlueprintManager`
  - carga `blueprints.yml` en runtime
  - copia `.schem` empaquetados al `dataFolder/blueprints`
  - valida existencia de archivos
- `DungeonDefinition`
  - nuevo campo `blueprintId`
- `DungeonManager`
  - parsea `layout.blueprint` (fallback: `layout.map-preset`)
  - avisa por log cuando una dungeon referencia blueprint inexistente
- `DungeonCommand`
  - `/dungeon maps`
  - `/dungeon mapinfo <blueprint_id>`
  - `/dungeon setmap <dungeon_id> <blueprint_id>`
  - `/dungeon instancestatus`

- `DungeonInstanceManager`
  - crea/usa mundo de instancias visuales (`instances.world`)
  - reserva slots aislados por sesion
  - pega blueprint `.schem` al iniciar run
  - en torre, cambia el piso visual al avanzar ronda
  - limpia slot al cerrar sesion

## Flujo admin recomendado
1. `/dungeon maps`
2. `/dungeon setmap <dungeon_id> <blueprint_id>`
3. `/dungeon info <dungeon_id>` para confirmar blueprint activo
4. `/dungeon instancestatus` para validar motor visual activo

## Nota de alcance
Esta fase ya incluye el motor visual basico por slots (aislamiento por sesion + pegado + limpieza).
Pendiente para fase siguiente: variantes de layout por tipo 1/2 con objetivos por seccion y pipeline de efectos visuales MMO.
