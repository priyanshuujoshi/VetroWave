package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_player_next
import com.music.bitchord.sharedui.resources.ic_player_pause
import com.music.bitchord.sharedui.resources.ic_player_play
import com.music.bitchord.sharedui.resources.ic_player_previous
import org.jetbrains.compose.resources.painterResource

/**
 * Exposes the exact Apple Music / BitChord player transport vectors
 * (`ic_player_play`, `ic_player_pause`, `ic_player_previous`, `ic_player_next`)
 * to external modules such as `:desktop` so top bar, mini player, and fullscreen
 * preview share identical glyphs.
 */
@Composable
fun sharedPlayerPlayPainter(): Painter = painterResource(Res.drawable.ic_player_play)

@Composable
fun sharedPlayerPausePainter(): Painter = painterResource(Res.drawable.ic_player_pause)

@Composable
fun sharedPlayerPreviousPainter(): Painter = painterResource(Res.drawable.ic_player_previous)

@Composable
fun sharedPlayerNextPainter(): Painter = painterResource(Res.drawable.ic_player_next)
