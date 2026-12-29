package com.vietphrase.browser.engine

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ConvertMode {
    const val CLASSIC_FMM = 0
    const val V2_VITERBI = 1 shl 0
    const val SYNTAX_REWRITE = 1 shl 1
    const val DISAMBIGUATION = 1 shl 2
    const val LUAT_NHAN = 1 shl 3
    const val NO_CAP_START = 1 shl 4
    const val DEFAULT_V2 = V2_VITERBI or SYNTAX_REWRITE or DISAMBIGUATION or LUAT_NHAN

    fun buildFlags(
        useV2: Boolean,
        syntaxRewrite: Boolean = true,
        luatNhan: Boolean = true
    ): Int {
        if (!useV2) return if (luatNhan) LUAT_NHAN else CLASSIC_FMM
        var flags = V2_VITERBI or DISAMBIGUATION
        if (syntaxRewrite) flags = flags or SYNTAX_REWRITE
        if (luatNhan) flags = flags or LUAT_NHAN
        return flags
    }
}

data class AlignedSpan(
    val zhStart: Int,
    val zhEnd: Int,
    val zh: String,
    val viStart: Int,
    val viEnd: Int,
    val vi: String,
    val layer: Int
)

data class AlignedResult(
    val text: String,
    val spans: List<AlignedSpan>
)

data class NameBinding(
    val token: String,
    val zh: String,
    val vi: String
)

data class LockedTextResult(
    val lockedText: String,
    val bindings: List<NameBinding>
)

data class EngineStats(
    val vpEntries: Long = 0,
    val vpBytes: Long = 0,
    val vpDatUnits: Long = 0,
    val vpPoolBytes: Long = 0,
    val globalNameEntries: Long = 0,
    val globalNameBytes: Long = 0,
    val phienAmEntries: Long = 0,
    val phienAmBytes: Long = 0,
    val storyNameEntries: Long = 0,
    val luatNhanRules: Long = 0,
    val t2sEntries: Long = 0,
    val totalMmapBytes: Long = 0
)

class NativeVietPhraseEngine {

    init {
        System.loadLibrary("vietphrase_engine")
    }

    external fun nativeCompileTxtToVpd(
        txtPath: String,
        vpdPath: String,
        preserveMultiSense: Boolean
    ): Long

    external fun nativeLoadLayers(
        vpVpdPath: String,
        globalNamesVpdPath: String,
        phienAmVpdPath: String
    ): Boolean

    external fun nativeLoadLuatNhan(
        txtPath: String
    ): Int

    external fun nativeLoadT2S(
        txtPath: String
    ): Int

    external fun nativeToSimplified(
        text: String
    ): String

    fun toSimplified(text: String): String =
        if (text.isEmpty()) "" else nativeToSimplified(text)

    external fun nativeToHanViet(
        text: String
    ): String

    fun toHanViet(text: String): String =
        if (text.isBlank()) "" else nativeToHanViet(text)

    external fun nativeSetStoryNames(
        keys: Array<String>,
        values: Array<String>
    ): Int

    external fun nativeConvertBatch(
        inputBytes: ByteArray,
        modeFlags: Int
    ): ByteArray

    external fun nativeConvertAligned(
        text: String,
        modeFlags: Int
    ): String

    external fun nativeLockNames(
        text: String
    ): String

    external fun nativeGetStats(): String

    fun setStoryNamesMap(names: Map<String, String>): Int {
        val entries = names.entries.filter { it.key.isNotBlank() && it.value.isNotBlank() }
        val keys = Array(entries.size) { entries[it].key.trim() }
        val vals = Array(entries.size) { entries[it].value.trim() }
        return nativeSetStoryNames(keys, vals)
    }

    fun convertSingle(text: String, modeFlags: Int = ConvertMode.DEFAULT_V2): String {
        val res = convertBatch(listOf(text), modeFlags)
        return res.firstOrNull() ?: ""
    }

    fun convertBatch(items: List<String>, modeFlags: Int = ConvertMode.DEFAULT_V2): List<String> {
        if (items.isEmpty()) return emptyList()
        val encoded = encodeBatch(items)
        val rawOut = nativeConvertBatch(encoded, modeFlags)
        return decodeBatch(rawOut)
    }

    fun convertAligned(text: String, modeFlags: Int = ConvertMode.DEFAULT_V2): AlignedResult {
        val json = JSONObject(nativeConvertAligned(text, modeFlags))
        val outText = json.optString("text", "")
        val arr = json.optJSONArray("spans")
        val spans = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        AlignedSpan(
                            zhStart = obj.getInt("zhStart"),
                            zhEnd = obj.getInt("zhEnd"),
                            zh = obj.getString("zh"),
                            viStart = obj.getInt("viStart"),
                            viEnd = obj.getInt("viEnd"),
                            vi = obj.getString("vi"),
                            layer = obj.getInt("layer")
                        )
                    )
                }
            }
        }
        return AlignedResult(outText, spans)
    }

    fun lockNames(text: String): LockedTextResult {
        val json = JSONObject(nativeLockNames(text))
        val lockedText = json.optString("lockedText", "")
        val arr = json.optJSONArray("bindings")
        val bindings = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        NameBinding(
                            token = obj.getString("token"),
                            zh = obj.getString("zh"),
                            vi = obj.getString("vi")
                        )
                    )
                }
            }
        }
        return LockedTextResult(lockedText, bindings)
    }

    fun getStats(): EngineStats {
        val json = JSONObject(nativeGetStats())
        return EngineStats(
            vpEntries = json.optLong("vpEntries"),
            vpBytes = json.optLong("vpBytes"),
            vpDatUnits = json.optLong("vpDatUnits"),
            vpPoolBytes = json.optLong("vpPoolBytes"),
            globalNameEntries = json.optLong("globalNameEntries"),
            globalNameBytes = json.optLong("globalNameBytes"),
            phienAmEntries = json.optLong("phienAmEntries"),
            phienAmBytes = json.optLong("phienAmBytes"),
            storyNameEntries = json.optLong("storyNameEntries"),
            luatNhanRules = json.optLong("luatNhanRules"),
            t2sEntries = json.optLong("t2sEntries"),
            totalMmapBytes = json.optLong("totalMmapBytes")
        )
    }

    companion object {
        fun encodeBatch(items: List<String>): ByteArray {
            val baos = ByteArrayOutputStream(items.size * 64 + 8)
            val intBuf = ByteArray(4)
            fun writeIntLE(v: Int) {
                intBuf[0] = (v and 0xFF).toByte()
                intBuf[1] = ((v ushr 8) and 0xFF).toByte()
                intBuf[2] = ((v ushr 16) and 0xFF).toByte()
                intBuf[3] = ((v ushr 24) and 0xFF).toByte()
                baos.write(intBuf)
            }
            writeIntLE(items.size)
            for (s in items) {
                val b = s.toByteArray(Charsets.UTF_8)
                writeIntLE(b.size)
                baos.write(b)
            }
            return baos.toByteArray()
        }

        fun decodeBatch(data: ByteArray): List<String> {
            if (data.size < 4) return emptyList()
            val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val count = bb.int
            if (count <= 0 || count > 100_000) return emptyList()
            val out = ArrayList<String>(count)
            for (i in 0 until count) {
                if (bb.remaining() < 4) break
                val len = bb.int
                if (len < 0 || bb.remaining() < len) break
                val strBytes = ByteArray(len)
                bb.get(strBytes)
                out.add(String(strBytes, Charsets.UTF_8))
            }
            return out
        }

        fun layerLabel(layer: Int): String = when (layer) {
            4 -> "Story"
            3 -> "GName"
            2 -> "VP"
            1 -> "H-V"
            else -> "Raw"
        }
    }
}
