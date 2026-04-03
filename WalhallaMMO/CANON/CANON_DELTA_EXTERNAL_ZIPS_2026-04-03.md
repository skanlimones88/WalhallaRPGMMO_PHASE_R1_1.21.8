# CANON DELTA (EXTERNAL ZIPS) - 2026-04-03
Source zips:
- `add+anexecanon_updated_WITH_WARRIOR_CONTEXT_v1_FINAL.zip`
- `WALHALLA_CANON_INTEGRADO_INDEXADO_v1_FINAL.zip`

Target repo:
- `ajsarage/walhalla-mmo`
- Canon folder: `WalhallaMMO/CANON/`

## 1) Executive summary

- Current repo canon files (unique by filename): `31`
- Small zip files (unique by filename): `27`
- Big zip files (unique by filename): `242`
- New files from small zip (not in repo canon): `2`
- New files from big zip (not in repo canon): `241`
- Big overlap with repo canon: only `Nouveau Document texte.txt` (noise file)

Conclusion:
- The external canon is substantially broader than repo canon.
- Importing everything directly would add high noise and high integration risk.

## 2) What is actually new

### 2.1 New from small zip (high signal, low volume)

- `CONTRACT_FACCIONES_v1 (1).txt`
- `CONTRACT_PERFIL_UI_v1.txt`

Notes:
- Both are marked as implementation-ready.
- They introduce naming that differs from current repo modules (`WalhallaFactions`, `WalhallaRPGMenu`, `WalhallaMMOonline`).

### 2.2 New from big zip (very high volume)

Detected groups:
- Contracts: `139`
- Annex data: `38`
- Canon core docs: `13`
- Reports/audits: `8`
- Index docs: `7`
- Misc closures/phases/patches: `25`

Version collisions inside big zip:
- `CONTRACT_XP_APPLICATION_RULES_v1.txt` and `CONTRACT_XP_APPLICATION_RULES_v2.txt`
- `CONTRACT_WEAPONMODS_EFFECT_MODEL_v1.txt` and `CONTRACT_WEAPONMODS_EFFECT_MODEL_v2.txt`
- `ANNEX_ENTITY_DROPS_AND_LOOT_TABLES_v1.txt` and `v1.1`
- `ANNEX_ITEM_CATALOG_ALL_v1.txt` and `v1.1_ADD_ENTITY_ITEMS`

## 3) Integration risk map

Primary risks:
- Canon drift by module naming mismatch (`WalhallaRPGMenu` vs current module names).
- Hidden contradictions between older local contracts and newer indexed contracts.
- Unclear authority if both v1 and v2 of same contract are imported without precedence rule.
- Large ingest of phase notes/misc docs can bury the actionable canon.

Secondary risks:
- Team confusion on which contract is "active" during implementation.
- PRs becoming documentation dumps instead of code-delivery drivers.

## 4) Recommended integration waves (option 3 roadmap)

### Wave 0 (now) - delta control baseline

Goal:
- Keep repo clean while deciding authority rules.

Actions:
- Do not bulk-copy 242 files yet.
- Define precedence: latest version wins (`v2 > v1`, `v1.1 > v1`) unless explicitly overridden.
- Define a single "active canon index" file for implementation teams.

### Wave 1 (priority for executable rebuild)

Import only these contracts first (from big zip), because they unblock real plugin implementation:

- `CONTRACT_CORE_EVENT_BUS_v1.txt`
- `CONTRACT_COMBAT_EVENT_SCHEMA_v1.txt`
- `CONTRACT_CORE_COMBAT_RESOLUTION_v1.txt`
- `CONTRACT_SPELL_MODEL_CANON_v1.txt`
- `CONTRACT_SPELL_EXECUTION_PIPELINE_v1.txt`
- `CONTRACT_XP_APPLICATION_RULES_v2.txt`
- `CONTRACT_XP_DISTRIBUTION_v1.txt`
- `CONTRACT_PERSISTENCE_TRANSACTION_MODEL_v1.txt`
- `CONTRACT_PLAYERDATA_MUTATION_RULES_v1.txt`
- `CONTRACT_DATA_VERSIONING_v1.txt`
- `CONTRACT_ZONE_RULESETS_v1.txt`
- `CONTRACT_ZONES_SERVICE_v1.txt`
- `CONTRACT_REWARDS_EXECUTION_v1.txt`
- `CONTRACT_REWARD_OWNERSHIP_AND_PICKUP_v1.txt`
- `CONTRACT_ECONOMY_SECURITY_v1.txt`
- `CONTRACT_ONBOARDING_FINAL_v1.txt`
- `CONTRACT_RPGMENU_ACTION_CLASSIFICATION_v1.txt`
- `CONTRACT_UI_CORE_INTERACTION_v1.txt`
- `CONTRACT_CORE_ERROR_CODES_v1.txt`
- `CONTRACT_CONFORMANCE_TEST_SUITE_v1.txt`
- `CONTRACT_TELEMETRY_AND_AUDIT_LOGS_v1.txt`

### Wave 2 (gameplay expansion)

After Wave 1 is absorbed, import:
- Faction and profile UI contracts from small zip.
- Combat/status deep contracts.
- Economy/market/trade contracts.
- Guild/dungeon/zone advanced contracts.

### Wave 3 (data and balancing annexes)

Import only when code modules are runnable:
- Loot tables, item catalogs, resource tables, crafting recipes, XP curves.
- Keep annexes separated from executable contracts.

## 5) Proposed repository structure for safe adoption

Suggested folders under `WalhallaMMO/CANON/`:
- `ACTIVE/` -> contracts currently binding for implementation.
- `STAGING_EXTERNAL_2026-04-03/` -> imported raw docs not yet activated.
- `ARCHIVE_SUPERSEDED/` -> older versions replaced by newer contracts.
- `INDEX/` -> authority map + precedence rules + active list.

## 6) Immediate decisions needed (small and concrete)

Decision A:
- Accept module alias mapping for external docs:
  - `WalhallaRPGMenu` -> current menu module
  - `WalhallaFactions` -> new module to be created or merged into zones/guilds

Decision B:
- Confirm precedence policy:
  - semantic version in filename wins by default
  - explicit exception requires a short justification note

Decision C:
- Confirm Wave 1 import scope exactly as listed above.

## 7) Suggested next step

Create a dedicated docs PR:
- Title: `docs: import Wave 1 external canon contracts (controlled delta)`
- Scope: only Wave 1 files + one active index + precedence rules.
- No gameplay code changes in that PR.

