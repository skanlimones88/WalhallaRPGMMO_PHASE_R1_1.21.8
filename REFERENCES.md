# WalhallaMMO Reference Playbook

Este documento define cómo trabajar con `references/` sin romper `master`.

## 1. Qué es `references/`

`references/` contiene repos externos en modo submódulo (solo lectura para estudio de patrones):

- AuraSkills
- ValhallaMMO
- mcMMO
- BetonQuest
- MagicPlugin
- MobArena
- SmartInvs / FastInv / FastBoard
- NDatabase
- ChestShop3
- Slimefun4

No se hace copy/paste de módulos completos desde estas referencias.

## 2. Setup local obligatorio

Desde la raíz del repo:

```bash
git submodule sync --recursive
git submodule update --init --recursive
```

Validación:

```bash
git submodule status --recursive
```

## 3. Flujo de trabajo recomendado

1. Elegir un problema concreto del juego (issue en GitHub).
2. Buscar patrones en referencias (arquitectura, contratos, config, antiexploit).
3. Traducir a Walhalla con implementación mínima y medible.
4. Validar build:
   - `cd WalhallaMMO`
   - `mvn clean package -q`
5. Abrir PR con:
   - problema original
   - patrón de referencia usado
   - adaptación local aplicada
   - riesgo y test manual

## 4. Mapa referencia -> módulo Walhalla

- AuraSkills -> `WalhallaSkills`, `WalhallaCore`  
  enfoque: curvas XP configurables, eventos API, seguridad de progresión.

- ValhallaMMO -> `WalhallaCombat`, `WalhallaSpells`, `WalhallaWeapons`  
  enfoque: combate modular, stats, relaciones arma/skill.

- mcMMO -> `WalhallaProfessions`, `WalhallaEvents`  
  enfoque: anti-exploit de progreso, balance de fuentes XP.

- BetonQuest -> `WalhallaQuests`, `WalhallaMenu`, `DEPLOY/integrations`  
  enfoque: onboarding real, objetivos encadenados, validación de paquetes.

- SmartInvs/FastInv/FastBoard -> `WalhallaMenu`, `WalhallaVisuals`  
  enfoque: GUI estable y feedback HUD ligero.

- ChestShop3 -> `WalhallaMarket`  
  enfoque: transacciones seguras, edge-cases de compra/venta.

- NDatabase -> `WalhallaCore`, `WalhallaMarket`, `WalhallaGuilds`, `WalhallaEvents`  
  enfoque: persistencia robusta, estructura de acceso a datos.

## 5. Guardrails

- No mover punteros de submódulos en commits funcionales normales.
- Si se actualiza un submódulo, debe ser commit aislado con motivo explícito.
- No introducir dependencias runtime a código de `references/`.
- Toda mejora derivada de referencia debe citar archivo origen en la descripción del PR.

## 6. Primer backlog de extracción (alto impacto)

1. Quests configurables en YAML (migrar hardcode de `WalhallaQuests`).
2. Cap/rebalance de multiplicadores compuestos en eventos de kill.
3. Contrato único de daño para spells/skills/bosses.
4. Endurecer transacciones de market/economía contra doble ejecución.
5. Telemetría mínima por evento de progresión (debuggable en producción).
