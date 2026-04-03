## Summary
- What changed?
- Why does it matter for player experience?

## Modules Touched
- [ ] WalhallaCore
- [ ] WalhallaCombat
- [ ] WalhallaSkills
- [ ] WalhallaSpells
- [ ] WalhallaDungeons
- [ ] WalhallaBosses
- [ ] WalhallaQuests
- [ ] WalhallaEvents
- [ ] WalhallaParty
- [ ] WalhallaMarket
- [ ] WalhallaMenu
- [ ] WalhallaZones
- [ ] Other:

## Local Validation
- [ ] `mvn clean package -q` passes locally from `WalhallaMMO/`
- [ ] No new warnings/errors introduced in build output
- [ ] Affected JARs deployed to `C:\WalhallaMMO-TestServer\plugins\`
- [ ] Test server restarted after deploy

## In-Game Smoke Tests
- [ ] Menu flow: `/menu`, `/rpg`, `/nextstep` works
- [ ] Market flow: list, buy, cancel, seller payout works
- [ ] Zone flow: `/whzones where`, zone transitions, protection rules work
- [ ] Combat/reward loop: kill event -> XP/WCOIN/progress feedback works

## Notes for Reviewer
- Risks and edge cases:
- Follow-up tasks:
- Rollback plan (if needed):
