package com.music.bitchord.voice.assistant

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.Normalizer

/**
 * Accent-insensitive, article-aware, split-title+artist <5ms matcher for multilingual voice queries
 * (normalized Levenshtein + token overlap + Hinglish vowel folding + `<title> by <artist>` verification).
 */
object FuzzySongMatcher {
    const val MIN_AUTO_PLAY_SCORE = 0.60f

    private val combiningMarksRegex = Regex("\\p{M}+")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val leadArticlesRegex = Regex("^(?:the|los|las|la|el|le|les)\\s+", RegexOption.IGNORE_CASE)
    private val modWords = setOf(
        "remix", "slowed", "reverb", "karaoke", "cover", "tribute",
        "instrumental", "8d", "lofi", "lo-fi", "nightcore",
    )

    data class ParsedSongQuery(
        val raw: String,
        val titlePart: String,
        val artistPart: String,
    )

    data class ScoredCandidate(
        val song: Song,
        val score: Float,
        val titleScore: Float,
        val artistScore: Float,
        val reason: String,
    )

    internal fun stripAccents(raw: String): String =
        combiningMarksRegex.replace(Normalizer.normalize(raw, Normalizer.Form.NFD), "")

    internal fun normalize(raw: String): String =
        stripAccents(raw)
            .lowercase()
            .replace(Regex("['’`]+s\\b"), "s")
            .replace(Regex("['’`]+"), "")
            .replace(nonWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    internal fun normalizeArtist(raw: String): String =
        normalize(raw).replace(leadArticlesRegex, "").trim()

    /**
     * Splits `<title> by <artist>` cleanly even when accents/articles differ, OR when `"by the"`
     * is omitted (e.g. `"Sienna The Marias"` or `"see Anna Marias"` matching candidate artists).
     */
    fun parseTitleAndArtist(
        query: String,
        candidateArtists: List<String> = emptyList(),
    ): ParsedSongQuery {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        val explicit = Regex("^(.+?)\\s+(?:by|from)\\s+(.+)$", RegexOption.IGNORE_CASE).find(clean)
        if (explicit != null) {
            val t = explicit.groupValues[1].trim()
            val a = explicit.groupValues[2].trim().replace(leadArticlesRegex, "").trim()
            if (t.isNotBlank() && a.isNotBlank()) {
                return ParsedSongQuery(raw = clean, titlePart = t, artistPart = a)
            }
        }
        // Fallback when "by" / "the" was dropped in STT ("Sienna The Marias", "Siana Marias", etc.)
        val tokens = normalize(clean).split(" ").filter { it.isNotBlank() }
        if (tokens.size >= 2 && candidateArtists.isNotEmpty()) {
            val normArtists = candidateArtists.map { normalizeArtist(it) }.filter { it.length >= 3 }.distinct()
            for (tailLen in minOf(3, tokens.size - 1) downTo 1) {
                val tail = normalizeArtist(tokens.takeLast(tailLen).joinToString(" "))
                if (tail.length < 3) continue
                val bestArtistMatch = normArtists.maxOfOrNull { candA ->
                    maxOf(
                        levenshteinSimilarity(tail, candA),
                        levenshteinSimilarity(phoneticFold(tail), phoneticFold(candA)) * 0.96f,
                        if (candA.contains(tail) || tail.contains(candA)) 0.85f else 0f,
                    )
                } ?: 0f
                if (bestArtistMatch >= 0.76f) {
                    val titleTokens = tokens.dropLast(tailLen).joinToString(" ").trim()
                    if (titleTokens.length >= 2) {
                        return ParsedSongQuery(raw = clean, titlePart = titleTokens, artistPart = tail)
                    }
                }
            }
        }
        return ParsedSongQuery(raw = clean, titlePart = clean, artistPart = "")
    }

    private val repeatedLettersRegex = Regex("(.)\\1+")

    private fun hinglishFold(s: String): String = s
        .replace("ee", "i")
        .replace("oo", "u")
        .replace("aa", "a")
        .replace("ph", "f")
        .replace("sh", "s")
        .replace("bh", "b")
        .replace("dh", "d")
        .replace("gh", "g")
        .replace("kh", "k")
        .replace("th", "t")
        .replace("z", "j")

    /** Phonetic fold (double letters collapsed, `ie`/`ia`/`ea`, `ck`/`k`, `ph`/`f`, `w`/`v`) for STT homophones like Siana/Sienna. */
    private fun phoneticFold(s: String): String = repeatedLettersRegex.replace(
        hinglishFold(s)
            .replace("ck", "k")
            .replace("qu", "k")
            .replace("ie", "ia")
            .replace("ea", "ia")
            .replace("ae", "e")
            .replace("y", "i"),
        "$1",
    )

    private fun soundexCode(word: String): String {
        val clean = word.lowercase().filter { it in 'a'..'z' }
        if (clean.length < 3) return ""
        val first = clean[0]
        fun code(c: Char): Char = when (c) {
            'b', 'f', 'p', 'v' -> '1'
            'c', 'g', 'j', 'k', 'q', 's', 'x', 'z' -> '2'
            'd', 't' -> '3'
            'l' -> '4'
            'm', 'n' -> '5'
            'r' -> '6'
            else -> '0'
        }
        val sb = StringBuilder().append(first)
        var prev = code(first)
        for (i in 1 until clean.length) {
            val c = code(clean[i])
            if (c != '0' && c != prev) {
                sb.append(c)
                if (sb.length == 4) break
            }
            if (clean[i] != 'h' && clean[i] != 'w') prev = c
        }
        while (sb.length < 4) sb.append('0')
        return sb.toString()
    }

    internal fun levenshteinSimilarity(a: String, b: String): Float {
        if (a == b) return 1f
        if (a.isEmpty() || b.isEmpty()) return 0f
        val la = a.length
        val lb = b.length
        var prev = IntArray(lb + 1) { it }
        var cur = IntArray(lb + 1)
        for (i in 1..la) {
            cur[0] = i
            val ca = a[i - 1]
            for (j in 1..lb) {
                val cost = if (ca == b[j - 1]) 0 else 1
                cur[j] = minOf(
                    cur[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        val dist = prev[lb]
        return (1f - dist.toFloat() / maxOf(la, lb).toFloat()).coerceIn(0f, 1f)
    }

    private fun tokenMatchWeight(qt: String, cw: String): Float {
        if (cw == qt) return 1f
        val qf = hinglishFold(qt)
        val cf = hinglishFold(cw)
        if (cf == qf) return 0.96f
        val qp = phoneticFold(qt)
        val cp = phoneticFold(cw)
        if (cp == qp) return 0.92f
        val sim = maxOf(
            levenshteinSimilarity(qt, cw),
            levenshteinSimilarity(qp, cp),
        )
        val sdxQ = soundexCode(qt)
        val sdxC = soundexCode(cw)
        val soundexHit = sdxQ.isNotEmpty() && sdxQ == sdxC && sim >= 0.60f
        return when {
            qt.length >= 4 && cw.contains(qt) -> 0.88f
            sim >= 0.72f -> sim
            soundexHit -> 0.82f
            else -> 0f
        }
    }

    private fun scoreFieldPair(spokenField: String, candidateField: String): Float {
        val qNorm = normalize(spokenField)
        val cNorm = normalize(IntentResolver.conciseSongTitle(candidateField).ifBlank { candidateField })
        val cFull = normalize(candidateField)
        if (qNorm.isEmpty() || cFull.isEmpty()) return 0f
        if (qNorm == cNorm || qNorm == cFull) return 1f

        val qFold = hinglishFold(qNorm)
        val cFold = hinglishFold(cNorm)
        if (qFold == cFold) return 0.97f

        val qPhon = phoneticFold(qNorm)
        val cPhon = phoneticFold(cNorm)
        val qJoined = qNorm.replace(" ", "")
        val cJoined = cNorm.replace(" ", "")
        val qJoinedPhon = phoneticFold(qJoined)
        val cJoinedPhon = phoneticFold(cJoined)
        val joinedPhonSim = when {
            qJoined.isEmpty() || cJoined.isEmpty() -> 0f
            qJoinedPhon == cJoinedPhon -> 0.95f
            soundexCode(qJoined).isNotEmpty() && soundexCode(qJoined) == soundexCode(cJoined) &&
                levenshteinSimilarity(qJoinedPhon, cJoinedPhon) >= 0.72f ->
                maxOf(0.86f, levenshteinSimilarity(qJoinedPhon, cJoinedPhon) * 0.94f)
            else -> levenshteinSimilarity(qJoinedPhon, cJoinedPhon) * 0.90f
        }
        val lev = maxOf(
            levenshteinSimilarity(qNorm, cNorm),
            levenshteinSimilarity(qFold, cFold),
            levenshteinSimilarity(qPhon, cPhon) * 0.95f,
            joinedPhonSim,
            if (cNorm != cFull) levenshteinSimilarity(qNorm, cFull) * 0.94f else 0f,
        )
        val qTokens = qNorm.split(" ").filter { it.length >= 2 && it !in setOf("by", "from", "song", "songs", "the") }
        val cWords = cFull.split(" ").filter { it.length >= 2 }
        val rawOverlap = if (qTokens.isEmpty()) 0f else {
            val hits = qTokens.sumOf { qt ->
                (cWords.maxOfOrNull { cw -> tokenMatchWeight(qt, cw) } ?: 0f).toDouble()
            }.toFloat()
            hits / qTokens.size.toFloat()
        }
        val overlap = if (qJoinedPhon == cJoinedPhon && qJoined.length >= 4) {
            maxOf(rawOverlap, 0.95f)
        } else {
            maxOf(rawOverlap, joinedPhonSim * 0.85f)
        }
        val containsBonus = when {
            cNorm == qNorm || cFold == qFold || cPhon == qPhon || cJoinedPhon == qJoinedPhon -> 0.22f
            cNorm.startsWith(qNorm) -> 0.14f
            cNorm.contains(qNorm) -> 0.10f
            else -> 0f
        }
        return ((lev * 0.52f) + (overlap * 0.48f) + containsBonus).coerceIn(0f, 1f)
    }

    private data class SplitScore(
        val combined: Float,
        val titleScore: Float,
        val artistScore: Float,
        val reason: String,
    )

    private fun computeSplitScore(query: String, title: String, artist: String, parsed: ParsedSongQuery): SplitScore {
        val qTitle = parsed.titlePart
        val qArtist = parsed.artistPart
        val tScore = scoreFieldPair(qTitle, title)
        val normCandArtist = normalizeArtist(artist)
        val normReqArtist = normalizeArtist(qArtist)
        val aScore = if (normCandArtist.isEmpty() || normReqArtist.isEmpty()) {
            0f
        } else {
            val reqJoined = normReqArtist.replace(" ", "")
            val reqPhon = phoneticFold(normReqArtist)
            val artistParts = artist.split(',', '&').map { normalizeArtist(it) }.filter { it.isNotEmpty() }
            (listOf(normCandArtist) + artistParts).maxOf { candA ->
                val candJoined = candA.replace(" ", "")
                val candPhon = phoneticFold(candA)
                maxOf(
                    levenshteinSimilarity(normReqArtist, candA),
                    levenshteinSimilarity(hinglishFold(normReqArtist), hinglishFold(candA)),
                    levenshteinSimilarity(reqPhon, candPhon) * 0.96f,
                    levenshteinSimilarity(phoneticFold(reqJoined), phoneticFold(candJoined)) * 0.95f,
                    if (candA == normReqArtist || candPhon == reqPhon) 1f else if (candA.contains(normReqArtist) || normReqArtist.contains(candA)) 0.88f else 0f,
                )
            }
        }
        val modifierPenalty = if (modWords.none { it in normalize(query) } && modWords.any { it in normalize(title) }) 0.20f else 0f
        var combined = (tScore * 0.58f + aScore * 0.42f - modifierPenalty).coerceIn(0f, 1f)
        val reason = if (tScore < 0.45f || aScore < 0.52f) {
            combined = minOf(combined, minOf(tScore, aScore).coerceAtMost(0.42f))
            "split_gate(t=${"%.2f".format(java.util.Locale.US, tScore)},a=${"%.2f".format(java.util.Locale.US, aScore)})"
        } else {
            "split_ok(t=${"%.2f".format(java.util.Locale.US, tScore)},a=${"%.2f".format(java.util.Locale.US, aScore)})"
        }
        return SplitScore(combined, tScore, aScore, reason)
    }

    /**
     * Scores [song] against spoken [query], splitting `<title> by <artist>` (explicitly or without `"by the"`),
     * ignoring accents and leading `"The"`, and requiring BOTH title and artist to match when an artist is present.
     */
    fun scoreCandidate(query: String, song: Song): ScoredCandidate {
        val parsed = parseTitleAndArtist(query, listOf(song.artist))
        if (parsed.artistPart.isNotBlank()) {
            val split = computeSplitScore(query, song.title, song.artist, parsed)
            return ScoredCandidate(song = song, score = split.combined, titleScore = split.titleScore, artistScore = split.artistScore, reason = split.reason)
        }

        val sim = similarity(query, song.title, song.artist)
        val tOnly = scoreFieldPair(query, song.title)
        val aOnly = if (song.artist.isNotBlank()) scoreFieldPair(query, song.artist) * 0.7f else 0f
        return ScoredCandidate(
            song = song,
            score = sim,
            titleScore = tOnly,
            artistScore = aOnly,
            reason = "fuzzy(s=${"%.2f".format(java.util.Locale.US, sim)})",
        )
    }

    /**
     * Computes similarity in [0f, 1f] between spoken [query] and candidate [title] (+ optional [artist]).
     */
    fun similarity(query: String, title: String, artist: String = ""): Float {
        if (artist.isNotBlank()) {
            val parsed = parseTitleAndArtist(query, listOf(artist))
            if (parsed.artistPart.isNotBlank()) {
                return computeSplitScore(query, title, artist, parsed).combined
            }
        }
        val qNorm = normalize(query)
        val tNorm = normalize(IntentResolver.conciseSongTitle(title).ifBlank { title })
        val tFull = normalize(title)
        if (qNorm.isEmpty() || tFull.isEmpty()) return 0f
        val modifierPenalty = if (modWords.none { it in qNorm } && modWords.any { it in tFull }) 0.25f else 0f
        if (qNorm == tFull) return 1f
        if (qNorm == tNorm) return (1f - modifierPenalty).coerceIn(0f, 1f)

        val qFold = hinglishFold(qNorm)
        val tFold = hinglishFold(tNorm)
        if (qFold == tFold) return (0.97f - modifierPenalty).coerceIn(0f, 1f)

        val lev = maxOf(
            levenshteinSimilarity(qNorm, tNorm),
            levenshteinSimilarity(qFold, tFold),
            if (tNorm != tFull) levenshteinSimilarity(qNorm, tFull) * 0.94f else 0f,
        )

        val qTokens = qNorm.split(" ").filter { it.length >= 2 && it !in setOf("by", "from", "song", "songs", "the") }
        val tWords = (tFull + " " + normalize(artist)).split(" ").filter { it.length >= 2 }
        val titlePortion = qNorm.replace(Regex("\\s+by\\s+.+$"), "").trim().ifEmpty { qNorm }
        val tFoldWithTitle = hinglishFold(titlePortion)
        val overlap = if (qTokens.isEmpty()) 0f else {
            val hits = qTokens.count { qt ->
                val qf = hinglishFold(qt)
                tWords.any { tw ->
                    tw == qt || hinglishFold(tw) == qf ||
                        (qt.length >= 4 && (tw.contains(qt) || levenshteinSimilarity(qt, tw) >= 0.78f))
                }
            }
            hits.toFloat() / qTokens.size.toFloat()
        }

        val containsBonus = when {
            tNorm == titlePortion || tFold == tFoldWithTitle -> 0.22f
            tNorm.startsWith(titlePortion) -> 0.14f
            tNorm.contains(titlePortion) -> 0.10f
            else -> 0f
        }
        return ((lev * 0.48f) + (overlap * 0.52f) + containsBonus - modifierPenalty).coerceIn(0f, 1f)
    }

    fun scoreCandidates(
        candidates: List<Song>,
        query: String,
        boostedLabel: String? = null,
    ): List<ScoredCandidate> {
        val normBoost = boostedLabel?.let { normalize(it) }.orEmpty()
        return candidates.map { song ->
            val sc = scoreCandidate(query, song)
            val candLabel = normalize("${song.title} by ${song.artist}")
            val boosted = if (normBoost.isNotEmpty() && levenshteinSimilarity(normBoost, candLabel) >= 0.86f) {
                sc.copy(score = maxOf(sc.score, 0.92f), reason = "${sc.reason}+learned_boost")
            } else sc
            boosted
        }.sortedByDescending { it.score }
    }

    fun pickBest(candidates: List<Song>, query: String, minThreshold: Float = MIN_AUTO_PLAY_SCORE): Song? {
        if (candidates.isEmpty()) return null
        val scored = scoreCandidates(candidates, query)
        val top = scored.firstOrNull() ?: return null
        val parsed = parseTitleAndArtist(query, candidates.map { it.artist })
        val singleTokenBoost = if (parsed.artistPart.isBlank()) {
            val qTokens = normalize(query).split(" ").filter { it.length >= 2 }
            if (qTokens.size == 1 && normalize(top.song.title).contains(qTokens[0])) maxOf(top.score, 0.78f) else top.score
        } else {
            top.score
        }
        return if (singleTokenBoost >= minThreshold) top.song else null
    }
}

/**
 * Speculative Pre-Search & Stream-URL Warmer:
 * While the user is still speaking after `"play ..."`, debounces 350ms, fetches top search matches,
 * and warms [StreamResolver] for the #1 track so playback starts in <200ms after speech ends.
 */
object SpeculativeTrackPrefetcher {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var activeJob: Job? = null
    @Volatile
    private var cachedQueryNorm: String = ""
    @Volatile
    private var cachedTrack: Song? = null
    @Volatile
    private var cachedAtMs: Long = 0L

    fun onPartialPlayQuery(rawQuery: String) {
        val clean = FuzzySongMatcher.normalize(rawQuery)
        if (clean.length < 3) return
        synchronized(lock) {
            if (clean == cachedQueryNorm && activeJob?.isActive == true) return
            activeJob?.cancel()
            activeJob = scope.launch {
                delay(350)
                val rows = YtMusicRepository.search(rawQuery.trim(), SearchFilter.SONGS)
                    .getOrNull().orEmpty()
                val candidates = rows.mapNotNull { row ->
                    when (row) {
                        is SearchResult.TopTrack -> row.song
                        is SearchResult.Track -> row.song
                        is SearchResult.Browse -> null
                    }
                }.take(5)
                val best = FuzzySongMatcher.pickBest(candidates, rawQuery) ?: return@launch
                cachedQueryNorm = clean
                cachedTrack = best
                cachedAtMs = System.currentTimeMillis()
                // Pre-resolve the stream URL in background so playback starts immediately at <200ms
                if (best.videoId.isNotBlank() && best.localUri == null) {
                    runCatching { StreamResolver.resolve(best.videoId) }
                }
            }
        }
    }

    fun consumeIfFresh(query: String, maxAgeMs: Long = 10_000L): Song? {
        val clean = FuzzySongMatcher.normalize(query)
        val hit = cachedTrack ?: return null
        val age = System.currentTimeMillis() - cachedAtMs
        if (age > maxAgeMs) return null
        val sim = FuzzySongMatcher.similarity(clean, hit.title, hit.artist)
        val querySim = FuzzySongMatcher.levenshteinSimilarity(clean, cachedQueryNorm)
        return if (clean == cachedQueryNorm || (querySim >= 0.80f && sim >= 0.65f)) {
            cachedTrack = null
            cachedQueryNorm = ""
            hit
        } else null
    }

    fun clear() {
        synchronized(lock) {
            activeJob?.cancel()
            activeJob = null
            cachedTrack = null
            cachedQueryNorm = ""
        }
    }
}
