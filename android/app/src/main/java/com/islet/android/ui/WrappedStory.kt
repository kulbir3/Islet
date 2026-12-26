package com.islet.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.islet.android.youtube.DailyTrackStats
import com.islet.android.youtube.ListeningDay
import com.islet.android.youtube.ListeningStats
import kotlinx.coroutines.delay
import java.util.Calendar

/*
 * The year in music as a story, like the Windows edition's Wrapped: a cover, then one slide at a time (the minutes,
 * the artists, the songs, the albums, the peak hour), each in its own colours over a moving background, and a summary.
 * Tap the right side to go on, the left to go back, hold to pause; the slides move on by themselves after seven seconds.
 */

private const val SlideMillis = 7000

private data class Look(val paper: Color, val ink: Color, val accent: Color)

private enum class Motif { None, Rings, Burst, Stripes, Blobs }

private val Bubblegum = Look(Color(0xFFFF8FC1), Color(0xFF2B0A1B), Color(0xFFFFFFFF))
private val Tangerine = Look(Color(0xFFFF8F5C), Color(0xFF2A0F02), Color(0xFFFFF3D6))
private val Cream = Look(Color(0xFFFFE6C7), Color(0xFF3A2410), Color(0xFFE5532D))
private val Grape = Look(Color(0xFF7D45EA), Color.White, Color(0xFFFFD84D))
private val Cobalt = Look(Color(0xFF3B5BFF), Color.White, Color(0xFFB4E21C))
private val Lime = Look(Color(0xFFB4E21C), Color(0xFF1A2400), Color(0xFF3B5BFF))
private val Forest = Look(Color(0xFF177A63), Color.White, Color(0xFFFFD84D))
private val Night = Look(Color.Black, Color.White, Color(0xFFB4E21C))

private class Slide(val look: Look, val motif: Motif, val motifColor: Color, val content: @Composable (Look) -> Unit)

/** Everything the slides need, worked out once. */
private class Recap(days: List<ListeningDay>, val year: Int) {
    private val selected = days.filter { it.date.startsWith("$year-") }
    val seconds = selected.sumOf { it.seconds }
    val songs: List<DailyTrackStats> = selected.flatMap { it.tracks.values }.groupBy { it.videoId }.map { (_, entries) ->
        entries.first().copy(seconds = entries.sumOf { it.seconds }, plays = entries.sumOf { it.plays })
    }.sortedByDescending { it.seconds }
    val plays = songs.sumOf { it.plays }
    val artists: List<Pair<String, Long>> = songs.groupBy { it.artist.ifBlank { "Unknown artist" } }
        .mapValues { (_, e) -> e.sumOf { it.seconds } }.entries.sortedByDescending { it.value }.map { it.key to it.value }
    val albums: List<Pair<String, Long>> = songs.filter { !it.album.isNullOrBlank() }.groupBy { it.album!! }
        .mapValues { (_, e) -> e.sumOf { it.seconds } }.entries.sortedByDescending { it.value }.map { it.key to it.value }
    val activeDays = selected.count { it.seconds > 0 }
    val busiest: ListeningDay? = selected.maxByOrNull { it.seconds }?.takeIf { it.seconds > 0 }
    val peakHour: Int? = selected.flatMap { it.hours.entries }.groupBy { it.key }
        .mapValues { (_, e) -> e.sumOf { it.value } }.maxByOrNull { it.value }?.key
    val isEmpty get() = seconds == 0L && songs.isEmpty()
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun WrappedStory(stats: ListeningStats, onBack: () -> Unit, onSeeAll: () -> Unit) {
    val days by stats.days.collectAsStateWithLifecycle()
    val thisYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    var year by remember { mutableIntStateOf(thisYear) }
    val recap = remember(days, year) { Recap(days, year) }

    var started by remember { mutableStateOf(false) }
    var index by remember(year, started) { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }

    val slides = remember(recap) { buildSlides(recap, onSeeAll) }
    val last = slides.lastIndex

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!started) {
            WrappedCover(
                recap = recap,
                thisYear = thisYear,
                onYear = { year = it },
                onStart = { if (recap.isEmpty) onSeeAll() else started = true },
                onBack = onBack
            )
            return@Box
        }

        AnimatedContent(
            targetState = index,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(420, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { -it / 3 } + fadeOut(tween(260)))
                } else {
                    (slideInHorizontally(tween(420, easing = FastOutSlowInEasing)) { -it / 3 } + fadeIn(tween(420, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(260)))
                }
            },
            label = "slide",
            modifier = Modifier.fillMaxSize()
        ) { i ->
            val slide = slides[i.coerceIn(0, last)]
            Box(Modifier.fillMaxSize().background(slide.look.paper)) {
                MotifLayer(slide.motif, slide.motifColor)
                Column(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp).padding(top = 40.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.Center
                ) { slide.content(slide.look) }
            }
        }

        // Tap right to go on, left to go back, hold to pause
        Box(
            Modifier.fillMaxSize().pointerInput(index, last) {
                detectTapGestures(
                    onPress = {
                        paused = true
                        tryAwaitRelease()
                        paused = false
                    },
                    onTap = { offset ->
                        if (offset.x < size.width / 3f) {
                            if (index > 0) index -= 1
                        } else if (index < last) {
                            index += 1
                        }
                    }
                )
            }
        )

        val look = slides[index.coerceIn(0, last)].look
        val progress = remember(index) { Animatable(0f) }
        LaunchedEffect(index, paused) {
            if (!paused && index < last) {
                progress.animateTo(1f, tween(((1f - progress.value) * SlideMillis).toInt().coerceAtLeast(1), easing = LinearEasing))
                if (progress.value >= 1f) index += 1
            }
        }

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            slides.indices.forEach { i ->
                val fill = when {
                    i < index -> 1f
                    i == index -> if (i == last) 1f else progress.value
                    else -> 0f
                }
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(look.ink.copy(alpha = 0.22f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(look.ink))
                }
            }
        }
        Box(
            Modifier.statusBarsPadding().padding(top = 28.dp, end = 12.dp).align(Alignment.TopEnd).size(44.dp)
                .clip(CircleShape).background(look.ink.copy(alpha = 0.14f))
                .pointerInput(Unit) { detectTapGestures { onBack() } },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = look.ink) }
    }
}

// region Cover

@Composable
private fun WrappedCover(recap: Recap, thisYear: Int, onYear: (Int) -> Unit, onStart: () -> Unit, onBack: () -> Unit) {
    val look = Grape
    Box(Modifier.fillMaxSize().background(look.paper)) {
        MotifLayer(Motif.Burst, Color.White.copy(alpha = 0.10f))
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Rise(0) { Text("ISLET REPLAY", color = look.accent, fontSize = 15.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp) }
            Spacer(Modifier.height(10.dp))
            Slam(150) { Text("${recap.year}", color = look.ink, fontSize = 96.sp, fontWeight = FontWeight.Black, lineHeight = 96.sp) }
            Rise(500) {
                Text(
                    if (recap.isEmpty) "Your listening story starts here." else "Your year in music, one slide at a time.",
                    color = look.ink.copy(alpha = 0.9f), fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp
                )
            }
            Spacer(Modifier.height(28.dp))
            Rise(800) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(thisYear, thisYear - 1).forEach { y ->
                        val on = recap.year == y
                        Box(
                            Modifier.clip(CircleShape).background(if (on) look.accent else look.ink.copy(alpha = 0.16f))
                                .pointerInput(y) { detectTapGestures { onYear(y) } }.padding(horizontal = 18.dp, vertical = 10.dp)
                        ) { Text("$y", color = if (on) Color(0xFF2A1B00) else look.ink, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
            Rise(1100) {
                Box(
                    Modifier.clip(RoundedCornerShape(32.dp)).background(look.accent)
                        .pointerInput(Unit) { detectTapGestures { onStart() } }.padding(horizontal = 36.dp, vertical = 18.dp)
                ) { Text(if (recap.isEmpty) "See your stats" else "Let's go", color = Color(0xFF2A1B00), fontSize = 20.sp, fontWeight = FontWeight.Black) }
            }
        }
        Box(
            Modifier.statusBarsPadding().padding(top = 12.dp, end = 12.dp).align(Alignment.TopEnd).size(44.dp)
                .clip(CircleShape).background(look.ink.copy(alpha = 0.14f)).pointerInput(Unit) { detectTapGestures { onBack() } },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = look.ink) }
    }
}

// endregion

// region Slides

private fun buildSlides(r: Recap, onSeeAll: () -> Unit): List<Slide> {
    val slides = ArrayList<Slide>()

    slides += Slide(Bubblegum, Motif.Rings, Color(0xFFFFB6D8).copy(alpha = 0.55f)) { look ->
        Rise(100) { Lead("You listened for", look) }
        Slam(350) { CountUp(r.seconds / 60, look, size = 120) }
        Rise(900) { Lead("minutes.", look, size = 52) }
        Rise(1700) { Small(readableTime(r.seconds), look) }
        r.busiest?.let { day ->
            Spacer(Modifier.height(26.dp))
            Rise(2300) { Caption("YOUR BIGGEST DAY", look) }
            Rise(2400) { Lead(dayName(day.date), look, size = 26) }
            Rise(2500) { Small("${readableTime(day.seconds)} of music in one day.", look) }
        }
    }

    if (r.artists.isNotEmpty()) {
        slides += Slide(Tangerine, Motif.Blobs, Color(0xFFFFB38A).copy(alpha = 0.6f)) { look ->
            Rise(100) { Lead("You played music from", look) }
            Slam(350) { CountUp(r.artists.size.toLong(), look, size = 120) }
            Rise(900) { Lead(if (r.artists.size == 1) "artist." else "artists.", look, size = 52) }
        }
        val (name, time) = r.artists.first()
        slides += Slide(Cream, Motif.Burst, Color(0xFFFFC9A6).copy(alpha = 0.7f)) { look ->
            Rise(100) { Caption("YOUR TOP ARTIST", look) }
            Slam(350) { Lead(name, look, size = 54, weight = FontWeight.Black) }
            Rise(1100) { Small("${readableTime(time)} together.", look) }
        }
        slides += Slide(Night, Motif.None, Color.Transparent) { look ->
            Rise(100) { Lead("Your top artists", look, size = 34) }
            Spacer(Modifier.height(18.dp))
            r.artists.take(5).forEachIndexed { i, (artist, seconds) ->
                Rise(300 + i * 160) { RankLine(i + 1, artist, readableTime(seconds), look) }
            }
        }
    }

    if (r.songs.isNotEmpty()) {
        slides += Slide(Grape, Motif.Rings, Color(0xFF9A6BF2).copy(alpha = 0.5f)) { look ->
            Rise(100) { Lead("You played", look) }
            Slam(350) { CountUp(r.songs.size.toLong(), look, size = 120) }
            Rise(900) { Lead(if (r.songs.size == 1) "different song." else "different songs.", look, size = 44) }
            Rise(1500) { Small("${r.plays} plays on ${r.activeDays} ${if (r.activeDays == 1) "day" else "days"}.", look) }
        }
        val top = r.songs.first()
        slides += Slide(Lime, Motif.Stripes, Color(0xFFCBF055).copy(alpha = 0.7f)) { look ->
            Rise(100) { Caption("YOUR #1 SONG", look) }
            Slam(300) { Cover(top.artworkUrl, 220, RoundedCornerShape(24.dp)) }
            Spacer(Modifier.height(18.dp))
            Rise(900) { Lead(top.title, look, size = 32, weight = FontWeight.Black, maxLines = 2) }
            Rise(1050) { Small(top.artist, look) }
            Rise(1250) { Small("${top.plays} plays · ${readableTime(top.seconds)}", look) }
        }
        slides += Slide(Night, Motif.None, Color.Transparent) { look ->
            Rise(100) { Lead("Your top songs", look, size = 34) }
            Spacer(Modifier.height(18.dp))
            r.songs.take(5).forEachIndexed { i, song ->
                Rise(300 + i * 160) { RankLine(i + 1, song.title, song.artist, look) }
            }
        }
    }

    if (r.albums.isNotEmpty()) {
        slides += Slide(Cobalt, Motif.Stripes, Color(0xFF6F8AFF).copy(alpha = 0.5f)) { look ->
            Rise(100) { Lead("Your top albums", look, size = 34) }
            Spacer(Modifier.height(18.dp))
            r.albums.take(5).forEachIndexed { i, (album, seconds) ->
                Rise(300 + i * 160) { RankLine(i + 1, album, readableTime(seconds), look) }
            }
        }
    }

    r.peakHour?.let { hour ->
        slides += Slide(Forest, Motif.Blobs, Color(0xFF2E9A80).copy(alpha = 0.55f)) { look ->
            Rise(100) { Lead("You listen most at", look) }
            Slam(350) { Lead(hourName(hour), look, size = 96, weight = FontWeight.Black) }
            Rise(1000) { Small(partOfDay(hour), look) }
        }
    }

    slides += Slide(Lime, Motif.Burst, Color(0xFFCBF055).copy(alpha = 0.7f)) { look ->
        Rise(100) { Caption("YOUR ${r.year} IN MUSIC", look) }
        Spacer(Modifier.height(14.dp))
        Rise(300) { SummaryLine("Time listened", readableTime(r.seconds), look) }
        r.artists.firstOrNull()?.let { Rise(450) { SummaryLine("Top artist", it.first, look) } }
        r.songs.firstOrNull()?.let { Rise(600) { SummaryLine("Top song", it.title, look) } }
        r.albums.firstOrNull()?.let { Rise(750) { SummaryLine("Top album", it.first, look) } }
        Spacer(Modifier.height(26.dp))
        Rise(1000) {
            Box(
                Modifier.clip(RoundedCornerShape(30.dp)).background(look.ink)
                    .pointerInput(Unit) { detectTapGestures { onSeeAll() } }.padding(horizontal = 28.dp, vertical = 16.dp)
            ) { Text("See all stats", color = look.paper, fontWeight = FontWeight.Black, fontSize = 18.sp) }
        }
    }
    return slides
}

// endregion

// region Words that move

/** The line rises from just below its place and fades in. */
@Composable
private fun Rise(delayMs: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
    }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 52.dp.toPx() }) { content() }
}

/** Big things slam in: large and faint, then down to size with a bounce. */
@Composable
private fun Slam(delayMs: Int, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
    }
    Box(
        Modifier.graphicsLayer {
            val s = 1.35f - 0.35f * a.value
            scaleX = s
            scaleY = s
            alpha = a.value.coerceIn(0f, 1f)
        }
    ) { content() }
}

/** A number that counts up to its value. */
@Composable
private fun CountUp(target: Long, look: Look, size: Int) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) { shown.animateTo(target.toFloat(), tween(1500, easing = FastOutSlowInEasing)) }
    Text(
        "%,d".format(shown.value.toLong()),
        color = look.accent,
        fontSize = size.sp,
        lineHeight = size.sp,
        fontWeight = FontWeight.Black,
        maxLines = 1
    )
}

@Composable
private fun Lead(text: String, look: Look, size: Int = 30, weight: FontWeight = FontWeight.Black, maxLines: Int = 3) {
    Text(text, color = look.ink, fontSize = size.sp, lineHeight = (size * 1.1f).sp, fontWeight = weight, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Small(text: String, look: Look) {
    Text(text, color = look.ink.copy(alpha = 0.85f), fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp)
}

@Composable
private fun Caption(text: String, look: Look) {
    Text(text, color = look.ink.copy(alpha = 0.75f), fontSize = 13.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
}

@Composable
private fun RankLine(rank: Int, title: String, detail: String, look: Look) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", color = look.accent, fontSize = 36.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(end = 16.dp).size(width = 34.dp, height = 44.dp), textAlign = TextAlign.Center)
        Column(Modifier.weight(1f)) {
            Text(title, color = look.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = look.ink.copy(alpha = 0.65f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, look: Look) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label.uppercase(), color = look.ink.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
        Text(value, color = look.ink, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// endregion

// region Moving backgrounds

/** A shape behind the slide that turns or breathes slowly. */
@Composable
private fun MotifLayer(motif: Motif, color: Color) {
    if (motif == Motif.None) return
    val transition = rememberInfiniteTransition(label = "motif")
    val spin by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(60000, easing = LinearEasing)), label = "spin")
    val pulse by transition.animateFloat(
        0.92f, 1.08f, infiniteRepeatable(tween(3400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )
    Canvas(Modifier.fillMaxSize()) {
        when (motif) {
            Motif.Rings -> {
                val center = Offset(size.width * 0.88f, size.height * 0.14f)
                for (i in 1..7) {
                    drawCircle(color, radius = size.minDimension * 0.16f * i * pulse, center = center, style = Stroke(width = 22f))
                }
            }
            Motif.Burst -> {
                val pivot = Offset(size.width * 0.5f, size.height * 0.42f)
                rotate(spin, pivot) {
                    for (i in 0 until 16) {
                        rotate(i * 22.5f, pivot) {
                            drawRect(color, Offset(pivot.x - 16f, pivot.y - size.maxDimension), Size(32f, size.maxDimension))
                        }
                    }
                }
            }
            Motif.Stripes -> {
                rotate(-18f, Offset(size.width / 2f, size.height / 2f)) {
                    val gap = 150f * pulse
                    var y = -size.height
                    while (y < size.height * 2) {
                        drawRect(color, Offset(-size.width, y), Size(size.width * 3f, 56f))
                        y += gap
                    }
                }
            }
            Motif.Blobs -> {
                drawCircle(color, radius = size.minDimension * 0.34f * pulse, center = Offset(size.width * 0.1f, size.height * 0.2f))
                drawCircle(color, radius = size.minDimension * 0.28f * (2f - pulse), center = Offset(size.width * 0.95f, size.height * 0.62f))
                drawCircle(color, radius = size.minDimension * 0.22f * pulse, center = Offset(size.width * 0.3f, size.height * 0.95f))
            }
            Motif.None -> Unit
        }
    }
}

// endregion

// region Wording

private fun readableTime(seconds: Long): String {
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h ${minutes}m"
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

private fun dayName(date: String): String {
    val parts = date.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size != 3) return date
    val cal = Calendar.getInstance().apply { set(parts[0], parts[1] - 1, parts[2]) }
    val weekday = arrayOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")[cal.get(Calendar.DAY_OF_WEEK) - 1]
    val month = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[parts[1] - 1]
    return "$weekday, $month ${parts[2]}"
}

private fun hourName(hour: Int): String {
    val h = if (hour % 12 == 0) 12 else hour % 12
    return "$h ${if (hour < 12) "AM" else "PM"}"
}

private fun partOfDay(hour: Int): String = when (hour) {
    in 5..11 -> "Morning music, then."
    in 12..16 -> "Afternoons are for music."
    in 17..21 -> "Evenings belong to your playlists."
    else -> "A night owl."
}

// endregion
