# WalhallaMMO — Pre-Deploy Checklist

Run through this before pushing to master or deploying to the test server.

## Build
- [ ] `mvn package -DskipTests -T 4` completes with BUILD SUCCESS
- [ ] No new compiler warnings on changed modules
- [ ] After concurrency/persistence changes: `mvn spotbugs:check` passes

## Code Correctness
- [ ] No Bukkit/Paper API calls from async threads
- [ ] All profile mutations call `markDirty()` afterwards
- [ ] `List.copyOf()` usage: list is sorted/finalized before the call
- [ ] `ConcurrentHashMap` used for any map touched from multiple threads
- [ ] Guard clauses present for null profile (`if (profile == null) return`)
- [ ] New event handlers check `event.isCancelled()` if cancellable

## Plugin Configuration
- [ ] `plugin.yml` matches registered commands and permissions in code
- [ ] New commands have permission checks and feedback messages
- [ ] New config keys have defaults or validation

## Cross-Module Concerns
- [ ] New cross-module calls go through `WalhallaAPI.get()` or custom events
- [ ] No direct class references between modules (only through API/events)

## Test Server Deploy
- [ ] Server is stopped before copying JARs
- [ ] `plugins/.paper-remapped/` cleared if changing WalhallaCore or WalhallaMenu
- [ ] No shaded JARs in plugins/ (only `walhalla-*-SNAPSHOT.jar`, not `-shaded`)
- [ ] Start server, watch log for errors: `Get-Content -Wait logs\latest.log`
- [ ] All 17 Walhalla plugins show "enabled" in log
- [ ] Zero `ERROR` or `Exception` lines in startup log

## Gameplay Verification (for gameplay changes)
- [ ] Join as new player → branch selection opens automatically
- [ ] Join as returning player with branches → no onboarding flow triggered
- [ ] `/branch` opens GUI without blocking message

## GitHub
- [ ] Commit message is specific (what + why, not just "fix bug")
- [ ] GitHub Actions build passes after push
- [ ] Resolved GitHub issues closed with reference to fix
