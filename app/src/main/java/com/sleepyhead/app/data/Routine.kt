package com.sleepyhead.app.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure routine rules. No Android code here, so it is easy to unit test. */
object Routine {

    /** True when [date] is one of the lock days in Settings. Steps are not checked. */
    fun isRoutineDay(settings: Settings, date: LocalDate): Boolean =
        date.dayOfWeek.value in settings.days

    /** The steps that are part of the routine on [date], in order. */
    fun stepsFor(data: AppData, date: LocalDate): List<Step> =
        data.steps.filter { date.dayOfWeek.value in it.days }

    /**
     * True when [date] is a lock day and at least one step is on for it.
     * A lock day where every step is off is a day off. With no steps at all, only the lock days count.
     */
    fun isRoutineDay(data: AppData, date: LocalDate): Boolean =
        isRoutineDay(data.settings, date) && (data.steps.isEmpty() || stepsFor(data, date).isNotEmpty())

    fun minutesOfDay(t: LocalDateTime): Int = t.hour * 60 + t.minute

    /** True while the morning window is open (lock start until lock end) on a routine day. */
    fun inMorningWindow(settings: Settings, now: LocalDateTime): Boolean {
        if (!isRoutineDay(settings, now.toLocalDate())) return false
        val m = minutesOfDay(now)
        return m >= settings.wakeMinutes && m < settings.lockEndMinutes
    }

    /** Like [inMorningWindow] for settings, but also false on a day when every step is off. */
    fun inMorningWindow(data: AppData, now: LocalDateTime): Boolean =
        inMorningWindow(data.settings, now) && isRoutineDay(data, now.toLocalDate())

    fun isFinished(log: DayLog?): Boolean =
        log != null && (log.completedAtMillis != null || log.skipped)

    /**
     * True when travel mode is on and a check found the phone away from home during today's lock.
     * Once a day is away, it stays away. There is no manual switch on purpose: it would be an easy way out.
     */
    fun isTravelDay(data: AppData, date: LocalDate): Boolean =
        data.settings.autoTravel && data.logs[date.toString()]?.away == true

    /** True when distracting apps must be blocked now. */
    fun isLockActive(data: AppData, now: LocalDateTime): Boolean {
        if (data.steps.isEmpty()) return false
        if (!inMorningWindow(data, now)) return false
        if (isTravelDay(data, now.toLocalDate())) return false
        return !isFinished(data.logs[now.toLocalDate().toString()])
    }

    /**
     * True when the home/away check must run (again) now. Each check that finds you at home is
     * not final: you can leave home after lock start, so the check runs again while the lock is on.
     */
    fun needsTravelCheck(data: AppData, now: LocalDateTime): Boolean {
        val s = data.settings
        if (!s.autoTravel || s.home == null) return false
        if (!inMorningWindow(s, now)) return false
        val log = data.logs[now.toLocalDate().toString()]
        return !isFinished(log) && log?.away != true
    }

    /** When the next lock starts after [now]: later today, or the next routine day. Null if no days are set. */
    fun nextLockStart(settings: Settings, now: LocalDateTime): LocalDateTime? =
        nextLockStart(AppData(settings = settings), now)

    /** Like the settings version, but skips days when every step is off. */
    fun nextLockStart(data: AppData, now: LocalDateTime): LocalDateTime? {
        var day = now.toLocalDate()
        repeat(8) {
            val start = day.atStartOfDay().plusMinutes(data.settings.wakeMinutes.toLong())
            if (isRoutineDay(data, day) && start.isAfter(now)) return start
            day = day.plusDays(1)
        }
        return null
    }

    enum class DayStatus { OnTime, Late, Skipped, Away, LockOff, Missed, Pending, DayOff }

    /** A one-word summary of a day, for the 7-day strip. */
    fun dayStatus(data: AppData, date: LocalDate, now: LocalDateTime): DayStatus {
        val log = data.logs[date.toString()]
        return when {
            log?.skipped == true -> DayStatus.Skipped
            isTravelDay(data, date) -> DayStatus.Away
            log?.lockOff == true -> DayStatus.LockOff
            log?.completedAtMillis != null -> if (log.onTime) DayStatus.OnTime else DayStatus.Late
            !isRoutineDay(data, date) -> DayStatus.DayOff
            data.settings.startedOn?.let { date.isBefore(LocalDate.parse(it)) } == true -> DayStatus.DayOff
            date.isAfter(now.toLocalDate()) -> DayStatus.Pending
            date == now.toLocalDate() && minutesOfDay(now) < data.settings.lockEndMinutes -> DayStatus.Pending
            else -> DayStatus.Missed
        }
    }

    fun distanceMeters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    fun isAway(settings: Settings, lat: Double, lon: Double): Boolean {
        val home = settings.home ?: return false
        return distanceMeters(home.lat, home.lon, lat, lon) > settings.homeRadiusMeters
    }

    /** The next step to do today, or null when all steps are done. */
    fun nextStep(data: AppData, date: LocalDate): Step? {
        val doneIds = data.logs[date.toString()]?.done?.map { it.stepId }?.toSet() ?: emptySet()
        return stepsFor(data, date).firstOrNull { it.id !in doneIds }
    }

    sealed interface ProofResult {
        data class Completed(val step: Step, val routineDone: Boolean, val remaining: Int = 0) : ProofResult
        data class WrongOrder(val scanned: Step, val expected: Step) : ProofResult
        data class AlreadyDone(val step: Step) : ProofResult
        data object Unknown : ProofResult
        data object NothingLeft : ProofResult
        /** The step is off today, so its scan counts nothing. */
        data class NotToday(val step: Step) : ProofResult
        /** Outside the lock window a scan is only a test: it names the step and counts nothing. */
        data class Tested(val step: Step) : ProofResult
    }

    sealed interface TestResult {
        data object Works : TestResult
        data class OtherStep(val step: Step) : TestResult
        data object Unknown : TestResult
    }

    /** Checks a scanned code or tag against the step you are testing. Changes nothing. */
    fun testStep(data: AppData, expectedStepId: String, found: Step?): TestResult = when {
        found == null -> TestResult.Unknown
        found.id == expectedStepId -> TestResult.Works
        else -> TestResult.OtherStep(found)
    }

    fun stepForCode(data: AppData, code: String?): Step? =
        code?.trim()?.let { c -> data.steps.firstOrNull { it.code == c } }

    fun stepForTag(data: AppData, tagId: String?): Step? =
        tagId?.let { id -> data.steps.firstOrNull { it.nfcTagId.equals(id, ignoreCase = true) } }

    /** Marks [step] as done today if it is the next step. Returns the new data and what happened. */
    fun applyProof(
        data: AppData,
        step: Step?,
        now: LocalDateTime,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Pair<AppData, ProofResult> {
        step ?: return data to ProofResult.Unknown
        if (!inMorningWindow(data, now)) return data to ProofResult.Tested(step)
        val date = now.toLocalDate()
        val todaySteps = stepsFor(data, date)
        if (todaySteps.none { it.id == step.id }) return data to ProofResult.NotToday(step)
        val key = date.toString()
        val log = data.logs[key] ?: DayLog(date = key)
        if (log.done.any { it.stepId == step.id }) return data to ProofResult.AlreadyDone(step)
        val expected = nextStep(data, date) ?: return data to ProofResult.NothingLeft
        if (expected.id != step.id) return data to ProofResult.WrongOrder(step, expected)

        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        val done = log.done + StepDone(step.id, nowMillis)
        val allDone = todaySteps.all { s -> done.any { it.stepId == s.id } }
        val newLog = if (allDone) {
            log.copy(
                done = done,
                completedAtMillis = nowMillis,
                onTime = minutesOfDay(now) < data.settings.lockEndMinutes,
            )
        } else {
            log.copy(done = done)
        }
        val remaining = todaySteps.count { s -> done.none { it.stepId == s.id } }
        return data.copy(logs = data.logs + (key to newLog)) to ProofResult.Completed(step, allDone, remaining)
    }

    fun applyScan(data: AppData, scanned: String, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()) =
        applyProof(data, stepForCode(data, scanned), now, zone)

    /** A tag counts when its ID is paired with a step, or when it carries a step's code. */
    fun applyTag(data: AppData, tagId: String?, tagCode: String?, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()) =
        applyProof(data, stepForTag(data, tagId) ?: stepForCode(data, tagCode), now, zone)

    internal fun countsForStreak(data: AppData, day: LocalDate): Boolean? {
        val log = data.logs[day.toString()]
        if (log?.away == true && data.settings.autoTravel) return null // travel day: ignored
        if (!isRoutineDay(data, day)) return null
        return log != null && log.onTime && !log.skipped && !log.lockOff
    }

    /**
     * Number of on-time mornings in a row, counting back from today.
     * Non-routine days and travel days are ignored. Today counts only when it is finished,
     * so an unfinished morning does not break the streak before it is over.
     */
    fun streak(data: AppData, today: LocalDate): Int {
        var count = 0
        var day = today
        if (!isFinished(data.logs[today.toString()])) day = day.minusDays(1)
        var guard = 0
        while (guard++ < 3660) {
            when (countsForStreak(data, day)) {
                true -> count++
                false -> return count
                null -> Unit
            }
            day = day.minusDays(1)
        }
        return count
    }

    /** Best streak ever, over the whole log. */
    fun bestStreak(data: AppData): Int {
        if (data.logs.isEmpty()) return 0
        var day = data.logs.keys.minOf { LocalDate.parse(it) }
        val last = data.logs.keys.maxOf { LocalDate.parse(it) }
        var best = 0
        var run = 0
        while (!day.isAfter(last)) {
            when (countsForStreak(data, day)) {
                true -> { run++; if (run > best) best = run }
                false -> run = 0
                null -> Unit
            }
            day = day.plusDays(1)
        }
        return best
    }

    /**
     * Marks each morning that a gap in the lock service overlaps as "lock was off".
     * A morning is not marked when it is not a routine day, when it was a travel day or skipped,
     * or when the routine was already finished before the gap reached the lock window.
     */
    fun markLockOff(data: AppData, startMillis: Long, endMillis: Long, zone: ZoneId): AppData {
        if (endMillis <= startMillis) return data
        val s = settingsWindowSafe(data.settings) ?: return data
        var logs = data.logs
        var day = java.time.Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
        val last = java.time.Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDate()
        while (!day.isAfter(last)) {
            if (isRoutineDay(data, day)) {
                val winStart = day.atStartOfDay(zone).plusMinutes(s.first.toLong()).toInstant().toEpochMilli()
                val winEnd = day.atStartOfDay(zone).plusMinutes(s.second.toLong()).toInstant().toEpochMilli()
                val overlapStart = maxOf(startMillis, winStart)
                val overlapEnd = minOf(endMillis, winEnd)
                if (overlapStart < overlapEnd) {
                    val key = day.toString()
                    val log = logs[key] ?: DayLog(key)
                    val finishedBefore = log.completedAtMillis?.let { it <= overlapStart } == true
                    val travel = data.settings.autoTravel && log.away == true
                    if (!finishedBefore && !log.skipped && !travel) logs = logs + (key to log.copy(lockOff = true))
                }
            }
            day = day.plusDays(1)
        }
        return data.copy(logs = logs)
    }

    private fun settingsWindowSafe(s: Settings): Pair<Int, Int>? =
        if (s.wakeMinutes < s.lockEndMinutes) s.wakeMinutes to s.lockEndMinutes else null
}
