# Auditoria de Desalineacion: Ramas de Ataque vs Armas/Dano/XP

Fecha: 2026-04-04  
Repositorio auditado: `walhalla-mmo` (estado local actual)

## Alcance revisado

- `WalhallaCore` (ramas, afinidad, permisos de arma, grant de XP)
- `WalhallaCombat` (calculo de dano, kill XP, branch mapping)
- `WalhallaBosses` y `WalhallaParty` (propagacion de branch XP)
- `WalhallaSkills` (gating de skills por arma/rama)
- `WalhallaMenu` (descripciones/mercados por rama)
- `WalhallaProfessions` (import de recetas vanilla y branch de crafteo)

## Estado de referencia rapido (alineado)

- El mercado de herrero si esta perfilado por rama (guerrero/tanque/cazador/mago/oficios):  
  `WalhallaMenu/src/main/resources/blacksmith-shop.yml:7-43`
- El acceso a skills usa el mismo `canUseWeapon(...)` del Core:  
  `WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillEngine.java:77`  
  `WalhallaCore/src/main/java/walhalla/mmo/core/managers/WeaponPathManager.java:65-71`

## Desalineaciones detectadas

## 1) [CRITICO] TANQUE puede usar armas de combate, pero no progresa su rama en kills

Evidencia:
- Permiso de uso: `SWORD/AXE/HAMMER` aceptan `GUERRERO || TANQUE`  
  `WalhallaCore/src/main/java/walhalla/mmo/core/managers/WeaponPathManager.java:67`
- Asignacion de XP por kill: `SWORD/AXE/HAMMER -> Branch.GUERRERO`  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:345`  
  `WalhallaBosses/src/main/java/walhalla/mmo/bosses/BossManager.java:323`
- `grantXP` ignora la ganancia si el jugador no tiene esa rama  
  `WalhallaCore/src/main/java/walhalla/mmo/core/managers/BranchManager.java:57`

Impacto jugable:
- Un jugador "solo TANQUE" puede pelear, pero no sube XP de rama de combate desde kills.
- END (defensa) no escala de forma natural en loop de combate.

## 2) [CRITICO] Feedback de XP potencialmente falso en combate y party

Evidencia:
- En kill, se muestra `+XP [Rama]` sin verificar que `grantXP` realmente aplico XP  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:324-327`
- En party, tambien se anuncia XP compartida sin validar aplicacion real  
  `WalhallaParty/src/main/java/walhalla/mmo/party/PartyMobKillListener.java:65-68`
- `grantXP` devuelve `void` y hace salida silenciosa cuando la rama no existe  
  `WalhallaCore/src/main/java/walhalla/mmo/core/managers/BranchManager.java:55-58`

Impacto jugable:
- El jugador puede recibir mensajes de progreso que no se reflejan en su perfil.

## 3) [ALTO] La rama recompensada depende del arma que tienes en mano al morir el mob

Evidencia:
- Kill normal toma `main hand` en el momento de `onKill`  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:309-311`
- En bosses (participantes), misma logica  
  `WalhallaBosses/src/main/java/walhalla/mmo/bosses/BossManager.java:164-166`

Impacto jugable:
- Cambiar de arma justo antes de la muerte puede desviar XP de rama.
- Metricas y balance por rama quedan sesgados.

## 4) [ALTO] Armas no trazadas saltan el gate de rama y aun usan pipeline de dano "SWORD"

Evidencia:
- El bloqueo de rama solo corre si `weaponKey != null`  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:77`
- Para dano, si no hay key, se fuerza `"SWORD"`  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:114`
- Igual fallback en dano de skills  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/service/CombatService.java:51`

Impacto jugable:
- Se puede hacer dano con items fuera de rama/track y entrar en un calculo no neutro.
- Riesgo de exploits de dano fuera del diseno de armas.

## 5) [ALTO] Identidad TANQUE inconsistente entre UI, skills y assets de combate

Evidencia:
- GUI describe TANQUE como "Martillo + control de masas"  
  `WalhallaMenu/src/main/java/walhalla/mmo/menu/BranchSelectionGui.java:185-188`
- Skills de martillo etiquetadas para "GUERRERO/TANQUE"  
  `WalhallaSkills/src/main/java/walhalla/mmo/skills/SkillRegistry.java:199`
- `combat-kits.yml` define TANQUE "shield-centric branch"  
  `WalhallaCombat/src/main/resources/combat-kits.yml:7-13`
- `DamageType` comenta "hammers, shields", pero no hay ruta explicita de shield (cae al default)  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/api/DamageType.java:12`  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/api/DamageType.java:49`

Impacto jugable:
- El fantasy de TANQUE no es unico ni consistente.
- Dificulta balance de kits y comunicacion al jugador.

## 6) [MEDIO] `STICK` se interpreta como `STAFF`

Evidencia:
- `WeaponPathManager` incluye `Material.STICK` como STAFF  
  `WalhallaCore/src/main/java/walhalla/mmo/core/managers/WeaponPathManager.java:32-35`
- `DamageType` tambien trata `STICK` como magico  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/api/DamageType.java:27-48`

Impacto jugable:
- Un palo comun puede activar restricciones/flujo de mago por accidente.

## 7) [ALTO] Import vanilla de crafteo puede asignar armas de combate a rama MINERO

Evidencia:
- Import vanilla activo  
  `WalhallaProfessions/src/main/resources/crafting.yml:4`
- La conversion usa `classifyStation -> stationBranch`  
  `WalhallaProfessions/src/main/java/walhalla/mmo/professions/crafting/CraftingService.java:281-282`
- `classifyStation` no contempla explicitamente `BOW/CROSSBOW/BLAZE_ROD` y cae a `smelter`  
  `WalhallaProfessions/src/main/java/walhalla/mmo/professions/crafting/CraftingService.java:400-425`
- `smelter -> Branch.MINERO`  
  `WalhallaProfessions/src/main/java/walhalla/mmo/professions/crafting/CraftingService.java:431`
- El crafteo exige tener la rama asignada  
  `WalhallaProfessions/src/main/java/walhalla/mmo/professions/crafting/CraftingService.java:93-95`

Impacto jugable:
- Recetas de armas/rango/magia pueden terminar bloqueadas o progresando rama equivocada.

## 8) [MEDIO] Configuracion de balance de combate no conectada al runtime actual

Evidencia:
- `config.yml` define knobs de XP/multipliers por rama  
  `WalhallaCombat/src/main/resources/config.yml:3-12`
- El listener usa constantes hardcodeadas para kill XP/WCOIN  
  `WalhallaCombat/src/main/java/walhalla/mmo/combat/listeners/DamageListener.java:40-44`
- `combat-kits.yml` existe, pero no hay referencias directas en `WalhallaCombat/src/main/java` a:
  `globalPerHit`, `branchPerHit`, `affinityPerHit`, `kitCooldownTicks`, `kitCostUnits`, `combat-kits.yml`

Impacto jugable:
- Ajustar YAML puede no tener efecto real.
- Riesgo de "balance fantasma" (se cree aplicado pero runtime no cambio).

## Checklist recomendado para el refactor (prioridad)

- [ ] Resolver modelo de atribucion de rama de combate (especialmente TANQUE vs GUERRERO en HAMMER/SWORD/AXE).
- [ ] Hacer `grantXP` verificable (bool/resultado) y alinear mensajes solo a XP efectivamente aplicada.
- [ ] Persistir `weaponKey` del golpe letal (no leer arma actual al morir).
- [ ] Definir comportamiento estricto para `weaponKey == null` (sin fallback a `SWORD`).
- [ ] Unificar canon TANQUE (shield o hammer o hibrido) y alinear: GUI, skills, damage type, markets.
- [ ] Corregir clasificacion de recetas vanilla para armas de combate/rango/magia.
- [ ] Revisar uso de `STICK` como staff (migrar a PDC/tag de baston real).
- [ ] Conectar config de combate al runtime o retirar knobs no usados para evitar drift.

