#!/usr/bin/env bash
# Bundles the game data (textures, config, card database, scripts, sounds, bot decks)
# into the APK for builds that don't have the upstream deploy secrets, e.g. forks.
# Uses the public ProjectIgnis/Distribution repo; mirrors ci/download-assets.sh.

set -euo pipefail

ASSETS=src/main/assets/defaults
UPDATES=src/main/assets/update
mkdir -p $ASSETS $UPDATES

rm -rf Distribution
git clone -q --depth 1 --recurse-submodules --shallow-submodules https://github.com/ProjectIgnis/Distribution.git

rsync -ar --exclude='.*' --exclude='*.sh' --exclude='script/.*' \
	--exclude='expansions/.*' --exclude='expansions/ci' --exclude='expansions/*rerelease*' --exclude='expansions/README.md' \
	--exclude='expansions/unofficial-fossil.cdb' --exclude='expansions/release.cdb' --exclude='script/pre-release' \
	--exclude=textures/Backup --exclude=puzzles \
	Distribution/ $ASSETS

curl --retry 5 --connect-timeout 30 --location -o WindBotIgnite-Resources.7z "$LIBWINDBOT_RESOURCES"
7z x -y WindBotIgnite-Resources.7z -o$ASSETS > /dev/null

find $ASSETS \( -name '*.md' -o -name 'COPYING*' -o -name 'LICENSE*' \) -exec mv {} {}.txt \;
mkdir -p $ASSETS/deck
rm -rf $ASSETS/config/languages/Thai
sed -i 's/dpi_scale = .*/dpi_scale = 2.000000/' $ASSETS/config/system.conf
# Default skin on a new install; the name is a folder in skin/
sed -i 's/^skin = .*/skin = Indigo/' $ASSETS/config/system.conf
if [[ ! -d $ASSETS/skin/Indigo ]] || ! grep -q '^skin = Indigo' $ASSETS/config/system.conf; then
	echo "::error::the Indigo skin couldn't be made the default"
	exit 1
fi

# The game refuses to start without its text font (textfont in system.conf), so fail the build if it's missing.
if [[ ! -s $ASSETS/fonts/NotoSansJP-Regular.otf ]]; then
	echo "::error::fonts/NotoSansJP-Regular.otf is missing from the bundled game data"
	exit 1
fi

rm -rf Distribution WindBotIgnite-Resources.7z
./ci/finalize-assets.sh
echo "Bundled $(wc -l < src/main/assets/filelist.txt) asset entries"
