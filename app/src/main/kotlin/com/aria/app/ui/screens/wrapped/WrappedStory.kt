package com.aria.app.ui.screens.wrapped

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.aria.music.LocalPlayerConnection
import com.aria.music.R
import com.aria.music.models.toMediaMetadata
import com.aria.music.playback.queues.YouTubeQueue
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STORY_SLIDES = 7

/** True while a slide is drawn for sharing: no entrance animation, so the picture is complete. */
private val LocalStaticStory = androidx.compose.runtime.staticCompositionLocalOf { false }
private const val STORY_SLIDE_MS = 9000L

/** One gradient per slide. All warm-to-cool, dark at the bottom so cards stay readable. */
private class StoryLook(val top: Color, val mid: Color, val bottom: Color, val accent: Color)

private val storyLooks =
  listOf(
    StoryLook(Color(0xFFB8452F), Color(0xFF7D2150), Color(0xFF0E0A12), Color(0xFFFFB27A)),
    StoryLook(Color(0xFF6A2BB8), Color(0xFF3A1B78), Color(0xFF0B0A14), Color(0xFFC9A6FF)),
    StoryLook(Color(0xFF0F7F86), Color(0xFF0F4A66), Color(0xFF080E14), Color(0xFF7DF0E0)),
    StoryLook(Color(0xFFB5762A), Color(0xFF7A3A2A), Color(0xFF110A08), Color(0xFFFFD27A)),
    StoryLook(Color(0xFF9B2E6E), Color(0xFF5A2166), Color(0xFF0E0911), Color(0xFFFF9EC8)),
    StoryLook(Color(0xFF2B5BB8), Color(0xFF22357A), Color(0xFF090B14), Color(0xFF9EC2FF)),
    StoryLook(Color(0xFFB8452F), Color(0xFF7D2150), Color(0xFF0E0A12), Color(0xFFFFB27A)),
  )

@Composable
fun WrappedScreen(
  navController: NavController,
  viewModel: AriaWrappedViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val uiState by viewModel.uiState.collectAsState()
  val isSaving by viewModel.isPlaylistSaving.collectAsState()
  val saved by viewModel.playlistSaved.collectAsState()
  val playerConnection = LocalPlayerConnection.current
  val scope = rememberCoroutineScope()

  when (val state = uiState) {
    is WrappedUiState.Loading -> {
      Box(
        Modifier.fillMaxSize().background(storyLooks[0].bottom),
        contentAlignment = Alignment.Center,
      ) {
        CircularProgressIndicator(color = storyLooks[0].accent)
      }
    }
    is WrappedUiState.Closed ->
      WrappedInfoView(
        title = "Wrapped isn't open right now",
        lines =
          listOf(
            "Monthly Wrapped opens on ${state.monthlyOpens} and stays open for 5 days.",
            "Yearly Wrapped opens on ${state.yearlyOpens} and stays open for the whole of December.",
            "Ones you already made stay here to view and share.",
          ),
        onBack = { navController.navigateUp() },
      )
    is WrappedUiState.Choose ->
      WrappedChooseView(
        options = state.options,
        onPick = { viewModel.choose(it) },
        onBack = { navController.navigateUp() },
      )
    is WrappedUiState.InsufficientData ->
      InsufficientDataView(
        state = state,
        onTryAllTime = { navController.navigateUp() },
        onBack = { navController.navigateUp() },
      )
    is WrappedUiState.Ready -> {
      val data = state.data
      var slide by remember { mutableIntStateOf(0) }
      var progress by remember { mutableFloatStateOf(0f) }
      var paused by remember { androidx.compose.runtime.mutableStateOf(false) }
      val slideNow by rememberUpdatedState(slide)
      var sharing by remember { androidx.compose.runtime.mutableStateOf(false) }

      BackHandler { navController.navigateUp() }

      // Background music: the year's top song, played by Wrapped's own player so the main player,
      // its queue and its notification are never touched.
      val wrappedPlayer = remember { android.media.MediaPlayer() }
      var musicReady by remember { androidx.compose.runtime.mutableStateOf(false) }
      LaunchedEffect(Unit) { playerConnection?.pause() }
      LaunchedEffect(data.topSong) {
        val top = data.topSong ?: return@LaunchedEffect
        val cm =
          context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return@LaunchedEffect
        val playback =
          kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.aria.music.utils.YTPlayerUtils.playerResponseForPlayback(
                videoId = top.id,
                audioQuality = com.aria.music.constants.AudioQuality.AUTO,
                connectivityManager = cm,
              )
              .getOrNull()
          } ?: return@LaunchedEffect
        runCatching {
          wrappedPlayer.reset()
          wrappedPlayer.setAudioAttributes(
            android.media.AudioAttributes.Builder()
              .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
              .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
              .build(),
          )
          wrappedPlayer.setDataSource(
            context,
            android.net.Uri.parse(playback.streamUrl),
            playback.headers ?: emptyMap(),
          )
          wrappedPlayer.isLooping = true
          wrappedPlayer.setOnPreparedListener {
            musicReady = true
            it.start()
          }
          wrappedPlayer.prepareAsync()
        }
      }
      LaunchedEffect(paused, musicReady) {
        if (!musicReady) return@LaunchedEffect
        runCatching {
          if (paused) wrappedPlayer.pause() else if (!wrappedPlayer.isPlaying) wrappedPlayer.start()
        }
      }
      androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { runCatching { wrappedPlayer.release() } }
      }

      LaunchedEffect(slide, paused) {
        if (paused) return@LaunchedEffect
        val startFrom = progress
        val start = System.currentTimeMillis() - (startFrom * STORY_SLIDE_MS).toLong()
        while (!paused) {
          val p = ((System.currentTimeMillis() - start).toFloat() / STORY_SLIDE_MS).coerceIn(0f, 1f)
          progress = p
          if (p >= 1f) {
            if (slide < STORY_SLIDES - 1) {
              slide++
              progress = 0f
            } else paused = true
            break
          }
          delay(16)
        }
      }

      fun go(to: Int) {
        slide = to.coerceIn(0, STORY_SLIDES - 1)
        progress = 0f
        paused = false
      }

      val look = storyLooks[slide]
      Box(
        Modifier.fillMaxSize()
          .background(Brush.verticalGradient(listOf(look.top, look.mid, look.bottom)))
          .pointerInput(Unit) {
            detectTapGestures(
              onPress = {
                paused = true
                tryAwaitRelease()
                paused = false
              },
              onTap = { o ->
                if (o.x < size.width * 0.3f) go(slideNow - 1) else go(slideNow + 1)
              },
            )
          },
      ) {
        if (sharing) {
          StoryShareHost(data) { bitmaps, error ->
            sharing = false
            paused = false
            scope.launch {
              if (bitmaps != null) {
                runCatching { WrappedStoryCards.shareBitmaps(context, data.yearLabel, bitmaps) }
                  .onFailure {
                    Toast.makeText(context, "Couldn't share: ${it.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                  }
              } else {
                Toast.makeText(context, "Couldn't share: ${error ?: "unknown error"}", Toast.LENGTH_LONG).show()
              }
            }
          }
        }
        DriftingGlow(look.accent)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp)) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
          ) {
            for (i in 0 until STORY_SLIDES) {
              val f = if (i < slide) 1f else if (i == slide) progress else 0f
              Box(
                Modifier.weight(1f).height(4.dp).clip(CircleShape)
                  .background(Color.White.copy(alpha = 0.25f)),
              ) {
                Box(Modifier.fillMaxWidth(f).height(4.dp).background(Color.White))
              }
            }
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
          ) {
            Text(
              "ARIA WRAPPED",
              style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
              fontWeight = FontWeight.SemiBold,
              color = Color.White,
              modifier = Modifier.weight(1f),
            )
            Icon(
              painter = painterResource(R.drawable.close),
              contentDescription = "Close",
              tint = Color.White,
              modifier =
                Modifier.size(28.dp).clickable { navController.navigateUp() },
            )
          }

          Box(Modifier.weight(1f).fillMaxWidth()) {
            SpinningDisc(look.accent, Modifier.align(Alignment.TopEnd))
            AnimatedContent(
              targetState = slide,
              transitionSpec = {
                (fadeIn(tween(450)) + androidx.compose.animation.scaleIn(tween(450), initialScale = 0.94f)) togetherWith
                  (fadeOut(tween(220)) + androidx.compose.animation.scaleOut(tween(220), targetScale = 1.04f))
              },
              label = "story",
            ) { i ->
              StorySlide(i, data, look)
            }
          }

          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
          ) {
            Button(
              onClick = {
                paused = true
                sharing = true
              },
              colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
              modifier = Modifier.weight(1f).height(52.dp),
            ) {
              Text("Share", fontWeight = FontWeight.Bold)
            }
            if (slide < STORY_SLIDES - 1) {
              OutlinedButton(
                onClick = { go(slide + 1) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.weight(1f).height(52.dp),
              ) {
                Text("Next", fontWeight = FontWeight.Bold)
              }
            } else {
              OutlinedButton(
                onClick = {
                  viewModel.createWrappedPlaylist(data) { ok ->
                    Toast.makeText(
                        context,
                        if (ok) "Saved as Wrapped ${data.yearLabel}. Use its menu > Sync to send it to YouTube Music." else "Couldn't create the playlist",
                        Toast.LENGTH_SHORT,
                      )
                      .show()
                  }
                },
                enabled = !isSaving && !saved,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier.weight(1f).height(52.dp),
              ) {
                Text(if (saved) "Saved" else "Save Playlist", fontWeight = FontWeight.Bold)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SpinningDisc(accent: Color, modifier: Modifier = Modifier) {
  val spin =
    rememberInfiniteTransition(label = "disc")
      .animateFloat(
        0f,
        360f,
        infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin",
      )
  Canvas(modifier.size(300.dp).padding(top = 10.dp)) {
    val c = Offset(size.width * 0.78f, size.height * 0.4f)
    val r = size.width * 0.62f
    drawCircle(Color.Black.copy(alpha = 0.32f), radius = r, center = c)
    var g = r * 0.35f
    while (g < r) {
      drawCircle(Color.White.copy(alpha = 0.05f), radius = g, center = c, style = Stroke(1.5f))
      g += 7f
    }
    rotate(spin.value, c) {
      drawCircle(
        Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.6f)), start = c - Offset(r * 0.3f, r * 0.3f), end = c + Offset(r * 0.3f, r * 0.3f)),
        radius = r * 0.27f,
        center = c,
      )
      drawCircle(Color.Black.copy(alpha = 0.55f), radius = r * 0.04f, center = c)
    }
  }
}

@Composable
private fun StoryCard(modifier: Modifier = Modifier, delayMs: Int = 350, content: @Composable () -> Unit) {
  Column(
    modifier =
      modifier
        .reveal(delayMs)
        .clip(RoundedCornerShape(26.dp))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Black.copy(alpha = 0.34f))))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.08f))), RoundedCornerShape(26.dp))
        .padding(horizontal = 20.dp, vertical = 16.dp),
  ) {
    content()
  }
}

@Composable
private fun CardLabel(text: String) {
  Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
    fontWeight = FontWeight.SemiBold,
    color = Color.White.copy(alpha = 0.75f),
  )
}

@Composable
private fun StorySlide(index: Int, data: WrappedData, look: StoryLook) {
  val minutes = data.totalMinutes
  Column(
    verticalArrangement = Arrangement.Bottom,
    modifier = Modifier.fillMaxSize(),
  ) {
    when (index) {
      0 -> {
        Spacer(Modifier.weight(1f))
        Text(
          data.yearLabel,
          fontSize = 84.sp,
          fontWeight = FontWeight.Black,
          color = Color.White,
          lineHeight = 84.sp,
          modifier = Modifier.reveal(0),
        )
        Text(
          "in music",
          fontSize = 44.sp,
          fontWeight = FontWeight.Bold,
          color = Color.White,
        )
        Spacer(Modifier.weight(1f))
        StoryCard(Modifier.fillMaxWidth()) {
          CardLabel("You listened for")
          Text("%,d".format(rememberCountUp(minutes)), fontSize = 44.sp, fontWeight = FontWeight.Black, color = Color.White)
          Text("minutes", color = Color.White.copy(alpha = 0.8f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Top artist")
            Text(
              data.topArtist?.title ?: "-",
              fontSize = 22.sp,
              fontWeight = FontWeight.Bold,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Top song")
            Text(
              data.topSong?.title ?: "-",
              fontSize = 22.sp,
              fontWeight = FontWeight.Bold,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      1 -> {
        Spacer(Modifier.weight(1f))
        CardLabel("Time with Aria")
        Text("%,d".format(rememberCountUp(minutes)), fontSize = 84.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 88.sp)
        Text("minutes of music", fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.reveal(0))
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Hours")
            Text("%,d".format(rememberCountUp(minutes / 60)), fontSize = 32.sp, fontWeight = FontWeight.Black, color = Color.White)
          }
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Full days")
            Text("%.1f".format(minutes / 1440f), fontSize = 32.sp, fontWeight = FontWeight.Black, color = Color.White)
          }
        }
      }
      2 -> {
        Spacer(Modifier.weight(1f))
        Text("Your top songs", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.reveal(0))
        Spacer(Modifier.height(14.dp))
        StoryCard(Modifier.fillMaxWidth()) {
          data.top5Songs.take(5).forEachIndexed { i, song ->
            val plays = data.top5SongsStats.getOrNull(i)?.songCountListened
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(250 + i * 140).padding(vertical = 6.dp)) {
              Text("${i + 1}", fontSize = 22.sp, fontWeight = FontWeight.Black, color = look.accent, modifier = Modifier.width(30.dp))
              AsyncImage(
                model = song.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.1f)),
              )
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(song.title, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  song.artists.joinToString(", ") { it.name },
                  color = Color.White.copy(alpha = 0.7f),
                  fontSize = 13.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (plays != null && plays > 0) {
                Text("$plays plays", color = look.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
              }
            }
          }
        }
      }
      3 -> {
        Spacer(Modifier.weight(1f))
        Text("Your top artists", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.reveal(0))
        Spacer(Modifier.height(14.dp))
        StoryCard(Modifier.fillMaxWidth()) {
          data.top5Artists.take(5).forEachIndexed { i, artist ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.reveal(250 + i * 140).padding(vertical = 6.dp)) {
              Text("${i + 1}", fontSize = 22.sp, fontWeight = FontWeight.Black, color = look.accent, modifier = Modifier.width(30.dp))
              AsyncImage(
                model = artist.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)),
              )
              Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(artist.title, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${artist.songCount} songs in rotation", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
              }
            }
          }
        }
      }
      4 -> {
        Spacer(Modifier.weight(1f))
        Text("You explored", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Color.White, modifier = Modifier.reveal(0))
        Spacer(Modifier.weight(1f))
        StoryCard(Modifier.fillMaxWidth()) {
          CardLabel("Different songs")
          Text("%,d".format(rememberCountUp(data.uniqueSongsCount)), fontSize = 44.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Artists")
            Text("%,d".format(rememberCountUp(data.uniqueArtistsCount)), fontSize = 32.sp, fontWeight = FontWeight.Black, color = Color.White)
          }
          StoryCard(Modifier.weight(1f)) {
            CardLabel("Albums")
            Text("%,d".format(rememberCountUp(data.uniqueAlbumsCount)), fontSize = 32.sp, fontWeight = FontWeight.Black, color = Color.White)
          }
        }
      }
      5 -> {
        val perArtist =
          if (data.uniqueArtistsCount > 0) data.uniqueSongsCount.toFloat() / data.uniqueArtistsCount else 0f
        Spacer(Modifier.weight(1f))
        CardLabel("Your sound")
        Text(data.dominantVibe, fontSize = 48.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 52.sp)
        Spacer(Modifier.weight(1f))
        StoryCard(Modifier.fillMaxWidth()) {
          CardLabel("Songs per artist")
          Text("%.1f".format(perArtist), fontSize = 36.sp, fontWeight = FontWeight.Black, color = Color.White)
          Text("Based on what you played in Aria in ${data.yearLabel}.", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
      }
      else -> RecapSlide(data, look)
    }
  }
}

@Composable
private fun RecapSlide(data: WrappedData, look: StoryLook) {
  Column(Modifier.fillMaxSize()) {
    Spacer(Modifier.height(4.dp))
    Text(
      "${data.yearLabel}, in one card",
      fontSize = 26.sp,
      fontWeight = FontWeight.Black,
      color = Color.White,
      lineHeight = 30.sp,
    )
    Spacer(Modifier.height(10.dp))
    StoryCard(Modifier.fillMaxWidth(), delayMs = 250) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(
          "%,d".format(data.totalMinutes) to "minutes",
          "%,d".format(rememberCountUp(data.uniqueSongsCount)) to "songs",
          "%,d".format(rememberCountUp(data.uniqueArtistsCount)) to "artists",
          "%,d".format(rememberCountUp(data.uniqueAlbumsCount)) to "albums",
        ).forEach { (v, l) ->
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(v, fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
            Text(l, fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
          }
        }
      }
    }
    Spacer(Modifier.height(8.dp))
    StoryCard(Modifier.fillMaxWidth(), delayMs = 450) {
      CardLabel("Top songs")
      data.top5Songs.take(5).forEachIndexed { i, song ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
          Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Black, color = look.accent, modifier = Modifier.width(20.dp))
          AsyncImage(
            model = song.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.1f)),
          )
          Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(song.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artists.joinToString(", ") { it.name }, fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
    Spacer(Modifier.height(8.dp))
    StoryCard(Modifier.fillMaxWidth(), delayMs = 650) {
      CardLabel("Top artists")
      data.top5Artists.take(5).forEachIndexed { i, artist ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
          Text("${i + 1}", fontSize = 14.sp, fontWeight = FontWeight.Black, color = look.accent, modifier = Modifier.width(20.dp))
          AsyncImage(
            model = artist.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)),
          )
          Text(artist.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
        }
      }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
      StoryCard(Modifier.weight(1f), delayMs = 850) {
        Text("Your sound", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
        Text(data.dominantVibe, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2)
      }
      StoryCard(Modifier.weight(1f), delayMs = 950) {
        Text("Top album", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
        Text(data.topAlbum?.title ?: "-", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

@Composable
private fun WrappedInfoView(title: String, lines: List<String>, onBack: () -> Unit) {
  val look = storyLooks[1]
  Box(
    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))).systemBarsPadding().padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("ARIA WRAPPED", color = Color.White, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp)
      Text(title, fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 34.sp)
      StoryCard(Modifier.fillMaxWidth()) {
        lines.forEach { Text(it, color = Color.White, modifier = Modifier.padding(vertical = 4.dp)) }
      }
      OutlinedButton(
        onClick = onBack,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().height(52.dp),
      ) { Text("Back", fontWeight = FontWeight.Bold) }
    }
  }
}

@Composable
private fun WrappedChooseView(options: List<WrappedPeriod>, onPick: (WrappedPeriod) -> Unit, onBack: () -> Unit) {
  val look = storyLooks[1]
  Box(
    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))).systemBarsPadding().padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("Pick your Wrapped", fontSize = 30.sp, fontWeight = FontWeight.Black, color = Color.White)
      options.forEach { p ->
        StoryCard(Modifier.fillMaxWidth().clickable { onPick(p) }) {
          Text(
            if (p.range == WrappedTimeRange.YEARLY) "Yearly" else "Monthly",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.75f),
          )
          Text(p.label, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
      }
      OutlinedButton(
        onClick = onBack,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().height(52.dp),
      ) { Text("Back", fontWeight = FontWeight.Bold) }
    }
  }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? =
  when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
  }

/** Renders the same recap card as an image (9:16, story-shaped) and opens the share sheet. */
private suspend fun shareRecapImage(context: android.content.Context, data: WrappedData) {
  val activity = context.findActivity() ?: error("no activity")
  val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content)
  val d = context.resources.displayMetrics.density
  val wPx = (360 * d).toInt()
  val hPx = (640 * d).toInt()
  val look = storyLooks[6]
  val view =
    androidx.compose.ui.platform.ComposeView(activity).apply {
      setContent {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(look.top, look.mid, look.bottom)))) {
          Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 26.dp)) {
            Text(
              "ARIA WRAPPED",
              style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
              fontWeight = FontWeight.SemiBold,
              color = Color.White,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f)) { RecapSlide(data, look) }
            Text("made with Aria", fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
          }
        }
      }
      layoutParams = android.widget.FrameLayout.LayoutParams(wPx, hPx)
      translationX = -3f * wPx
    }
  content.addView(view)
  try {
    delay(1800) // let the artwork load
    val bmp = android.graphics.Bitmap.createBitmap(1080, 1920, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    canvas.scale(1080f / wPx, 1920f / hPx)
    view.measure(
      android.view.View.MeasureSpec.makeMeasureSpec(wPx, android.view.View.MeasureSpec.EXACTLY),
      android.view.View.MeasureSpec.makeMeasureSpec(hPx, android.view.View.MeasureSpec.EXACTLY),
    )
    view.layout(0, 0, wPx, hPx)
    view.draw(canvas)
    val uri =
      com.aria.music.utils.ComposeToImage.saveBitmapAsFile(
        context = context,
        bitmap = bmp,
        fileName = "Aria_Wrapped_${data.yearLabel.replace(' ', '_')}_${System.currentTimeMillis()}",
      )
    val intent =
      android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        putExtra(android.content.Intent.EXTRA_TEXT, "My ${data.yearLabel} on Aria")
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(
      android.content.Intent.createChooser(intent, "Share Aria Wrapped")
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
    )
  } finally {
    content.removeView(view)
  }
}

/** Fades and lifts a block into place once, [delayMs] after its slide appears. */
@Composable
private fun Modifier.reveal(delayMs: Int): Modifier {
  if (LocalStaticStory.current) return this
  val a = remember { androidx.compose.animation.core.Animatable(0f) }
  LaunchedEffect(Unit) {
    delay(delayMs.toLong())
    a.animateTo(1f, tween(750, easing = androidx.compose.animation.core.FastOutSlowInEasing))
  }
  return this.graphicsLayer {
    alpha = a.value.coerceIn(0f, 1f)
    translationY = (1f - a.value) * 56.dp.toPx()
    val sc = 0.9f + 0.1f * a.value
    scaleX = sc
    scaleY = sc
  }
}

/** Counts a number up from zero when its slide appears. */
@Composable
private fun rememberCountUp(target: Number): Long {
  if (LocalStaticStory.current) return target.toLong()
  val a = remember { androidx.compose.animation.core.Animatable(0f) }
  LaunchedEffect(target.toLong()) {
    a.animateTo(target.toFloat(), tween(1400, delayMillis = 200, easing = androidx.compose.animation.core.FastOutSlowInEasing))
  }
  return a.value.toLong()
}

/** Soft coloured light that drifts slowly behind every slide. */
@Composable
private fun DriftingGlow(accent: Color) {
  val t =
    rememberInfiniteTransition(label = "glow")
      .animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse),
        label = "drift",
      )
  Canvas(Modifier.fillMaxSize()) {
    val w = size.width
    val h = size.height
    fun orb(cx: Float, cy: Float, r: Float, a: Float) =
      drawCircle(
        Brush.radialGradient(listOf(accent.copy(alpha = a), Color.Transparent), center = Offset(cx, cy), radius = r),
        radius = r,
        center = Offset(cx, cy),
      )
    orb(w * (0.15f + 0.30f * t.value), h * 0.22f, w * 0.7f, 0.28f)
    orb(w * (0.95f - 0.35f * t.value), h * 0.62f, w * 0.8f, 0.2f)
    orb(w * 0.5f, h * (0.95f - 0.2f * t.value), w * 0.6f, 0.16f)
  }
}

/**
 * Draws every slide off screen, exactly as the story shows it (same gradient, glow, disc, header
 * and cards), waits for the pictures to load and hands back one bitmap per slide.
 */
@Composable
private fun StoryShareHost(data: WrappedData, onDone: (List<android.graphics.Bitmap>?, String?) -> Unit) {
  val layers = List(STORY_SLIDES) { androidx.compose.ui.graphics.rememberGraphicsLayer() }
  val base = androidx.compose.ui.platform.LocalDensity.current
  val done by rememberUpdatedState(onDone)
  LaunchedEffect(Unit) {
    delay(2600)
    val result =
      runCatching { layers.map { it.toImageBitmap().asAndroidBitmap() } }
    done(result.getOrNull(), result.exceptionOrNull()?.message)
  }
  CompositionLocalProvider(
    LocalStaticStory provides true,
    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, 1f),
  ) {
    Box(Modifier.size(1.dp)) {
      for (i in 0 until STORY_SLIDES) {
        val look = storyLooks[i]
        Box(
          Modifier.requiredSize(360.dp, 640.dp).drawWithContent {
            layers[i].record { this@drawWithContent.drawContent() }
          },
        ) {
          Box(
            Modifier.fillMaxSize()
              .background(Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))),
          ) {
            DriftingGlow(look.accent)
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 28.dp)) {
              Text(
                "ARIA WRAPPED",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 3.sp),
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
              )
              Box(Modifier.weight(1f).fillMaxWidth()) {
                SpinningDisc(look.accent, Modifier.align(Alignment.TopEnd))
                StorySlide(i, data, look)
              }
              Text(
                "made with Aria",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 10.dp),
              )
            }
          }
        }
      }
    }
  }
}
