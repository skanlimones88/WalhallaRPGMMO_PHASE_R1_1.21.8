# Walhalla Integration Assets

This folder contains non-JAR integration content that must be deployed with plugins.

Current assets:

- `BetonQuest/QuestPackages/walhalla_core/`
  - First-join onboarding package.
  - Includes guide conversation, starter objective, and reward handoff to branch selection.

Use `scripts/deploy-testserver.ps1` to copy both JARs and these integration files into:

- `C:\WalhallaMMO-TestServer\plugins\...`
