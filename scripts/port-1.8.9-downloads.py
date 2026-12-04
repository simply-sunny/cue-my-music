#!/usr/bin/env python3
"""Copies 26.3's downloads package to 1.8.9, with 1.8.9's names in place of 26.3's.

The 1.8.9 build compiles its own copy of the package. A plain copy doesn't build there: 26.3's
imports, toasts and screen calls have to become the compat ones. Run this after changing the
package in 26.3, then build 1.8.9.

Covers, DownloadPack and DownloadsClient read images, resource packs and game events in 1.8.9's
own way, so they aren't copied: when 26.3's change, carry the change over by hand. The script
says when they differ from what it last saw.
"""
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FROM = ROOT / "versions/26.3/src/main/java/mix/cuemymusic/downloads"
TO = ROOT / "versions/1.8.9/src/main/java/mix/cuemymusic/downloads"
SEEN = ROOT / "versions/1.8.9/.ported-downloads.json"

BY_HAND = {"Covers.java", "DownloadPack.java", "DownloadsClient.java"}

SWAPS = [
    ("import net.minecraft.client.gui.Font;", "import mix.cuemymusic.compat.Font;"),
    ("import net.minecraft.client.gui.GuiGraphicsExtractor;", "import mix.cuemymusic.compat.GuiGraphicsExtractor;"),
    ("import net.minecraft.client.renderer.RenderPipelines;", "import mix.cuemymusic.compat.RenderPipelines;"),
    ("import net.minecraft.network.chat.Component;", "import mix.cuemymusic.compat.Component;"),
    ("import net.minecraft.resources.Identifier;", "import mix.cuemymusic.compat.Identifier;"),
    ("import com.mojang.blaze3d.Blaze3D;\n", ""),
    ("import net.minecraft.client.gui.components.toasts.SystemToast;\n", ""),
    ("Blaze3D.openPath(", "mix.cuemymusic.compat.Paths.open("),
    ("mc.gui.toastManager().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION, title, line));",
     "mix.cuemymusic.compat.Toasts.add(title.getString(), line.getString());"),
    ("mc.gui.screen()", "mc.screen"),
    ("net.minecraft.network.chat.Component.", "mix.cuemymusic.compat.Component."),
]


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    seen = json.loads(SEEN.read_text()) if SEEN.exists() else {}
    for source in sorted(FROM.glob("*.java")):
        if source.name in BY_HAND:
            if seen.get(source.name) not in (None, digest(source)):
                print(f"{source.name} changed in 26.3: carry the change over to 1.8.9 by hand")
            seen[source.name] = digest(source)
            continue
        text = source.read_text()
        for old, new in SWAPS:
            text = text.replace(old, new)
        target = TO / source.name
        if not target.exists() or target.read_text() != text:
            target.write_text(text)
            print(f"Ported {source.name}")
    SEEN.write_text(json.dumps(seen, indent=2, sort_keys=True) + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
