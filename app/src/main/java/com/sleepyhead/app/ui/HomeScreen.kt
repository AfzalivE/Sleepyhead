package com.sleepyhead.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.key
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.sleepyhead.app.data.Insights
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.sleepyhead.app.data.AppData
import com.sleepyhead.app.data.Routine
import com.sleepyhead.app.data.Store
import com.sleepyhead.app.lock.LockService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TopInk = Color(0xFFB4BCCB)

private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

fun minutesToText(m: Int): String = LocalTime.of(m / 60, m % 60).format(timeFmt)

@Composable
fun HomeScreen(
    store: Store,
    data: AppData,
    blockedFrom: String?,
    onBlockedSeen: () -> Unit,
    go: (Screen) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    // Tick once a second so the timer and the lock state stay fresh.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now(); delay(1000)
        }
    }
    val today = now.toLocalDate()
    val log = data.logs[today.toString()]
    val lockActive = Routine.isLockActive(data, now)
    val next = Routine.nextStep(data, today)
    val streak = Routine.streak(data, today)
    var message by remember { mutableStateOf<String?>(null) }
    val view = LocalView.current
    val doneCount = log?.done?.size ?: 0
    val finished = log?.completedAtMillis != null
    // Celebrate when progress grows while this screen is open (QR or NFC).
    var lastDone by remember { mutableIntStateOf(doneCount) }
    var lastFinished by remember { mutableStateOf(finished) }
    var confettiKey by remember { mutableIntStateOf(0) }
    var justFinished by remember { mutableStateOf(false) }
    LaunchedEffect(doneCount, finished) {
        if (doneCount > lastDone) celebrateHaptic(view)
        if (finished && !lastFinished) {
            confettiKey++
            justFinished = true
        }
        lastDone = doneCount
        lastFinished = finished
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        message = proofMessage(store.scan(text))
    }
    fun scan() {
        val opts = ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt(next?.let { "Scan the code in: ${it.place}" } ?: "Scan a Sleepyhead code")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
        scanner.launch(opts)
    }

    Box(modifier) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Top bar. Small and quiet on purpose. Always light: it sits on the dark top of the sky.
        CompositionLocalProvider(LocalContentColor provides TopInk) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Sleepyhead",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE8ECF4),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { go(Screen.History) }) { Icon(Icons.Outlined.CalendarMonth, "History") }
            IconButton(onClick = { go(Screen.Codes) }) { Icon(Icons.Outlined.QrCode2, "QR codes") }
            IconButton(onClick = { go(Screen.Settings) }) { Icon(Icons.Outlined.Settings, "Settings") }
        }
        }

        if (blockedFrom == MainActivity.BLOCKED_SETTINGS && lockActive) {
            Notice("Sleepyhead's settings are locked until you finish your morning.", onDismiss = onBlockedSeen)
        } else if (blockedFrom != null && lockActive) {
            val label = remember(blockedFrom) { InstalledApps.label(context, blockedFrom) }
            Notice("$label can wait. Finish your morning first.", onDismiss = onBlockedSeen)
        }
        val serviceOn = LockService.isEnabled(context)
        if (inWindowNow(data, now) && !serviceOn && !Routine.isFinished(log) && !Routine.isTravelDay(data, today)) {
            LockOffCard()
        }
        message?.let { Notice(it, onDismiss = { message = null }) }

        Spacer(Modifier.weight(1f))

        val travel = Routine.isTravelDay(data, today)
        val finishedAt = log?.completedAtMillis
        val inWindow = Routine.inMorningWindow(data, now)
        // The last next step, so the view can still show it while it fades out.
        val lastNext = remember { LastStep() }
        if (next != null) lastNext.step = next
        val mode = when {
            !inWindow -> HomeMode.Rest
            finishedAt != null -> HomeMode.Done
            travel -> HomeMode.Travel
            log?.skipped == true -> HomeMode.Skipped
            next == null -> HomeMode.Empty
            else -> HomeMode.Next
        }
        // A soft crossfade when the screen changes, for example from the next step to done.
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                // After the last step, let its check pop first. Then show the done view.
                val wait = if (initialState == HomeMode.Next && targetState == HomeMode.Done) 500 else 0
                (fadeIn(tween(450, delayMillis = 150 + wait)) + scaleIn(tween(450, delayMillis = 150 + wait), initialScale = 0.96f))
                    .togetherWith(fadeOut(tween(200)))
                    .using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.Center,
            label = "home",
        ) { shown ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when (shown) {
            HomeMode.Rest -> RestView(data, now, streak) { go(Screen.Steps) }
            HomeMode.Done -> if (finishedAt != null && log != null) {
                DoneView(data, now, finishedAt, log.onTime, log.lockOff, streak, Routine.bestStreak(data), justFinished)
            }
            HomeMode.Travel -> {
                Text("✈", fontSize = 56.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Big("No lock today")
                Small("You were away from home at lock start. Your streak is safe.")
                if (inWindow && doneCount > 0) {
                    Spacer(Modifier.height(16.dp))
                    StepList(data, today, compact = true, tiny = false)
                }
                if (next != null) {
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = { scan() }) { Text("Do the routine anyway") }
                }
            }
            HomeMode.Skipped -> {
                Big("Skipped today")
                Small("Your apps are unlocked. Tomorrow is a new morning.")
                TextButton(onClick = { store.undoSkipToday() }) { Text("Undo skip") }
            }
            HomeMode.Empty -> Big("Add a step in Settings to start.")
            // While this view fades out, the last step can already be done. Then there is nothing to show.
            HomeMode.Next -> (next ?: lastNext.step)?.let { n ->
                NextStepView(data, now, n.place, n.nfcTagId != null, lockActive, streak) { scan() }
            }
        }
        }
        }

        Spacer(Modifier.weight(1f))

        if (lockActive && serviceOn) {
            HoldToSkip(streak) { store.skipToday() }
        } else if (!serviceOn && !inWindow) {
            Small("The morning lock is off. Turn it on in Settings.")
        }
    }
    if (confettiKey > 0) Confetti(confettiKey)
    }
}

@Composable
private fun NextStepView(
    data: AppData,
    now: LocalDateTime,
    place: String,
    hasTag: Boolean,
    lockActive: Boolean,
    streak: Int,
    onScan: () -> Unit,
) {
    val s = data.settings
    val nowMin = Routine.minutesOfDay(now)
    val inWindow = Routine.inMorningWindow(data, now)
    // On short phones the streak card would push the skip control off the screen, so everything is tighter.
    val height = LocalConfiguration.current.screenHeightDp
    val compact = height < 760
    val tiny = height < 620
    val gap = if (tiny) 8.dp else if (compact) 12.dp else 32.dp
    // All steps, top to bottom. The next one is big and has the sun outline.
    StepList(data, now.toLocalDate(), compact, tiny)
    Spacer(Modifier.height(gap))
    if (inWindow) {
        // The clock, not a timer: what counts is how early in the day you finish.
        Text(
            now.toLocalTime().format(timeFmt),
            fontSize = if (tiny) 40.sp else if (compact) 44.sp else 56.sp,
            fontWeight = FontWeight.ExtraLight,
            color = MaterialTheme.colorScheme.onBackground,
        )
        // On short phones the streak card already says when the lock ends.
        if (!(compact && lockActive)) Small("Lock ends at ${minutesToText(s.lockEndMinutes)}")
        if (lockActive) {
            Spacer(Modifier.height(if (compact) 12.dp else 20.dp))
            StreakGoal(data, now, streak, compact, showDays = !tiny)
        }
    } else if (Routine.isRoutineDay(data, now.toLocalDate()) && nowMin < s.wakeMinutes) {
        Small("Your morning starts at ${minutesToText(s.wakeMinutes)}. Sleep well.")
    } else {
        Small("No morning lock right now. You can still practice the routine.")
    }
    Spacer(Modifier.height(gap))
    Button(
        onClick = onScan,
        modifier = Modifier.fillMaxWidth().height(64.dp),
        shape = RoundedCornerShape(20.dp),
        colors = if (lockActive) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
    ) {
        Icon(Icons.Outlined.QrCodeScanner, null)
        Spacer(Modifier.size(12.dp))
        Text(if (hasTag) "I'm here · Scan or tap" else "I'm here · Scan the code", fontSize = 18.sp)
    }
    if (hasTag) {
        Small("Or tap your phone on the NFC tag in $place.")
    }
}

@Composable
private fun DoneView(
    data: AppData,
    now: LocalDateTime,
    finishedAt: Long,
    onTime: Boolean,
    lockOff: Boolean,
    streak: Int,
    best: Int,
    animate: Boolean,
) {
    val zone = ZoneId.systemDefault()
    val t = Instant.ofEpochMilli(finishedAt).atZone(zone).toLocalTime().format(timeFmt)
    // The sun is in the sky behind. Leave room for it.
    Spacer(Modifier.height(150.dp))
    Big(if (onTime && !lockOff) Encouragement.doneHeadline(streak) else "You're at your desk.")
    Small(
        when {
            lockOff -> "Done at $t. The lock was off for part of this morning, so it does not count for your streak."
            onTime -> "At your desk at $t"
            else -> "Done at $t, after the lock ended. You still did it."
        }
    )
    if (streak > 0) {
        Spacer(Modifier.height(20.dp))
        if (animate) CountUp(streak) else Text("$streak", fontSize = 56.sp, fontWeight = FontWeight.Light)
        Small(if (streak == 1) "good morning in a row" else "good mornings in a row")
        val line = Encouragement.streakLine(streak, best)
        if (line.isNotEmpty()) {
            Text(
                line,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    MiniWeek(data, now, animateToday = animate, letters = true, onLight = true)
    Spacer(Modifier.height(16.dp))
    Text("Your phone is all yours ☀", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
}

/**
 * During the lock: your streak and what finishing today does for it.
 * The last six days are filled in, and today's square is an outline that waits for you.
 */
@Composable
private fun StreakGoal(data: AppData, now: LocalDateTime, streak: Int, compact: Boolean, showDays: Boolean = true) {
    val best = remember(data.logs) { Routine.bestStreak(data) }
    val zone = ZoneId.systemDefault()
    val shape = RoundedCornerShape(18.dp)
    // Today's square breathes, so it asks to be filled.
    val glow by rememberInfiniteTransition(label = "today").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow",
    )
    Column(
        Modifier
            .fillMaxWidth()
            // Dark glass, so the card stays clean on the dawn colours behind it.
            .background(Color(0xFF12161F).copy(alpha = 0.55f), shape)
            .border(1.dp, Palette.Sun.copy(alpha = 0.35f), shape)
            .padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Compact: the number sits next to the squares, on one line.
        if (streak > 0 && !compact) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$streak", fontSize = 28.sp, fontWeight = FontWeight.Light, color = Palette.Sun)
                Spacer(Modifier.size(8.dp))
                Text(
                    Encouragement.lockStreakLabel(streak),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (streak > 0 && compact) {
                Text(
                    "$streak in a row",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            if (showDays) (6 downTo 1).forEach { back ->
                val date = now.toLocalDate().minusDays(back.toLong())
                val c = Insights.cell(data, date, now, zone)
                Box(
                    Modifier.size(16.dp).cellSquare(c, 4.dp)
                        .semantics { contentDescription = date.dayOfWeek.toString() + ": " + cellLabel(c) },
                )
            }
            if (showDays) Box(
                Modifier.size(16.dp)
                    .border(1.5.dp, Palette.Sun.copy(alpha = glow), RoundedCornerShape(4.dp))
                    .semantics { contentDescription = "Today: not done yet" },
            )
        }
        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
        Text(
            Encouragement.lockGoal(streak, best, minutesToText(data.settings.lockEndMinutes)),
            style = MaterialTheme.typography.titleSmall,
            color = Palette.Sun,
            textAlign = TextAlign.Center,
        )
    }
}

/** The last 7 days as squares. On the done screen, today's square pops in. */
@Composable
private fun MiniWeek(data: AppData, now: LocalDateTime, animateToday: Boolean, letters: Boolean = false, onLight: Boolean = false) {
    val zone = ZoneId.systemDefault()
    val pop = remember { Animatable(if (animateToday) 0f else 1f) }
    LaunchedEffect(Unit) {
        delay(900)
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessLow))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (6 downTo 0).forEach { back ->
            val date = now.toLocalDate().minusDays(back.toLong())
            val c = Insights.cell(data, date, now, zone)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val m = if (back == 0) Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value } else Modifier
                // On the bright sunrise, a day off is a soft shadow, not a dark hole.
                val sq = when {
                    onLight && c == Insights.Cell.Off -> m.size(22.dp).background(Palette.Ink.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                    // On the bright sky, a thin dark edge keeps the light squares visible.
                    onLight -> m.size(22.dp).cellSquare(c, 6.dp).border(if (back == 0) 2.dp else 1.dp, Palette.Ink.copy(alpha = if (back == 0) 0.7f else 0.25f), RoundedCornerShape(6.dp))
                    else -> m.size(22.dp).cellSquare(c, 6.dp, selected = back == 0 && Insights.isGood(c))
                }
                Box(
                    sq
                        .semantics { contentDescription = date.dayOfWeek.toString() + ": " + cellLabel(c) },
                )
                if (letters) {
                    Text(
                        date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * Your steps as a vertical list. Done steps show a check and the time.
 * The next step is big, shows its place, and has a sun outline. Later steps are quiet.
 * On short phones, two or more done steps fold into one line so the list stays short.
 */
@Composable
private fun StepList(data: AppData, date: java.time.LocalDate, compact: Boolean, tiny: Boolean) {
    val done = data.logs[date.toString()]?.done?.associate { it.stepId to it.atMillis } ?: emptyMap()
    val steps = Routine.stepsFor(data, date)
    val current = steps.firstOrNull { it.id !in done }?.id
    val doneSteps = steps.filter { it.id in done }
    val fold = compact && doneSteps.size >= 2
    val rowGap = if (tiny) 2.dp else if (compact) 4.dp else 6.dp
    Column(
        Modifier.fillMaxWidth().animateContentSize(tween(400)),
        verticalArrangement = Arrangement.spacedBy(rowGap),
    ) {
        if (fold) key("fold") {
            val last = doneSteps.maxOf { done.getValue(it.id) }
            StepRow(
                mark = "✓", title = "${doneSteps.size} steps done", place = null,
                time = timeOf(last), state = RowState.Done, tiny = tiny,
            )
        }
        steps.forEachIndexed { i, step ->
            val at = done[step.id]
            if (fold && at != null) return@forEachIndexed
            key(step.id) {
                StepRow(
                    mark = if (at != null) "✓" else "${i + 1}",
                    title = step.title,
                    place = if (step.id == current) step.place else null,
                    time = at?.let { timeOf(it) },
                    state = when {
                        at != null -> RowState.Done
                        step.id == current -> RowState.Next
                        else -> RowState.Later
                    },
                    tiny = tiny,
                )
            }
        }
    }
}

private enum class RowState { Done, Next, Later }

private enum class HomeMode { Rest, Done, Travel, Skipped, Empty, Next }

private class LastStep(var step: com.sleepyhead.app.data.Step? = null)

private fun timeOf(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFmt)

@Composable
private fun StepRow(mark: String, title: String, place: String?, time: String?, state: RowState, tiny: Boolean) {
    val shape = RoundedCornerShape(16.dp)
    val next = state == RowState.Next
    val done = state == RowState.Done
    val grow = tween<Dp>(450)
    val bg by animateColorAsState(if (next) Color.White.copy(alpha = 0.08f) else Color.Transparent, tween(450), label = "row")
    val border by animateColorAsState(if (next) Palette.Sun else Color.Transparent, tween(450), label = "edge")
    // The next step grows into the big card, and a done step shrinks back to a quiet line.
    val padV by animateDpAsState(if (next) (if (tiny) 8.dp else 12.dp) else (if (tiny) 3.dp else 6.dp), grow, label = "pad")
    val dot by animateDpAsState(if (next && !tiny) 32.dp else 26.dp, grow, label = "dot")
    val big = (if (tiny) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall).fontSize.value
    val small = MaterialTheme.typography.bodyLarge.fontSize.value
    val textSize by animateFloatAsState(if (next) big else small, tween(450), label = "text")

    // When a step becomes done, the check pops in with a small bounce.
    val pop = remember { Animatable(1f) }
    var wasDone by remember { mutableStateOf(done) }
    LaunchedEffect(done) {
        if (done && !wasDone) {
            pop.snapTo(0.3f)
            pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMediumLow))
        }
        wasDone = done
    }
    val dotBg by animateColorAsState(
        when (state) {
            RowState.Done -> Palette.Sun.copy(alpha = 0.3f)
            RowState.Next -> Palette.Sun
            RowState.Later -> Color.Transparent
        },
        tween(300), label = "dotBg",
    )
    val dotEdge by animateColorAsState(
        if (state == RowState.Later) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else Color.Transparent,
        tween(300), label = "dotEdge",
    )
    // Keep the place while it shrinks away, so the row does not jump.
    var lastPlace by remember { mutableStateOf(place) }
    if (place != null && place != lastPlace) lastPlace = place
    Row(
        Modifier
            .fillMaxWidth()
            .background(bg, shape)
            .border(1.5.dp, border, shape)
            .padding(horizontal = 14.dp, vertical = padV)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The dot: filled sun for done, filled sun for next, grey outline for later.
        Box(
            Modifier
                .size(dot)
                .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                .background(dotBg, CircleShape)
                .border(1.dp, dotEdge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                mark,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = when (state) {
                    RowState.Done -> Palette.SunLight
                    RowState.Next -> Palette.Ink
                    RowState.Later -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontSize = textSize.sp,
                lineHeight = (textSize * 1.3f).sp,
                fontWeight = if (next) FontWeight.Medium else FontWeight.Normal,
                color = when (state) {
                    RowState.Done -> Color(0xFFFFD9A6).copy(alpha = 0.8f)
                    RowState.Next -> MaterialTheme.colorScheme.onBackground
                    RowState.Later -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            AnimatedVisibility(
                visible = place != null,
                enter = fadeIn(tween(300, delayMillis = 150)) + expandVertically(tween(450)),
                exit = fadeOut(tween(200)) + shrinkVertically(tween(450)),
            ) {
                Text(
                    lastPlace ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (time != null) {
            Text(time, style = MaterialTheme.typography.labelMedium, color = Color(0xFFFFD9A6).copy(alpha = 0.7f))
        }
    }
}

/** Outside the lock window: when the next morning starts, how you are doing, and untested steps. */
@Composable
private fun RestView(data: AppData, now: LocalDateTime, streak: Int, onTestNow: () -> Unit) {
    val s = data.settings
    val today = now.toLocalDate()
    val routineToday = Routine.isRoutineDay(data, today)
    val beforeStart = routineToday && Routine.minutesOfDay(now) < s.wakeMinutes
    val night = now.hour >= 20 || now.hour < 5

    Text(if (night || beforeStart) "☾" else "☀", fontSize = 56.sp, color = MaterialTheme.colorScheme.secondary)
    Spacer(Modifier.height(12.dp))
    when {
        beforeStart -> {
            Big(if (night) "Sleep well" else "Rest up")
            Small("Your morning starts at ${minutesToText(s.wakeMinutes)}.")
        }
        routineToday -> {
            val log = data.logs[today.toString()]
            val t = log?.completedAtMillis?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFmt)
            }
            when (Routine.dayStatus(data, today, now)) {
                Routine.DayStatus.OnTime -> { Big("Good morning, done"); Small("Today you finished at $t. Nice work.") }
                Routine.DayStatus.Late -> { Big("You did it"); Small("Today you finished at $t, after the lock ended.") }
                Routine.DayStatus.Skipped -> { Big("Today's morning is over"); Small("You skipped today. Tomorrow is a new morning.") }
                Routine.DayStatus.Away -> { Big("No lock today"); Small("You were away from home this morning.") }
                Routine.DayStatus.LockOff -> { Big("Today's morning is over"); Small("The lock was off for part of this morning, so it does not count for your streak.") }
                else -> { Big("Today's morning is over"); Small("Tomorrow is a new morning.") }
            }
        }
        else -> {
            Big("No lock today")
            Small("Enjoy your day off.")
        }
    }
    if (!beforeStart) {
        Routine.nextLockStart(data, now)?.let { next ->
            val day = when (next.toLocalDate()) {
                today -> "Today"
                today.plusDays(1) -> "Tomorrow"
                else -> next.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
            }
            Small("Next morning: $day, ${next.toLocalTime().format(timeFmt)}")
        }
    }
    if (streak > 0) {
        Spacer(Modifier.height(24.dp))
        Text("$streak", fontSize = 44.sp, fontWeight = FontWeight.Light)
        Small(if (streak == 1) "good morning in a row" else "good mornings in a row")
    }
    Spacer(Modifier.height(20.dp))
    MiniWeek(data, now, animateToday = false, letters = true)
    Text(
        "Bright: early · Blue: away · Red: lock off · Outline: missed",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp),
    )
    val untested = data.steps.count { it.testedAtMillis == null }
    if (untested > 0) {
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onTestNow) {
            Text(if (untested == 1) "1 step not tested · Test now" else "$untested steps not tested · Test now")
        }
    }
}

/** Skipping must be slow, so you do it only when you really need your phone. */
@Composable
private fun HoldToSkip(streak: Int, onSkip: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (progress.value > 0f) "Keep holding to unlock for today…" else "Emergency? Hold here for 10 seconds to skip today",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        val job = scope.launch {
                            progress.animateTo(1f, tween(10_000, easing = LinearEasing))
                            onSkip()
                        }
                        tryAwaitRelease()
                        if (progress.value < 1f) job.cancel()
                        scope.launch { progress.snapTo(0f) }
                    })
                }
                .padding(12.dp),
        )
        val cost = Encouragement.skipCost(streak)
        if (cost.isNotEmpty()) {
            Text(
                cost,
                style = MaterialTheme.typography.labelSmall,
                color = Palette.Sun.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
        if (progress.value > 0f) {
            LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        // On the sunrise the text is dark ink, so the card must be light. Otherwise the card is dark.
        colors = CardDefaults.cardColors(
            containerColor = if (LocalSunrise.current) Palette.Cream else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}

@Composable
private fun Big(text: String) = Text(
    text,
    style = MaterialTheme.typography.headlineLarge,
    textAlign = TextAlign.Center,
    color = MaterialTheme.colorScheme.onBackground,
)

@Composable
private fun Small(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    textAlign = TextAlign.Center,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 6.dp),
)

private fun inWindowNow(data: AppData, now: LocalDateTime) = data.steps.isNotEmpty() && Routine.inMorningWindow(data, now)

/** During the morning, a lock that is off is a problem. Say so clearly and give a one-tap fix. */
@Composable
private fun LockOffCard() {
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("The morning lock is off", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "Your apps are not blocked. While the lock is off, this morning does not count for your streak.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            Button(onClick = {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }) { Text("Turn on the lock") }
        }
    }
}
