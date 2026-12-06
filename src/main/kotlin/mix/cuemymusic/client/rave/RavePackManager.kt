package mix.cuemymusic.client.rave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import mix.cuemymusic.client.config.CueConfig
import mix.cuemymusic.client.config.Store
import mix.cuemymusic.client.library.MusicLibrary
import org.polyfrost.oneconfig.utils.v1.dsl.mc
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Manages Rave resource-pack discovery, consent, P2P download, precedence, and retention.
 * Preexisting user-owned packs and pack order are snapshotted on join and restored on exit.
 */
object RavePackManager {
    private val LOGGER = LoggerFactory.getLogger("cuemymusic-rave-packs")
    private const val MAX_PACK_BYTES = 100L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 150L * 1024 * 1024
    private const val STABLE_ENTRY_TIME = 0L

    enum class PackDownloadState {
        PENDING_CONSENT,
        DOWNLOADING,
        READY,
        DECLINED,
        FAILED,
    }

    data class PackTransferStatus(
        val offer: RavePackOffer,
        val state: PackDownloadState,
        val progress: Float = 0f,
        val error: String? = null,
    )

    data class PreparedPack(
        val offer: RavePackOffer,
        val bytes: ByteArray,
        val packId: String,
    )

    private val cacheDir: Path by lazy {
        Store.file("rave-packs").also { Files.createDirectories(it) }
    }

    val packStatuses = mutableStateMapOf<String, PackTransferStatus>()
    var pendingApprovals by mutableStateOf<List<Pair<RavePackOffer, RaveEntry>>>(emptyList())
        private set

    private var savedSelectedPacks: List<String>? = null
    private val installedRavePackIds = LinkedHashMap<String, String>() // sha256 -> mc packId
    private val activeHandles = HashMap<String, AutoCloseable>()
    private val preparedLocalPacks = HashMap<String, PreparedPack>()

    fun prepareEnabledMusicPacks(ownerUuid: String, ownerName: String): List<PreparedPack> {
        val repo = mc.resourcePackRepository ?: return emptyList()
        val selected = repo.selectedIds
        val musicPackIds = MusicLibrary.packs.map { it.id }.toSet()
        val packsDir = File(mc.gameDirectory, "resourcepacks")
        val result = ArrayList<PreparedPack>()
        var total = 0L

        for (id in selected) {
            if (id !in musicPackIds) continue
            if (!id.startsWith("file/")) {
                // Server-provided or mod-bundled pack: do not redistribute without authorization
                LOGGER.info("Skipping non-local pack '{}' from Rave redistribution", id)
                continue
            }
            val fileName = id.removePrefix("file/")
            val entry = File(packsDir, fileName)
            if (!entry.exists()) continue

            val bytes = if (entry.isFile) {
                if (entry.length() > MAX_PACK_BYTES) continue
                entry.readBytes()
            } else {
                zipDirectory(entry)
            }
            if (bytes.isEmpty() || bytes.size > MAX_PACK_BYTES) continue
            if (total + bytes.size > MAX_TOTAL_BYTES) break

            val sha = sha256Hex(bytes)
            total += bytes.size
            val offer = RavePackOffer(
                sha256Hex = sha,
                name = fileName,
                ownerUuid = ownerUuid,
                ownerName = ownerName,
                sizeBytes = bytes.size.toLong(),
                sourceKind = if (entry.isDirectory) "folder" else "zip",
                approved = true,
            )
            val prepared = PreparedPack(offer, bytes, id)
            preparedLocalPacks[sha] = prepared
            result.add(prepared)
        }
        return result
    }

    fun prepareSinglePackForProposal(packId: String, ownerUuid: String, ownerName: String): PreparedPack? {
        if (!packId.startsWith("file/")) return null
        val fileName = packId.removePrefix("file/")
        val entry = File(mc.gameDirectory, "resourcepacks/$fileName")
        if (!entry.exists()) return null
        val bytes = if (entry.isFile) {
            if (entry.length() > MAX_PACK_BYTES) return null
            entry.readBytes()
        } else {
            zipDirectory(entry)
        }
        if (bytes.isEmpty() || bytes.size > MAX_PACK_BYTES) return null
        val sha = sha256Hex(bytes)
        val offer = RavePackOffer(
            sha256Hex = sha,
            name = fileName,
            ownerUuid = ownerUuid,
            ownerName = ownerName,
            sizeBytes = bytes.size.toLong(),
            sourceKind = if (entry.isDirectory) "folder" else "zip",
            approved = false,
        )
        return PreparedPack(offer, bytes, packId).also { preparedLocalPacks[sha] = it }
    }

    fun snapshotUserPacksIfNeeded() {
        if (savedSelectedPacks != null) return
        savedSelectedPacks = mc.resourcePackRepository?.selectedIds?.toList() ?: emptyList()
    }

    fun onApprovedPacksUpdated(
        offers: List<RavePackOffer>,
        selfUuid: String,
        hostUuid: String,
        bridge: RaveBridge,
    ) {
        snapshotUserPacksIfNeeded()
        val offerMap = offers.associateBy { it.sha256Hex.lowercase() }

        // Remove packs no longer in the manifest
        val removed = packStatuses.keys.filter { it !in offerMap }
        for (sha in removed) {
            activeHandles.remove(sha)?.close()
            packStatuses.remove(sha)
            if (!CueConfig.raveRetainPacks) {
                deactivateAndRemovePack(sha)
            }
        }

        // Register newly offered packs
        for ((sha, offer) in offerMap) {
            if (offer.ownerUuid == selfUuid) {
                packStatuses[sha] = PackTransferStatus(offer, PackDownloadState.READY, 1f)
                continue
            }
            if (sha in packStatuses) continue
            val cached = cachedZip(sha)
            if (cached != null) {
                installRavePack(sha, offer, cached, offer.ownerUuid == hostUuid)
                packStatuses[sha] = PackTransferStatus(offer, PackDownloadState.READY, 1f)
            } else {
                packStatuses[sha] = PackTransferStatus(offer, PackDownloadState.PENDING_CONSENT, 0f)
            }
        }
    }

    fun acceptPack(sha256Hex: String, hostUuid: String, bridge: RaveBridge, onInstalled: () -> Unit) {
        val sha = sha256Hex.lowercase()
        val status = packStatuses[sha] ?: return
        val cached = cachedZip(sha)
        if (cached != null) {
            installRavePack(sha, status.offer, cached, status.offer.ownerUuid == hostUuid)
            packStatuses[sha] = status.copy(state = PackDownloadState.READY, progress = 1f, error = null)
            onInstalled()
            return
        }

        val dest = cacheDir.resolve("$sha.zip")
        packStatuses[sha] = status.copy(state = PackDownloadState.DOWNLOADING, progress = 0f, error = null)
        val handle = bridge.requestPack(
            ownerUuid = status.offer.ownerUuid,
            sha256Hex = sha,
            destination = dest,
            onProgress = { received, total ->
                val p = if (total > 0) (received.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                mc.execute {
                    val cur = packStatuses[sha] ?: return@execute
                    packStatuses[sha] = cur.copy(state = PackDownloadState.DOWNLOADING, progress = p)
                }
            },
            onComplete = { result ->
                activeHandles.remove(sha)
                result.fold(
                    onSuccess = { path ->
                        mc.execute {
                            installRavePack(sha, status.offer, path, status.offer.ownerUuid == hostUuid)
                            packStatuses[sha] = status.copy(state = PackDownloadState.READY, progress = 1f, error = null)
                            onInstalled()
                        }
                    },
                    onFailure = { err ->
                        mc.execute {
                            packStatuses[sha] = status.copy(
                                state = PackDownloadState.FAILED,
                                progress = 0f,
                                error = err.message ?: "Download failed",
                            )
                        }
                    },
                )
            },
        )
        activeHandles[sha] = handle
    }

    fun declinePack(sha256Hex: String) {
        val sha = sha256Hex.lowercase()
        activeHandles.remove(sha)?.close()
        val status = packStatuses[sha] ?: return
        packStatuses[sha] = status.copy(state = PackDownloadState.DECLINED, progress = 0f, error = null)
    }

    fun cancelDownload(sha256Hex: String) {
        val sha = sha256Hex.lowercase()
        activeHandles.remove(sha)?.close()
        val status = packStatuses[sha] ?: return
        packStatuses[sha] = status.copy(state = PackDownloadState.PENDING_CONSENT, progress = 0f, error = null)
    }

    fun addPendingApproval(offer: RavePackOffer, track: RaveEntry) {
        val existing = pendingApprovals.filterNot { it.first.sha256Hex.equals(offer.sha256Hex, ignoreCase = true) }
        pendingApprovals = existing + (offer to track)
    }

    fun removePendingApproval(sha256Hex: String): Pair<RavePackOffer, RaveEntry>? {
        val found = pendingApprovals.firstOrNull { it.first.sha256Hex.equals(sha256Hex, ignoreCase = true) }
        if (found != null) {
            pendingApprovals = pendingApprovals.filterNot { it.first.sha256Hex.equals(sha256Hex, ignoreCase = true) }
        }
        return found
    }

    fun cleanupOnExit() {
        activeHandles.values.forEach { runCatching { it.close() } }
        activeHandles.clear()
        packStatuses.clear()
        pendingApprovals = emptyList()
        preparedLocalPacks.clear()

        val saved = savedSelectedPacks ?: return
        savedSelectedPacks = null

        mc.execute {
            val repo = mc.resourcePackRepository ?: return@execute
            val packsDir = File(mc.gameDirectory, "resourcepacks")
            val raveIds = installedRavePackIds.values.toSet()
            if (!CueConfig.raveRetainPacks) {
                for ((_, packId) in installedRavePackIds) {
                    val fileName = packId.removePrefix("file/")
                    if (fileName.startsWith("rave-")) {
                        runCatching { Files.deleteIfExists(packsDir.toPath().resolve(fileName)) }
                    }
                }
            }
            installedRavePackIds.clear()
            repo.reload()
            val restored = saved.filter { it !in raveIds }
            if (repo.selectedIds.toList() != restored) {
                repo.setSelected(restored)
                mc.reloadResourcePacks()
            }
        }
    }

    private fun installRavePack(sha: String, offer: RavePackOffer, cachedZip: Path, isHostPack: Boolean) {
        val repo = mc.resourcePackRepository ?: return
        val packsDir = File(mc.gameDirectory, "resourcepacks").toPath()
        Files.createDirectories(packsDir)
        val safeName = "rave-${sha.take(12)}-${offer.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
            .let { if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip" }
        val target = packsDir.resolve(safeName)
        if (!Files.exists(target)) {
            Files.copy(cachedZip, target, StandardCopyOption.REPLACE_EXISTING)
        }
        val packId = "file/$safeName"
        installedRavePackIds[sha] = packId
        repo.reload()
        val current = repo.selectedIds.toMutableList()
        if (packId !in current) {
            if (isHostPack) {
                current.add(packId)
            } else {
                // Insert above vanilla/user packs so guest pack audio overrides work, but below host Rave packs
                val firstHostIdx = current.indexOfFirst { id ->
                    installedRavePackIds.values.contains(id)
                }
                if (firstHostIdx >= 0) current.add(firstHostIdx, packId) else current.add(packId)
            }
            repo.setSelected(current)
            mc.reloadResourcePacks()
        }
    }

    private fun deactivateAndRemovePack(sha: String) {
        val packId = installedRavePackIds.remove(sha) ?: return
        mc.execute {
            val repo = mc.resourcePackRepository ?: return@execute
            val next = repo.selectedIds.filter { it != packId }
            if (next.size != repo.selectedIds.size) {
                repo.setSelected(next)
                mc.reloadResourcePacks()
            }
            val fileName = packId.removePrefix("file/")
            if (fileName.startsWith("rave-")) {
                runCatching { Files.deleteIfExists(File(mc.gameDirectory, "resourcepacks/$fileName").toPath()) }
            }
        }
    }

    private fun cachedZip(sha256Hex: String): Path? {
        val path = cacheDir.resolve("$sha256Hex.zip")
        if (!Files.isRegularFile(path)) return null
        val actual = runCatching { sha256Hex(Files.readAllBytes(path)) }.getOrNull()
        return path.takeIf { actual.equals(sha256Hex, ignoreCase = true) }
    }

    private fun zipDirectory(dir: File): ByteArray {
        val out = ByteArrayOutputStream()
        val files = dir.walkTopDown().filter { it.isFile }
            .associateBy { it.relativeTo(dir).path.replace(File.separatorChar, '/') }
            .toSortedMap()
        ZipOutputStream(out).use { zip ->
            files.forEach { (path, file) ->
                zip.putNextEntry(ZipEntry(path).apply { time = STABLE_ENTRY_TIME })
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}
