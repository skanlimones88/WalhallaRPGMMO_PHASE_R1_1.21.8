# WALHALLA MMO — CANON AUDIT v1
_Fecha: 2026-04-16 (actualizado post-análisis de código completo)_
_Codebase: 271 archivos Java, ~47k LOC, 17 módulos_

---

## RESUMEN EJECUTIVO

El CANON (BASE_CONCEPT_v1 + CONCEPT_UPGRADE_v2) está **significativamente desactualizado**.
El código ya implementó y resolvió la mayoría de los gaps que el CANON nunca definió.
El problema real es el inverso: **el código avanzó más allá del CANON**, dejando sistemas enteros sin documentar.

---

## 🟢 GAPS DEL CANON QUE EL CÓDIGO YA RESOLVIÓ

Estos problemas ya no existen. El código tomó las decisiones.

| Gap original | Resolución en código |
|---|---|
| Curva de XP / niveles de rama | 50 niveles por rama, XPManager con anti-grinding y hard caps |
| Paths de TANQUE y CAZADOR | Subramas: TANQUE → Guardian/Rompemuroms; CAZADOR → Francotirador/Trampa |
| Mecanismo de equipar elementos | WalhallaWeaponMods — 20 modificadores de arma vía sistema de mods |
| Skills sin documentar | 35 skills en SkillRegistry + 17 spells en SpellRegistry (4 escuelas) |
| Tipos de dungeon 2 y 3 | Tipo 1 (Layout), Tipo 2 (Static), Tipo 3 (Tower) — los 3 implementados |
| WCRAFT tradeable? | No tradeable — separado por diseño, EconomyManager lo trata como moneda personal |
| Q-keybind conflicto con drop | SkillEngine cancela PlayerDropItemEvent y retorna el ítem — resuelto |
| Disarray técnico | AntiZergManager — detección por faction en radio configurable |
| Onboarding skip para returning players | PlayerDataManager con `isFirstJoin()` + re-fire del evento para players sin ramas |

---

## 🔴 SISTEMAS EN CÓDIGO SIN CANON (documentar o decidir)

El código implementó cosas que no están en el CANON. Hay que decidir: ¿son canon o hay que revertirlos?

### 1. INTRAMUROS — 5ª zona no documentada
- El CANON define 4 zonas: Safe, Contested, Dangerous, Black.
- El código tiene una **5ª zona: INTRAMUROS** (100% protected, dentro de la ciudad principal).
- Actualmente: ZoneType enum tiene `INTRAMUROS, SAFE, CONTESTED, DANGEROUS, BLACK`.
- **Acción necesaria:** Añadir INTRAMUROS al CANON como zona 0 (la ciudad hub).

### 2. Sistema de Prestigio
- PlayerProfile tiene un campo `prestigeLevel`.
- No hay ninguna mención en el CANON de reset/prestigio.
- **Acción necesaria:** Definir qué es el prestigio (¿reset de ramas con cosmético? ¿hard endgame?) o eliminar el campo si fue prematuro.

### 3. Combo System (ComboTracker)
- El CANON no menciona un sistema de combo.
- El código tiene ComboTracker con multiplicador exponencial (más hits seguidos = más daño).
- **Acción necesaria:** Documentar en CANON o ajustar si el diseño de combate no lo quería.

### 4. Level-gap protection en PvP
- Si un jugador tiene 15+ niveles de ventaja sobre otro, el daño se capea al 50%.
- Protección anti-bullying para jugadores nuevos (< 10 horas de juego también protegidos).
- **Acción necesaria:** Añadir al CANON en sección de Balance PvP.

### 5. Recipe Mastery (bonus output por receta repetida)
- Los herreros/artesanos obtienen bonus de output al craftear la misma receta muchas veces.
- No está en el CANON de economía.
- **Acción necesaria:** Documentar como feature de progresión de oficio.

### 6. Spell Scroll Items (consumibles de hechizo)
- SpellScrollItem = ítem consumible que lanza un hechizo al usarlo.
- Alternativa al sistema de keybinds (Q/F/Sneak/Shift+F).
- El CANON solo define el sistema de keybinds, no los scrolls.
- **Acción necesaria:** Decidir si los scrolls son una feature real o un artefacto de desarrollo.

---

## 🟡 CONTRADICCIONES CANON vs CÓDIGO

### 7. CAZADOR: combate o oficio
- CANON Sección 7 dice CAZADOR provee "pieles" para gear de cuero.
- En código, CAZADOR es **puramente combate** (subramas Francotirador + Trampa).
- Las pieles vienen de mob drops, no de una mecánica especial de CAZADOR.
- **Resolución:** El código tiene razón. Actualizar CANON Sección 7 — CAZADOR no provee pieles como oficio; las pieles son drops de mobs que cualquiera puede recoger.

### 8. Guild level 4 faltante
- CONCEPT_UPGRADE_v2 lista progresión: 1 → 2 → 3 → **5** → 8 → 10 (sin nivel 4).
- El código en GuildManager tiene niveles 1-10 sin el salto.
- **Resolución:** Definir nivel 4 explícitamente en el CANON.

---

## 🔵 GAPS MENORES AÚN ABIERTOS

### 9. Timezone para reset diario
- "Objetivo diario reseta a medianoche" — DailyObjectiveManager usa server time.
- No hay config de timezone en config.yml.
- Impacto bajo pero afecta experiencia del jugador (Bolivia = UTC-4).

### 10. Hora de spawn de World Bosses
- El código tiene el spawn en días fijos (miércoles/viernes) pero sin hora definida.
- WorldBossManager espera `spawn-time-hour` en config.yml pero no está documentado en CANON.

### 11. Gloria leaderboard cross-season
- GloriaManager resetea cada 90 días.
- El código guarda un `hall_of_fame` table en SQLite para histórico, pero el CANON no lo define explícitamente.

### 12. Party persistence
- PartyManager es in-memory only — no sobrevive reinicios del servidor.
- No es un gap de CANON, es un gap de implementación.

---

## ❌ TODAVÍA NO IMPLEMENTADO (próximas fases)

| Sistema | Estado |
|---|---|
| Skill lambdas individuales | SkillEngine framework listo, contenido de cada skill pendiente |
| Boss phase mechanics | BossPhase definido, transición y ataques por fase pendiente |
| Dungeon Type 1 layout algorithm | Manager existe, algoritmo de generación procedural incompleto |
| NPC quest givers (UI) | Quests funcionan internamente, UI de NPC no implementada |
| Dungeon token merchant (UI) | TokenManager existe, GUI de mercader pendiente |
| World boss enrage mechanics | Timer existe, daño de enrage no wired |
| Territory capture flow (PvP) | TerritoryManager existe, mecánica de captura no implementada |
| Prime Time windows | GuildManager tiene el concepto, scheduler no implementado |

---

## PRIORIDAD DE ACCIÓN

### Actualizar CANON (documentar lo que ya existe):
1. Añadir INTRAMUROS como zona 0
2. Resolver CAZADOR combat-only (pieles = mob drops)
3. Documentar Combo System
4. Documentar level-gap PvP protection
5. Definir guild nivel 4
6. Decidir sobre Prestigio (documentar o eliminar)

### Implementar (próximas sesiones):
1. Skill lambdas individuales (bloquea testing real de combate)
2. Boss phase mechanics (bloquea testing de dungeons)
3. Party persistence (QoL crítico)
4. Dungeon token merchant GUI

---

_Audit v1 — basado en análisis completo de 271 archivos Java + CANON docs_
_Próxima revisión: cuando se implementen skill lambdas y boss phases_
