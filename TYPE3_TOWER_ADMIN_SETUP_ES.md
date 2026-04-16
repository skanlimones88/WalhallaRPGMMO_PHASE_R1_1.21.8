# Guia admin - Torre Tipo 3 (una entrada por ciudad)

Esta guia es para instalar y configurar la Torre Tipo 3 en produccion.
Objetivo: **1 torre por ciudad**, cada jugador/grupo en su propia instancia.

## 1) Preparar mapas `.schem`

Ruta del servidor:
- `plugins/WalhallaDungeons/blueprints/type3/`

Coloca aqui tus mapas, por ejemplo:
- `dungeon1.schem`
- `dungeon2.schem`
- `marduk5.schem`

Opciones para referenciar mapas en comandos:
- Por clave de libreria (`marduk5`, `dungeon1`, `dungeon2`) si existe en `type3.map-library`.
- Por ruta directa (`blueprints/type3/mi_mapa.schem`).

## 2) Instalar torre base en una ciudad

Parate en la entrada del portal de esa ciudad y ejecuta:

```txt
/dungeon tower install <tower_id> <dungeon_id> <map_key_o_path>
```

Ejemplo (ciudad eden):

```txt
/dungeon tower install tower_eden dungeon_t3_eden dungeon1
```

Luego fija entrada exacta (donde el jugador tocara el portal):

```txt
/dungeon tower setentry tower_eden
```

Activa modo instanciado (obligatorio recomendado):

```txt
/dungeon tower setinstanced tower_eden true
```

## 3) Configurar parametros de gameplay

```txt
/dungeon tower setplayers tower_eden 1 5
/dungeon tower setwaves tower_eden 10 3 100
/dungeon tower setrewards tower_eden 60 30
/dungeon tower settimers tower_eden 8 60
/dungeon tower setzone tower_eden safe_pve
```

Zonas disponibles:
- `safe_pve`
- `orange_pvp_no_loss`
- `red_pvp`
- `black_pvp`

## 4) Configurar stages (salas) - ciclo de mapas

Recomendado: 3 stages para bucle continuo.

## Stage 1

```txt
/dungeon tower stagesetmap tower_eden 1 dungeon1
```

Parado en el origen de pegado de la sala 1:

```txt
/dungeon tower stagesetorigin tower_eden 1
```

Parado en spawn de jugadores de la sala 1:

```txt
/dungeon tower stagesetspawn tower_eden 1
```

Parado en spawn de boss de la sala 1:

```txt
/dungeon tower stagesetboss tower_eden 1
```

Parado en puerta/salida de decision de la sala 1:

```txt
/dungeon tower stagesetdoor tower_eden 1
/dungeon tower stagesetradius tower_eden 1 24
```

Puntos de mobs (repetir varias veces en posiciones distintas):

```txt
/dungeon tower stagemobspawn add tower_eden 1
```

Ver lista:

```txt
/dungeon tower stagemobspawn list tower_eden 1
```

## Stage 2

```txt
/dungeon tower stagesetmap tower_eden 2 dungeon2
/dungeon tower stagesetorigin tower_eden 2
/dungeon tower stagesetspawn tower_eden 2
/dungeon tower stagesetboss tower_eden 2
/dungeon tower stagesetdoor tower_eden 2
/dungeon tower stagesetradius tower_eden 2 24
```

Agregar nodos de mobs:

```txt
/dungeon tower stagemobspawn add tower_eden 2
```

## Stage 3

```txt
/dungeon tower stagesetmap tower_eden 3 marduk5
/dungeon tower stagesetorigin tower_eden 3
/dungeon tower stagesetspawn tower_eden 3
/dungeon tower stagesetboss tower_eden 3
/dungeon tower stagesetdoor tower_eden 3
/dungeon tower stagesetradius tower_eden 3 24
```

Agregar nodos de mobs:

```txt
/dungeon tower stagemobspawn add tower_eden 3
```

## 5) Verificar y activar

Ver stages:

```txt
/dungeon tower stagelist tower_eden
```

Habilitar/reload:

```txt
/dungeon tower enable tower_eden true
/dungeon tower reload
```

Estado de torres y runs:

```txt
/dungeon tower list
```

## 6) Operacion en vivo (admin)

Cerrar runs bugueadas:

```txt
/dungeon tower reset tower_eden
```

Recrear preview manual del mapa (solo si hace falta):

```txt
/dungeon tower pastemap tower_eden
```

Eliminar torre completa:

```txt
/dungeon tower uninstall tower_eden
```

## 7) Plantilla por ciudad (repetir)

Repite los mismos pasos por cada ciudad con IDs unicos:
- `tower_<ciudad>`
- `dungeon_t3_<ciudad>`

Ejemplos:
- `tower_eden` / `dungeon_t3_eden`
- `tower_avalon` / `dungeon_t3_avalon`
- `tower_valhalla` / `dungeon_t3_valhalla`

Con esto garantizamos:
- una entrada por ciudad,
- reglas separadas por ciudad,
- runs aisladas por jugador/grupo.

