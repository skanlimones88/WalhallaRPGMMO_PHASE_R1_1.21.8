# WALHALLA MMO — CONCEPT UPGRADE v1
_Fecha: 2026-03-09 | Basado en: Albion Online, Warframe, PoE2, Lost Ark, RuneScape, plugins Minecraft top_

---

## RESUMEN EJECUTIVO

El canon actual de WalhallaMMO tiene una base sólida (Albion + Warframe como referencias), pero varios sistemas están diseñados de forma superficial. Este documento propone mejoras concretas sistema por sistema, con inspiración directa de los mejores MMOs actuales, ordenadas por impacto vs complejidad.

---

## 1. SISTEMA DE PROGRESIÓN — DOBLE CAPA DE NIVEL

### Problema actual
Un solo nivel de personaje hace que toda la progresión converja en un número. El jugador siente que al maxear "terminó".

### Solución: Separar Player Level de Mastery Rank (Warframe)

**Player Level (1–50):** Nivel del personaje activo. Sube con XP de combate, profesiones, quests.

**Mastery Rank (1–30):** Nivel de cuenta permanente. Nunca baja. Sube con:
- Llevar un arma al nivel máximo: +3,000 MP
- Primera muerte de cada boss: +500 MP
- Completar un dungeon por primera vez: +500 MP
- Completar el árbol de una profesión: +1,000 MP
- Completar todas las quests de una zona: +1,000 MP

**Beneficios de Mastery Rank:**
- MR 5: Acceso a armas T4+
- MR 10: Slot de trading adicional, más standing diario con facciones
- MR 15: Acceso a zonas Dangerous sin penalización inicial
- MR 20: Slot de arma secundaria desbloqueado
- MR 25: Acceso a mobs Eximus elite
- MR 30: "True Master" — título + acceso al endgame completo

**Tests de MR** para avanzar cada 5 rangos (inspirado en Warframe): un reto único que prueba un sistema diferente. Falla → 24h cooldown.

---

## 2. SISTEMA DE ARMAS — MOD CAPACITY + POLARITY (Warframe)

### Problema actual
WalhallaWeaponMods es un stub vacío. Las armas no tienen profundidad de customización.

### Solución: Sistema Capacity/Drain/Polarity

Cada arma tiene:
- **ModCapacity**: 30 base (duplicable con "Catalizador de Orokin" — item raro)
- **8 slots de mod**, cada uno con una polaridad (o sin polaridad)
- **Polaridades**: ROJA (daño), AZUL (defensiva), VERDE (velocidad), GRIS (sin polaridad)

Cada mod tiene:
- **drainCost**: coste base en capacidad
- **polarity**: una de las 4
- **stats**: efectos concretos (daño +30%, crit +15%, velocidad +20%, etc.)

**Cálculo de coste final:**
```
polarity match   → drain = ceil(drainCost / 2)   ← 50% descuento
sin polaridad    → drain = drainCost              ← coste normal
polarity mismatch → drain = ceil(drainCost * 1.25) ← 25% penalización
```

**Forma (item raro de dungeon):** Cambia la polaridad de un slot a la que quieras, pero resetea el nivel del arma a 0. El jugador elige re-levelear para optimizar. Loop de progresión voluntario y profundo.

**Tipos de mods especiales:**
- **Mods Corrompidos**: Bonus enorme + penalización enorme (e.g. +60% daño, -40% velocidad de ataque). Para builds arriesgadas.
- **Mods de Pesadilla**: Doble beneficio moderado (e.g. +Vida Y +Escudo). Drops exclusivos de contenido difícil.
- **Mods Umbra**: Se potencian en conjunto (set bonus al usar 3+ del mismo set).
- **Riven Mods**: Stats completamente aleatorios. Solo para un arma específica. Las armas menos usadas tienen mayor "Disposition" = stats potencialmente más altos.

---

## 3. SISTEMA DE DAÑO — TIPOS + STATUS EFFECTS (Warframe)

### Problema actual
El combat probablemente usa daño genérico sin tipos ni estados.

### Solución: IPS + Elementos + Combinados

**Daño Físico (IPS):**
| Tipo | Fuerte vs | Status Effect |
|------|-----------|---------------|
| BLUDGEONING (Impacto) | Escudos | Stagger: interrumpe la acción del enemigo |
| PIERCING (Perforación) | Armadura | Weakness: -30% daño del enemigo por 6s |
| SLASHING (Corte) | Vida | Bleed: DoT que ignora armadura (muy fuerte) |

**Elementos Base (4):**
| Elemento | Fuerte vs | Status Effect |
|----------|-----------|---------------|
| FIRE | No-muertos | Burning: DoT + reduce armadura |
| FROST | Escudos | Frozen: slow + CC |
| LIGHTNING | Grupos | Chain: daño AoE a enemigos cercanos |
| POISON | Cualquiera | Poison: DoT stackeable, bypasea escudos |

**Elementos Combinados** (automáticos al equipar 2 elementos en el mismo arma):
| Combinación | Resultado | Especialidad |
|-------------|-----------|--------------|
| FIRE + FROST | BLAST | Stagger masivo en área |
| FIRE + LIGHTNING | RADIATION | Enemigos se atacan entre sí |
| FIRE + POISON | GAS | AoE veneno en área |
| FROST + LIGHTNING | MAGNETIC | -75% escudo máximo del objetivo |
| FROST + POISON | VIRAL | +100% daño recibido en vida durante 12s |
| LIGHTNING + POISON | CORROSIVE | Stack para destruir armadura permanentemente |

**Regla:** Solo puedes tener UN elemento combinado por arma. La elección define el archetype del arma.

---

## 4. SKILL TREES — NODOS INCOMPATIBLES + TALENTOS CORROMPIDOS

### Problema actual
El árbol de talentos actual tiene 9 talentos lineales sin divergencia real.

### Solución: Incompatibles + Double-Edge Talents

**Tipos de dependencias entre nodos (MMOCore-inspired):**
- **Strong parent**: debes tener X nivel en TODOS estos nodos para desbloquear
- **Soft parent**: debes tener X nivel en AL MENOS UNO
- **Incompatible**: si desbloqueas este nodo, el otro queda PERMANENTEMENTE bloqueado

Ejemplo de árbol Guerrero con incompatibles:
```
[Fuerza Base] ──→ [Devastador] (incompatible con Velocista)
                └→ [Velocista] (incompatible con Devastador)

[Devastador]: +40% daño por ataque, -20% velocidad de ataque
[Velocista]: +30% velocidad de ataque, -15% daño por ataque
```

**Talentos Corrompidos** (inspirado en Warframe Corrupted Mods — desbloqueo endgame):
| Talento | Bonus | Penalización |
|---------|-------|--------------|
| Juramente del Berserker | +50% daño cuerpo a cuerpo | -40% defensa |
| Cañón de Cristal | +60% daño de hechizos | -50% vida máxima |
| Trance de Combate | +25% velocidad de ataque | -30% duración de habilidades |
| Mente Aguda | +45% duración de efectos | -35% área de habilidades |
| Maestría del Dolor | +70% daño al 20% de vida | -60% regeneración de vida |

---

## 5. HECHIZOS — SISTEMA TRIPOD (Lost Ark)

### Problema actual
Los hechizos probablemente son fijos sin opciones de personalización.

### Solución: 3 Tiers de Upgrade por Hechizo

Cada hechizo tiene 3 filas de upgrades (Tripods). En cada fila eliges UNA opción:

**Ejemplo — Hechizo "Bola de Fuego":**
```
Tier 1 (nivel 4):    [+15% daño]  O  [+20% velocidad de lanzamiento]  O  [-10% costo de mana]
Tier 2 (nivel 7):    [+25% área]  O  [Aplica Burning al impactar]       O  [Divide en 3 proyectiles]
Tier 3 (nivel 10):   [AoE estático → AoE en movimiento] O [Perfora objetivos] O [Crea muro de fuego]
```

Los Skill Points son limitados (ganados por nivel). El jugador decide cuáles hechizos priorizar y qué Tripods elegir. Las mismas clases con distintos Tripods juegan completamente diferente.

**Gear con Tripod Bonuses** (endgame): Items que dan nivel +1 a un Tripod específico. Buscar el gear correcto es progresión de endgame.

---

## 6. FACCIONES — SISTEMA SYNDICATES (Warframe)

### Problema actual
No existe sistema de facciones definido.

### Solución: 4 Facciones con Alianzas/Enemistades

**Las 4 Facciones:**
- **Orden de la Forja** (comerciantes/crafteros)
- **Guardianes del Yermo** (exploradores/zonas peligrosas)
- **Hermandad Arcana** (magos/estudiosos)
- **Garra del Norte** (guerreros/combate)

**Relaciones:**
```
Forja ↔ aliada con Arcana
Yermo ↔ aliado con Garra
Forja ↔ enemiga de Garra
Arcana ↔ enemiga de Yermo
```

Ganar Standing con una facción aliada → pequeño bonus en la aliada
Ganar Standing con una facción enemiga → penalización en la otra

**Daily Standing Cap:** Límite diario de standing ganado. Incentiva login diario sin permitir catch-up instantáneo.

**Rangos de facción (0-5):** Cada rango desbloquea:
- Recetas exclusivas de crafteo
- Mods de habilidades exclusivos por facción
- Acceso a zonas o contenido restringido
- Cosméticos únicos

---

## 7. ZONAS — MULTIPLICADORES CALIBRADOS (Albion Online)

### Mejora al sistema actual

El canon actual tiene Safe/Contested/Dangerous/Black. Calibrar con multiplicadores reales:

| Zona | PvP | Loot en muerte | Fame x | Loot x | Economy |
|------|-----|----------------|--------|--------|---------|
| Safe (Azul) | No | Knockdown | ×2.1 | ×1.25 | WCOIN base |
| Contested (Amarilla) | Opt-in | Knockdown + algo de inventario | ×2.4 | ×1.33 | WCOIN ×1.2 |
| Dangerous (Roja) | Sí | Inventario completo | ×3.3 | ×2.25 | WCOIN ×1.8 |
| Black | Sí (full-loot) | Todo: gear + inventario | ×4.2 | ×2.6 | WCOIN ×2.5 |

**Item Power Softcap en zona Safe/Contested:**
Si llevas gear de tier muy alto a zonas seguras, el bonus de IP se reduce al 20% del exceso. Nivela el campo en contenido inicial sin destruir la ventaja de progresión en zonas duras.

**Disarray Anti-Zerg** (Albion): En grupos de 15+ jugadores, cada uno recibe un debuff acumulativo de -1% daño/CC por jugador extra. Fuerza estrategia y composición en lugar de números brutos.

---

## 8. SISTEMA DE LOOT — RELIQUIAS COOPERATIVAS (Warframe Void Relics)

### Propuesta nueva

Los dungeons/bosses no dropean items directamente. Dropean **Reliquias** de 4 tiers:

| Tier | Fuente |
|------|--------|
| Común | Mobs normales, quests simples |
| Raro | Elites, dungeons nivel medio |
| Épico | Bosses, dungeons difíciles |
| Legendario | World bosses, contenido endgame |

Para **abrir una Reliquia**, el jugador debe completar una **Fractura** (misión especial corta). Al terminar, si están en party de 2-4:
- Cada jugador ve la reward de su propia Reliquia
- Puede elegir la suya O la de cualquier compañero
- Crea dinámica cooperativa genuina: "Yo tengo el legendario que tú necesitas"

**Refinamiento**: Gastar "Fragmentos del Vacío" (recurso farming) para mejorar la Reliquia y aumentar la probabilidad de drops raros.

---

## 9. ECONOMÍA — BLACK MARKET LOOP (Albion Online)

### Propuesta: Conectar crafters con drops de mobs

**El problema sin esto:** Los crafteros fabrican sin saber qué quiere el mercado. Los drops de mobs son completamente separados del crafting.

**La solución:**

Un NPC "El Mercado Oscuro" en la ciudad principal:
- Genera automáticamente órdenes de compra de items según la actividad de los jugadores
- Si muchos jugadores matan mobs en Zonas Dangerous, se generan buy orders para armor drops de ese tier
- Los crafteros venden al Mercado Oscuro → sus items entran al loot pool de mobs
- Cuando un mob muere, tiene chance de dropear items que fueron vendidos al Mercado Oscuro

**Loop completo:**
```
Jugadores cazan mobs → generan demanda →
Crafteros producen para el Mercado Oscuro →
Items craftados se vuelven drops de mobs →
Jugadores cazan mobs para obtener drops →
```

Esto hace que la economía sea self-sustaining sin necesidad de admin.

---

## 10. PROFESIONES — SLAYER TASK SYSTEM (RuneScape)

### Adición nueva: Maestro de Contratos

Un NPC "Maestro de Contratos" en cada zona asigna tareas diarias/semanales:

- "Mata 30 esqueletos de nivel 15-20 en la zona Contested"
- "Recolecta 50 hierbas de Espino en Zonas Dangerous"
- "Pesca 20 peces de aguas profundas en la zona del río norte"

**Solo los mobs del tier correcto de Slayer level dropean ciertos materiales especiales.**

Esto fuerza variety en el combat loop y hace que cada zona/mob sea relevante en algún punto de la progresión.

**Slayer Level** sube independientemente con cada tarea completada. Desbloquea:
- Acceso a mobs de elite con drops exclusivos
- Multiplicadores de loot en tareas de alto nivel
- Cosméticos y títulos únicos

---

## 11. MOBS ELITE — EXIMUS UNITS (Warframe)

### Propuesta: Elites con mecánicas activas

Los mobs elite actuales probablemente son "más vida y más daño". En lugar de eso:

**Tipos de Eximus:**
| Tipo | Mecánica activa |
|------|----------------|
| Drenador de Energía | Reduce el mana del jugador al estar cerca |
| Guardián | Proyecta escudo sobre aliados cercanos (hay que matarlo primero) |
| Ártico | Crea zona de ralentización AoE que persiste 10s |
| Arsonista | Deja rastro de fuego al caminar |
| Choque | AoE eléctrico que se encadena entre jugadores |
| Espectral | Inmune a daño físico (solo mágico) |

**Overguard:** Los mobs Eximus tienen una capa de HP adicional (Overguard) que los hace inmunes a CC hasta que se agota. Requiere daño sostenido antes de poder debuffarlos.

---

## 12. DUNGEONS — INSTANCIAS ESCALABLES (Warframe Steel Path)

### Mejora al sistema actual

**Modo Normal:** Para jugadores en progresión. Drops de Reliquias Comunes y Raras.

**Steel Path (Modo Duro):**
- Desbloqueable tras completar todas las zonas en modo Normal
- Todos los enemigos: +100% vida/armadura/escudo
- Eximus density masivamente aumentada
- Drops exclusivos: "Esencia de Acero" (moneda especial)
- La Esencia de Acero se intercambia con un NPC especial por items únicos que no existen en otro lugar

---

## RESUMEN DE PRIORIDADES DE IMPLEMENTACIÓN

| # | Sistema | Impacto | Complejidad | Fase |
|---|---------|---------|-------------|------|
| 1 | Mod Capacity/Drain/Polarity (WeaponMods) | ★★★★★ | Media | Core → Combat |
| 2 | Damage Types + Status Effects | ★★★★★ | Media | Combat |
| 3 | Nodos Incompatibles en Skill Trees | ★★★★☆ | Baja | Skills |
| 4 | Talentos Corrompidos | ★★★★☆ | Baja | Skills |
| 5 | Mastery Rank separado | ★★★★☆ | Media | Core |
| 6 | Tripod System en Spells | ★★★★☆ | Media | Spells |
| 7 | Facciones con Syndicates | ★★★☆☆ | Media | Nueva |
| 8 | Reliquias Cooperativas | ★★★☆☆ | Media | Dungeons |
| 9 | Elementos Combinados (automático) | ★★★★☆ | Baja | Combat |
| 10 | Eximus Elite Units | ★★★☆☆ | Media | Bosses/Combat |
| 11 | Slayer/Task Master | ★★★☆☆ | Baja | Professions |
| 12 | Black Market Loop | ★★★☆☆ | Alta | Market/Economy |
| 13 | Zone IP Softcap | ★★★☆☆ | Baja | Zones |
| 14 | Disarray Anti-Zerg | ★★★☆☆ | Baja | Combat/Party |
| 15 | Steel Path / Hard Mode | ★★★☆☆ | Media | Dungeons |

---

## LO QUE NO CAMBIA (respetando el canon existente)

- ✅ 4 ramas de combat: GUERRERO, MAGO, TANQUE, CAZADOR
- ✅ Progresión por uso (Albion-style) como base
- ✅ RPGMenu como autoridad única de UI
- ✅ Core como autoridad de validación
- ✅ Economía dual WCOIN / WCRAFT
- ✅ Sistema de zonas Safe/Contested/Dangerous/Black
- ✅ Party de hasta 4 jugadores con XP compartido
- ✅ Selección de 4 ramas en onboarding (irreversible)
- ✅ Estamina como gate de combate físico
- ✅ Mana como recurso mágico separado

---

_Documento generado tras research de: Albion Online (wiki oficial 2025), Warframe (wiki oficial 2025), Path of Exile 2, Lost Ark, RuneScape, MythicMobs, MMOCore, AuraSkills, mcMMO._
