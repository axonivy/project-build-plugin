#!/bin/bash
set -euo pipefail

newVersion=$1
IFS=. read -r newMajor newMinor _ <<< "$newVersion"

currentVersion=$(mvn -q -DforceStdout help:evaluate -Dexpression=project.version)
IFS=. read -r currentMajor currentMinor _ <<< "$currentVersion"

if (( newMajor == currentMajor && newMinor == currentMinor )); then
  echo "Skipping $newVersion: same major/minor line as $currentVersion."
  exit 0
fi

majorMinor=$newMajor.$newMinor

compatibilityProperty=ivy.engine.compatibility.version
compatibilityVersion=$(mvn -q -DforceStdout help:evaluate -Dexpression="$compatibilityProperty")
if [[ ! $compatibilityVersion =~ ^[0-9]+\.[0-9]+$ ]]; then
  echo "Cannot update reported engine requirement: expected $compatibilityProperty in pom.xml." >&2
  exit 1
fi
mvn -B versions:set-property -Dproperty="$compatibilityProperty" -DnewVersion="$majorMinor" -DgenerateBackupPoms=false

engineMojo=src/main/java/ch/ivyteam/ivy/maven/AbstractEngineMojo.java
minimumVersionPattern='(\bMINIMAL_COMPATIBLE_VERSION = ")[^"]*"'
if ! grep -Eq "$minimumVersionPattern" "$engineMojo"; then
  echo "Cannot update minimum engine version: expected MINIMAL_COMPATIBLE_VERSION declaration in $engineMojo." >&2
  exit 1
fi
sed -i -E "s/$minimumVersionPattern/\1${majorMinor}.0\"/" "$engineMojo"

badgePattern='^(\[lts\]: .*versionPrefix=)[0-9]+'
if ! grep -Eq "$badgePattern" README.md; then
  echo "Cannot update LTS badge: expected versionPrefix in README.md." >&2
  exit 1
fi
sed -i -E "s/$badgePattern/\1$newMajor/" README.md

mvn -B versions:set -DnewVersion="$newVersion" -DprocessAllModules -DgenerateBackupPoms=false
