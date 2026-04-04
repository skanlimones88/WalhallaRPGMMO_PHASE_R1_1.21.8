# WALHALLA MMO - QA DUNGEONS 4 TIPOS (TEST SERVER)
Fecha: 2026-04-05
Rama: `feature/dungeons-4types-contract-phase1`

## Objetivo de esta QA
Validar que los 4 tipos de mazmorra funcionan con las reglas acordadas:
- Tipo 1 (`WORLD_RIFT`) y Tipo 2 (`KEY_INSTANCE`) con cap por tier:
  - `CONTESTED` / `DANGEROUS`: `1-2` jugadores.
  - `BLACK` / `CORRUPTED` (epic): `1-4` jugadores.
- Tipo 3 (`CITY_TOWER`) con progresion por rondas y decision continuar/salir.
- Tipo 4 (`ADMIN_CAVE`) con progreso por secciones, boss por fases y mapa indestructible.

## Comandos admin usados
- `/dungeon list`
- `/dungeon info <id>`
- `/dungeon start <id>`
- `/dungeon setportal <id>`
- `/dungeon settier <id> <CONTESTED|DANGEROUS|BLACK|CORRUPTED>`
- `/dungeon setplayers <id> <min> <max>`
- `/dungeon setmap <id> <preset>`
- `/dungeon complete`
- `/dungeon buykey <tier>`
- `/dungeon sellkeys`

## Presets tipo 4 disponibles
- `crypt_frost`
- `grotto_swamp`
- `cavern_desert`
- `forge_volcanic`
- `mines_crystal`
- `catacomb_shadow`
- `temple_jungle`
- `bastion_abyss`

## Flujo QA recomendado
1. Ejecutar `/dungeon list` y confirmar presencia de:
   - `rift_*` (tipo 1)
   - `dungeon_*` (tipo 2)
   - `city_tower_1` (tipo 3)
   - `cave_admin_1..8` (tipo 4)
2. Verificar caps efectivos con `/dungeon info`:
   - `dungeon_contested_1` y `dungeon_dangerous_1` no aceptan mas de 2.
   - `dungeon_black_1` y `dungeon_corrupted_1` no aceptan mas de 4.
3. Tipo 1 (rift):
   - Con party de 3 intentar iniciar `rift_safe_rookie` o `rift_contested_mid`.
   - Esperado: rechazo por exceso de jugadores.
4. Tipo 2 (keys):
   - Comprar llave con `/dungeon buykey DANGEROUS`.
   - Iniciar con party de 2: OK.
   - Iniciar con party de 3 en tier abierto: rechazo.
5. Tipo 3 (tower):
   - Iniciar `city_tower_1`.
   - Limpiar ronda y usar `/dungeon continue`.
   - Repetir y usar `/dungeon exit`.
   - Esperado: payout de stash al salir.
6. Tipo 4 (admin cave):
   - Elegir mapa: `/dungeon setmap cave_admin_1 crypt_frost`.
   - Iniciar `cave_admin_1`.
   - Confirmar mensajes de seccion (`Section X/Y`).
   - Confirmar boss por fases (`Boss phase X/Y`).
   - Intentar romper/colocar bloques dentro: bloqueado.

## Criterio de aceptacion
- No hay errores `InvalidPluginException` en arranque.
- Caps por tier se respetan en runtime aunque la config cambie.
- Tipo 3 mantiene loop de decision y payout.
- Tipo 4 progresa por secciones, boss por fases y entorno protegido.
