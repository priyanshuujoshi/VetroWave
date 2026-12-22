package com.music.bitchord.voice.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VioAssistantTest {

    @Test
    fun `2-voice pairing maps female and male wake words accurately`() {
        listOf(WakeWord.VIO, WakeWord.VIRA, WakeWord.LUNA, WakeWord.NOVA).forEach {
            assertEquals(VoiceGender.FEMALE, it.gender)
        }
        listOf(WakeWord.LUCA, WakeWord.RIO, WakeWord.KAI, WakeWord.NICO).forEach {
            assertEquals(VoiceGender.MALE, it.gender)
        }
    }

    @Test
    fun `wake matcher accepts natural greetings and phonetic whisper aliases`() {
        assertTrue(WakeWordMatcher.matchesWakePhrase("Hey Vio play Blinding Lights", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesWakePhrase("hi veera next song", WakeWord.VIRA))
        assertTrue(WakeWordMatcher.matchesWakePhrase("Hello Luka pause", WakeWord.LUCA))
        assertTrue(WakeWordMatcher.matchesWakePhrase("Bio volume 70", WakeWord.VIO))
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
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("Hi Kai next song", WakeWord.KAI))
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
    fun `strict JSON parser extracts conversational answer and defaults match v2 spec`() {
        val reply = IntentResolver.parseStrictIntentJson("{\"action\":\"answer\",\"reply\":\"It is 2 PM.\"}")
        assertEquals(AssistantIntent.SpeakReply("It is 2 PM."), reply)

        val defaults = AssistantUiState()
        assertEquals(AssistantButtonStyle.EXPO_ORB, defaults.buttonStyle)
        assertEquals(AssistantAnimationPreset.EXPO_SIRI, defaults.animationPreset)
        assertEquals(AssistantSpeechEngine.SMART_AUTO, defaults.speechEngine)
        assertEquals(AssistantTtsProvider.FREE_NEURAL, defaults.ttsProvider)
        assertTrue(defaults.continuousConversation)
        assertEquals(6, PiperVoiceOption.entries.size)
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("play next song", WakeWord.VIO))
        assertEquals(AssistantIntent.NextTrack, IntentResolver.parseLocal("Hey Vio play the next track", WakeWord.VIO))
        val wacosPlay = IntentResolver.parseWacosResponse("@play Kesariya\nPlaying Kesariya for you!")
        assertEquals(AssistantIntent.PlayQuery("Kesariya", "song"), wacosPlay.intent)
        assertEquals("Playing Kesariya for you!", wacosPlay.customReply)
        val wacosChat = IntentResolver.parseWacosResponse("My day is going great! Want me to put on a chill playlist?")
        assertTrue(wacosChat.intent is AssistantIntent.SpeakReply)
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hevio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Bira", WakeWord.VIRA))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("feel the view right now sienna", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("watch this video please", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("Gharahua", "song"), IntentResolver.parseWacosResponse("Sure! @play Gharahua\nPlaying Gharahua").intent)
        assertEquals(AssistantIntent.PlayQuery("Pehli Dafa", "song"), IntentResolver.parseLocal("Hey Vio Pehli Dafa bajao", WakeWord.VIO))
        assertEquals(10, VioVoiceCatalog.freeCloudVoices.size)
        assertTrue("en-US" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("en-IN" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("en-AU" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("hi" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("ur" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("es" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("pt" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue("ar" in VioVoiceCatalog.freeCloudVoices.map { it.id })
        assertTrue(WakeWordMatcher.matchesWakePhrase("Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesWakePhrase("Hi Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Veeo", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hi Vira", WakeWord.VIRA))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hi Vera", WakeWord.VIRA))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Veo", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("the view from here is nice", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Luna", WakeWord.LUNA))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Luna play music", WakeWord.LUNA))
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
        assertEquals(
            AssistantIntent.PlayQuery("trending Hindi songs", "song"),
            IntentResolver.parseLocal("mere liye gaana play karogi", WakeWord.VIRA),
        )
        assertEquals(
            AssistantIntent.PlayQuery("trending Hindi songs", "song"),
            IntentResolver.parseLocal("मेरे लिए गाना प्ले करोगी", WakeWord.VIRA),
        )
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

        // Stage-1 strict wake detection: high recall on real calls, zero song/conversational false triggers
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("V.O.", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hi Vio", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey view", WakeWord.VIO))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hi Leo", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("he told me about my bio today", WakeWord.VIO))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("i love this scenic view", WakeWord.VIO))

        // Listener name recall & gender catalog classification
        assertEquals(
            AssistantIntent.SpeakReply("Your name is Priyanshu."),
            IntentResolver.parseOfflineChatFallback("what is my name", WakeWord.VIO, "Priyanshu"),
        )
        assertEquals(
            AssistantIntent.SpeakReply("Good morning, Priyanshu! What would you like to listen to?"),
            IntentResolver.parseOfflineChatFallback("good morning", WakeWord.VIO, "Priyanshu"),
        )
        assertTrue(PiperVoiceCatalog.isVoiceFemale("en_US-hfc_female-medium"))
        assertTrue(PiperVoiceCatalog.isVoiceFemale("hi_IN-priyamvada-medium"))
        assertFalse(PiperVoiceCatalog.isVoiceFemale("en_US-ryan-medium"))
        assertFalse(PiperVoiceCatalog.isVoiceFemale("hi_IN-rohan-medium"))
        assertFalse(PiperVoiceCatalog.isVoiceFemale("hi_IN-pratham-medium"))
        assertTrue(PiperVoiceCatalog.isVoiceFemale("ur_PK-aegis_female-medium"))
        assertFalse(PiperVoiceCatalog.isVoiceFemale("ur_PK-fasih-medium"))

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
    fun `strict music mode blocks song lyric false triggers while hearing user wake calls`() {
        // Song vocals / lyrics should NEVER trigger Stage 1 while music is playing
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("hey view from the window", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("a bio in the dark", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("he said hi leo tonight", WakeWord.VIO, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("oh sky high", WakeWord.KAI, strictMusicMode = true))
        assertFalse(WakeWordMatcher.matchesStrictStage1Wake("te veo otra vez", WakeWord.VIO, strictMusicMode = true))

        // Real user calls ("Hey Vio", "Vio pause", or user calling inside a continuous song window) MUST trigger
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Hey Vio", WakeWord.VIO, strictMusicMode = true))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("Vio pause", WakeWord.VIO, strictMusicMode = true))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("tum ho hey vio", WakeWord.VIO, strictMusicMode = true))
        assertTrue(WakeWordMatcher.matchesStrictStage1Wake("hi vira next", WakeWord.VIRA, strictMusicMode = true))

        // Concise song title confirmation ("Playing [song name]" without redundant subtitles/artist clutter)
        assertEquals("Kesariya", IntentResolver.conciseSongTitle("Kesariya (From \"Brahmastra\") [Full Video]"))
        assertEquals("Yellow", IntentResolver.conciseSongTitle("Yellow by Coldplay"))
        assertEquals("Playing Yellow", IntentResolver.localizePlayAnnouncement(IntentResolver.conciseSongTitle("Yellow (Official Video) | Coldplay"), "en"))

        // Bare "play" verb detection & STT phonetic slip resilience without false positives
        assertTrue(IntentResolver.isBarePlayLeadCommand("Hey Vio, play", WakeWord.VIO))
        assertTrue(IntentResolver.isBarePlayLeadCommand("play", WakeWord.VIO))
        assertEquals(AssistantIntent.PlayQuery("Tu Aisa Kaise Hai", "song"), IntentResolver.parseLocal("paly Tu Aisa Kaise Hai", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("pray for me", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("pay the bill", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("let's play games", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseLocal("play safe today", WakeWord.VIO))

        // Pre-Gemini on-device basic tasks work without API key; weather/complex queries require API key
        assertEquals(AssistantIntent.SetSleepTimerMinutes(15), IntentResolver.parseCommandOnly("set a 15 minute sleep timer", WakeWord.VIO))
        assertEquals(AssistantIntent.SetSleepTimerMinutes(120), IntentResolver.parseCommandOnly("set sleep timer for 2 hours", WakeWord.VIO))
        assertEquals(AssistantIntent.CancelSleepTimer, IntentResolver.parseCommandOnly("turn off the sleep timer", WakeWord.VIO))
        assertEquals(AssistantIntent.SeekRelativeSeconds(-36_000), IntentResolver.parseCommandOnly("restart this song", WakeWord.VIO))
        assertEquals(AssistantIntent.SetVolumePercent(85), IntentResolver.parseCommandOnly("turn up the volume", WakeWord.VIO))
        assertEquals(AssistantIntent.ToggleShuffle(true), IntentResolver.parseCommandOnly("shuffle my music", WakeWord.VIO))
        assertEquals(AssistantIntent.AddToPlaylist("Drive"), IntentResolver.parseCommandOnly("put this in Drive playlist", WakeWord.VIO))
        assertEquals(AssistantIntent.Unknown, IntentResolver.parseCommandOnly("how is the weather today", WakeWord.VIO))
        assertEquals(AssistantIntent.WeatherQuery("Mumbai"), IntentResolver.parseWeatherQuery("what is the weather in Mumbai", WakeWord.VIO))
    }

    @Test
    fun `debug log redaction hides api keys bearer tokens and user paths`() {
        val sample = "key=gsk_1234567890abcdef token=Bearer abcdef123456 file=/storage/emulated/0/Music/test.mp3 win=C:\\Users\\priya\\secret"
        val clean = AssistantSettingsStore.redact(sample)
        assertFalse(clean.contains("gsk_1234567890abcdef"))
        assertFalse(clean.contains("abcdef123456"))
        assertFalse(clean.contains("/storage/emulated/0/Music/test.mp3"))
        assertFalse(clean.contains("priya"))
    }
}
