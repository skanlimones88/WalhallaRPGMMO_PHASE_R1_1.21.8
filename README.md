# Walhalla MMO (Private)

Repositorio principal de desarrollo para el stack de plugins de WalhallaMMO (Paper 1.21.8, Java 21, Maven multi-módulo).

## Estado actual (abril 2026)

- Rama principal: `master`
- Código fuente Java trackeado en Git: **sí** (`WalhallaMMO/**/src/main/java/**`)
- CI activa: **sí** (`Walhalla PR Build`)
- Build local esperado:
  ```bash
  cd WalhallaMMO
  mvn clean package -q
  ```

## Estructura real del proyecto

```
walhalla-mmo/
├── .github/                            # Workflows y template PR
├── WalhallaMMO/                        # Parent Maven project
│   ├── pom.xml                         # Parent + módulos
│   ├── scripts/
│   │   ├── deploy-testserver.ps1
│   │   └── validate-plugin-drift.ps1
│   ├── CANON/                          # Contratos y documentación técnica
│   ├── DEPLOY/                         # Assets/paquetes de despliegue
│   ├── WalhallaCore/
│   ├── WalhallaCombat/
│   ├── WalhallaSkills/
│   ├── WalhallaSpells/
│   ├── WalhallaWeapons/
│   ├── WalhallaWeaponMods/
│   ├── WalhallaProfessions/
│   ├── WalhallaZones/
│   ├── WalhallaMenu/
│   ├── WalhallaVisuals/
│   ├── WalhallaMarket/
│   ├── WalhallaGuilds/
│   ├── WalhallaDungeons/
│   ├── WalhallaBosses/
│   ├── WalhallaQuests/
│   ├── WalhallaEvents/
│   └── WalhallaParty/
└── docs/archivos raíz legacy
```

## Módulos Maven activos (17)

1. `WalhallaCore`
2. `WalhallaCombat`
3. `WalhallaSpells`
4. `WalhallaWeapons`
5. `WalhallaWeaponMods`
6. `WalhallaProfessions`
7. `WalhallaZones`
8. `WalhallaMenu`
9. `WalhallaVisuals`
10. `WalhallaMarket`
11. `WalhallaGuilds`
12. `WalhallaDungeons`
13. `WalhallaBosses`
14. `WalhallaQuests`
15. `WalhallaEvents`
16. `WalhallaParty`
17. `WalhallaSkills`

## Apartado de referencias (GitHub)

El repositorio incluye un apartado formal de referencias en `references/` usando **git submodules**.

Referencias principales actualmente registradas:
- `references/ValhallaMMO`
- `references/mcMMO`
- `references/AuraSkills`
- `references/BetonQuest`
- `references/MagicPlugin`
- `references/MobArena`
- `references/SmartInvs`
- `references/FastInv`
- `references/FastBoard`
- `references/NDatabase`
- `references/ChestShop3`
- `references/Slimefun4`

Inicialización recomendada al clonar:
```bash
git submodule update --init --recursive
```

Guía de uso y extracción de patrones:
- Ver `REFERENCES.md` en la raíz del repo.

## Flujo recomendado de trabajo

1. Crear rama desde `master`.
2. Implementar cambios.
3. Ejecutar validaciones:
   - `mvn clean package -q`
   - `pwsh ./WalhallaMMO/scripts/validate-plugin-drift.ps1`
4. Push + PR.
5. Merge a `master` cuando CI esté en verde.

## Guardrails integrados

- Workflow `Walhalla PR Build`:
  - Build multi-módulo
  - Validación de drift entre `plugin.yml` y clases empacadas
  - Artifact upload de JARs

## Notas importantes

- Este repo es la **fuente de verdad** para código; no usar ZIPs externos como flujo principal.
- `references/` está **versionado como submódulos** (no copiar código directamente al core del proyecto).
- El proyecto es privado y de uso interno del equipo Walhalla.
