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
    if (current.version != "1.8.9") {
        dependencies["fapi"] = node.project.property("deps.fabric_api") as String
    }

    replacements {
        string(eval(current.version, "= 1.8.9")) {
            replace(
                "com.mojang.blaze3d.platform.InputConstants",
                "org.polyfrost.oneconfig.internal.legacy.InputConstants",
            )
            replace(
                "net.minecraft.network.chat.Component",
                "org.polyfrost.oneconfig.internal.legacy.chat.Component",
            )
            replace(
                "com.mojang.blaze3d.platform.NativeImage",
                "org.polyfrost.oneconfig.internal.legacy.NativeImage",
            )
            replace(
                "net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback",
                "org.polyfrost.oneconfig.internal.legacy.command.ClientCommandRegistrationCallback",
            )
            replace(
                "net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource",
                "org.polyfrost.oneconfig.internal.legacy.command.FabricClientCommandSource",
            )
            replace(
                "net.minecraft.resources.Identifier",
                "net.minecraft.resource.Identifier",
            )
            replace(
                "net.minecraft.client.resources.sounds.SoundInstance",
                "net.minecraft.client.sound.instance.SoundInstance",
            )
            replace(
                "net.minecraft.client.resources.sounds.AbstractSoundInstance",
                "net.minecraft.client.sound.instance.AbstractSoundInstance",
            )
            replace(
                "net.minecraft.client.resources.sounds.Sound",
                "net.minecraft.client.sound.Sound",
            )
            replace(
                "net.minecraft.client.sounds.SoundManager",
                "net.minecraft.client.sound.system.SoundManager",
            )
            replace(
                "net.minecraft.client.sounds.SoundEngine",
                "net.minecraft.client.sound.system.SoundEngine",
            )
            replace(
                "net.minecraft.client.sounds.MusicManager",
                "net.minecraft.client.sound.MusicManager",
            )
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

stonecutter tasks {
    order("publishModrinth")
    order("publishCurseforge")
}