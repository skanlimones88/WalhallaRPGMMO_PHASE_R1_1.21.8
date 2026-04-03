# CANON PRECEDENCE RULES
Date: 2026-04-03
Status: Active

## 1) Authority order

When documents conflict, use this order:

1. Active index selection (`INDEX/ACTIVE_CANON_INDEX_2026-04-03.md`)
2. Newer version in filename (`v2` > `v1`, `v1.1` > `v1`)
3. Contract docs over annex data docs
4. Foundational concept (`BASE_CONCEPT_v1.md`) for product identity and macro design

## 2) Version policy

- Keep only one active version per contract family in implementation decisions.
- Older versions remain archived reference, not implementation authority.
- If a lower version must override a higher one, add an explicit decision note in PR body.

## 3) Naming mismatch policy

Some external docs use different module names (example: `WalhallaRPGMenu`, `WalhallaFactions`).
Until module mapping is finalized:

- Treat external names as conceptual aliases.
- Do not rename existing modules in code without a dedicated migration PR.
- Add mapping notes in each PR that implements affected contracts.

## 4) PR requirement for canon changes

Any PR that imports or activates canon docs must include:

- list of files activated,
- conflicts resolved (if any),
- explicit note about superseded versions.

