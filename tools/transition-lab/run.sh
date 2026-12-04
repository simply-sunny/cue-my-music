#!/bin/sh
# Builds the lab against the mod's own automix code and serves it on http://localhost:8790.
set -e
cd "$(dirname "$0")/../.."
out=tools/transition-lab/data/classes
rm -rf "$out" && mkdir -p "$out"
javac -d "$out" src/common/java/mix/cuemymusic/Automix.java src/common/java/mix/cuemymusic/dsp/*.java tools/transition-lab/*.java
exec java -cp "$out" -Dlab.dir=tools/transition-lab lab.TransitionLab
