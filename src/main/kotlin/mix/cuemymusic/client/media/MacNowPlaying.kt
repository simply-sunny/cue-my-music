package mix.cuemymusic.client.media

import org.polyfrost.oneconfig.utils.v1.dsl.mc
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.TimeUnit

class MacNowPlaying(private val act: (MediaAction) -> Unit) : MediaSession {
    private val process: Process
    private val writer: BufferedWriter
    private val readerThread: Thread

    init {
        val binary = prepareBundle()
        process = ProcessBuilder(binary.toString()).redirectErrorStream(false).start()
        writer = BufferedWriter(OutputStreamWriter(process.outputStream, StandardCharsets.UTF_8))
        readerThread = Thread(::readLoop, "CMM-MacNowPlaying").apply {
            isDaemon = true
            start()
        }
    }

    override fun show(playing: NowPlaying?) {
        if (playing == null) return send("CLEAR")
        val line = buildString {
            append("SHOW\t")
            append(escape(playing.title)).append('\t')
            append(escape(playing.artist)).append('\t')
            append(escape(playing.album)).append('\t')
            append(escape(playing.art?.toString().orEmpty())).append('\t')
            append(if (playing.seconds.isNaN()) 0.0 else playing.seconds).append('\t')
            append(playing.position).append('\t')
            append(if (playing.playing) 1 else 0).append('\t')
            append(playing.rate)
        }
        send(line)
    }

    override fun close() {
        runCatching { send("QUIT") }
        runCatching { writer.close() }
        if (!runCatching { process.waitFor(1, TimeUnit.SECONDS) }.getOrDefault(false)) {
            process.destroyForcibly()
        }
        readerThread.interrupt()
    }

    private fun send(line: String) {
        synchronized(writer) {
            writer.write(line)
            writer.newLine()
            writer.flush()
        }
    }

    private fun readLoop() {
        runCatching {
            BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)).useLines { lines ->
                lines.forEach { line ->
                    when {
                        line == "PLAY" -> act(MediaAction.Play)
                        line == "PAUSE" -> act(MediaAction.Pause)
                        line == "TOGGLE" -> act(MediaAction.Toggle)
                        line == "NEXT" -> act(MediaAction.Next)
                        line == "PREV" -> act(MediaAction.Previous)
                        line.startsWith("SEEK\t") -> line.substringAfter('\t').toDoubleOrNull()?.let { act(MediaAction.Seek(it)) }
                    }
                }
            }
        }
    }

    private fun escape(text: String): String = text
        .replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")
        .replace("\r", "\\r")

    private fun prepareBundle(): Path {
        val app = Path.of(System.getProperty("user.home"), "Library", "Application Support", "cuemymusic", "Minecraft.app")
        val contents = app.resolve("Contents")
        val binary = contents.resolve("MacOS").resolve("cmm-media-helper")
        val plist = contents.resolve("Info.plist")
        val unsigned = app.resolveSibling("cmm-media-helper")
        val icon = contents.resolve("Resources").resolve("minecraft.icns")
        var dirty = false

        Files.createDirectories(binary.parent)
        Files.createDirectories(icon.parent)

        val binBytes = MacNowPlaying::class.java.getResourceAsStream(HELPER_RESOURCE)?.use { it.readAllBytes() }
            ?: error("Missing bundled macOS media helper: $HELPER_RESOURCE")
        // signing rewrites the binary, so an unsigned copy tells whether it is current
        if (!Files.exists(binary) || !Files.exists(unsigned) || !Files.readAllBytes(unsigned).contentEquals(binBytes)) {
            Files.write(binary, binBytes)
            Files.setPosixFilePermissions(
                binary,
                setOf(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_EXECUTE,
                ),
            )
            dirty = true
        }

        val plistBytes = INFO_PLIST.toByteArray(StandardCharsets.UTF_8)
        if (!Files.exists(plist) || !Files.readAllBytes(plist).contentEquals(plistBytes)) {
            Files.write(plist, plistBytes)
            dirty = true
        }

        val iconBytes = loadMinecraftIcon()
        if (iconBytes != null && (!Files.exists(icon) || !Files.readAllBytes(icon).contentEquals(iconBytes))) {
            Files.write(icon, iconBytes)
            dirty = true
        }

        if (dirty) {
            runCatching {
                val codesign = ProcessBuilder("/usr/bin/codesign", "--force", "--deep", "--sign", "-", app.toString()).start()
                if (codesign.waitFor(5, TimeUnit.SECONDS) && codesign.exitValue() == 0) Files.write(unsigned, binBytes)
            }
            runCatching {
                ProcessBuilder("/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister", "-f", app.toString())
                    .start()
                    .waitFor(5, TimeUnit.SECONDS)
            }
        }
        return binary
    }

    private fun loadMinecraftIcon(): ByteArray? = runCatching {
        //? if >= 26.3 {
        val supplier = mc.vanillaPackResources.fullResources().getRootResource("icons", "minecraft.icns")
        //?} else {
        /*val supplier = mc.vanillaPackResources.getRootResource("icons", "minecraft.icns")*/
        //?}
        supplier?.get()?.use { it.readAllBytes() }
    }.getOrNull()

    private companion object {
        const val HELPER_RESOURCE = "/assets/cuemymusic/macos/cmm-media-helper"
        const val INFO_PLIST = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleIdentifier</key><string>io.github.simplysunny.cuemymusic.media</string>
    <key>CFBundleName</key><string>Minecraft</string>
    <key>CFBundleDisplayName</key><string>Minecraft</string>
    <key>CFBundleExecutable</key><string>cmm-media-helper</string>
    <key>CFBundleIconFile</key><string>minecraft.icns</string>
    <key>CFBundlePackageType</key><string>APPL</string>
    <key>CFBundleShortVersionString</key><string>1.0</string>
    <key>CFBundleVersion</key><string>1</string>
    <key>LSUIElement</key><true/>
</dict>
</plist>
"""
    }
}
