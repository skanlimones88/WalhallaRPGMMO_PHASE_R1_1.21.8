#!/bin/bash
# Deploy all Walhalla modules to test server
# Usage: bash deploy.sh   (run from WalhallaMMO/ root)

set -e
PLUGINS_DST="C:/WalhallaMMO-TestServer/plugins"

echo "Building..."
mvn clean package -q

echo "Deploying..."
declare -A MAP=(
  ["WalhallaBosses"]="walhalla-bosses-1.5.0-SNAPSHOT.jar"
  ["WalhallaCombat"]="walhalla-combat-1.5.0-SNAPSHOT.jar"
  ["WalhallaCore"]="walhalla-core-1.5.0-SNAPSHOT.jar"
  ["WalhallaDungeons"]="walhalla-dungeons-1.5.0-SNAPSHOT.jar"
  ["WalhallaEvents"]="walhalla-events-1.5.0-SNAPSHOT.jar"
  ["WalhallaGuilds"]="walhalla-guilds-1.5.0-SNAPSHOT.jar"
  ["WalhallaMarket"]="walhalla-market-1.5.0-SNAPSHOT.jar"
  ["WalhallaMenu"]="walhalla-menu-1.5.0-SNAPSHOT.jar"
  ["WalhallaParty"]="walhalla-party-1.5.0-SNAPSHOT.jar"
  ["WalhallaProfessions"]="walhalla-professions-1.5.0-SNAPSHOT.jar"
  ["WalhallaQuests"]="walhalla-quests-1.5.0-SNAPSHOT.jar"
  ["WalhallaSkills"]="walhalla-skills-1.5.0-SNAPSHOT.jar"
  ["WalhallaSpells"]="walhalla-spells-1.5.0-SNAPSHOT.jar"
  ["WalhallaWeaponMods"]="walhalla-weaponmods-1.5.0-SNAPSHOT.jar"
  ["WalhallaWeapons"]="walhalla-weapons-1.5.0-SNAPSHOT.jar"
  ["WalhallaZones"]="walhalla-zones-1.5.0-SNAPSHOT.jar"
)

for DEST_NAME in "${!MAP[@]}"; do
  SRC="$(pwd)/${DEST_NAME}/target/${MAP[$DEST_NAME]}"
  DST="${PLUGINS_DST}/${DEST_NAME}.jar"
  if [ -f "$SRC" ]; then
    cp "$SRC" "$DST" && echo "  ✓ $DEST_NAME"
  else
    echo "  ✗ MISSING: $SRC"
  fi
done
echo "Done."
