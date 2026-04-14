# WALHALLA MMO — CONCEPT UPGRADE v2
_Basado en investigación de: Wynncraft, Albion Online, BDO, OSRS, GW2, Lost Ark, FFXIV, WoW_
_Fecha: 2026-03-09_
_Este documento COMPLETA BASE_CONCEPT_v1.md. No lo reemplaza._

---

## ÁREAS QUE EXTIENDE

BASE_CONCEPT_v1.md define la columna vertebral. Este documento responde a:
- ¿Qué hace el jugador cada día?
- ¿Cómo se activan las habilidades en Minecraft?
- ¿Cómo funcionan los dungeons?
- ¿Cómo es el onboarding?
- ¿Qué más drena la economía?
- ¿Cómo se balancea el PvP 1v1 vs grupo?

---

## 1. LOOP DIARIO / SEMANAL

### Loop de sesión (~1-2h)

```
LOGIN
  │
  ├─ Reclamar OBJETIVO DIARIO (1 tarea aleatoria, reseta a medianoche)
  │    Tipos: Kill 80 mobs de tu zona | Recolectar 20 materiales | Completar 1 dungeon
  │           Reparar 5 piezas de gear | Vender en mercado | Completar 1 evento de mundo
  │    Recompensa: WCOIN x2 + fragmento de equipo de tier apropiado
  │
  ├─ ACTIVIDAD PRINCIPAL (elige una)
  │    A. Farmeo de zona (materiales → vender a artesanos)
  │    B. Dungeon run (gear drops + tokens)
  │    C. PvP zona contested/dangerous (gloria + loot de víctimas)
  │    D. Oficio (crafteo, reparación, farming de hierbas)
  │
  └─ ACTIVIDAD DE GUILD (si aplica)
       Defender territorio | Atacar territorio (Prime Time) | Guild bank
```

### Loop semanal

| Día | Evento |
|-----|--------|
| Lunes | Reset de Dungeon Bonus (primera clear = doble tokens) |
| Miércoles | Spawn de World Boss en zona Dangerous |
| Viernes | Spawn de World Boss en zona Black |
| Sábado-Domingo | Prime Time estendido (+1h) — ventana de guerras de territorio |

### Porqué funciona
- **Objetivo diario** = razón de logueo aunque tengas 15 min
- **World Boss semanal** = evento de servidor que genera comunidad y PvP espontáneo
- **Dungeon bonus semanal** = lockout suave (no bloquea, pero incentiva la primera clear)

---

## 2. SISTEMA DE ACTIVACIÓN DE HABILIDADES

### El problema en Minecraft
Minecraft no tiene hotbar de habilidades nativo. Las opciones son:

| Método | Pros | Contras |
|--------|------|---------|
| Click combo (L/R) | No requiere hotkeys | Complejo, choca con combate normal |
| Item en hotbar | Intuitivo | Ocupa slots de inventario |
| Tecla F + número | Configurable | Requiere keybind custom |
| Sneak + click | Simple | Solo 2 acciones |

### Solución para WalhallaMMO: Sistema Híbrido

**Habilidades activas (4 por personaje):**
```
Slot 1: Q (drop item key) → habilidad 1 (ataque especial del path)
Slot 2: F (swap offhand)  → habilidad 2 (utilidad)
Slot 3: Sneak + clic der  → habilidad 3 (cooldown largo)
Slot 4: Shift + F         → habilidad 4 (ultimate, cooldown muy largo)
```

**Habilidades pasivas:** Siempre activas, ligadas a la subrama elegida.

**Ejemplo — GUERRERO / Path ESPADA / Subrama DUELO:**
```
Q          → Estocada (dash + piercing damage, 4s CD)
F          → Parada (bloquea próximo ataque, 0.5s ventana, 8s CD)
Sneak+clic → Sangría (aplica Bleed DoT, 12s CD)
Shift+F    → Ejecución (×3 daño si objetivo <30% vida, 60s CD)
Pasiva     → "Precisión letal" +30% daño crítico (siempre activo)
```

**Afinidad de arma desbloquea habilidades progresivamente:**
```
Afinidad 0    → Solo habilidad 1 disponible
Afinidad 25%  → Desbloquea habilidad 2
Afinidad 50%  → Desbloquea habilidad 3
Afinidad 75%  → Desbloquea habilidad 4 (ultimate)
Afinidad 100% → Pasiva se activa + mejora todas las habilidades
```

**Indicadores visuales:**
- Bossbar superior = cooldowns (segmentos que se vacían y llenan)
- ActionBar = mana/stamina actual
- Scoreboard lateral = habilidades desbloqueadas

---

## 3. SISTEMA DE DUNGEONS

### Estructura general

**Tipo 1 — Instancia privada (implementado)**

- El jugador encuentra un portal en el mundo abierto (cualquier zona excepto INTRAMUROS)
- El portal genera una instancia privada exclusiva para el jugador o su grupo
- Las reglas de riesgo/recompensa se determinan por la **zona de origen del portal**, no por el tipo de mazmorra:

| Zona donde aparece el portal | Reglas de muerte | Multiplicador de loot |
|-----------------------------|-----------------|----------------------|
| **Safe** | Sin pérdida de nada | ×1.0 |
| **Contested** | Solo pérdida de durabilidad (15%) | ×1.5 |
| **Dangerous** | Drops de inventario + durabilidad (30%) | ×2.5 |
| **Black** | Drops de inventario + durabilidad (45%) | ×3.5 |

- La mazmorra base es siempre la misma (tier CONTESTED) — la zona escala las consecuencias
- Portales NO aparecen dentro de INTRAMUROS (ciudad protegida)
- Primera clear semanal: tokens ×2

**Tipo 4 — Las Nieblas (futuro, no implementado)**

Equivalente a las Corrupted Dungeons de Albion Online:
- Entras solo, instancia privada
- Mobs normales + posibilidad de ser invadido por otro jugador
- Si el invasor te mata: se lleva 50% de los tokens acumulados
- Si matas al invasor: te quedas con sus tokens
- Full loot de inventario al morir (independiente de zona)
- Solo disponible en Dangerous/Black

### Acceso

- **Llave de dungeon**: droppea de mobs élite (1-5% drop rate)
- Los herreros pueden craftear llaves a cambio de materiales raros
- Llave consumida al entrar — si mueres adentro, pierdes la llave
- Sin llave = sin acceso (no hay pay-to-enter NPC)

### Sistema de recompensas

```
Completar dungeon → recibe:
├─ Tokens de Dungeon (base × multiplicador de zona)
├─ WCOIN (base × multiplicador de zona)
├─ Fragmentos de equipo (chance de gear T apropiado)
└─ Bonus de primera clear semanal:
   └─ Tokens ×2
```

**Mercader de Dungeon** (en ciudad Safe):
```
20 tokens  → Receta de gear T3-T4
40 tokens  → Receta de gear T5-T6
80 tokens  → Receta de gear T7-T8
```

### Diseño de bosses de dungeon

**Patrón de mecánicas progresivas:**
```
Dungeon Contested Boss (2-3 mecánicas):
  → Fase 1: AoE telegrafiad (muévete o recibe daño)
  → Fase 2: Adds spawneando (mata adds o reciben buff al boss)

Dungeon Dangerous Boss (4-5 mecánicas):
  → Fase 1: Mecánica de posicionamiento
  → Fase 2: Tanque y healer split (roles)
  → Fase 3: Enrage si tardas >5 min (daño de boss ×3)

Dungeon Black Boss (6-8 mecánicas):
  → Múltiples fases con transiciones
  → 1 mecánica que requiere 2+ jugadores simultáneos
  → Hard enrage a los 8 minutos
```

---

## 4. ESTRUCTURA DEL MUNDO (GEOGRAFÍA)

### Mapa conceptual

```
         [BLACK TERRITORY A] [BLACK TERRITORY B]
              ↑ fronteras disputadas ↑
    [DANGEROUS ZONE NORTE] [DANGEROUS ZONE ESTE]
              ↑ zonas de alto riesgo ↑
    [CONTESTED ZONE OESTE] [CONTESTED ZONE SUR]
              ↑ zonas de riesgo medio ↑
              [SAFE ZONE — CIUDAD HUB]
```

### Zonas y su contenido

**SAFE ZONE (ciudad + alrededores):**
- Ciudad principal: mercado, banco, NPCs de oficio, mercader de dungeon
- Campamentos iniciales: mobs T1-T2, recursos básicos
- Tutorial area (primeros 2h de juego)
- Construcciones de gremio NO permitidas

**CONTESTED ZONES (4 zonas cardinales):**
- Mobs T3-T4 + recursos medios
- Dungeons Contested con entrada marcada en mapa
- Eventos de mundo: invasiones de mobs, caravanas de recursos
- PvP opt-in (flag)

**DANGEROUS ZONES (4 zonas, más allá de Contested):**
- Mobs T5-T6 + recursos raros
- Dungeons Dangerous
- World Boss spawn (miércoles)
- PvP siempre activo

**BLACK ZONES (territorios conquistables):**
- Mobs T7-T8 + materiales únicos
- Dungeons Black + Corrupted
- World Boss spawn (viernes)
- 12 territorios conquistables por gremios
- Cada territorio tiene: recursos, dungeon, posición estratégica

---

## 5. ONBOARDING (PRIMERAS HORAS)

### Filosofía
Inspirado en FFXIV: el jugador aprende jugando, no leyendo tutoriales.
Cada mecánica se introduce de a una. Nunca múltiples sistemas a la vez.

### Flujo de las primeras 5 horas

```
HORA 0-1: "Llegada"
  → Creación de personaje (solo apariencia, sin ramas todavía)
  → Tutorial de movimiento y combate básico (sin habilidades)
  → Primera quest: matar 5 mobs básicos con ataque normal
  → NPC dice: "Para sobrevivir aquí, necesitas una identidad"
  → ELECCIÓN DE RAMAS (momento de peso, sin presión de tiempo)
  → Primera habilidad desbloqueada automáticamente (habilidad 1 del path)

HORA 1-2: "Primer trabajo"
  → Quest de oficio básico (si tienes una rama de oficio)
  → Quest de combate básico (si tienes ramas de combate)
  → Primer contacto con la economía: vende materiales en el mercado
  → Aprende a usar habilidad 1 (objetivo: usarla 10 veces)

HORA 2-3: "Primera prueba"
  → Acceso a zona Safe exterior (mobs más fuertes)
  → Aprende sistema de afinidad de arma (barra visible al usar arma)
  → Desbloquea habilidad 2 al 25% de afinidad
  → Primera muerte → tutorial de durabilidad y reparación

HORA 3-5: "El mundo real"
  → NPC guía explica las zonas (Safe → Contested → Dangerous → Black)
  → Primer objetivo diario disponible
  → Puedes ver la frontera de Contested pero hay un NPG que advierte
  → Si entras a Contested antes de nivel recomendado: consecuencias (pero puedes)
```

### Reglas de diseño de onboarding

1. **No menú de tutorial** — todo se aprende en el campo
2. **Un sistema nuevo por hora** — nunca dos simultáneos
3. **La primera muerte es pedagógica** — el personaje dice algo sobre durabilidad
4. **Opcionalidad inmediata** — puedes ignorar el guide NPC y explorar solo
5. **Elección de ramas con peso** — UI especial, música diferente, "Este es quien eres"

---

## 6. SISTEMA DE GLORIA (FAME)

### Qué es
La Gloria es el indicador de reputación del servidor. No da ventaja estadística — da reconocimiento.

### Cómo se gana

| Acción | Gloria ganada |
|--------|---------------|
| Matar jugador en Contested | +15 Gloria |
| Matar jugador en Dangerous | +30 Gloria |
| Matar jugador en Black | +50 Gloria |
| Completar Dungeon Dangerous | +20 Gloria |
| Completar Dungeon Black | +40 Gloria |
| Participar en World Boss (≥5% daño) | +25 Gloria |
| Craftear item T7-T8 | +10 Gloria |
| Defender territorio de guild | +35 Gloria |
| Ser el top daño en World Boss | +50 Gloria bonus |

### Rangos de Gloria

| Rango | Gloria acumulada | Beneficio visible |
|-------|------------------|-------------------|
| Sin título | 0 | — |
| Mercenario | 500 | Prefijo de nombre [Mercenario] |
| Veterano | 2.000 | Prefijo [Veterano] + aura cosmética menor |
| Campeón | 7.500 | Prefijo [Campeón] + cosmético especial |
| Leyenda | 20.000 | Prefijo [Leyenda] + efecto visual único |
| Walhalla | Top 10 del servidor | Prefijo especial + nombre en leaderboard permanente |

### Reset estacional
- Cada 90 días: reset de Gloria
- Los jugadores de rango Leyenda+ recetan cosméticos permanentes como prueba histórica
- Nuevo ranking comienza desde 0

### Qué NO hace la Gloria
- No aumenta stats
- No da acceso a gear mejor
- No es requisito para nada del juego
- Solo identidad y reconocimiento — la progresión real es horizontal (BASE_CONCEPT_v1)

---

## 7. SINKS ECONÓMICOS ADICIONALES

El concepto base ya tiene: **reparación de gear** como sink principal. Aquí los complementarios:

### Sink 1: Impuesto de mercado
- Cada venta en el mercado cobra 5% de la transacción (va a sink — desaparece)
- Incentiva el comercio directo entre jugadores (sin impuesto) pero limita la escala

### Sink 2: Costes de guerra de gremio
Inspirado en Wynncraft:
```
Declarar ataque a territorio = coste en WCOIN según territorios que posees:
├─ 0 territorios propios: 500 WCOIN
├─ 1 territorio: 2.000 WCOIN
├─ 2 territorios: 5.000 WCOIN
├─ 3+ territorios: 10.000 WCOIN
```
El 80% del coste se devuelve si el gremio atacante captura el territorio.
El 20% es sink puro.

### Sink 3: Mejoras de territorio
Los gremios pueden mejorar sus territorios en Black Zone:
```
Nivel 1 → 2: 500 madera + 300 mineral + 2.000 WCOIN
Nivel 2 → 3: 1.200 madera + 800 mineral + 5.000 WCOIN
Nivel 3 → 4: 2.500 madera + 1.500 mineral + 10.000 WCOIN
```
Mejoras dan: +% recursos generados + +% defensa de NPCs del hideout

### Sink 4: Consumibles de combate
- Pociones de vida: solo las hace el DON_HIERBAS + PESCADOR (materiales se consumen)
- Comida de combate: bonus temporal de stats, se consume al usarla
- Pergaminos de protección: reducen durabilidad perdida en la próxima muerte (-50%), se consumen

### Sink 5: Llaves de dungeon (crafteo)
- Alternativa al drop: HERRERO puede craftear llaves a cambio de materiales raros
- Cada llave se consume al entrar
- Crea demanda constante de materiales + servicio de herreros

---

## 8. WORLD BOSSES

### Mecánica base

Inspirado en BDO (contribución de gremio) + GW2 (participación universal):

**Spawn:** Timer fijo semanal, aparece en zona específica. Anunciado en chat de servidor con 10 min de anticipación.

**Loot por contribución:**
```
Boss total HP = 100%
├─ Si tu guild hizo ≥5% del daño → participas en el loot
├─ Loot se distribuye proporcionalmente por contribución de guild
├─ Top contribuidor (individual) recibe "Reliquia del Campeón" (cosmético raro)
└─ Todos los participantes (guild) reciben: 1 drop del loot table común
```

**Prevención de killstealing:**
- No hay "primer hit gana loot"
- El daño se trackea durante toda la pelea
- Llegar en los últimos 30s no da suficiente contribución (5% mínimo es mucho para llegar tarde)

### Loot table de World Boss

```
Drops del loot table (1 por guild participante):
├─ 60% — Materiales raros T7 (para crafteo de gear T7-T8)
├─ 25% — Fragmento de receta de boss (5 fragmentos = receta única)
├─ 10% — Token de boss (10 tokens = gear único del boss)
└─  5% — Cosmético raro (montura, título, efecto visual)
```

### Mecánicas de boss para hacer el combate interesante

**World Boss Dangerous (Miércoles):**
- Fase 1: AoE de área + spawns de adds
- Fase 2 (50% HP): Escudo que solo rompe con daño MAGNETIC (HIELO+RAYO combinado)
- Enrage a los 15 minutos (daño ×5 = wipe de todos)

**World Boss Black (Viernes):**
- Fase 1: Normal combat
- Fase 2 (75% HP): Se divide en 3 copias → 3 grupos deben atacar las 3 simultáneamente
- Fase 3 (25% HP): Teletransporta a jugadores random a dentro de él (trampa)
- No hay enrage — pero reaparece el lunes siguiente si no lo matan

---

## 9. BALANCE PvP: GRUPOS PEQUEÑOS VS ZERG

### Lo que ya existe (BASE_CONCEPT_v1)
El sistema Disarray ya implementa anti-zerg:
```
15-20 jugadores: -1% daño/CC por jugador extra
21-30 jugadores: -2% por jugador extra
31+  jugadores: -3% por jugador extra
```

### Complementos propuestos

**Complemento 1: Gloria diferencial**
- Matar 1 jugador en grupo pequeño (1v2 o 1v3) = Gloria ×2
- El juego detecta si el jugador muerto estaba "outnumbered"
- Incentiva pelear en desventaja numérica

**Complemento 2: Recompensa de territorio por grupo pequeño**
- Capturar un territorio con grupo de <5 personas = bonus de recursos del territorio ×1.5 por 24h
- Incentiva tácticas de backcap (GW2 philosophy)

**Complemento 3: Separación de balance**
- Los Talentos Corrompidos (BASE_CONCEPT_v1) funcionan distinto en PvP vs PvE:
  - "Juramento del Berserker" en PvP: +30% daño (no 50%) para que no sea roto en 1v1
  - Los talentos en PvE mantienen sus valores originales
- No es gear separado — es tuneo por contexto de cada talento

**Complemento 4: El problema del zerg de todos modos importa**
- En territorio de guild, el gremio defensor tiene buff +20% en su territorio
- Ataca la asimetría: 20 atacantes vs 10 defensores en territorio propio = equilibrado
- Defenders advantage es estándar en todos los juegos de territorio

---

## 10. SISTEMA DE GREMIOS (MEJORADO)

### Estructura de rangos

| Rango | Permisos |
|-------|----------|
| Fundador | Todo + disolver gremio |
| Líder | Gestionar territorio, banco completo, guerras |
| Estratega | Declarar guerras, mover recursos de territorio |
| Capitán | Invitar/expulsar miembros, banco parcial |
| Miembro | Acceso a hideout, banco solo lectura |
| Recluta | Solo chatear en guild chat, no hideout |

### Progresión de gremio

```
Nivel 1 → (Guild EXP necesaria)
├─ Nivel 1: Fundación (5 miembros máx)
├─ Nivel 2: +10 miembros, desbloquea banco de guild (3 cofres)
├─ Nivel 3: +15 miembros, desbloquea crafting station en hideout
├─ Nivel 5: +20 miembros, primer territorio conquistable
├─ Nivel 8: +30 miembros, segundo territorio conquistable
└─ Nivel 10: +50 miembros (máximo), evento de guild semanal desbloqueado
```

**Cómo se gana Guild EXP:**
- Miembros completan dungeons: +50 GXEP por dungeon Dangerous
- Miembros participan en world boss: +100 GEXP
- Guild conquista territorio: +500 GEXP
- Miembros craftean gear T6+: +20 GEXP por item

### Cooldowns de miembro nuevo
- 3 días: no puede participar en guerras de territorio ni declarar
- 7 días: no puede acceder al banco de guild

---

## RESUMEN: LO QUE AGREGA ESTE DOCUMENTO

```
LOOP DIARIO   → Objetivo diario + actividad principal + guild activity
HABILIDADES   → Q/F/Sneak+clic/Shift+F · desbloqueadas por afinidad
DUNGEONS      → 3 tipos × dificultad · llave consumible · bonus semanal
MUNDO         → Safe → 4 Contested → 4 Dangerous → 12 territorios Black
ONBOARDING    → 5 horas progresivas · aprender jugando · elección de ramas con peso
GLORIA        → Reputación pura sin stats · rangos visibles · reset cada 90 días
SINKS         → Impuesto mercado + costes de guerra + mejoras de territorio + consumibles
WORLD BOSSES  → Miér/Vier · contribución guild · loot proporcional · mecánicas por fases
PvP BALANCE   → Gloria diferencial + recompensa backcap + tuneo Talentos por contexto
GREMIOS       → 6 rangos · progresión por niveles · cooldowns de nuevos miembros
```

---

_Este documento complementa BASE_CONCEPT_v1.md_
_Versión: 2.0 | Estado: PROPUESTA — pendiente validación_
_Fuentes: Wynncraft wiki, Albion wiki, OSRS wiki, GW2 wiki, Lost Ark, FFXIV_
