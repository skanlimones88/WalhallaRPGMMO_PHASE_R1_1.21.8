# Walhalla UI Pack v1

First playable UI-focused resource pack pass for WalhallaMMO.

## Scope

- Custom menu icon set via `CustomModelData` (Nexus/Profile/Skills/Spells/Guild/Party/Gloria/Daily/Economy/Branch/Guide/Close/Back/Market/Claim).
- No gameplay texture overhaul yet (this is the UI layer only).
- Works with Paper `1.21.11` (pack format `34`).

## CustomModelData Map

- `9100` -> `nexus`
- `9101` -> `profile`
- `9102` -> `skills`
- `9103` -> `spells`
- `9104` -> `guild`
- `9105` -> `party`
- `9106` -> `gloria`
- `9107` -> `daily`
- `9108` -> `economy`
- `9109` -> `branch`
- `9110` -> `guide`
- `9111` -> `close`
- `9112` -> `back`
- `9113` -> `market`
- `9114` -> `claim`

## Build ZIP

From this folder, create `walhalla-ui-v1.zip` containing `pack.mcmeta`, `pack.png`, and `assets/`.

PowerShell example:

```powershell
Compress-Archive -Path .\pack.mcmeta,.\pack.png,.\assets -DestinationPath .\walhalla-ui-v1.zip -Force
```

## Test-Server Wire-Up

- Pack zip deployed to `C:\WalhallaMMO-TestServer\resourcepacks\walhalla-ui-v1.zip`.
- SHA1: `9443f273a502e8c71fb3aeb074944adee5c8a3a7`.
- Local host URL used by server:
  `http://127.0.0.1:8123/resourcepacks/walhalla-ui-v1.zip`
