package io.github.sadami3066.sora.vscreen

import java.io.File

internal class VirtualScreenAudioMuter(
    private val stateFile: File = DEFAULT_STATE_FILE,
    private val execOutput: (Array<String>) -> Pair<Int, String>,
) {
    private val lock = Any()
    private val muted = LinkedHashMap<String, String>()

    fun restoreStaleFromDisk() {
        synchronized(lock) {
            if (!stateFile.isFile) return
            val entries = parseStateFile(runCatching { stateFile.readText() }.getOrDefault(""))
            for ((pkg, previousMode) in entries) {
                setAudioMode(pkg, previousMode)
            }
            runCatching { stateFile.delete() }
        }
    }

    fun mutePackage(packageName: String): Boolean {
        val pkg = packageName.trim()
        if (!isMuteEligiblePackage(pkg)) return false
        synchronized(lock) {
            if (pkg in muted) return true
            val previousMode = queryAudioMode(pkg)
            if (previousMode == MODE_IGNORE || previousMode == MODE_DENY) return false
            muted[pkg] = previousMode
            persistLocked()
            val (code, _) = setAudioMode(pkg, MODE_IGNORE)
            if (code != 0) {
                muted.remove(pkg)
                persistLocked()
                return false
            }
            return true
        }
    }

    fun unmutePackage(packageName: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        synchronized(lock) {
            val previousMode = muted.remove(pkg) ?: return
            setAudioMode(pkg, previousMode)
            persistLocked()
        }
    }

    fun restoreAll() {
        synchronized(lock) {
            if (muted.isEmpty()) {
                runCatching { if (stateFile.exists()) stateFile.delete() }
                return
            }
            val snapshot = muted.toList()
            muted.clear()
            for ((pkg, previousMode) in snapshot) {
                setAudioMode(pkg, previousMode)
            }
            runCatching { stateFile.delete() }
        }
    }

    internal fun mutedPackages(): Map<String, String> = synchronized(lock) { muted.toMap() }

    private fun queryAudioMode(packageName: String): String {
        val (code, output) = runCatching {
            execOutput(arrayOf("cmd", "appops", "get", packageName, OP_PLAY_AUDIO))
        }.getOrDefault(-1 to "")
        if (code != 0) return MODE_DEFAULT
        return parseAppOpMode(output)
    }

    private fun setAudioMode(packageName: String, mode: String): Pair<Int, String> =
        runCatching {
            execOutput(arrayOf("cmd", "appops", "set", packageName, OP_PLAY_AUDIO, mode))
        }.getOrDefault(-1 to "")

    private fun persistLocked() {
        runCatching {
            if (muted.isEmpty()) {
                if (stateFile.exists()) stateFile.delete()
                return
            }
            stateFile.parentFile?.mkdirs()
            val content = muted.entries.joinToString("\n", postfix = "\n") { (pkg, mode) -> "$pkg=$mode" }
            val temp = File(stateFile.parentFile, "${stateFile.name}.tmp")
            temp.writeText(content)
            if (!temp.renameTo(stateFile)) {
                stateFile.writeText(content)
                temp.delete()
            }
        }
    }

    companion object {
        private const val OP_PLAY_AUDIO = "PLAY_AUDIO"
        private const val MODE_DEFAULT = "default"
        private const val MODE_ALLOW = "allow"
        private const val MODE_IGNORE = "ignore"
        private const val MODE_DENY = "deny"
        private const val MODE_FOREGROUND = "foreground"

        val DEFAULT_STATE_FILE = File("/data/local/tmp/sora-vscreen-muted.txt")

        private val PROTECTED_PACKAGES = setOf(
            "android",
            "com.android.shell",
            "com.android.systemui",
            "io.github.sadami3066.sora",
        )

        private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

        internal fun isMuteEligiblePackage(packageName: String): Boolean =
            packageName.isNotBlank() && packageName !in PROTECTED_PACKAGES && PACKAGE_REGEX.matches(packageName)

        internal fun parseAppOpMode(output: String): String {
            val lower = output.lowercase()
            val line = lower.lineSequence().firstOrNull { "play_audio:" in it } ?: lower
            return when {
                "play_audio: ignore" in line || ": ignore" in line -> MODE_IGNORE
                "play_audio: deny" in line || ": deny" in line -> MODE_DENY
                "play_audio: foreground" in line || ": foreground" in line -> MODE_FOREGROUND
                "play_audio: allow" in line || ": allow" in line -> MODE_ALLOW
                else -> MODE_DEFAULT
            }
        }

        internal fun parseStateFile(content: String): List<Pair<String, String>> =
            content.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && '=' in it }
                .mapNotNull { line ->
                    val sep = line.indexOf('=')
                    val pkg = line.substring(0, sep).trim()
                    val mode = line.substring(sep + 1).trim().lowercase()
                    if (!isMuteEligiblePackage(pkg)) return@mapNotNull null
                    val safeMode = when (mode) {
                        MODE_ALLOW, MODE_DEFAULT, MODE_FOREGROUND, MODE_IGNORE, MODE_DENY -> mode
                        else -> MODE_DEFAULT
                    }
                    pkg to safeMode
                }
                .toList()
    }
}
