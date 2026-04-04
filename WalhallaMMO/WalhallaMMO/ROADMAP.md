# WalhallaMMO — Roadmap to Premium Quality

> Last updated: 2026-04-04

## ¿Qué separa este plugin de los que cuestan dinero?

Se analizaron los tres plugins de referencia de la industria:
**AuraSkills** (Archy-X), **mcMMO** (mcMMO-Dev), **ValhallaMMO** (Athlaeos).

### Las 4 brechas críticas

| Brecha | Estado actual | Estado premium |
|--------|--------------|----------------|
| **Configurabilidad** | 7 `config.yml` vacíos, skills/quests hardcodeados en Java | Todo configurable via YAML sin recompilar |
| **Seguridad de datos** | Sin versioning de esquema, sin transacciones, single SQLite connection | Migrations framework, HikariCP, transacciones atómicas |
| **API para devs** | 5 managers, solo jugadores online, sin eventos | Events system, CompletableFuture, registry pattern |
| **UX y feedback** | Solo placeholders, sin leaderboards ni notificaciones | GUI de skills, leaderboards, notificaciones de unlock |

### Ventaja competitiva — Lo que ningún plugin de pago tiene

WalhallaMMO YA tiene lo que los demás no:

- ✅ **Sistema multi-branch** (4 combat + 5 profesiones simultáneas)
- ✅ **Economía integrada** WCoin/WCraft + Market + loop gather→craft→sell
- ✅ **Multiplicadores por zona** (SAFE 1.0x → CONTESTED 1.2x → DANGEROUS 1.5x → BLACK 2.0x)
- ✅ **Loop diario completo** — daily objectives + world bosses + gloria ranking
- ✅ **Arquitectura modular** — 17 módulos Maven intercambiables
- ✅ **Bridge BetonQuest bidireccional** — quests disparan eventos, eventos avanzan quests
- ✅ **Guild conquest** con territorios + prime time + anti-zerg

El problema no es el diseño — es que está encerrado en Java hardcodeado en vez de ser estable y configurable.

---

## Roadmap — 4 semanas al nivel premium

### Semana 1 — Estabilidad (sin esto no es releaseable)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/1

| Issue | Tarea |
|-------|-------|
| [#9](../../issues/9) | Migrar DatabaseManager a HikariCP + transacciones atómicas |
| [#19](../../issues/19) | Migrar MarketDatabase a HikariCP |
| [#15](../../issues/15) | Fix: WCOIN deducido antes del check de inventario en Market |
| [#16](../../issues/16) | Fix: doble claim de daily objetivo con spam de comando |

**Entregable:** El servidor puede correr con 50+ jugadores sin riesgo de corrupción de datos.

---

### Semana 2 — Configurabilidad (sin esto no es premium)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/2

| Issue | Tarea |
|-------|-------|
| [#11](../../issues/11) | Migrar quests hardcodeadas a `quests.yml` |
| [#12](../../issues/12) | Añadir multiplicadores para zonas CONTESTED y DANGEROUS |
| [#7](../../issues/7) | Fix: `registerPassiveFromProfile()` vacío — pasivos Mage nunca se activan |
| [#8](../../issues/8) | Fix: WorldBoss no emite `WalhallaMobKillEvent` |

**Entregable:** Un admin puede configurar quests, rewards y zonas sin tocar Java.

Pendiente adicional (no issue aún):
- Crear `skills.yml` con per-skill `enabled`, `xp_curve`, `rewards`, `unlock_level`
- Crear `messages.yml` con todos los strings hardcodeados → YAML traducible

---

### Semana 3 — API y Admin Tools (sin esto no es extensible)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/3

| Issue | Tarea |
|-------|-------|
| [#10](../../issues/10) | Fix: damage de Spells/Skills bypassa DamageListener |
| [#14](../../issues/14) | Fix: conquest sin validación de presencia de guild members |
| [#20](../../issues/20) | Fix: caché de DailyObjective no se invalida al cambiar de día |
| [#21](../../issues/21) | Fix: jugador puede estar en 2 parties simultáneamente |

**Entregable:** Sistemas cross-module consistentes + base para addon developers.

Pendiente adicional (no issue aún):
- Añadir event system: `BranchLevelUpEvent`, `DailyCompleteEvent`, `SkillUnlockEvent`
- Añadir `/walhalla data repair` para auditar y reparar integridad de DB
- Añadir `loadOfflineUserAsync(UUID)` → `CompletableFuture<PlayerProfile>`

---

### Semana 4 — UX Polish (esto es lo que se ve en screenshots)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/4

| Issue | Tarea |
|-------|-------|
| [#13](../../issues/13) | SkillEngine: añadir cast time + interrupción de skills |
| [#17](../../issues/17) | Boss: combatService null → daño vanilla sin balance |
| [#18](../../issues/18) | Boss: speed cap 1.0 hace inefectivo `speedMult` en fases |
| [#22](../../issues/22) | Boss: fases se saltan si `hpThreshold` sin orden descendente |
| [#23](../../issues/23) | WorldBoss: WCOIN perdido por redondeo en distribución |
| [#24](../../issues/24) | BossListener: `new Random()` por drop (predecible) |

**Entregable:** Bosses robustos + base para leaderboards y notificaciones de unlock.

Pendiente adicional (no issue aún):
- `/leaderboard [branch]` → GUI paginada top 10
- Notificación (title) al desbloquear habilidad nueva
- Action bar con XP ganado al matar mob
- Cooldown UI via BossBar o ActionBar

---

## Estado de issues por prioridad

### 🔴 Críticos (bugs que rompen gameplay o datos)
- [#7](../../issues/7) Pasivos Spells nunca se activan
- [#8](../../issues/8) WorldBoss no emite WalhallaMobKillEvent
- [#9](../../issues/9) DatabaseManager single connection
- [#15](../../issues/15) Market: WCOIN deducido antes del check de inventario
- [#16](../../issues/16) Daily: doble claim con spam

### 🟡 Alta prioridad
- [#10](../../issues/10) Damage pipeline bypass en Spells/Skills
- [#11](../../issues/11) Quests hardcodeadas en Java
- [#12](../../issues/12) Zone multipliers solo en BLACK
- [#17](../../issues/17) Boss: combatService null
- [#18](../../issues/18) Boss: speed cap inefectivo
- [#19](../../issues/19) MarketDatabase single connection

### 🔵 Media prioridad
- [#13](../../issues/13) SkillEngine sin cast time
- [#14](../../issues/14) Conquest sin validación de presencia
- [#20](../../issues/20) Daily cache stale al cambiar de día
- [#21](../../issues/21) Party: jugador en 2 parties
- [#22](../../issues/22) Boss fases sin orden
- [#23](../../issues/23) WCOIN rounding loss en World Boss

### ⚪ Baja prioridad
- [#24](../../issues/24) BossListener: weak RNG

---

## Comparación con plugins premium

| Sistema | AuraSkills | mcMMO | ValhallaMMO | **WalhallaMMO** |
|---------|-----------|-------|-------------|-----------------|
| Config depth | 15+ YAMLs | 15+ YAMLs | Multi-YAML | **7 vacíos** → fix S2 |
| Data safety | fixInvalidData(), timeouts | HikariCP | Manual | **ninguno** → fix S1 |
| Async loading | Caffeine AsyncCache | Single thread | In-memory | **sync bloqueante** → fix S1 |
| Admin tools | Storage commands | PlayerDebug | Basic | **8 básicos** → fix S3 |
| Multi-branch | ❌ | ❌ | ❌ | ✅ |
| Economía integrada | ❌ | ❌ | parcial | ✅ |
| Zone multipliers | ❌ | ❌ | ❌ | ✅ (parcial) |
| Daily loop nativo | ❌ | ❌ | ❌ | ✅ |
| Modular (Maven) | parcial | monolítico | multi-versión | ✅ 17 módulos |
| BetonQuest bridge | ❌ | ❌ | ❌ | ✅ |

**Conclusión:** El diseño ya supera a la competencia. Las 4 semanas cierran las brechas técnicas que impiden el release.
