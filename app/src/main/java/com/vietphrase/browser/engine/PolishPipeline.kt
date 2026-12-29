package com.vietphrase.browser.engine

/**
 * Open architecture hook for Tier C (on-demand LLM / NMT prose polishing).
 * Proper nouns from StoryNames and multi-char GlobalNames are locked into
 * stable placeholders ([VP_N0], [VP_N1], ...) before reaching any polisher,
 * and restored afterward with strict fallback to offline VietPhrase 2.0 output.
 */
data class PolishContext(
    val sourceUrlPrefix: String = "",
    val genreHint: String = "xianxia",
    val genreGuide: String = "",
    val storyNamesHint: List<Pair<String, String>> = emptyList(),
    val lockedBindingsCount: Int = 0
)

interface TextPolisher {
    val id: String
    suspend fun polish(lockedText: String, hint: PolishContext): Result<String>
}

class NoOpPolisher : TextPolisher {
    override val id: String = "noop_offline"
    override suspend fun polish(lockedText: String, hint: PolishContext): Result<String> =
        Result.success(lockedText)
}

data class PolishOutcome(
    val finalText: String,
    val usedPolisher: Boolean,
    val lockedPreview: String,
    val bindings: List<NameBinding>,
    val fallbackReason: String? = null
)

class NameLockedPolishRunner(
    private val engine: NativeVietPhraseEngine,
    private val polisher: TextPolisher = NoOpPolisher()
) {
    suspend fun run(sourceChinese: String, genreHint: String = "xianxia"): PolishOutcome {
        val offlineFallback = engine.convertSingle(sourceChinese, ConvertMode.DEFAULT_V2)
        val locked = engine.lockNames(sourceChinese)

        if (polisher is NoOpPolisher) {
            return PolishOutcome(
                finalText = restore(locked.lockedText, locked.bindings) ?: offlineFallback,
                usedPolisher = false,
                lockedPreview = locked.lockedText,
                bindings = locked.bindings
            )
        }

        val polished = polisher.polish(
            locked.lockedText,
            PolishContext(genreHint = genreHint, lockedBindingsCount = locked.bindings.size)
        )

        return polished.fold(
            onSuccess = { candidate ->
                val restored = restore(candidate, locked.bindings)
                if (restored != null) {
                    PolishOutcome(
                        finalText = restored,
                        usedPolisher = true,
                        lockedPreview = locked.lockedText,
                        bindings = locked.bindings
                    )
                } else {
                    PolishOutcome(
                        finalText = offlineFallback,
                        usedPolisher = false,
                        lockedPreview = locked.lockedText,
                        bindings = locked.bindings,
                        fallbackReason = "Polisher dropped required name placeholder"
                    )
                }
            },
            onFailure = { err ->
                PolishOutcome(
                    finalText = offlineFallback,
                    usedPolisher = false,
                    lockedPreview = locked.lockedText,
                    bindings = locked.bindings,
                    fallbackReason = err.message ?: "Polisher failed"
                )
            }
        )
    }

    private fun restore(text: String, bindings: List<NameBinding>): String? {
        var out = text
        for (b in bindings) {
            if (!out.contains(b.token)) return null
            out = out.replace(b.token, b.vi)
        }
        return out
    }
}
