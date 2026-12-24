package com.music.bitchord.voice.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VioAssistantTest {

    @Test
    fun `wake matcher enforces strict two-word Hey calling and strips greeting cleanly`() {
        assertTrue(WakeWordMatcher.matchesWakePhrase("Hey Vio play Blinding Lights", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesWakePhrase("hey veera next song", WakeWord.VIRA))
        assertTrue(WakeWordMatcher.matchesWakePhrase("Hey Luka pause", WakeWord.LUCA))
        assertFalse(WakeWordMatcher.matchesWakePhrase("Hi Vio next song", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesWakePhrase("play blinding lights", WakeWord.VIO))

        val stripped = WakeWordMatcher.stripWakeGreeting("Hey Vio, play Tu Aisa Kaise Hai", WakeWord.VIO)
        assertEquals("play Tu Aisa Kaise Hai", stripped)
    }

    @Test
    fun `local intent parser resolves playback search and transport commands`() {
        val play = IntentResolver.parseLocal("Hey Vio play Tu Aisa Kaise Hai", WakeWord.VIO)
        assertTrue(play is AssistantIntent.PlayQuery)
        assertEquals("Tu Aisa Kaise Hai", (play as AssistantIntent.PlayQuery).query)

        assertEquals(AssistantIntent.Pause, IntentResolver.parseLocal("pause music", WakeWord.VIO))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("Hey Kai next song", WakeWord.KAI))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("skip this song", WakeWord.VIO))
        assertEquals(AssistantIntent.Pause, IntentResolver.parseLocal("pause this song", WakeWord.VIO))
        assertEquals(AssistantIntent.LikeCurrent, IntentResolver.parseLocal("like this song", WakeWord.VIO))
        assertEquals(AssistantIntent.SetVolumePercent(40), IntentResolver.parseLocal("set volume to 40%", WakeWord.VIO))
        assertEquals(AssistantIntent.ToggleKaraoke(true), IntentResolver.parseLocal("turn on karaoke", WakeWord.VIO))
        assertEquals(AssistantIntent.CurrentTime, IntentResolver.parseLocal("what's the time", WakeWord.VIO))
        assertEquals(AssistantIntent.CurrentTime, IntentResolver.parseLocal("Hey Vio what time is it?", WakeWord.VIO))
        assertEquals(AssistantIntent.CurrentDate, IntentResolver.parseLocal("what's the date", WakeWord.VIO))
        assertEquals(AssistantIntent.WhatIsPlaying, IntentResolver.parseLocal("what song is playing", WakeWord.VIO))
    }

    @Test
    fun `defaults match v2_0_7 spec with 5 curated female voice presets and Device Speech default`() {
        val reply = IntentResolver.parseStrictIntentJson("{\"action\":\"answer\",\"reply\":\"It is 2 PM.\"}")
        assertEquals(AssistantIntent.SpeakReply("It is 2 PM."), reply)

        val defaults = AssistantUiState()
        assertEquals(AssistantButtonStyle.EXPO_ORB, defaults.buttonStyle)
        assertEquals(AssistantAnimationPreset.EXPO_SIRI, defaults.animationPreset)
        assertEquals(AssistantSpeechEngine.AUTOMATIC, defaults.speechEngine)
        assertEquals(3, AssistantSpeechEngine.entries.size)
        AssistantSpeechEngine.entries.forEach { eng ->
            val blob = "${eng.label} ${eng.subtitle}".lowercase()
            assertFalse("Plain Understand Speech must not mention API names: $blob", blob.contains("groq") || blob.contains("openai") || blob.contains("gemini") || blob.contains("whisper"))
            assertFalse("Plain Understand Speech must not say zero-beep: $blob", blob.contains("zero-beep") || blob.contains("zero beep") || blob.contains("0 beep"))
        }
        assertEquals(AssistantSpeechEngine.AUTOMATIC, AssistantSpeechEngine.migrateLegacy("SYSTEM_SPEECH", hasApiKey = false))
        assertEquals(AssistantSpeechEngine.AUTOMATIC, AssistantSpeechEngine.migrateLegacy("SMART_AUTO", hasApiKey = true))
        assertEquals(AssistantSpeechEngine.AUTOMATIC, AssistantSpeechEngine.migrateLegacy("SYSTEM_ON_DEVICE", hasApiKey = false))
        assertEquals(AssistantSpeechEngine.OFFLINE_ONLY, AssistantSpeechEngine.migrateLegacy("ON_DEVICE_MODEL", hasApiKey = true))
        assertEquals(AssistantSpeechEngine.USE_API_KEY, AssistantSpeechEngine.migrateLegacy("GROQ_WHISPER", hasApiKey = true))
        assertEquals(AssistantSpeechEngine.AUTOMATIC, AssistantSpeechEngine.migrateLegacy("GROQ_WHISPER", hasApiKey = false))
        assertEquals(VioVoicePreset.LUNA, defaults.voicePreset)
        assertEquals(5, VioVoicePreset.entries.size)
        assertTrue(defaults.continuousConversation)

        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("play next song", WakeWord.VIO))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("Hey Vio play the next track", WakeWord.VIO))
        val wacosPlay = IntentResolver.parseWacosResponse("@play Kesariya\nPlaying Kesariya for you!")
        assertEquals(AssistantIntent.PlayQuery("Kesariya", "song"), wacosPlay.intent)
        assertEquals("Playing Kesariya for you!", wacosPlay.customReply)
        val wacosChat = IntentResolver.parseWacosResponse("My day is going great! Want me to put on a chill playlist?")
        assertTrue(wacosChat.intent is AssistantIntent.SpeakReply)

        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hevio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Bira", WakeWord.VIRA))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Hi Vira", WakeWord.VIRA))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Hi Vio", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("feel the view right now sienna", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("watch this video please", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("Gharahua", "song"), IntentResolver.parseWacosResponse("Sure! @play Gharahua\nPlaying Gharahua").intent)
        assertEquals(AssistantIntent.PlayQuery("Pehli Dafa", "song"), IntentResolver.parseLocal("Hey Vio Pehli Dafa bajao", WakeWord.VIO))

        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Veeo", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vera", WakeWord.VIRA))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Veo", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("the view from here is nice", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Luna", WakeWord.LUNA))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Luna play music", WakeWord.LUNA))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Luna play music", WakeWord.LUNA))

        assertEquals(AssistantLanguage.HINDI.whisperCode, "hi")
        assertTrue(OfflineAsrTier.WHISPER_SMALL_Q5.isWhisperGgml)
        val hindiPlay = IntentResolver.parseLocal("Hey Vio bajao Kesariya", WakeWord.VIO)
        assertTrue(hindiPlay is AssistantIntent.PlayQuery)
        assertEquals("Kesariya", (hindiPlay as AssistantIntent.PlayQuery).query)
        val hindiSuffixPlay = IntentResolver.parseLocal("Hey Luna Kesariya bajao", WakeWord.LUNA)
        assertTrue(hindiSuffixPlay is AssistantIntent.PlayQuery)
        assertEquals("Kesariya", (hindiSuffixPlay as AssistantIntent.PlayQuery).query)
        assertEquals(AssistantIntent.PlayLikedSongs, IntentResolver.parseLocal("Hey Luna play my liked songs", WakeWord.LUNA))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("siguiente", WakeWord.VIO))
        assertEquals(AssistantIntent.WeatherQuery(null), IntentResolver.parseWeatherQuery("How's the weather today?", WakeWord.VIO))
        assertEquals(AssistantIntent.WeatherQuery("Mumbai"), IntentResolver.parseWeatherQuery("weather in Mumbai", WakeWord.VIO))
        assertEquals(AssistantIntent.WeatherQuery(null), IntentResolver.parseWeatherQuery("आज मौसम कैसा है", WakeWord.VIO))
        assertTrue(IntentResolver.parseLocal("How are you?", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("Who are you?", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("Hey Vio kaise ho", WakeWord.VIO) is AssistantIntent.SpeakReply)

        val learned = WakeWordMatcher.extractLearnedAliases("Hey Weera play my liked songs", WakeWord.VIRA)
        assertTrue("weera" in learned)
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Weera play music", WakeWord.VIRA, learned))
        assertEquals(AssistantIntent.PlayQuery("केसरिया", "song"), IntentResolver.parseLocal("Hey Vira प्ले केसरिया", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("तुम ही हो", "song"), IntentResolver.parseLocal("Hey Vira तुम ही हो चला दो", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("Tere Vaaste", "song"), IntentResolver.parseLocal("Hey Vira Tere Vaaste baja do", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("Osho Jain", "artist"), IntentResolver.parseLocal("Hey Vira play songs by Osho Jain", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("Osho Jain", "artist"), IntentResolver.parseLocal("Osho Jain ke gane bajao", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("Late Night Vibes", "playlist"), IntentResolver.parseLocal("Hey Vira play Late Night Vibes playlist", WakeWord.VIRA))
        assertEquals(AssistantIntent.PlayQuery("Chill Mix", "playlist"), IntentResolver.parseLocal("play playlist Chill Mix", WakeWord.VIRA))
        assertEquals(
            AssistantIntent.PlayQuery("Osho Jain", "artist"),
            IntentResolver.parseStrictIntentJson("{\"action\":\"play\",\"kind\":\"artist\",\"query\":\"Osho Jain\"}"),
        )
        assertTrue(IntentResolver.parseLocal("kaisi ho", WakeWord.VIRA) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("cómo estás", WakeWord.VIRA) is AssistantIntent.SpeakReply)
        assertEquals(AssistantIntent.SetSleepTimerMinutes(30), IntentResolver.parseLocal("set sleep timer for 30 minutes", WakeWord.VIO))
        assertEquals(AssistantIntent.CancelSleepTimer, IntentResolver.parseLocal("cancel sleep timer", WakeWord.VIO))
        assertEquals(AssistantIntent.AddToPlaylist("Chill Mix"), IntentResolver.parseLocal("add this song to Chill Mix playlist", WakeWord.VIO))
        assertEquals(AssistantIntent.SetRepeatMode("one"), IntentResolver.parseLocal("loop this song", WakeWord.VIO))
        assertEquals(AssistantIntent.DownloadCurrent, IntentResolver.parseLocal("download this song", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("trending songs", "song"), IntentResolver.parseLocal("playsomething", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("kesariya", "song"), IntentResolver.parseLocal("playkesariya", WakeWord.VIO))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("skipsong", WakeWord.VIO))
        assertTrue(IntentResolver.parseLocal("How was your day?", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertEquals(
            AssistantIntent.PlayQuery("late-night", "playlist"),
            IntentResolver.parseLocal("play a late-night playlist", WakeWord.VIO),
        )
        assertTrue(IntentResolver.parseLocal("sorry", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("you're welcome", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("okay", WakeWord.VIO) is AssistantIntent.SpeakReply)

        // Stage-1 strict wake detection: "Hey [WakeName]" ONLY
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hevio", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("vo kya bol raha hai", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Hey view", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Hi Leo", WakeWord.VIO))
        assertTrue(WakeWordMatcher.extractLearnedAliases("hey talking play my liked songs", WakeWord.VIO).isEmpty())
        assertEquals(AssistantIntent.PlayQuery("Starboy", "song"), IntentResolver.parseCommandOnly("Play, Starboy.", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("Kesariya", "song"), IntentResolver.parseCommandOnly("Play. Kesariya", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("तू ऐसा कैसा है", "song"), IntentResolver.parseCommandOnly("प्ले, तू ऐसा कैसा है", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseCommandOnly("Play,", WakeWord.VIO))
        assertTrue(IntentResolver.isBarePlayLeadCommand("Play,", WakeWord.VIO))
        assertEquals(AssistantIntent.Resume, IntentResolver.parseWacosResponse("@play play").intent)
        assertEquals(AssistantIntent.SetSleepTimerMinutes(15), IntentResolver.parseCommandOnly("Hey Vio, pon un temporizador de 15 minutos", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayLikedSongs, IntentResolver.parseCommandOnly("joue mes titres likés", WakeWord.VIO))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseCommandOnly("nächster song", WakeWord.VIO))
        assertTrue(IntentResolver.parseLocal("merci", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(IntentResolver.parseLocal("こんにちは", WakeWord.VIO) is AssistantIntent.SpeakReply)
        assertTrue(AssistantSettingsStore.wakeAckEnabled.value)
        assertTrue(AssistantSettingsStore.bargeInEnabled.value)
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("he told me about my bio today", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("i love this scenic view", WakeWord.VIO))

        // Listener name recall
        assertEquals(
            AssistantIntent.SpeakReply("Your name is Priyanshu."),
            IntentResolver.parseOfflineChatFallback("what is my name", WakeWord.VIO, "Priyanshu"),
        )
        assertEquals(
            AssistantIntent.SpeakReply("Good morning, Priyanshu! What would you like to listen to?"),
            IntentResolver.parseOfflineChatFallback("good morning", WakeWord.VIO, "Priyanshu"),
        )

        // Language detection for song titles & all 6 core languages
        assertEquals("hi", IntentResolver.detectLanguageFamily("play Tum Hi Ho", "Tum Hi Ho"))
        assertEquals("ur", IntentResolver.detectLanguageFamily("کوئی گانا چلاؤ", ""))
        assertEquals("es", IntentResolver.detectLanguageFamily("reproduce Despacito", "Despacito"))
        assertEquals("pt", IntentResolver.detectLanguageFamily("tocar Garota de Ipanema", "Garota de Ipanema"))
        assertEquals("ar", IntentResolver.detectLanguageFamily("شغل أغنية", ""))
        assertEquals("सुनिए, Kesariya", IntentResolver.localizePlayAnnouncement("Kesariya", "hi"))
        assertEquals("Reproduciendo Despacito", IntentResolver.localizePlayAnnouncement("Despacito", "es"))
    }

    @Test
    fun `strict music mode, sherpa kws formatting, fuzzy matcher and acoustic door-bang gate behave cleanly`() {
        // Song vocals / lyrics should NEVER trigger Stage 1 while music is playing
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("hey view from the window", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("vo toh sahi hai", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("a bio in the dark", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("he said hi leo tonight", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("oh sky high", WakeWord.KAI, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("te veo otra vez", WakeWord.VIO, strictMusicMode = true))

        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vio", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("Vio pause", WakeWord.VIO, strictMusicMode = true))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vio pause", WakeWord.VIO, strictMusicMode = true))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("tum ho hey vio", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("hi vira next", WakeWord.VIRA, strictMusicMode = true))

        // Concise song title confirmation
        assertEquals("Kesariya", IntentResolver.conciseSongTitle("Kesariya (From \"Brahmastra\") [Full Video]"))
        assertEquals("Yellow", IntentResolver.conciseSongTitle("Yellow by Coldplay"))
        assertEquals("Playing Yellow", IntentResolver.localizePlayAnnouncement(IntentResolver.conciseSongTitle("Yellow (Official Video) | Coldplay"), "en"))

        // Bare "play" verb detection & STT phonetic slip resilience
        assertTrue(IntentResolver.isBarePlayLeadCommand("Hey Vio, play", WakeWord.VIO))
        assertTrue(IntentResolver.isBarePlayLeadCommand("play", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("Tu Aisa Kaise Hai", "song"), IntentResolver.parseLocal("paly Tu Aisa Kaise Hai", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("pray for me", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("pay the bill", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("let's play games", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("play safe today", WakeWord.VIO))

        // Pre-Gemini on-device basic tasks
        assertEquals(AssistantIntent.SetSleepTimerMinutes(15), IntentResolver.parseCommandOnly("set a 15 minute sleep timer", WakeWord.VIO))
        assertEquals(AssistantIntent.SetSleepTimerMinutes(120), IntentResolver.parseCommandOnly("set sleep timer for 2 hours", WakeWord.VIO))
        assertEquals(AssistantIntent.CancelSleepTimer, IntentResolver.parseCommandOnly("turn off the sleep timer", WakeWord.VIO))
        assertEquals(AssistantIntent.SeekRelativeSeconds(-36_000), IntentResolver.parseCommandOnly("restart this song", WakeWord.VIO))
        assertEquals(AssistantIntent.AdjustVolumePercent(15), IntentResolver.parseCommandOnly("turn up the volume", WakeWord.VIO))
        assertEquals(AssistantIntent.AdjustVolumePercent(-15), IntentResolver.parseCommandOnly("decrease volume", WakeWord.VIO))
        assertEquals(AssistantIntent.ToggleShuffle(true), IntentResolver.parseCommandOnly("shuffle my music", WakeWord.VIO))
        assertEquals(AssistantIntent.AddToPlaylist("Drive"), IntentResolver.parseCommandOnly("put this in Drive playlist", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseCommandOnly("how is the weather today", WakeWord.VIO))
        assertEquals(AssistantIntent.WeatherQuery("Mumbai"), IntentResolver.parseWeatherQuery("what is the weather in Mumbai", WakeWord.VIO))

        // Sherpa-ONNX keywords.txt formatting (no spaces in @label, Hey-only tokens)
        val kwLine = SherpaKwsEngine.buildKeywordsFileContent(WakeWord.LUNA, strictMusicMode = false, calibratedRmsFloor = 100f)
        assertTrue(kwLine.contains("@HEY_LUNA"))
        assertTrue(kwLine.startsWith(WakeWord.LUNA.kwsTokens))
        assertFalse(kwLine.contains("HI_"))

        // FuzzySongMatcher handles Hindi/Hinglish title spelling variants <5ms
        assertTrue(FuzzySongMatcher.similarity("Dekha Hi Nahi", "Dekha Hi Nahi - Osho Jain") >= 0.85f)
        assertTrue(FuzzySongMatcher.similarity("Tu Aisa Kaise Hai", "Tu Aisa Kaise Hai (Acoustic)") >= 0.85f)
        assertTrue(FuzzySongMatcher.similarity("Gharahua", "Gharwa", "") < 0.90f)
        assertTrue(FuzzySongMatcher.similarity("Pehli Dafa", "Pahli Dafa") >= 0.82f)

        // Synthetic door-bang transient rejected
        val bang = ShortArray(512) { i -> if (i < 4) 18000 else 250 }
        val bangMetrics = AcousticSpeechGate.analyze(bang)
        assertTrue(AcousticSpeechGate.isImpulsiveOrNonSpeech(bangMetrics, prevRms = 120.0))

        // Synthetic voiced speech passed
        val speech = ShortArray(512) { i ->
            (kotlin.math.sin(2.0 * Math.PI * 260.0 * i / 16000.0) * 5000.0 +
                kotlin.math.sin(2.0 * Math.PI * 620.0 * i / 16000.0) * 2800.0).toInt().toShort()
        }
        val speechMetrics = AcousticSpeechGate.analyze(speech)
        assertFalse(AcousticSpeechGate.isImpulsiveOrNonSpeech(speechMetrics, prevRms = speechMetrics.rms * 0.9))

        // Redaction check
        val sample = "key=gsk_1234567890abcdef token=Bearer abcdef123456 file=/storage/emulated/0/Music/test.mp3 win=C:\\Users\\priya\\secret"
        val clean = AssistantSettingsStore.redact(sample)
        assertFalse(clean.contains("gsk_1234567890abcdef"))
        assertFalse(clean.contains("abcdef123456"))
        assertFalse(clean.contains("/storage/emulated/0/Music/test.mp3"))
        assertFalse(clean.contains("priya"))

        // BPE tokens verification (SentencePiece gigaspeech subwords, zero ARPAbet HH EY)
        WakeWord.entries.forEach { ww ->
            assertFalse("WakeWord ${ww.name} must use BPE tokens", ww.kwsTokens.contains("HH "))
            assertTrue("WakeWord ${ww.name} must start with SentencePiece marker", ww.kwsTokens.startsWith("▁"))
        }

        // Volume, sleep timer (including spoken words), replay & play next fixes
        assertEquals(AssistantIntent.SetVolumePercent(50), IntentResolver.parseCommandOnly("set the volume to 50%", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetVolumePercent(50), IntentResolver.parseCommandOnly("set the volume to fifty percent", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetVolumePercent(75), IntentResolver.parseCommandOnly("make volume 75 percent", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetSleepTimerMinutes(15), IntentResolver.parseCommandOnly("set sleep timer for fifteen minutes", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetSleepTimerMinutes(30), IntentResolver.parseCommandOnly("turn on sleep timer", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(-36_000), IntentResolver.parseCommandOnly("play this song again", WakeWord.LUNA))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseCommandOnly("play next", WakeWord.LUNA))

        // Calibration phrase verifier rejects repetitive "hello hello hello" and accepts intended phrase
        assertFalse(isOnboardingCalibrationPhraseMatch("hello hello hello", "Hey Luna, play my liked songs", WakeWord.LUNA))
        assertTrue(isOnboardingCalibrationPhraseMatch("Hey Luna play my liked songs", "Hey Luna, play my liked songs", WakeWord.LUNA))

        // Full artist name announcements & playlists by artist parsing
        val withArtist = IntentResolver.formatSongWithArtist("Sienna (Official Audio)", "The Marias")
        assertEquals("Sienna by The Marias", withArtist)
        assertEquals("Playing Sienna by The Marias", IntentResolver.localizePlayAnnouncement(withArtist, "en"))
        assertEquals("Playing songs from The Marias", IntentResolver.localizeArtistAnnouncement("The Marias", "en"))
        assertEquals(AssistantIntent.PlayQuery("The Marias", "playlist"), IntentResolver.parseCommandOnly("play a playlist by The Marias", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("workout The Weeknd", "playlist"), IntentResolver.parseCommandOnly("play workout playlist by The Weeknd", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("The Marias", "playlist"), IntentResolver.parseCommandOnly("play The Marias's playlist", WakeWord.LUNA))

        // Phase 0 structured latency trace & redaction in Copy Debug Log
        AssistantSettingsStore.beginTraceTurn("wake:Hey Luna")
        AssistantSettingsStore.logPhase0("wake_detected", "phrase='Hey Luna' rms=420 key=gsk_supersecretkey999")
        AssistantSettingsStore.logPhase0("mic_ready", "stage=2 engine=SystemSpeech readyMs=95 path=/storage/emulated/0/Music/test.mp3")
        AssistantSettingsStore.logPhase0("speech_end", "engine=SystemSpeech speechMs=1200")
        AssistantSettingsStore.logPhase0("transcript", "alts=['play sienna']")
        AssistantSettingsStore.logPhase0("intent", "type=PlayQuery src=LOCAL parseMs=2")
        AssistantSettingsStore.logPhase0("search_result", "mode=REMOTE_YT dtMs=180")
        AssistantSettingsStore.logPhase0("action_done", "err=false dtMs=190")
        AssistantSettingsStore.logPhase0("tts_start", "preset=LUNA lang=en")
        val debugDump = AssistantSettingsStore.buildRedactedDebugLog()
        assertTrue(debugDump.contains("lastTurnLatency="))
        assertTrue(debugDump.contains("[wake_detected]"))
        assertTrue(debugDump.contains("[tts_start]"))
        assertFalse(debugDump.contains("gsk_supersecretkey999"))
        assertFalse(debugDump.contains("/storage/emulated/0/Music/test.mp3"))
    }

    @Test
    fun `assistant and app code never mute system or notification streams or change ringer mode`() {
        val projectRoot = generateSequence(java.io.File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { java.io.File(it, "app/src/main/java/com/music/bitchord").isDirectory }
            ?: error("Could not locate project root from ${System.getProperty("user.dir")}")

        val scanDirs = listOf(
            java.io.File(projectRoot, "app/src/main/java"),
            java.io.File(projectRoot, "shared/src"),
            java.io.File(projectRoot, "sharedUi/src"),
        )
        val forbidden = listOf("adjustStreamVolume", "setStreamMute", "ringerMode =", "setRingerMode", "setInterruptionFilter")
        val disallowedSetStream = Regex("setStreamVolume\\s*\\(\\s*(?!AudioManager\\.STREAM_MUSIC)")

        val violations = mutableListOf<String>()
        for (dir in scanDirs) {
            if (!dir.exists()) continue
            dir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val content = file.readText()
                    for (token in forbidden) {
                        if (content.contains(token)) {
                            violations += "${file.name} contains '$token'"
                        }
                    }
                    disallowedSetStream.findAll(content).forEach { m ->
                        violations += "${file.name} calls non-STREAM_MUSIC ${m.value}"
                    }
                }
        }
        assertTrue("Ringer/stream-muting violations found: $violations", violations.isEmpty())

        val wakeFile = java.io.File(projectRoot, "app/src/main/java/com/music/bitchord/voice/assistant/WakeWordDetector.kt").readText()
        assertFalse("WakeWordDetector must not import or use AudioManager", wakeFile.contains("AudioManager"))
        assertTrue("WakeWordDetector must wire EXTRA_AUDIO_SOURCE", wakeFile.contains("EXTRA_AUDIO_SOURCE"))
        assertTrue("WakeWordDetector must support createOnDeviceSpeechRecognizer", wakeFile.contains("createOnDeviceSpeechRecognizer"))
        assertTrue("WakeWordDetector must classify err 13 as MISSING_OFFLINE_LANGUAGE", wakeFile.contains("MISSING_OFFLINE_LANGUAGE"))
        assertTrue(AssistantSpeechEngine.entries.containsAll(listOf(AssistantSpeechEngine.AUTOMATIC, AssistantSpeechEngine.OFFLINE_ONLY, AssistantSpeechEngine.USE_API_KEY)))
    }

    @Test
    fun `split title and artist rejects Proud love by SIANA-MARIA and picks Sienna by The Marias ignoring accents and The`() {
        val siennaReal = com.music.bitchord.data.model.Song(
            videoId = "sienna_real",
            title = "Sienna",
            artist = "The Marías",
            thumbnailUrl = null,
        )
        val wrongProudLove = com.music.bitchord.data.model.Song(
            videoId = "proud_wrong",
            title = "Proud love",
            artist = "SIANA-MARIA",
            thumbnailUrl = null,
        )
        val lejosDeTi = com.music.bitchord.data.model.Song(
            videoId = "lejos_1",
            title = "Lejos de ti",
            artist = "The Marías",
            thumbnailUrl = null,
        )

        // 1) Explicit "by": accent & leading "The" stripped
        val parsedExplicit = FuzzySongMatcher.parseTitleAndArtist("Sienna by The Marias", listOf("The Marías"))
        assertEquals("Sienna", parsedExplicit.titlePart)
        assertEquals("Marias", parsedExplicit.artistPart)

        // 2) Missing "by the" ("Sienna The Marias" / "Siana Marias") still splits against candidate artists
        val parsedNoBy = FuzzySongMatcher.parseTitleAndArtist("Sienna The Marias", listOf("The Marías"))
        assertEquals("sienna", parsedNoBy.titlePart.lowercase())
        assertEquals("marias", parsedNoBy.artistPart.lowercase())

        // 3) Exact user phone transcripts:
        //    "Siana by the Maria", "please see Anna by the Maria's", "plasi Anna by the Maria"
        listOf(
            "Siana by the Maria" to listOf("Siana by the Maria"),
            "please see Anna by the Maria's" to IntentResolver.extractMisheardPlayCandidates("please see Anna by the Maria's", WakeWord.LUNA, listOf("The Marías")),
            "plasi Anna by the Maria" to IntentResolver.extractMisheardPlayCandidates("plasi Anna by the Maria", WakeWord.LUNA, listOf("The Marías")),
            "see Anna by the Maria's" to IntentResolver.extractMisheardPlayCandidates("see Anna by the Maria's", WakeWord.LUNA, listOf("The Marías")),
        ).forEach { (rawTranscript, cands) ->
            assertTrue("Expected misheard/play candidates for '$rawTranscript'", cands.isNotEmpty())
            val bestForTranscript = cands.maxOf { q -> FuzzySongMatcher.scoreCandidate(q, siennaReal).score }
            val proudBest = cands.maxOf { q -> FuzzySongMatcher.scoreCandidate(q, wrongProudLove).score }
            val picked = cands.firstNotNullOfOrNull { q -> FuzzySongMatcher.pickBest(listOf(wrongProudLove, siennaReal), q) }
            assertTrue("Expected Proud love score < 0.60 for '$rawTranscript', was $proudBest", proudBest < FuzzySongMatcher.MIN_AUTO_PLAY_SCORE)
            assertTrue("Expected Sienna score >= 0.62 for '$rawTranscript', was $bestForTranscript", bestForTranscript >= 0.62f)
            assertEquals("Expected Sienna picked for '$rawTranscript'", "sienna_real", picked?.videoId)
        }

        // Guard: non-music "please" / "see" chatter must NOT match or extract a song+artist play
        assertTrue(IntentResolver.extractMisheardPlayCandidates("please turn off the lights", WakeWord.LUNA).isEmpty())
        assertTrue(IntentResolver.extractMisheardPlayCandidates("see you tomorrow", WakeWord.LUNA).isEmpty())
        val bogusWithBy = IntentResolver.extractMisheardPlayCandidates("please remind me by tomorrow", WakeWord.LUNA)
        bogusWithBy.forEach { q ->
            val sc = FuzzySongMatcher.scoreCandidate(q, siennaReal)
            assertFalse("Bogus 'please' sentence must never pass strict song+artist gate: $sc", sc.titleScore >= 0.58f && sc.artistScore >= 0.58f && sc.score >= 0.62f)
        }

        // 4) Spanish title "Lejos de ti" garbled as "lay Josh deti": below 0.60 => pickBest returns null (triggers Whisper 2nd pass / choices), while exact "Lejos de ti" matches cleanly
        assertEquals(null, FuzzySongMatcher.pickBest(listOf(wrongProudLove, siennaReal), "lay Josh deti", minThreshold = FuzzySongMatcher.MIN_AUTO_PLAY_SCORE))
        assertEquals("lejos_1", FuzzySongMatcher.pickBest(listOf(siennaReal, lejosDeTi), "Lejos de ti")?.videoId)
    }

    @Test
    fun `bare play never resumes playback and 4s search retries once cleanly`() = kotlinx.coroutines.test.runTest {
        // Bare "play" must still flag isBarePlayLeadCommand, while explicit current-song resume commands map to Resume
        assertEquals(true, IntentResolver.isBarePlayLeadCommand("play", WakeWord.LUNA))
        assertFalse(IntentResolver.parseCommandOnly("play", WakeWord.LUNA) == AssistantIntent.Resume)
        assertEquals(AssistantIntent.Resume, IntentResolver.parseCommandOnly("resume", WakeWord.LUNA))
        assertEquals(AssistantIntent.Resume, IntentResolver.parseCommandOnly("play this song", WakeWord.LUNA))
        assertEquals(AssistantIntent.Resume, IntentResolver.parseCommandOnly("play the current song", WakeWord.LUNA))
        assertEquals(AssistantIntent.Resume, IntentResolver.parseCommandOnly("I asked you to play the current song", WakeWord.LUNA))

        // Calibration phrase check accepts real phrase variations & rejects random words (even with "Hey Luna")
        assertTrue(isOnboardingCalibrationPhraseMatch("Hey Luna play my like song", "Hey Luna, play my liked songs", WakeWord.LUNA))
        assertTrue(isOnboardingCalibrationPhraseMatch("Hey lunar what is playing right now", "Hey Luna, what's playing right now?", WakeWord.LUNA))
        assertFalse(isOnboardingCalibrationPhraseMatch("Hey Luna banana pineapple car", "Hey Luna, play my liked songs", WakeWord.LUNA))
        assertFalse(isOnboardingCalibrationPhraseMatch("hello hello hello", "Hey Luna, skip to the next track", WakeWord.LUNA))
        assertFalse(isOnboardingCalibrationPhraseMatch("apple orange mango", "Hey Luna, pause the music", WakeWord.LUNA))

        // 4s search timeout retries once, then reports timedOutAll = true if both stall
        val failOutcome = AndroidAssistantBridge.executeSearchWithTimeoutAndRetry(timeoutMs = 50L, maxRetries = 1) {
            kotlinx.coroutines.delay(150L)
            emptyList()
        }
        assertEquals(2, failOutcome.attemptsUsed)
        assertTrue(failOutcome.timedOutAll)
        assertTrue(failOutcome.rows.isEmpty())
    }

    @Test
    fun `phase4 tts removes unofficial urls and music kws strict mode boosts sensitivity cleanly`() {
        val projectRoot = generateSequence(java.io.File(System.getProperty("user.dir"))) { it.parentFile }
            .firstOrNull { java.io.File(it, "settings.gradle.kts").isFile && java.io.File(it, "app/src/main/java").isDirectory }
            ?: error("Could not locate project root")

        val ttsSource = java.io.File(
            projectRoot,
            "app/src/main/java/com/music/bitchord/voice/assistant/AssistantTtsEngine.kt",
        ).readText()
        assertFalse("Must remove unofficial translate.google.com TTS URL", ttsSource.contains("translate.google.com/translate_tts"))
        assertFalse("Must remove unofficial Bing Edge URL", ttsSource.contains("speech.platform.bing.com"))
        assertTrue("Verified voice classifier must exist", ttsSource.contains("classifyAndroidVoiceGender"))

        assertEquals("nova", VioVoiceCatalog.defaultOpenAiForGender(VoiceGender.FEMALE))
        assertEquals("onyx", VioVoiceCatalog.defaultOpenAiForGender(VoiceGender.MALE))
        assertEquals("Aoede", VioVoiceCatalog.defaultGeminiForGender(VoiceGender.FEMALE))
        assertEquals("Charon", VioVoiceCatalog.defaultGeminiForGender(VoiceGender.MALE))

        val quietKw = SherpaKwsEngine.buildKeywordsFileContent(WakeWord.LUNA, strictMusicMode = false, calibratedRmsFloor = 0f, userBoostScore = 3.10f, userThreshold = 0.055f)
        val musicKw = SherpaKwsEngine.buildKeywordsFileContent(WakeWord.LUNA, strictMusicMode = true, calibratedRmsFloor = 0f, userBoostScore = 3.10f, userThreshold = 0.055f)
        assertTrue("Quiet KWS config was:\n$quietKw", quietKw.contains(":3.10 #0.055"))
        assertTrue("Music KWS config was:\n$musicKw", musicKw.contains(":3.52 #0.035"))
        assertFalse(musicKw.lines().any {
            it.contains("@HEY_LUNA") &&
                !it.startsWith("▁HE Y") &&
                !it.startsWith("▁HE I") &&
                !it.startsWith("▁HE ") &&
                !it.startsWith("▁HE L") &&
                !it.startsWith("▁HA ") &&
                !it.startsWith("▁HA Y")
        })

        // Verify VioPlaybackRefBuffer handles normal frames and resets playback marker cleanly
        VioPlaybackRefBuffer.onAudioBlock(FloatArray(512) { 0.1f }, channelCount = 2, frameCount = 256, sampleRate = 48_000)
        assertTrue(VioPlaybackRefBuffer.isRenderingAudio(windowMs = 1_500L))
        VioPlaybackRefBuffer.resetPlaybackMarker()
        assertFalse(VioPlaybackRefBuffer.isRenderingAudio(windowMs = 1_500L))

        // Phase 4: Verify Supertonic 3 int8 downloader manifest + SherpaTtsEngine M/F speaker IDs + sliced raw phrases
        assertEquals(7, VoiceModelDownloader.supertonic3Files.size)
        assertTrue(VoiceModelDownloader.supertonic3Files.sumOf { it.second } in 140_000_000L..150_000_000L)
        assertEquals(0, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.FEMALE, VioVoicePreset.LUNA))
        assertEquals(1, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.FEMALE, VioVoicePreset.VIRA))
        assertEquals(2, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.FEMALE, VioVoicePreset.NOVA))
        assertEquals(3, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.FEMALE, VioVoicePreset.ARIA))
        assertEquals(5, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.MALE, VioVoicePreset.LUNA))
        assertEquals(6, SherpaTtsEngine.resolveSupertonicSpeakerId(VoiceGender.MALE, VioVoicePreset.VIRA))
        val rawDir = java.io.File(projectRoot, "app/src/main/res/raw")
        assertTrue(java.io.File(rawDir, "vio_ack_female.mp3").isFile)
        assertTrue(java.io.File(rawDir, "vio_ack_female_alt.mp3").isFile)
        assertTrue(java.io.File(rawDir, "vio_phrase_which_song.mp3").isFile)
        assertTrue(java.io.File(rawDir, "vio_phrase_didnt_catch.mp3").isFile)
        assertEquals(
            "Playing Tu Aisa Kaise Hai by Osho Jain",
            IntentResolver.localizePlayAnnouncement("Tu Aisa Kaise Hai by Osho Jain", "en"),
        )
        val tokensSet = java.io.File(projectRoot, "app/src/main/assets/vio/kws/tokens.txt")
            .readLines(Charsets.UTF_8)
            .mapNotNull { it.trim().split(Regex("\\s+")).firstOrNull()?.takeIf(String::isNotEmpty) }
            .toSet()
        WakeWord.entries.forEach { ww ->
            val variants = SherpaKwsEngine.bpeVariantsFor(ww)
            assertTrue("WakeWord $ww should have >= 12 BPE variants", variants.size >= 12)
            variants.forEach { variant ->
                variant.split(" ").filter { it.isNotEmpty() }.forEach { piece ->
                    assertTrue("Invalid BPE piece '$piece' in $ww variant '$variant'", piece in tokensSet)
                }
            }
        }
        VioPlaybackRefBuffer.setPlayerActive(true)
        assertTrue(VioPlaybackRefBuffer.isRenderingAudio())
        VioPlaybackRefBuffer.setPlayerActive(false)
        assertFalse(VioPlaybackRefBuffer.isRenderingAudio())
    }

    @Test
    fun `android auto car mode choices, mic source setting, and all car voice commands`() {
        // Spoken "first" / "second" disambiguation without touching the phone
        assertEquals(0, IntentResolver.parseSpokenChoiceIndex("first"))
        assertEquals(0, IntentResolver.parseSpokenChoiceIndex("Hey Luna, the first one", WakeWord.LUNA))
        assertEquals(0, IntentResolver.parseSpokenChoiceIndex("1"))
        assertEquals(0, IntentResolver.parseSpokenChoiceIndex("option one"))
        assertEquals(0, IntentResolver.parseSpokenChoiceIndex("पहला"))
        assertEquals(1, IntentResolver.parseSpokenChoiceIndex("second"))
        assertEquals(1, IntentResolver.parseSpokenChoiceIndex("the second one"))
        assertEquals(1, IntentResolver.parseSpokenChoiceIndex("2"))
        assertEquals(1, IntentResolver.parseSpokenChoiceIndex("दूसरा"))
        assertEquals(null, IntentResolver.parseSpokenChoiceIndex("second", maxChoices = 1))
        assertEquals(null, IntentResolver.parseSpokenChoiceIndex("play Sienna by The Marias"))

        // Car microphone source setting
        assertEquals(CarMicSource.AUTO, CarMicSource.fromId("auto"))
        assertEquals(CarMicSource.PHONE_MIC, CarMicSource.fromId("phone"))
        assertEquals(CarMicSource.CAR_BLUETOOTH, CarMicSource.fromId("bluetooth"))
        assertEquals(CarMicSource.AUTO, CarMicSource.fromId("unknown_fallback"))

        // All required car commands resolve accurately
        assertEquals(AssistantIntent.PlayQuery("Lejos de Ti", "song"), IntentResolver.parseLocal("play Lejos de Ti", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("Osho Jain", "artist"), IntentResolver.parseLocal("play songs by Osho Jain", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("Road Trip", "playlist"), IntentResolver.parseLocal("play playlist Road Trip", WakeWord.LUNA))
        assertEquals(AssistantIntent.AddToQueue("Kesariya"), IntentResolver.parseLocal("add Kesariya to queue", WakeWord.LUNA))
        assertEquals(AssistantIntent.AddCurrentToQueue, IntentResolver.parseLocal("add this to queue", WakeWord.LUNA))
        assertEquals(AssistantIntent.Pause, IntentResolver.parseLocal("pause", WakeWord.LUNA))
        assertEquals(AssistantIntent.Resume, IntentResolver.parseLocal("resume", WakeWord.LUNA))
        assertTrue(IntentResolver.isBarePlayLeadCommand("play", WakeWord.LUNA))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("next", WakeWord.LUNA))
        assertEquals(AssistantIntent.PreviousTrack, IntentResolver.parseLocal("previous", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetRepeatMode("one"), IntentResolver.parseLocal("repeat this song", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetRepeatMode("all"), IntentResolver.parseLocal("repeat all", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetRepeatMode("off"), IntentResolver.parseLocal("repeat off", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetVolumePercent(60), IntentResolver.parseLocal("set volume to 60%", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetSleepTimerMinutes(20), IntentResolver.parseLocal("set a sleep timer for 20 minutes", WakeWord.LUNA))

        // Focus auto-resume policy: never auto-resumes when user manually paused, resumes only after genuine focus loss while playing
        assertFalse(com.music.bitchord.playback.FocusAutoResumePolicy.canSchedule(autoResumeEnabled = true, manuallyPaused = true))
        assertFalse(com.music.bitchord.playback.FocusAutoResumePolicy.canSchedule(autoResumeEnabled = false, manuallyPaused = false))
        assertTrue(com.music.bitchord.playback.FocusAutoResumePolicy.canSchedule(autoResumeEnabled = true, manuallyPaused = false))
        assertFalse(
            com.music.bitchord.playback.FocusAutoResumePolicy.canExecuteResume(
                autoResumeEnabled = true,
                manuallyPaused = true,
                playWhenReady = false,
                playbackEnded = false,
                hasCurrentItem = true,
            ),
        )
        assertTrue(
            com.music.bitchord.playback.FocusAutoResumePolicy.canExecuteResume(
                autoResumeEnabled = true,
                manuallyPaused = false,
                playWhenReady = false,
                playbackEnded = false,
                hasCurrentItem = true,
            ),
        )

        // Validate every single KWS BPE token piece across all 8 wake words against bundled tokens.txt
        val tokensFile = java.io.File("src/main/assets/vio/kws/tokens.txt").takeIf { it.isFile }
            ?: java.io.File("app/src/main/assets/vio/kws/tokens.txt")
        assertTrue("tokens.txt must exist for KWS token verification", tokensFile.isFile)
        val validSymbols = tokensFile.readLines(Charsets.UTF_8)
            .mapNotNull { line -> line.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() } }
            .toHashSet()
        WakeWord.entries.forEach { ww ->
            val variants = SherpaKwsEngine.bpeVariantsFor(ww)
            assertTrue("Expected BPE variants for ${ww.name}", variants.size >= 8)
            variants.forEach { seq ->
                val pieces = seq.trim().split(' ').filter { it.isNotEmpty() }
                assertTrue("Expected >= 2 BPE pieces for ${ww.name}: $seq", pieces.size >= 2)
                pieces.forEach { tok ->
                    assertTrue("Invalid KWS BPE token '$tok' in variant '$seq' for ${ww.name}", tok in validSymbols)
                }
            }
        }
    }

    @Test
    fun v209_hotfix_shayari_routing_and_crash_log_formatting_work() {
        assertFalse(IntentResolver.parseLocal("Eik shairi sunao.", WakeWord.LUNA) is AssistantIntent.PlayQuery)
        assertFalse(IntentResolver.parseLocal("shayari sunao", WakeWord.LUNA) is AssistantIntent.PlayQuery)

        val formatted = com.music.bitchord.data.CrashLogStore.formatEntry(
            com.music.bitchord.data.CrashLogEntry(
                id = "test_1",
                timestampMs = 1_766_560_000_000L,
                kind = "UNCAUGHT_EXCEPTION",
                title = "IllegalStateException: test",
                threadName = "main",
                appVersion = "v2.0.9 (54)",
                deviceInfo = "Test Device",
                batteryInfo = "battery=19% charging=false powerSaver=true",
                trace = "java.lang.IllegalStateException: test",
            ),
        )
        assertTrue(formatted.contains("UNCAUGHT_EXCEPTION"))
        assertTrue(formatted.contains("v2.0.9 (54)"))
        assertTrue(formatted.contains("powerSaver=true"))
    }
}
