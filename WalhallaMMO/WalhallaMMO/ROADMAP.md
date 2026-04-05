# WalhallaMMO — Roadmap to Premium Quality

> Last updated: 2026-04-04 (rev 2 — interaction analysis completo)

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

## Brecha oculta: "Carne con mermelada" — sistemas que se rompen al combinarse

Encontrados 14 puntos de conflicto cross-system. Los más críticos:

| # | Combinación | Problema |
|---|-------------|---------|
| [#47](../../issues/47) | elite + BLACK + streak + party | ×6.125 XP sin cap → inflación |
| [#54](../../issues/54) | ZoneEncounterDirector + elite tag + BLACK | ×4.59x XP explotable en encounters propios |
| [#55](../../issues/55) | AoE spells + Party | Hechizos de área matan a party members |
| [#56](../../issues/56) | fuego_muro + BLACK zone | Spawna Blazes sin registrar → free XP farm |
| [#48](../../issues/48) | Boss kill + daily | Avanza KILL_BOSS y KILL_MOB simultáneamente |
| [#52](../../issues/52) | AntiZerg + Dungeon/Territory | Penaliza grupos legítimos de 5 con -15% daño |
| [#59](../../issues/59) | Dungeon complete + Gloria | Gloria definida pero nunca otorgada en dungeons |
| [#60](../../issues/60) | DungeonManager + Party | Arrastra party members al dungeon sin consentimiento |
| [#58](../../issues/58) | Territory conquest + benefits | Conquista es cosmética — 0 beneficio mecánico |

> Patrón común: cada sistema tiene su propia lógica correcta. El bus de integración
> (`IntegrationBus` / `WalhallaMobKillEvent`) conecta todo pero no tiene un árbitro
> central que ponga caps globales ni filtre conflictos cross-module.

---

## Roadmap — 4 semanas al nivel premium

### Semana 1 — Estabilidad (sin esto no es releaseable)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/1 — **6 open, 2 closed**

| Issue | Tarea |
|-------|-------|
| [#9](../../issues/9) | Migrar DatabaseManager a HikariCP + transacciones atómicas |
| [#19](../../issues/19) | Migrar MarketDatabase a HikariCP |
| ~~[#15](../../issues/15)~~ | ~~Market: WCOIN antes del check~~ ✅ **Fixed** (commit 619a12e) |
| ~~[#16](../../issues/16)~~ | ~~Daily: doble claim con spam~~ ✅ **Fixed** (commit 619a12e) |
| [#25](../../issues/25) | Fix: XPManager overflow int→long en niveles altos |
| [#26](../../issues/26) | Fix: ConcurrentModificationException en StatusEffectManager |
| [#28](../../issues/28) | Fix: NPE en QuestManager si jugador desconecta durante async |
| [#34](../../issues/34) | Fix: ArrayIndexOutOfBounds en DamageCalculator si affinity tier > 5 |

**Entregable:** El servidor puede correr con 50+ jugadores sin riesgo de corrupción de datos.

---

### Semana 2 — Configurabilidad (sin esto no es premium)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/2 — **7 open, 2 closed**

| Issue | Tarea |
|-------|-------|
| [#11](../../issues/11) | Migrar quests hardcodeadas a `quests.yml` |
| [#12](../../issues/12) | Añadir multiplicadores para zonas CONTESTED y DANGEROUS |
| ~~[#7](../../issues/7)~~ | ~~Fix: pasivos Mage~~ ✅ **Fixed** (commit 619a12e) |
| ~~[#8](../../issues/8)~~ | ~~Fix: WorldBoss no emite evento~~ ✅ **Fixed** (commit 619a12e) |
| [#56](../../issues/56) | Fix: fuego_muro spawna Blazes sin registrar — exploit XP |
| [#51](../../issues/51) | Fix: STICK/BLAZE_ROD cuentan como STAFF — validar weapon_id |
| [#29](../../issues/29) | Fix: mods aplicables a cualquier ítem sin validar weapon_id |

**Entregable:** Un admin puede configurar quests, rewards y zonas sin tocar Java. Exploits de farm cerrados.

Pendiente adicional (no issue aún):
- Crear `skills.yml` con per-skill `enabled`, `xp_curve`, `rewards`, `unlock_level`
- Crear `messages.yml` con todos los strings hardcodeados → YAML traducible

---

### Semana 3 — API y Admin Tools (sin esto no es extensible)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/3 — **20 open, 1 closed**

Issues clave (ver milestone para lista completa):

| Issue | Tarea |
|-------|-------|
| [#10](../../issues/10) | Fix: damage de Spells/Skills bypassa DamageListener |
| [#14](../../issues/14) | Fix: conquest sin validación de presencia de guild members |
| [#20](../../issues/20) | Fix: caché de DailyObjective no se invalida al cambiar de día |
| ~~[#21](../../issues/21)~~ | ~~Party: jugador en 2 parties~~ ✅ **Fixed** (commit 619a12e) |
| [#54](../../issues/54) | Fix: ZoneEncounterDirector elite tag → ×4.59x XP exploit |
| [#55](../../issues/55) | Fix: AoE spells dañan party members |
| [#57](../../issues/57) | Fix: GloriaManager rank-up con igualdad exacta |
| [#59](../../issues/59) | Fix: Dungeon completion no otorga Gloria |
| [#60](../../issues/60) | Fix: DungeonManager arrastra party members sin consentimiento |

**Entregable:** Sistemas cross-module consistentes + exploits de interacción cerrados.

Pendiente adicional (no issue aún):
- Añadir event system: `BranchLevelUpEvent`, `DailyCompleteEvent`, `SkillUnlockEvent`
- Añadir `/walhalla data repair` para auditar y reparar integridad de DB
- Añadir `loadOfflineUserAsync(UUID)` → `CompletableFuture<PlayerProfile>`
- Cap global de multiplicadores en `WalhallaMobKillEvent` (árbitro central)

---

### Semana 4 — UX Polish (esto es lo que se ve en screenshots)
**Milestone:** https://github.com/ajsarage/walhalla-mmo/milestone/4 — **14 open, 1 closed**

Issues clave (ver milestone para lista completa):

| Issue | Tarea |
|-------|-------|
| [#13](../../issues/13) | SkillEngine: añadir cast time + interrupción de skills |
| [#17](../../issues/17) | Boss: combatService null → daño vanilla sin balance |
| [#18](../../issues/18) | Boss: speed cap 1.0 hace inefectivo `speedMult` en fases |
| ~~[#23](../../issues/23)~~ | ~~WorldBoss WCOIN rounding~~ ✅ **Fixed** (commit 619a12e) |
| [#47](../../issues/47) | Cap global: multiplicadores de recompensa apilados sin límite |
| [#58](../../issues/58) | DESIGN: Territory ownership sin beneficio mecánico |

**Entregable:** Bosses robustos + UX de guild/territorio + leaderboards.

Pendiente adicional (no issue aún):
- `/leaderboard [branch]` → GUI paginada top 10
- Notificación (title) al desbloquear habilidad nueva
- Action bar con XP ganado al matar mob
- Cooldown UI via BossBar o ActionBar

---

## Estado de issues por prioridad

> Total: **60 issues** (#7-#60). Cerrados por Codex commit 619a12e: #7, #8, #15, #16, #21, #23.

### 🔴 Críticos (bugs que rompen gameplay o datos)
- ~~[#7](../../issues/7)~~ ✅ Pasivos Spells — **fixed**
- ~~[#8](../../issues/8)~~ ✅ WorldBoss evento — **fixed**
- [#9](../../issues/9) DatabaseManager single connection
- ~~[#15](../../issues/15)~~ ✅ Market WCOIN antes del check — **fixed**
- ~~[#16](../../issues/16)~~ ✅ Daily doble claim — **fixed**
- [#25](../../issues/25) XPManager overflow int→long
- [#26](../../issues/26) ConcurrentModificationException en StatusEffects
- [#34](../../issues/34) ArrayIndexOutOfBounds en DamageCalculator

### 🟡 Alta prioridad
- [#10](../../issues/10) Damage pipeline bypass Spells/Skills
- [#11](../../issues/11) Quests hardcodeadas en Java
- [#12](../../issues/12) Zone multipliers solo en BLACK
- [#17](../../issues/17) Boss: combatService null
- [#18](../../issues/18) Boss: speed cap inefectivo
- [#19](../../issues/19) MarketDatabase single connection
- [#47](../../issues/47) Multiplicadores apilados sin cap global
- [#54](../../issues/54) ZoneEncounter elite tag → ×4.59x XP exploit
- [#55](../../issues/55) AoE spells dañan party members
- [#56](../../issues/56) fuego_muro → free XP farm

### 🔵 Media prioridad
- [#13](../../issues/13) SkillEngine sin cast time
- [#14](../../issues/14) Conquest sin validación de presencia
- [#20](../../issues/20) Daily cache stale
- [#48](../../issues/48) Boss kill avanza 2 quest types
- [#52](../../issues/52) AntiZerg penaliza dungeon party
- [#57](../../issues/57) Gloria rank-up exact equality
- [#59](../../issues/59) Dungeon completion sin Gloria
- [#60](../../issues/60) DungeonManager arrastra party sin consentimiento

### ⚪ Baja prioridad / Diseño
- [#24](../../issues/24) BossListener: weak RNG
- [#40](../../issues/40) Economía sin base (WCOIN/kill no definido)
- [#41](../../issues/41) Skill tree agotado a nivel 15
- [#43](../../issues/43) Power gap 1.76x aplasta nuevos
- [#44](../../issues/44) Sin endgame real (nivel 50+)
- [#45](../../issues/45) Daily loop demasiado simple
- [#58](../../issues/58) Territory sin beneficio mecánico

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
