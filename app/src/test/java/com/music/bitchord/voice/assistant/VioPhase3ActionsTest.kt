package com.music.bitchord.voice.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 regression & coverage suite verifying natural voice phrasings across
 * English, Hindi/Hinglish, Spanish, Portuguese, and French (>= 5 phrasings per action)
 * without requiring any API key.
 */
class VioPhase3ActionsTest {

    @Test
    fun `transport actions pause resume next previous resolve across all 5 languages`() {
        listOf(
            "pause", "pause music", "pausa la música", "pausa a música", "mets en pause", "गाना रोको",
        ).forEach {
            assertEquals("Expected Pause for '$it'", AssistantIntent.Pause, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "resume", "continue playback", "continúa", "continúe", "reprendre", "chalu karo", "play the current song",
        ).forEach {
            assertEquals("Expected Resume for '$it'", AssistantIntent.Resume, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "next song", "skip this track", "siguiente canción", "próxima música", "chanson suivante", "अगला गाना", "play the next song",
        ).forEach {
            assertEquals("Expected NextTrack for '$it'", AssistantIntent.NextTrack, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "previous song", "go back", "canción anterior", "música anterior", "chanson précédente", "पिछला गाना",
        ).forEach {
            assertEquals("Expected PreviousTrack for '$it'", AssistantIntent.PreviousTrack, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }
    }

    @Test
    fun `queue and play next actions resolve cleanly across 5 languages`() {
        listOf(
            "add this to queue",
            "add this song to the queue",
            "add current song to queue",
            "queue this song",
            "is gaane ko queue mein add karo",
            "agrega esta canción a la cola",
            "adicionar esta música à fila",
            "ajoute cette chanson à la file",
        ).forEach {
            assertEquals("Expected AddCurrentToQueue for '$it'", AssistantIntent.AddCurrentToQueue, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "add Sienna to queue" to "Sienna",
            "queue Dekha Hi Nahi" to "Dekha Hi Nahi",
            "put Starboy on queue" to "Starboy",
            "agrega Blinding Lights a la cola" to "Blinding Lights",
            "adiciona Yellow à fila" to "Yellow",
            "ajoute Lejos de Ti à la file" to "Lejos de Ti",
            "Sienna ko queue mein add karo" to "Sienna",
        ).forEach { (phrase, expectedQuery) ->
            val parsed = IntentResolver.parseLocal(phrase, WakeWord.LUNA)
            assertEquals("Expected AddToQueue for '$phrase'", AssistantIntent.AddToQueue(expectedQuery), parsed)
        }

        listOf(
            "play Sienna next" to "Sienna",
            "put Starboy next" to "Starboy",
            "play Dekha Hi Nahi up next" to "Dekha Hi Nahi",
            "reproduce Yellow después" to "Yellow",
            "toca Blinding Lights depois" to "Blinding Lights",
            "joue Lejos de Ti ensuite" to "Lejos de Ti",
        ).forEach { (phrase, expectedQuery) ->
            val parsed = IntentResolver.parseLocal(phrase, WakeWord.LUNA)
            assertEquals("Expected PlayNext for '$phrase'", AssistantIntent.PlayNext(expectedQuery), parsed)
        }
    }

    @Test
    fun `video mode and start radio resolve from phone log phrasings across languages`() {
        listOf(
            "convert to video",
            "convert 2 video",
            "convert the song into video",
            "switch to video",
            "video chalao",
            "convertir a video",
            "converter para vídeo",
            "passer en vidéo",
        ).forEach {
            assertEquals("Expected ToggleVideoMode(true) for '$it'", AssistantIntent.ToggleVideoMode(true), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "convert to audio",
            "audio only",
            "switch back to audio",
            "video band karo",
            "cambiar a audio",
            "mudar para áudio",
            "passer en audio",
        ).forEach {
            assertEquals("Expected ToggleVideoMode(false) for '$it'", AssistantIntent.ToggleVideoMode(false), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "start radio for this song",
            "start radio",
            "play song radio",
            "is gaane ka radio chalao",
            "radio de esta canción",
            "rádio desta música",
            "radio de cette chanson",
        ).forEach {
            assertEquals("Expected StartRadio for '$it'", AssistantIntent.StartRadio, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }
    }

    @Test
    fun `volume full half numeric up down mute unmute resolve across 5 languages`() {
        listOf(
            "full volume", "set volume to full", "max volume", "awaz full karo", "volumen máximo", "volume au maximum",
        ).forEach {
            assertEquals("Expected Volume 100 for '$it'", AssistantIntent.SetVolumePercent(100), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "half volume", "set volume to half", "volumen a la mitad", "metade do volume", "volume à moitié",
        ).forEach {
            assertEquals("Expected Volume 50 for '$it'", AssistantIntent.SetVolumePercent(50), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "set volume to 35%", "volume 35", "pon el volumen al 35%", "coloque o volume em 35%", "mets le volume à 35%",
        ).forEach {
            assertEquals("Expected Volume 35 for '$it'", AssistantIntent.SetVolumePercent(35), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "volume up", "louder", "awaz badhao", "sube el volumen", "aumentar volume", "monte le volume",
        ).forEach {
            assertEquals("Expected Volume +15 for '$it'", AssistantIntent.AdjustVolumePercent(15), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "volume down", "quieter", "awaz kam karo", "baja el volumen", "diminuir volume", "baisse le volume",
        ).forEach {
            assertEquals("Expected Volume -15 for '$it'", AssistantIntent.AdjustVolumePercent(-15), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "mute", "silencio", "mudo", "muet", "म्यूट करो",
        ).forEach {
            assertEquals("Expected Mute for '$it'", AssistantIntent.SetVolumePercent(0), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "unmute", "unmute volume", "awaz kholo", "quitar silencio", "tirar do mudo", "réactiver le son",
        ).forEach {
            assertEquals("Expected UnmuteVolume for '$it'", AssistantIntent.UnmuteVolume, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }
    }

    @Test
    fun `sleep timer repeat shuffle like download lyrics and playlists resolve across languages`() {
        listOf(
            "set a sleep timer for 20 minutes",
            "sleep timer 20 minutes",
            "20 min ka sleep timer",
            "pon un temporizador de 20 minutos",
            "mets un minuteur pour 20 minutes",
        ).forEach {
            assertEquals("Expected 20m timer for '$it'", AssistantIntent.SetSleepTimerMinutes(20), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        assertEquals(AssistantIntent.SetSleepTimerAfterTrack, IntentResolver.parseLocal("stop after this song", WakeWord.LUNA))
        assertEquals(AssistantIntent.CancelSleepTimer, IntentResolver.parseLocal("cancel sleep timer", WakeWord.LUNA))
        assertEquals(AssistantIntent.CancelSleepTimer, IntentResolver.parseLocal("cancela el temporizador", WakeWord.LUNA))

        listOf(
            "repeat this song", "play this song on repeat", "is gaane ko repeat karo", "repetir canción", "répéter cette chanson",
        ).forEach {
            assertEquals("Expected repeat one for '$it'", AssistantIntent.SetRepeatMode("one"), IntentResolver.parseLocal(it, WakeWord.LUNA))
        }
        assertEquals(AssistantIntent.SetRepeatMode("all"), IntentResolver.parseLocal("repeat all", WakeWord.LUNA))
        assertEquals(AssistantIntent.SetRepeatMode("off"), IntentResolver.parseLocal("turn off repeat", WakeWord.LUNA))

        assertEquals(AssistantIntent.ToggleShuffle(true), IntentResolver.parseLocal("shuffle on", WakeWord.LUNA))
        assertEquals(AssistantIntent.ToggleShuffle(false), IntentResolver.parseLocal("turn off shuffle", WakeWord.LUNA))

        listOf(
            "like this song", "me gusta", "gostei", "j'aime", "लाइक करो",
        ).forEach {
            assertEquals("Expected LikeCurrent for '$it'", AssistantIntent.LikeCurrent, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "download this song", "save offline", "is gaane ko download karo", "डाउनलोड करो",
        ).forEach {
            assertEquals("Expected DownloadCurrent for '$it'", AssistantIntent.DownloadCurrent, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        listOf(
            "open lyrics", "show lyrics", "letras", "paroles",
        ).forEach {
            assertEquals("Expected OpenLyrics for '$it'", AssistantIntent.OpenLyrics, IntentResolver.parseLocal(it, WakeWord.LUNA))
        }

        assertEquals(AssistantIntent.AddToPlaylist("workout"), IntentResolver.parseLocal("add this song to workout playlist", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("best", "playlist"), IntentResolver.parseLocal("play playlist best from my library", WakeWord.LUNA))
        assertEquals(AssistantIntent.PlayQuery("best", "playlist"), IntentResolver.parseLocal("play best from best playlist", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(10), IntentResolver.parseLocal("skip 10 seconds", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(10), IntentResolver.parseLocal("skip 10 seconds of the song", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(10), IntentResolver.parseLocal("10 seconds", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(10), IntentResolver.parseLocal("captain second", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(30), IntentResolver.parseLocal("fast forward 30 seconds", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(60), IntentResolver.parseLocal("skip 1 minute ahead", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(10), IntentResolver.parseLocal("10 second aage karo", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(15), IntentResolver.parseLocal("adelanta 15 segundos", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(-10), IntentResolver.parseLocal("rewind 10 seconds of the song", WakeWord.LUNA))
        assertEquals(AssistantIntent.SeekRelativeSeconds(-20), IntentResolver.parseLocal("go back 20 seconds", WakeWord.LUNA))

        val tokensFile = java.io.File("src/main/assets/vio/kws/tokens.txt")
            .takeIf { it.exists() }
            ?: java.io.File("app/src/main/assets/vio/kws/tokens.txt")
        if (tokensFile.exists()) {
            val vocab = tokensFile.readLines().mapNotNull { line ->
                val idx = line.indexOf(' ')
                if (idx > 0) line.substring(0, idx) else null
            }.toSet()
            WakeWord.entries.forEach { ww ->
                SherpaKwsEngine.bpeVariantsFor(ww).forEach { variant ->
                    variant.split(" ").filter { it.isNotEmpty() }.forEach { tok ->
                        assertTrue("Token '$tok' in variant '$variant' for ${ww.name} missing from tokens.txt", tok in vocab)
                    }
                }
            }
        }

        assertFalse("Bare play must NOT resume directly", IntentResolver.parseLocal("play", WakeWord.LUNA) == AssistantIntent.Resume)
        assertTrue(IntentResolver.isBarePlayLeadCommand("play", WakeWord.LUNA))
    }
}
