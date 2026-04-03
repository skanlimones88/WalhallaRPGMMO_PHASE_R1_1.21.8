# WALHALLA MMO — PLAN DE EJECUCIÓN
_Fecha: 2026-03-09_
_Estado: FASE 0 completada — repositorios de referencia clonados_

---

## DÓNDE ESTAMOS

### Trabajo completado
- ✅ **BASE_CONCEPT_v1.md** — concepto fundacional del juego (canon)
- ✅ **CONCEPT_UPGRADE_v2.md** — sistemas adicionales (loop diario, dungeons, gloria, onboarding)
- ✅ **Investigación de referentes** — Wynncraft, Albion, BDO, OSRS, GW2, FFXIV
- ✅ **Decisión de arquitectura** — construir custom, estudiar 3 repos de referencia
- ✅ **Repos clonados** en `C:\Users\alejandro\walhalla-mmo\references\`

### Repos de referencia clonados
```
references/
├── ValhallaMMO/     ← Athlaeos/ValhallaMMO (GPL-3.0)
│   Relevancia: Maven multi-módulo + NMS por versión + sistema RPG completo
│   Módulos clave: core/, skills/, persistence/, playerstats/, loot/
│
├── AuraSkills/      ← Archy-X/AuraSkills (GPL-3.0)
│   Relevancia: Mejor arquitectura de skills/habilidades, muy activo, Paper 1.21
│   Módulos clave: bukkit/ → ability/, mana/, damage/, storage/, user/
│
└── mcMMO/           ← mcMMO-Dev/mcMMO (GPL)
    Relevancia: Patrón de async data + dirty flags probado en producción
    Módulos clave: src/ → database/, skills/, core/
```

### Estado del proyecto WalhallaMMO
```
WalhallaMMO/
├── CANON/               ← Documentos de diseño (base sólida)
│   ├── BASE_CONCEPT_v1.md     ← LA BIBLIA del juego
│   ├── CONCEPT_UPGRADE_v2.md  ← Sistemas adicionales definidos
│   └── EXECUTION_PLAN.md      ← Este archivo
│
├── WalhallaCore/        ← Módulo principal (SOLO tiene pom.xml + YMLs, SIN Java)
├── WalhallaCombat/      ← Módulo de combate (SIN Java)
├── WalhallaZones/       ← Módulo de zonas (SIN Java)
├── WalhallaEconomy/     ← (no existe aún como módulo)
├── WalhallaGuilds/      ← Módulo de gremios (SIN Java)
└── ... (17 módulos sin source code Java)
```

**CRÍTICO:** El proyecto NO tiene código Java. Solo YMLs de config y POMs de Maven.
La tarea es construir el código desde cero.

---

## DECISIONES TÉCNICAS TOMADAS

### Stack tecnológico
- **Java 21** (Eclipse Adoptium JDK)
- **Paper 1.21.x** (target: 1.21.8 del servidor de prueba)
- **Maven multi-módulo** (estructura ya existe con pom.xml)
- **SQLite en dev → MySQL en prod**
- **Sin dependencias externas** excepto Paper API (no MythicLib, no MMOCore)

### Arquitectura de módulos
```
WalhallaCore     ← API interfaces + eventos custom + PlayerProfile + BranchSystem
WalhallaCombat   ← Depende de Core: weapon paths, daño, status effects
WalhallaZones    ← Depende de Core: Safe/Contested/Dangerous/Black, PvP flags
WalhallaMarket   ← Depende de Core: WCOIN/WCRAFT, mercado de jugadores
WalhallaCraft    ← Depende de Core: ramas de oficio, crafteo, reparación
WalhallaGuilds   ← Depende de Core: territorios, hideout, Prime Time
WalhallaDungeons ← Depende de Core: llaves, instancias, loot
WalhallaEvents   ← Depende de Core: world bosses, eventos de servidor
```

### Patrones de código a seguir
- **PlayerProfile:** UUID-keyed ConcurrentHashMap + dirty flags + async flush cada 5 min
- **Skills:** CooldownManager (in-memory) + ManaManager (in-memory) — NUNCA consulta DB en cast
- **Keybinds:** Q = PlayerDropItemEvent, F = PlayerSwapHandItemsEvent
- **Custom Events:** SkillCastEvent, BranchXPGainEvent, ZoneChangeEvent, etc.
- **Persistencia:** SQLite con HikariCP para connection pooling

---

## FASES DE IMPLEMENTACIÓN

### FASE 0 — Preparación (COMPLETADA)
- [x] Definir concepto base
- [x] Investigar referencias
- [x] Clonar repos de referencia
- [x] Definir arquitectura

### FASE 1 — WalhallaCore (PRÓXIMA)
**Objetivo:** El núcleo del que dependen todos los demás módulos.

Archivos a crear en `WalhallaCore/src/main/java/com/walhalla/core/`:

```
WalhallaCore.java               ← Plugin main class (JavaPlugin)
│
├── api/
│   ├── WalhallaAPI.java         ← Singleton de acceso global
│   ├── player/
│   │   ├── PlayerProfile.java   ← Datos del jugador (ramas, XP, afinidad)
│   │   └── Branch.java          ← Enum: GUERRERO, MAGO, TANQUE, etc.
│   ├── economy/
│   │   ├── WCoin.java           ← Moneda de combate
│   │   └── WCraft.java          ← Moneda de profesión
│   └── events/
│       ├── BranchXPGainEvent.java
│       ├── WeaponAffinityGainEvent.java
│       └── BranchSelectionEvent.java
│
├── managers/
│   ├── PlayerDataManager.java   ← Cache + dirty flags + async save
│   ├── BranchManager.java       ← Lógica de ramas (selección, validación, XP)
│   ├── WeaponPathManager.java   ← Afinidad de arma, desbloqueo de habilidades
│   └── EconomyManager.java      ← WCOIN y WCRAFT operations
│
├── listeners/
│   ├── PlayerListener.java      ← Join/Quit (load/save data)
│   └── WeaponListener.java      ← Detect weapon use → gain affinity
│
└── commands/
    └── WalhallaCommand.java     ← /walhalla admin command
```

**Criterio de "terminado":**
- Jugador se une → datos cargados async
- Jugador elige 4 ramas → guardado, irreversible
- Usar arma → afinidad sube
- `/walhalla info <player>` muestra profile

### FASE 2 — WalhallaCombat
- Weapon paths con habilidades desbloqueables
- Tipos de daño (IPS + elementos)
- Status effects (Bleed, Burning, Frozen, etc.)
- Elementos combinados

### FASE 3 — WalhallaZones
- Detección de zona por coordenadas WorldGuard o custom
- PvP flag (Contested opt-in, Dangerous/Black siempre)
- Muerte: drop de inventario + deterioro de gear
- Multiplicadores de XP/Fame por zona

### FASE 4 — WalhallaCraft + WalhallaMarket
- XP de oficio por acción (minar, talar, pescar, etc.)
- Sistema de reparación (HERRERO)
- Mercado de jugadores (WCOIN sink)
- Dual currency implementation

### FASE 5 — WalhallaGuilds + WalhallaDungeons
- Creación/gestión de gremio
- Territorios conquistables en zona Black
- Prime Time (ventana de ataque de 1h/día)
- Dungeons con llaves + sistema de tokens

### FASE 6 — WalhallaEvents
- World Bosses semanales
- Sistema de Gloria (ranking)
- Eventos de servidor

---

## QUÉ ESTUDIAR MAÑANA ANTES DE CODEAR

### En ValhallaMMO/core/src/main/java/me/athlaeos/valhallammo/
```
persistence/   ← Cómo guarda/carga datos de jugador
playerstats/   ← Cómo maneja stats del jugador
skills/        ← Cómo estructura el sistema de skills
event/         ← Qué custom events expone
```

### En AuraSkills/bukkit/src/main/java/.../auraskills/bukkit/
```
user/          ← PlayerProfile equivalent (cómo lo estructuran)
mana/          ← ManaManager implementation
damage/        ← Damage system
storage/       ← Async persistence
ability/       ← Skill/ability structure
```

### En mcMMO/src/main/java/.../mcmmo/
```
database/      ← Async dirty flags pattern
core/          ← PlayerProfile
skills/        ← Skill XP tracking
```

---

## SERVIDOR DE PRUEBA

```
Path: C:\WalhallaMMO-TestServer\
JAR: paper-1.21.8.jar
Java: C:\Program Files\Eclipse Adoptium\jdk-21.0.9.10-hotspot\bin\java.exe
RAM: 1GB-4GB (G1GC)
Arrancar: start.bat (o launch.json en Claude)
Plugins dir: C:\WalhallaMMO-TestServer\plugins\
```

Para testear: compilar módulo → copiar JAR a plugins/ → reiniciar servidor.

---

## CANON — DOCUMENTOS CLAVE

Los documentos canónicos están en `CANON/`. Los más importantes:

| Documento | Qué define |
|-----------|-----------|
| BASE_CONCEPT_v1.md | TODO el sistema de juego — la biblia |
| CONCEPT_UPGRADE_v2.md | Loop diario, dungeons, onboarding, gloria, world bosses |

**Regla:** Si hay contradicción entre cualquier otro documento y BASE_CONCEPT_v1.md, gana BASE_CONCEPT_v1.md.

---

_Plan creado: 2026-03-09_
_Próxima sesión: Estudiar repos de referencia → Iniciar Fase 1 (WalhallaCore)_
