package com.aria.app.ui.screens.wrapped

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import coil3.imageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.aria.music.utils.ComposeToImage
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Four story cards (1080x1920): minutes, top songs, top artists and your vibe. Every card sits on
 * a record: concentric grooves spread out from a glowing label, with the Aria wordmark, the
 * year and page dots as the common frame. Colours come from the chosen [WrappedPosterTheme].
 */
object WrappedStoryCards {
  private const val W = 1080
  private const val H = 1920

  private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

  private fun paint(color: Int, size: Float = 40f, bold: Boolean = true, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f) =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      this.color = color
      textSize = size
      textAlign = align
      letterSpacing = spacing
      typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

  private fun Canvas.fitText(text: String, x: Float, y: Float, p: Paint, maxW: Float) {
    var shown = text
    if (p.measureText(shown) > maxW) {
      val n = p.breakText(shown, true, maxW - p.measureText("…"), null)
      shown = shown.take(n).trimEnd() + "…"
    }
    drawText(shown, x, y, p)
  }

  private fun Canvas.circleImage(bmp: Bitmap?, cx: Float, cy: Float, r: Float, fallback: Int) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    if (bmp == null) {
      p.color = fallback
      drawCircle(cx, cy, r, p)
      return
    }
    val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val s = max(2 * r / bmp.width, 2 * r / bmp.height)
    shader.setLocalMatrix(
      Matrix().apply {
        setScale(s, s)
        postTranslate(cx - bmp.width * s / 2, cy - bmp.height * s / 2)
      },
    )
    p.shader = shader
    drawCircle(cx, cy, r, p)
  }

  /** Background, grooves and the common frame. [page] is 0..3. */
  private fun frame(c: Canvas, t: WrappedPosterTheme, year: String, page: Int, label: String) {
    c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply { color = t.bgInt })
    // Soft light from the label of the record.
    val cx = if (page % 2 == 0) W * 0.82f else W * 0.18f
    val cy = H * 0.30f
    c.drawRect(
      0f,
      0f,
      W.toFloat(),
      H.toFloat(),
      Paint().apply {
        shader =
          RadialGradient(cx, cy, 1100f, intArrayOf(withAlpha(t.accentInt, 70), withAlpha(t.bgInt, 0)), null, Shader.TileMode.CLAMP)
      },
    )
    val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    var r = 150f
    var i = 0
    while (r < 1700f) {
      groove.strokeWidth = if (i % 4 == 0) 3f else 1.5f
      groove.color = withAlpha(t.headlineInt, if (i % 4 == 0) 34 else 16)
      c.drawCircle(cx, cy, r, groove)
      r += 38f
      i++
    }
    // Darken the lower third so text stays readable.
    c.drawRect(
      0f,
      H * 0.55f,
      W.toFloat(),
      H.toFloat(),
      Paint().apply {
        shader = LinearGradient(0f, H * 0.55f, 0f, H.toFloat(), withAlpha(0x000000, 0), withAlpha(0x000000, 90), Shader.TileMode.CLAMP)
      },
    )
    // Wordmark, year, page dots.
    c.drawText("aria", 80f, 150f, paint(t.headlineInt, 64f, true, spacing = -0.04f))
    c.drawText("$year WRAPPED", W - 80f, 146f, paint(t.accentInt, 28f, true, Paint.Align.RIGHT, 0.16f))
    c.drawText(label, 80f, 240f, paint(t.accentInt, 26f, true, spacing = 0.22f))
    for (d in 0..3) {
      val on = d == page
      val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (on) t.accentInt else withAlpha(t.headlineInt, 70) }
      val x = W / 2f + (d - 1.5f) * 44f
      if (on) c.drawRoundRect(RectF(x - 16f, 1818f, x + 16f, 1830f), 6f, 6f, dot) else c.drawCircle(x, 1824f, 6f, dot)
    }
  }

  private suspend fun loadBitmap(context: Context, url: String?): Bitmap? {
    if (url.isNullOrBlank()) return null
    return try {
      val req = ImageRequest.Builder(context).data(url).size(500, 500).allowHardware(false).build()
      val result = context.imageLoader.execute(req)
      if (result is SuccessResult) result.image.toBitmap() else if (result is ErrorResult) null else null
    } catch (_: Exception) {
      null
    }
  }

  suspend fun share(context: Context, data: WrappedData, t: WrappedPosterTheme) =
    withContext(Dispatchers.IO) {
      val songs = data.top5Songs.take(5)
      val artists = data.top5Artists.take(5)
      val songArt = songs.map { loadBitmap(context, it.thumbnailUrl) }
      val artistArt = artists.map { loadBitmap(context, it.thumbnailUrl) }
      val fallback = withAlpha(t.headlineInt, 40)

      // ---- Card 1: minutes
      val minutes = createBitmap(W, H)
      Canvas(minutes).apply {
        frame(this, t, data.yearLabel, 0, "YOU LISTENED FOR")
        val numP = paint(t.headlineInt, 420f, true, Paint.Align.CENTER, -0.05f)
        val text = "%,d".format(data.totalMinutes)
        while (numP.measureText(text) > 900f && numP.textSize > 120f) numP.textSize -= 10f
        drawText(text, W / 2f, 900f, numP)
        drawText("MINUTES", W / 2f, 1010f, paint(t.accentInt, 64f, true, Paint.Align.CENTER, 0.3f))
        val hours = data.totalMinutes / 60f
        drawText(
          "that's %.1f hours — %.1f days of music".format(hours, hours / 24f),
          W / 2f,
          1100f,
          paint(t.secondaryInt, 38f, false, Paint.Align.CENTER),
        )
        val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = withAlpha(t.headlineInt, 90) }
        drawRoundRect(RectF(120f, 1330f, 520f, 1470f), 70f, 70f, pill)
        drawRoundRect(RectF(560f, 1330f, 960f, 1470f), 70f, 70f, pill)
        drawText("${data.uniqueSongsCount}", 320f, 1415f, paint(t.headlineInt, 60f, true, Paint.Align.CENTER))
        drawText("songs", 320f, 1455f - 40f + 40f, paint(t.secondaryInt, 26f, false, Paint.Align.CENTER))
        drawText("${data.uniqueArtistsCount}", 760f, 1415f, paint(t.headlineInt, 60f, true, Paint.Align.CENTER))
        drawText("artists", 760f, 1455f, paint(t.secondaryInt, 26f, false, Paint.Align.CENTER))
      }

      // ---- Card 2: top songs
      val songsCard = createBitmap(W, H)
      Canvas(songsCard).apply {
        frame(this, t, data.yearLabel, 1, "YOUR TOP SONGS")
        val cx = W / 2f
        val cy = 640f
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = t.accentInt }
        drawCircle(cx, cy, 300f, ring)
        drawCircle(cx, cy, 276f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0C0C10.toInt() })
        circleImage(songArt.getOrNull(0), cx, cy, 200f, fallback)
        drawCircle(cx, cy, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.bgInt })
        drawText("№1", cx, 1010f, paint(t.accentInt, 40f, true, Paint.Align.CENTER, 0.2f))
        fitText(songs.getOrNull(0)?.title ?: "—", cx, 1080f, paint(t.headlineInt, 62f, true, Paint.Align.CENTER), 900f)
        fitText(songs.getOrNull(0).let { s -> s?.artists?.joinToString(", ") { it.name } ?: "" }, cx, 1130f, paint(t.secondaryInt, 36f, false, Paint.Align.CENTER), 900f)
        for (i in 1 until songs.size) {
          val y = 1240f + (i - 1) * 134f
          drawText("${i + 1}", 110f, y + 24f, paint(t.accentInt, 52f, true, Paint.Align.CENTER))
          circleImage(songArt.getOrNull(i), 250f, y + 6f, 52f, fallback)
          fitText(songs[i].title, 330f, y, paint(t.headlineInt, 40f, true), 680f)
          fitText(songs[i].artists.joinToString(", ") { it.name }, 330f, y + 42f, paint(t.secondaryInt, 28f, false), 680f)
        }
      }

      // ---- Card 3: top artists
      val artistsCard = createBitmap(W, H)
      Canvas(artistsCard).apply {
        frame(this, t, data.yearLabel, 2, "YOUR TOP ARTISTS")
        val cx = W / 2f
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = t.accentInt }
        drawCircle(cx, 620f, 290f, ring)
        circleImage(artistArt.getOrNull(0), cx, 620f, 270f, fallback)
        drawText("№1", cx, 980f, paint(t.accentInt, 40f, true, Paint.Align.CENTER, 0.2f))
        fitText(artists.getOrNull(0)?.title ?: "—", cx, 1060f, paint(t.headlineInt, 72f, true, Paint.Align.CENTER), 900f)
        for (i in 1 until artists.size.coerceAtMost(5)) {
          val col = (i - 1) % 2
          val row = (i - 1) / 2
          val x = if (col == 0) 300f else 780f
          val y = 1260f + row * 270f
          circleImage(artistArt.getOrNull(i), x, y, 85f, fallback)
          drawText("${i + 1}", x - 105f, y - 70f, paint(t.accentInt, 38f, true, Paint.Align.CENTER))
          fitText(artists[i].title, x, y + 135f, paint(t.headlineInt, 32f, true, Paint.Align.CENTER), 400f)
        }
      }

      // ---- Card 4: vibe
      val vibe = createBitmap(W, H)
      Canvas(vibe).apply {
        frame(this, t, data.yearLabel, 3, "YOUR SOUND")
        val persona = data.dominantVibe.uppercase()
        val p = paint(t.headlineInt, 130f, true, Paint.Align.CENTER, -0.03f)
        // Wrap the persona over up to three lines.
        val lines = ArrayList<String>()
        var cur = ""
        for (w in persona.split(" ")) {
          val next = if (cur.isEmpty()) w else "$cur $w"
          if (p.measureText(next) > 900f && cur.isNotEmpty()) { lines += cur; cur = w } else cur = next
        }
        if (cur.isNotEmpty()) lines += cur
        val startY = 760f - (lines.size - 1) * 75f
        lines.take(3).forEachIndexed { i, l -> drawText(l, W / 2f, startY + i * 150f, p) }
        drawText("is the way you listened", W / 2f, startY + lines.take(3).size * 150f + 10f, paint(t.secondaryInt, 38f, false, Paint.Align.CENTER))
        val y0 = 1260f
        drawText("TOP SONG", 120f, y0, paint(t.accentInt, 24f, true, spacing = 0.2f))
        fitText(data.topSong?.title ?: "—", 120f, y0 + 56f, paint(t.headlineInt, 46f, true), 840f)
        drawText("TOP ARTIST", 120f, y0 + 150f, paint(t.accentInt, 24f, true, spacing = 0.2f))
        fitText(data.topArtist?.title ?: "—", 120f, y0 + 206f, paint(t.headlineInt, 46f, true), 840f)
        drawText("made with Aria", W / 2f, 1740f, paint(withAlpha(t.headlineInt, 150), 28f, false, Paint.Align.CENTER, 0.1f))
      }

      shareBitmaps(context, data.yearLabel, listOf(minutes, songsCard, artistsCard, vibe))
    }

  /** Saves the bitmaps as PNGs and opens the share sheet with all of them. */
  suspend fun shareBitmaps(context: Context, yearLabel: String, bitmaps: List<Bitmap>) =
    withContext(Dispatchers.IO) {
      val uris = ArrayList<android.net.Uri>()
      bitmaps.forEachIndexed { i, bmp ->
        val name = "Aria_Wrapped_${yearLabel}_${i + 1}_${System.currentTimeMillis()}"
        val uri =
          try {
            ComposeToImage.saveBitmapAsFile(context = context, bitmap = bmp, fileName = name)
          } catch (_: Exception) {
            val dir = java.io.File(context.cacheDir, "images").apply { mkdirs() }
            val f = java.io.File(dir, "$name.png")
            java.io.FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", f)
          }
        uris += uri
      }
      val intent =
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
          type = "image/png"
          putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
          putExtra(Intent.EXTRA_TEXT, "My ${yearLabel} on Aria 🎵")
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      context.startActivity(
        Intent.createChooser(intent, "Share Aria Wrapped").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
      )
    }
}
