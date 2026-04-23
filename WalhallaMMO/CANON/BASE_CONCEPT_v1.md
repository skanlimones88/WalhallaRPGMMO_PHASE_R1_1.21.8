# WALHALLA MMO — CONCEPTO BASE v1
_Documento fundacional. Todo lo que contradiga esto se considera no canónico._
_Fecha: 2026-03-09_

---

## IDENTIDAD DEL JUEGO

WalhallaMMO es un MMO de clases con progresión horizontal dentro de cada clase, donde el PvP por zonas es el destino de toda la progresión. La economía vive de la interdependencia forzada entre combatientes y artesanos.

**En una frase:** "Elige quién eres. Domina cómo luchas. Sobrevive donde importa."

---

## 1. EL SISTEMA DE RAMAS

### Las 9 ramas canónicas

**4 ramas de combate:**
| Rama | Rol | Arma principal |
|------|-----|----------------|
| GUERRERO | DPS cuerpo a cuerpo | Espada / Hacha / Martillo |
| MAGO | DPS a distancia mágico | Bastón de fuego / hielo / rayo |
| TANQUE | Defensor / control | Escudo + arma de una mano |
| CAZADOR | DPS a distancia físico | Arco / Ballesta |

**5 ramas de oficio:**
| Rama | Rol en la economía |
|------|-------------------|
| LEÑADOR | Madera, armas de madera, construcción |
| MINERO | Minerales, metales, materiales de armadura |
| HERRERO | Crafteo de armas y armaduras de metal |
| PESCADOR | Comida, pociones, materiales especiales |
| DON_HIERBAS | Hierbas, pociones, escáner natural |

### Reglas de selección

- El jugador elige **4 ramas** al crear el personaje (mezcla libre de combate + oficio)
- Esta elección es **irreversible** sin reset administrativo
- Con progresión extrema (endgame) se puede desbloquear una **5ª rama**
- No existe modo prueba ni selección reversible

### Por qué 4 ramas importan

Un personaje puede ser GUERRERO + HERRERO + MINERO + LEÑADOR (autosuficiente parcial) o GUERRERO + MAGO + TANQUE + CAZADOR (enfocado en combate). Cada combinación crea un arquetipo de jugador distinto.

---

## 2. PROGRESIÓN HORIZONTAL DENTRO DE LA CLASE

### Cómo funciona

Cada rama de combate tiene **paths de arma** (caminos de especialización). El jugador elige UNO y lo desarrolla. Los otros paths existen pero progresan mucho más lento si los usa.

**Ejemplo — GUERRERO:**
```
GUERRERO
├─ Path: ESPADA
│    Identidad: burst, velocidad, sangrado (Bleed)
│    Habilidades únicas: Estocada, Lanzar espada, Sangría
│
├─ Path: HACHA
│    Identidad: AoE, derribar, daño sostenido
│    Habilidades únicas: Tala, Remolino, Rompe Escudo
│
└─ Path: MARTILLO
     Identidad: control, stun, rompe armadura
     Habilidades únicas: Aplastamiento, Temblor, Aturdir
```

**Ejemplo — MAGO:**
```
MAGO
├─ Path: FUEGO    → DoT, AoE, control de área
├─ Path: HIELO    → CC, ralentización, control
└─ Path: RAYO     → daño en cadena, burst instantáneo
```

**La afinidad de arma** sube con cada uso del arma de ese path. A mayor afinidad, mayor daño y nuevas habilidades desbloqueadas. Esto es el diferenciador horizontal — dos GUERREROS con paths distintos juegan completamente diferente.

### Subramas (profundidad dentro del path)

Cada path tiene **2 subramas** con nodos **incompatibles entre sí**:

```
ESPADA
├─ Subrama: DUELO (1vs1, daño máximo single target)
│    Nodo A: "Precisión letal" +30% daño crítico
│    Nodo B: "Sangrado profundo" Bleed dura +4s
│
└─ Subrama: BERSERKER (AoE, daño creciente con baja vida)
     Nodo A: "Furia" +50% velocidad de ataque bajo 30% vida
     Nodo B: "Sin piedad" ignore 20% de armadura del enemigo
```

**Elegir DUELO cierra BERSERKER permanentemente.** Esta es la decisión de build real.

---

## 3. SISTEMA DE COMBATE

### Tipos de daño

**Físico (IPS):**
| Tipo | Fuerte contra | Status effect |
|------|---------------|---------------|
| BLUDGEONING | Escudos | Stagger: interrumpe la acción |
| PIERCING | Armadura | Weakness: -30% daño del enemigo 6s |
| SLASHING | Vida | Bleed: DoT que ignora armadura |

**Elementos base (4):**
| Elemento | Status effect |
|----------|---------------|
| FUEGO | Burning: DoT + reduce armadura |
| HIELO | Frozen: slow + CC temporal |
| RAYO | Chain: salta a enemigos cercanos |
| VENENO | Poison: DoT stackeable |

**Elementos combinados** (automáticos al equipar 2 elementos en el mismo arma):
| Combinación | Resultado | Efecto |
|-------------|-----------|--------|
| FUEGO + HIELO | BLAST | Stagger masivo en área |
| FUEGO + RAYO | RADIATION | Enemigos se atacan entre sí |
| FUEGO + VENENO | GAS | AoE veneno en área |
| HIELO + RAYO | MAGNETIC | -75% escudo máximo del objetivo |
| HIELO + VENENO | VIRAL | +100% daño recibido en vida 12s |
| RAYO + VENENO | CORROSIVE | Stack para destruir armadura permanente |

**Regla:** Solo un elemento combinado por arma. Define el arquetipo de esa arma.

### Talentos Corrompidos (endgame)

Disponibles en zonas de alto riesgo. Bonus enorme + penalización enorme:

| Talento | Bonus | Penalización |
|---------|-------|--------------|
| Juramento del Berserker | +50% daño cuerpo a cuerpo | -40% defensa |
| Cañón de Cristal | +60% daño de hechizos | -50% vida máxima |
| Trance de Combate | +25% velocidad de ataque | -30% duración de habilidades |
| Mente Aguda | +45% duración de efectos | -35% área de habilidades |

---

## 4. SISTEMA DE ZONAS Y PVP

### Las 5 zonas

| Zona | PvP | Riesgo al morir | Fame | Loot |
|------|-----|----------------|------|------|
| **SAFE** | No | Ninguno | ×1 | ×1 |
| **INTRAMUROS** | Consentimiento | Ninguno | ×1.2 | ×0.8 |
| **CONTESTED** | Opt-in (flag) | Inventario parcial cae + gear deteriora | ×2.4 | ×1.5 |
| **DANGEROUS** | Siempre activo | Inventario completo cae + gear deteriora fuerte | ×3.3 | ×2.5 |
| **BLACK** | Siempre activo | Inventario cae + gear deteriora crítico | ×4.2 | ×3.5 |

**INTRAMUROS** es una zona urbana segura dentro de las ciudades. PvP solo con consentimiento mutuo. No hay spawns hostiles. Waypoints habilitados. Loot reducido como compensación por seguridad.

### Protección de Nivel en PvP

Si el atacante tiene **más de 10 niveles sobre la víctima**, el daño se reduce un **50%**:

```
Daño ajustado = Daño base × 0.5  (si atacante nivel - víctima nivel > 10)
```

**Excepciones (protección NO aplica):**
- Guerra de gremios declarada
- Arenas (combates 1v1 / grupo vs grupo)
- Zonas de PvP obligatorio (BLACK, DANGEROUS en ciertas instancias)

Esto previene smurfing extremo sin eliminar la ventaja del nivel superior.

### Resolución de la contradicción: Full-loot vs Deterioro

Al morir en zona PvP (fuera de Safe):
1. **El inventario** (materiales, consumibles, objetos sueltos) **cae al suelo** — el asesino puede recogerlo
2. **El gear equipado** (armadura, armas) **NO cae** pero pierde durabilidad
   - CONTESTED: -15% durabilidad
   - DANGEROUS: -30% durabilidad
   - BLACK: -45% durabilidad

Gear a 0% durabilidad queda **inutilizable** hasta reparación completa (costosa).

**Resultado práctico:** Entrar a zona Dangerous con materiales raros es arriesgado (los perderás si mueres). Tu armor no desaparece pero se deteriora con cada muerte — la economía de reparación es el sink económico principal.

### Anti-Zerg (Disarray)

Grupos de 15+ jugadores reciben debuff acumulativo:
- 15-20 jugadores: -1% daño/CC por jugador extra
- 21-30 jugadores: -2% por jugador extra
- 31+ jugadores: -3% por jugador extra

Fuerza estrategia y composición en lugar de números brutos.

### Sistema de Combo (melee)

Los ataques consecutivos dentro de **1.5 segundos** forman un combo:
- **2-hit combo:** +5% daño
- **3-hit combo:** +10% daño
- **4-hit combo:** +15% daño
- **5+ hit combo:** +20% daño

**El combo se rompe si:**
- El ataque falla (miss)
- Cambias de target
- El timer de 1.5s expira sin nuevo ataque

Los bonuses se aplican al daño total del último ataque del combo.

---

## 5. SISTEMA DE GEAR Y DETERIORO

### Durabilidad

Todo el gear tiene durabilidad (0-100%). Se reduce con:
- Combate normal: -1% por muerte de jugador en PvP
- Morir en zona PvP: -15% a -45% (según zona, ver arriba)
- Uso intensivo en dungeons: -0.5% por hora de combate activo

### Reparación

Solo se puede reparar en estaciones de crafteo (ciudades o campamentos de guild).
- Reparar cuesta materiales según el tier del gear
- Un HERRERO con alta afinidad repara más barato y con mejor resultado
- Gear roto (0%) solo puede repararlo un HERRERO — es el oficio más demandado del servidor

### Tiers de gear

| Tier | Fuente | Materiales necesarios |
|------|--------|-----------------------|
| T1-T2 | Crafteo inicial / mobs Safe | Madera, piedra, hierro básico |
| T3-T4 | Dungeons Contested / crafteo | Hierro refinado, cuero |
| T5-T6 | Dungeons Dangerous / crafteo | Acero, gemas |
| T7-T8 | Dungeons Black / crafteo | Materiales raros de zonas Black |

---

## 6. ECONOMÍA — INTERDEPENDENCIA FORZADA

### El loop económico

```
Combatientes entran a zonas peligrosas
          ↓
Farmean materiales raros (T5-T8)
          ↓
Venden materiales a artesanos
          ↓
Artesanos craftean gear de alto tier
          ↓
Combatientes compran gear para volver a zonas peligrosas
          ↓
El gear se deteriora → necesita reparación → vuelven al artesano
```

### Por qué ninguno es autosuficiente

- Un GUERRERO puro puede minar recursos básicos pero NO puede acceder a las zonas más peligrosas sin gear bueno que solo un HERRERO puede hacer.
- Un HERRERO puro puede craftear gear de T8 pero necesita materiales de zonas Black que no puede farmear solo (no tiene ramas de combate suficientes).
- La interdependencia es estructural, no opcional.

### Monedas

- **WCOIN**: Moneda de combate. Se gana matando, completando quests, vendiendo en el mercado.
- **WCRAFT**: Moneda de profesión. Se gana con actividades de oficio. Solo se puede gastar en recetas y estaciones de crafteo.

---

## 7. SISTEMA DE OFICIOS — INTERDEPENDENCIA

### Cómo los oficios se necesitan entre sí

| Oficio | Necesita de |
|--------|------------|
| HERRERO | MINERO (minerales) + LEÑADOR (mangos/madera) |
| Pociones | DON_HIERBAS (hierbas) + PESCADOR (componentes acuáticos) |
| Gear de cuero | SKINNING (pieles) + HERRERO (grapas metálicas) |

### Reparación como core del loop

La reparación de gear es el negocio más constante del servidor:
- Cada muerte en PvP genera demanda de reparación
- Un HERRERO con máxima afinidad puede reparar gear al 50% del coste en materiales
- Los HERREROS controlan un recurso crítico → tienen poder económico y político real

---

## 8. ENDGAME

### Territorios de gremio (Guild Warfare)

Las zonas Black tienen territorios conquistables. Un gremio que controla un territorio:
- Puede construir un campamento (Hideout) con estaciones de crafteo y banco
- Recibe % de todos los recursos farmeados en ese territorio
- Puede establecer "Prime Time": ventana de 1h/día en la que el territorio puede ser atacado

### Progresión de endgame

Al completar toda la progresión normal, el jugador puede:
1. Desbloquear una **5ª rama** (requiere niveles máximos en sus 4 ramas + quest endgame)
2. Acceder a **gear T8** (solo farmeable/crafteables con materiales de territorios Black)
3. Participar en **eventos de servidor** (bosses mundiales, invasiones, guerras de territorios)

### Progresión de Gremios

| Nivel | GEXP requerida | Miembros máx | Desbloquea |
|-------|----------------|--------------|-----------|
| L1 | — | 5 | Fundación de guild |
| L2 | 500 | 15 | Banco de guild (3 cofres) |
| L3 | 500 | 20 | Crafting station en hideout |
| L4 | 900 | 25 | Mejoras de territorio |
| L5 | 1500 | 30 | Primer territorio conquistable |

La progresión de gremios se acelera con actividad del equipo: dungeons Dangerous (+50 GEXP), world bosses (+100 GEXP), conquista territorial (+500 GEXP), crafteo T6+ (+20 GEXP por item).

### Sistema de Prestigio

**Prestigio** es una opción de endgame disponible tras alcanzar el **nivel máximo (80)** en una rama de combate.

**Cómo funciona:**
- El jugador resetea la rama a nivel 1 a cambio de un **bono permanente del +2%**
- El bono se elige entre: daño, defensa, o utilidad (velocidad de casteo / ataque / cooldown reduction)
- **Una sola vez por rama** — cada rama puede hacer Prestigio 1 vez máximo
- Los bonuses de Prestigio se **acumulan entre ramas** — si prestige 2 ramas de combate, obtienes +4% total

**Ejemplo:**
```
GUERRERO nivel 80 → Prestigio → reset a GUERRERO nivel 1 + bono +2% daño (permanente)
        (después de varios meses)
GUERRERO nivel 80 (de nuevo) → NO puede prestigiar otra vez (límite 1/rama)

MAGO nivel 80 → Prestigio → reset a MAGO nivel 1 + bono +2% velocidad de casteo
        (ahora tiene +2% de GUERRERO y +2% de MAGO = +4% efectivo combinado)
```

Prestigio es **completamente opcional** — los jugadores que no lo usan siguen siendo viables competitivamente.

---

## 9. LO QUE NO ESTÁ EN SCOPE (POR AHORA)

Los siguientes sistemas son visión futura, NO se implementan en las primeras fases:

- ❌ Mastery Rank separado
- ❌ Tripod system en hechizos
- ❌ Black Market Loop (el deterioro ya crea economía)
- ❌ Reliquias cooperativas
- ❌ Steel Path / Hard Mode
- ❌ Sistema de Facciones con Syndicates
- ❌ WeaponMods con polarity (se implementa en fase endgame)

---

## 10. RESUMEN: LA COLUMNA VERTEBRAL

```
IDENTIDAD      → Elige 4 ramas → irreversible → define tu arquetipo
PROGRESIÓN     → Especializa en un path de arma → sube afinidad → desbloquea habilidades
COMBATE        → Tipos de daño + Status Effects → decisiones estratégicas reales
RIESGO         → Zonas de mayor riesgo = mayor recompensa = gear se deteriora más
ECONOMÍA       → Combatientes necesitan artesanos. Artesanos necesitan combatientes.
ENDGAME        → Conquista territorial. Guerras de gremios. Control de recursos.
```

---

_Este documento reemplaza cualquier parte del canon anterior que lo contradiga._
_Versión: 1.0 | Estado: FUNDACIONAL_
