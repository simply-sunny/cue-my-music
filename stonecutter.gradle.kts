plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.3" /* [SC] DO NOT EDIT */

stonecutter handlers {
    inherit("json5", "json")
}

stonecutter parameters {
    swaps["mod_version"] = "\"${property("mod.version")}\";"
    swaps["minecraft"] = "\"${node.metadata.version}\";"
    constants["release"] = property("mod.id") != "template"
    if (current.version != "1.8.9") dependencies["fapi"] = node.project.property("deps.fabric_api") as String

    replacements {
        // SoundFix carries the modern sound engine to 1.8.9 under its own packages
        string(eval(current.version, "= 1.8.9")) {
            for (name in listOf("SoundEngine", "ChannelAccess", "SoundBufferLibrary", "AudioStream", "FloatSampleSource", "JOrbisAudioStream")) {
                replace("net.minecraft.client.sounds.$name", "io.github.moehreag.soundfix.sounds.$name")
            }
            replace("com.mojang.blaze3d.audio", "io.github.moehreag.soundfix.b3d_audio")
            replace("Lcom/mojang/blaze3d/audio", "Lio/github/moehreag/soundfix/b3d_audio")
            replace("Lnet/minecraft/client/sounds/ChannelAccess", "Lio/github/moehreag/soundfix/sounds/ChannelAccess")
            for (name in listOf("SoundEngine", "ChannelAccess", "Channel")) {
                replace("@Mixin($name.class)", "@Mixin(value = $name.class, remap = false)")
            }
            replace("com.mojang.blaze3d.platform.InputConstants", "org.polyfrost.oneconfig.internal.legacy.InputConstants")
            replace("net.minecraft.network.chat.Component", "org.polyfrost.oneconfig.internal.legacy.chat.Component")
        }

        string(current.parsed < "1.21.11") {
            replace("net.minecraft.Util", "net.minecraft.util.Util")
        }

        string(current.parsed < "26.3") {
            replace("com.mojang.renderpearl.api.buffers", "com.mojang.blaze3d.buffers")
            replace("com.mojang.renderpearl.api.textures", "com.mojang.blaze3d.textures")
            replace("com.mojang.renderpearl.api.GpuFormat", "com.mojang.blaze3d.GpuFormat")
        }
    }
}
