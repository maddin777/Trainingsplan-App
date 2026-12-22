package de.martin.trainingsplan.domain.settings

import de.martin.trainingsplan.domain.model.DayType
import de.martin.trainingsplan.domain.settings.SettingGroup.ACTIVITIES
import de.martin.trainingsplan.domain.settings.SettingGroup.APPOINTMENTS
import de.martin.trainingsplan.domain.settings.SettingGroup.ASSESSMENT_WARNINGS
import de.martin.trainingsplan.domain.settings.SettingGroup.DATA
import de.martin.trainingsplan.domain.settings.SettingGroup.DELOAD
import de.martin.trainingsplan.domain.settings.SettingGroup.DENSITY
import de.martin.trainingsplan.domain.settings.SettingGroup.DISPLAY
import de.martin.trainingsplan.domain.settings.SettingGroup.GTG
import de.martin.trainingsplan.domain.settings.SettingGroup.INTERNAL
import de.martin.trainingsplan.domain.settings.SettingGroup.LADDER
import de.martin.trainingsplan.domain.settings.SettingGroup.PROGRESSION
import de.martin.trainingsplan.domain.settings.SettingGroup.REMINDERS
import de.martin.trainingsplan.domain.settings.SettingGroup.SET_SIZE
import de.martin.trainingsplan.domain.settings.SettingGroup.SHOCK
import de.martin.trainingsplan.domain.settings.SettingGroup.WEEK_PLAN

/**
 * /PF7001/–/PF7003/ Vollständiger Katalog aller skalaren Einstellungen aus Pflichtenheft Kap. 7.1
 * (Speicher `app_setting`). Listen-/objektwertige Einstellungen liegen in eigenen Tabellen und sind
 * in [tableSettings] beschrieben. Erfüllt /LZ080/, /LD150/.
 */
object SettingsCatalog {

    // ---------------- G01 Wochenplan ----------------
    /** /PF7080/ /LE080/ */
    val firstDayOfWeek = EnumKey("plan.firstDayOfWeek", WEEK_PLAN, FirstDayOfWeek.MONDAY, "LE080", FirstDayOfWeek.entries, listOf("Wochenbeginn", "Woche"))
    /** /PF7095/ /LE095/ */
    val changeAppliesFrom = EnumKey("plan.changeAppliesFrom", WEEK_PLAN, ChangeAppliesFrom.NEXT_WEEK, "LE095", ChangeAppliesFrom.entries, listOf("gilt ab", "Wochenplan"))

    // ---------------- G02 Fremdtermine ----------------
    /** /PF7170/ /LE170/ */
    val appointmentsShoulderHint = BoolKey("appointments.shoulderHint", APPOINTMENTS, true, "LE170", listOf("Boxen", "Schultern"))
    /** /PF7175/ /LE175/ */
    val cancelRaiseMode = EnumKey("appointments.cancelRaise.mode", APPOINTMENTS, AutoMode.AUTO, "LE175", AutoMode.entries, listOf("Absage", "Anhebung"))
    /** /PF7176/ /LE176/ */
    val cancelRaiseSteps = IntKey("appointments.cancelRaise.steps", APPOINTMENTS, 1, "LE176", 0..2)
    /** /PF7177/ /LE177/ */
    val cancelRaiseMaxType = EnumKey("appointments.cancelRaise.maxType", APPOINTMENTS, DayType.MEDIUM, "LE177", listOf(DayType.LIGHT, DayType.MEDIUM, DayType.HEAVY))

    // ---------------- G03 Satzgrößen und Max-Test ----------------
    /** /PF7210/ /LE210/ */
    val setSizePercent = IntKey("setSize.percent", SET_SIZE, 50, "LE210", 30..80, step = 5, unit = "%", search = listOf("Satzgröße", "Prozent", "Max"))
    /** /PF7220/ /LE220/ */
    val setSizeRounding = EnumKey("setSize.rounding", SET_SIZE, Rounding.FLOOR, "LE220", Rounding.entries, listOf("Rundung"))
    /** /PF7230/ /LE230/ */
    val setSizeMin = IntKey("setSize.min", SET_SIZE, 1, "LE230", 1..10)
    /** /PF7240/ /LE240/ */
    val maxTestAfterDeload = BoolKey("maxTest.afterDeload", SET_SIZE, true, "LE240", listOf("Max-Test", "Deload"))
    /** /PF7250/ /LE250/ */
    val maxTestOnStageChange = BoolKey("maxTest.onStageChange", SET_SIZE, true, "LE250", listOf("Max-Test", "Stufe"))
    /** /PF7270/ /LE270/ */
    val maxTestReminderDays = IntKey("maxTest.reminderDays", SET_SIZE, 3, "LE270", 1..14, unit = "d")

    // ---------------- G04 Verteilte Sätze ----------------
    /** /PF7320/ /LE320/ */
    val gtgTargetSets = IntKey("gtg.targetSets", GTG, 5, "LE320", 1..12, search = listOf("Sätze", "Grease the Groove"))
    /** /PF7325/ /LE325/ (zusätzlich ≤ gtg.targetSets, siehe [crossValidate]) */
    val gtgMinSetsFulfilled = IntKey("gtg.minSetsFulfilled", GTG, 5, "LE325", 1..8)
    /** /PF7330/ /LE330/ */
    val gtgMinGapMin = IntKey("gtg.minGapMin", GTG, 15, "LE330", 2..120, unit = "min", search = listOf("Abstand", "Mindestabstand"))
    /** /PF7335/ /LE335/ */
    val gtgDayTypes = EnumSetKey("gtg.dayTypes", GTG, setOf(DayType.HEAVY, DayType.MEDIUM, DayType.LIGHT), "LE335", listOf(DayType.LIGHT, DayType.MEDIUM, DayType.HEAVY))
    /** /PF7340/ /LE340/ */
    val gtgTechCheckMode = EnumKey("gtg.techCheck.mode", GTG, TechCheckMode.EVERY_NTH, "LE340", TechCheckMode.entries, listOf("Technik-Check"))
    val gtgTechCheckN = IntKey("gtg.techCheck.n", GTG, 3, "LE340", 1..8)
    /** /PF7345/ /LE345/ */
    val gtgTechCheckReduceBy = IntKey("gtg.techCheck.reduceBy", GTG, 1, "LE345", 1..2)
    /** /PF7350/ /LE350/ */
    val gtgAskReps = EnumKey("gtg.askReps", GTG, AskReps.NEVER, "LE350", AskReps.entries, listOf("Wiederholungen", "Abhaken"))

    // ---------------- G05 Leitern ----------------
    val ladderPushTopRung = IntKey("ladder.push.topRung", LADDER, 5, "LE410", 1..5)
    val ladderPullVariant = EnumKey("ladder.pull.variant", LADDER, PullVariant.PULLUP, "LE415", PullVariant.entries, listOf("Klimmzüge", "Rudern"))
    /** /PF7420/ Bereich hängt von der Variante ab (PULLUP 1–3, ROW 1–5), siehe [pullTopRungRange]. */
    val ladderPullTopRung = IntKey("ladder.pull.topRung", LADDER, 3, "LE420", 1..5)
    val ladderCount = IntKey("ladder.count", LADDER, 5, "LE425", 1..5)
    val ladderOrder = EnumKey("ladder.order", LADDER, LadderOrder.ALTERNATE, "LE430", LadderOrder.entries)
    val ladderRestBaseSec = IntKey("ladder.rest.baseSec", LADDER, 3, "LE440", 0..60, unit = "s")
    val ladderRestIncSec = IntKey("ladder.rest.incSec", LADDER, 3, "LE440", 0..15, unit = "s")
    val ladderRestTopSec = IntKey("ladder.rest.topSec", LADDER, 35, "LE450", 20..90, unit = "s")
    val ladderRestAutoStart = BoolKey("ladder.rest.autoStart", LADDER, true, "LE455")
    val ladderReductionApply = EnumKey("ladder.reduction.applyToRest", LADDER, ReductionApply.ASK, "LE460", ReductionApply.entries)

    // ---------------- G06 Dichteblock ----------------
    val densityDurationMin = IntKey("density.durationMin", DENSITY, 15, "LE510", 1..30, unit = "min")
    /** /PF7525/ Satzgröße Dichteblock je eingebauter Übung (NULL = aus Max-Test). */
    val densitySetSizeBss = NullableIntKey("density.setSize.bss", DENSITY, 5, "LE525", 1..30)
    val densitySetSizePush = NullableIntKey("density.setSize.push", DENSITY, null, "LE525", 1..30)
    val densitySetSizePull = NullableIntKey("density.setSize.pull", DENSITY, null, "LE525", 1..30)
    val densitySetSizeSquat = NullableIntKey("density.setSize.squat", DENSITY, null, "LE525", 1..30)
    val densityAlternateWeekly = BoolKey("density.alternateWeekly", DENSITY, true, "LE530")
    val densityTempoEnabled = BoolKey("density.tempo.enabled", DENSITY, false, "LE540", listOf("Tempo"))
    val densityTempoDownSec = IntKey("density.tempo.downSec", DENSITY, 3, "LE540", 1..5, unit = "s")
    val densityTempoPauseSec = IntKey("density.tempo.pauseSec", DENSITY, 2, "LE540", 0..5, unit = "s")
    val densityPreEndSignal = EnumKey("density.preEndSignal", DENSITY, PreEndSignal.M1, "LE550", PreEndSignal.entries)
    val densityShowPrevWeek = BoolKey("density.showPrevWeek", DENSITY, true, "LE560")

    // ---------------- G07 Schockmethode ----------------
    val shockMaxPerWeek = IntKey("shock.maxPerWeek", SHOCK, 2, "LE610", 0..2)
    val shockSets = IntKey("shock.sets", SHOCK, 5, "LE630", 1..5)
    val shockReps = IntKey("shock.reps", SHOCK, 5, "LE630", 1..5)
    val shockRestSec = IntKey("shock.restSec", SHOCK, 90, "LE635", 60..120, step = 15, unit = "s")
    val shockDepthJumpUnlockWeeks = IntKey("shock.depthJump.unlockWeeks", SHOCK, 6, "LE640", 2..16)
    val shockDepthJumpHeightCm = IntKey("shock.depthJump.heightCm", SHOCK, 30, "LE645", 20..50, unit = "cm")
    val shockExplosivePushupEasing = EnumKey("shock.explosivePushup.easing", SHOCK, PushupEasing.NONE, "LE650", PushupEasing.entries)

    // ---------------- G08 Progressionen ----------------
    val progressionUpThreshold = NullableIntKey("progression.upThreshold", PROGRESSION, 15, "LE720", 8..30)
    val progressionDownThreshold = NullableIntKey("progression.downThreshold", PROGRESSION, 5, "LE730", 1..8)

    // ---------------- G09 Deload ----------------
    val deloadEveryWeeks = NullableIntKey("deload.everyWeeks", DELOAD, 4, "LE810", 3..8, search = listOf("Entlastung"))
    val deloadFactorPct = IntKey("deload.factorPct", DELOAD, 50, "LE820", 30..80, step = 5, unit = "%")
    val deloadReduce = EnumSetKey("deload.reduce", DELOAD, DeloadQuantity.entries.toSet(), "LE825", DeloadQuantity.entries)

    // ---------------- G10 Selbsteinschätzung und Warnungen ----------------
    val warnConsecutiveHeavy = BoolKey("warn.consecutiveHeavy", ASSESSMENT_WARNINGS, true, "LE830")
    val warnShockLimit = BoolKey("warn.shockLimit", ASSESSMENT_WARNINGS, true, "LE835")
    val warnNoRestDay = BoolKey("warn.noRestDay", ASSESSMENT_WARNINGS, true, "LE840")
    val warnHeavyOnAppointment = BoolKey("warn.heavyOnAppointment", ASSESSMENT_WARNINGS, true, "LE845")
    val warnZeroRir = BoolKey("warn.zeroRir", ASSESSMENT_WARNINGS, true, "LE850")
    val rirAsk = BoolKey("rir.ask", ASSESSMENT_WARNINGS, true, "LE855", listOf("Reserve", "RIR"))
    val jointsThreshold = IntKey("joints.threshold", ASSESSMENT_WARNINGS, 4, "LE860", 2..5)
    val jointsWhen = EnumSetKey("joints.when", ASSESSMENT_WARNINGS, setOf(JointPromptWhen.REST_DAY, JointPromptWhen.WEEKLY_REVIEW), "LE865", JointPromptWhen.entries)
    val reviewDayOfWeek = EnumKey("review.dayOfWeek", ASSESSMENT_WARNINGS, ReviewDay.SUNDAY, "LE870", ReviewDay.entries)
    val reviewTime = TimeKey("review.time", ASSESSMENT_WARNINGS, 20 * 60, "LE870")

    // ---------------- G11 Anzeige und Theme ----------------
    val uiTheme = EnumKey("ui.theme", DISPLAY, ThemeMode.SYSTEM, "LE885", ThemeMode.entries, listOf("Dunkel", "Hell", "Design"))
    val uiLargeButtons = BoolKey("ui.largeButtons", DISPLAY, true, "LE890")
    val uiHandedness = EnumKey("ui.handedness", DISPLAY, Handedness.RIGHT, "LE895", Handedness.entries)
    val uiDayColors = EnumKey("ui.dayColors", DISPLAY, DayColorPalette.STANDARD, "LE900", DayColorPalette.entries, listOf("Farben", "farbenblind"))
    val uiShowRecoveryHints = BoolKey("ui.showRecoveryHints", DISPLAY, true, "LE905")

    // ---------------- G12 Daten ----------------
    val exportDefaultFormat = EnumKey("export.defaultFormat", DATA, ExportFormat.JSON, "LE910", ExportFormat.entries)
    val exportScope = EnumKey("export.scope", DATA, ExportScope.FULL, "LE915", ExportScope.entries)
    val backupReminder = EnumKey("backup.reminder", DATA, BackupReminder.MONTHLY, "LE920", BackupReminder.entries)

    // ---------------- G13 Benachrichtigungen und Ruhezeiten ----------------
    val remindersEnabled = BoolKey("reminders.enabled", REMINDERS, true, "LE940", listOf("Erinnerungen"))
    val remindersWindowMode = EnumKey("reminders.windowMode", REMINDERS, WindowMode.SAME, "LE942", WindowMode.entries, listOf("Zeitfenster"))
    val remindersStrategy = EnumKey("reminders.strategy", REMINDERS, ReminderStrategy.EVEN, "LE948", ReminderStrategy.entries)
    val signalSound = BoolKey("signal.sound", REMINDERS, true, "LE950", listOf("Ton"))
    val signalSoundUri = StringKey("signal.soundUri", REMINDERS, null, "LE950")
    val signalVibration = EnumKey("signal.vibration", REMINDERS, VibrationMode.ON, "LE952", VibrationMode.entries)
    val signalVolume = NullableIntKey("signal.volume", REMINDERS, null, "LE954", 1..10)
    val morningHintEnabled = BoolKey("morningHint.enabled", REMINDERS, true, "LE956")
    val morningHintTime = TimeKey("morningHint.time", REMINDERS, 7 * 60, "LE956")
    val remindersDeloadMode = EnumKey("reminders.deloadMode", REMINDERS, DeloadReminderMode.REDUCED, "LE958", DeloadReminderMode.entries)
    val uiKeepScreenOn = BoolKey("ui.keepScreenOn", REMINDERS, true, "LE960")
    val signalRestEnd = EnumKey("signal.restEnd", REMINDERS, RestEndSignal.BOTH, "LE962", RestEndSignal.entries)
    val remindersSnoozeMin = IntKey("reminders.snoozeMin", REMINDERS, 30, "LE964", 15..120, unit = "min")

    // ---------------- G14 Flexible Fremdeinheiten (inkl. Pause) ----------------
    val activitiesEnabled = BoolKey("activities.enabled", ACTIVITIES, true, "LE970", listOf("Fremdeinheit", "Aktivität"))
    val activitiesIntensityScale = EnumKey("activities.intensityScale", ACTIVITIES, IntensityScale.LMH, "LE977", IntensityScale.entries)
    val activitiesFollowupEnabled = BoolKey("activities.followup.enabled", ACTIVITIES, true, "LE978")
    val activitiesFollowupDelayMin = IntKey("activities.followup.delayMin", ACTIVITIES, 30, "LE978", 0..180, unit = "min")
    val activitiesLoadConflictHint = BoolKey("activities.loadConflictHint", ACTIVITIES, true, "LE980")
    val activitiesTodayLowering = EnumKey("activities.todayLowering", ACTIVITIES, AutoMode.AUTO, "LE981", AutoMode.entries, listOf("Absenkung"))
    val warnHardActivityCountsAsHeavy = BoolKey("warn.hardActivityCountsAsHeavy", ACTIVITIES, true, "LE982")
    val activitiesPreventsRestDayFrom = EnumKey("activities.preventsRestDayFrom", ACTIVITIES, PreventsRestDayFrom.HARD, "LE984", PreventsRestDayFrom.entries)
    val activitiesLoweringFloor = EnumKey("activities.loweringFloor", ACTIVITIES, LoweringFloor.LIGHT, "LE986", LoweringFloor.entries)
    val activitiesLowerForPlanned = BoolKey("activities.lowerForPlanned", ACTIVITIES, true, "LE987")
    val activitiesRecoveryHint = BoolKey("activities.recoveryHint", ACTIVITIES, true, "LE988")
    val activitiesCountInDeload = BoolKey("activities.countInDeload", ACTIVITIES, true, "LE990")
    val pauseCountersMode = EnumKey("pause.countersMode", ACTIVITIES, CountersMode.PAUSE, "LE991", CountersMode.entries, listOf("Pause"))
    val activitiesStopwatchKeepScreenOn = BoolKey("activities.stopwatch.keepScreenOn", ACTIVITIES, false, "LE992")
    val pauseReentrySuggestion = BoolKey("pause.reentrySuggestion", ACTIVITIES, true, "LE993")
    val activitiesDistance = EnumKey("activities.distance", ACTIVITIES, DistanceUnit.OFF, "LE994", DistanceUnit.entries)
    val pauseReentryTiers = ReentryTiersKey(
        "pause.reentry.tiers", ACTIVITIES,
        listOf(ReentryTier(3, 100, false), ReentryTier(10, 75, false), ReentryTier(null, 50, true)),
        "LE995",
    )
    val pauseReentryDurationDays = IntKey("pause.reentry.durationDays", ACTIVITIES, 7, "LE995", 1..28, unit = "d")
    val pauseReducedDefaultPct = IntKey("pause.reducedDefaultPct", ACTIVITIES, 75, "LE997", 25..100, step = 5, unit = "%")
    val pauseWarningsDuringPause = BoolKey("pause.warningsDuringPause", ACTIVITIES, false, "LE998")

    // ---------------- Interne Werte (nicht zurücksetzbar, im Export enthalten) ----------------
    val backupLastExportAt = InstantKey("backup.lastExportAt")
    /** M6: Zeitpunkt der letzten Backup-Erinnerung (Anker für /LE920/, solange noch nie exportiert wurde). */
    val backupLastReminderAt = InstantKey("backup.lastReminderAt")
    val shockDepthJumpManualUnlockAt = InstantKey("shock.depthJump.manualUnlockAt")
    val onboardingVersion = NullableIntKey("onboarding.version", INTERNAL, null, "", 0..1000)
    val reliabilityBatteryPromptShownAt = InstantKey("reliability.batteryPromptShownAt")
    /** M7 /PF3060/: Zwischenstand eines laufenden Schock-Satzes („sessionId|satzNr|wdh"). */
    val shockLiveCounter = StringKey("shock.liveCounter", INTERNAL, null, "")
    /** M8 /PF5690/: Zeitpunkt, zu dem der Wellen-Hinweis zuletzt gezeigt wurde (höchstens einmal je 14 Tage). */
    val waveHintShownAt = InstantKey("hint.wave.shownAt")

    /** Split Squats (22.12.2026): Sätze je Bein und Regel „nach Bein-Schock weglassen". */
    val bssSets = IntKey("bss.sets", LADDER, 3, "", 1..10, search = listOf("Split Squats"))
    val bssLegRule = BoolKey("bss.legrule", LADDER, true, "", listOf("Split Squats", "Beine"))

    /** Eigene Blockliste je Tagestyp, siehe `DayComposition`; null = Standard. */
    val blocksHeavy = StringKey("plan.blocks.heavy", INTERNAL, null, "", maxLength = 1_000_000)
    val blocksMedium = StringKey("plan.blocks.medium", INTERNAL, null, "", maxLength = 1_000_000)
    val blocksLight = StringKey("plan.blocks.light", INTERNAL, null, "", maxLength = 1_000_000)

    /** Alle skalaren Schlüssel in Katalogreihenfolge. */
    val all: List<SettingKey<*>> = listOf(
        firstDayOfWeek, changeAppliesFrom,
        appointmentsShoulderHint, cancelRaiseMode, cancelRaiseSteps, cancelRaiseMaxType,
        setSizePercent, setSizeRounding, setSizeMin, maxTestAfterDeload, maxTestOnStageChange, maxTestReminderDays,
        gtgTargetSets, gtgMinSetsFulfilled, gtgMinGapMin, gtgDayTypes, gtgTechCheckMode, gtgTechCheckN, gtgTechCheckReduceBy, gtgAskReps,
        ladderPushTopRung, ladderPullVariant, ladderPullTopRung, ladderCount, ladderOrder, ladderRestBaseSec, ladderRestIncSec,
        ladderRestTopSec, ladderRestAutoStart, ladderReductionApply,
        densityDurationMin, densitySetSizeBss, densitySetSizePush, densitySetSizePull, densitySetSizeSquat, densityAlternateWeekly,
        densityTempoEnabled, densityTempoDownSec, densityTempoPauseSec, densityPreEndSignal, densityShowPrevWeek,
        shockMaxPerWeek, shockSets, shockReps, shockRestSec, shockDepthJumpUnlockWeeks, shockDepthJumpHeightCm, shockExplosivePushupEasing,
        progressionUpThreshold, progressionDownThreshold,
        deloadEveryWeeks, deloadFactorPct, deloadReduce,
        warnConsecutiveHeavy, warnShockLimit, warnNoRestDay, warnHeavyOnAppointment, warnZeroRir, rirAsk, jointsThreshold, jointsWhen,
        reviewDayOfWeek, reviewTime,
        uiTheme, uiLargeButtons, uiHandedness, uiDayColors, uiShowRecoveryHints,
        exportDefaultFormat, exportScope, backupReminder,
        remindersEnabled, remindersWindowMode, remindersStrategy, signalSound, signalSoundUri, signalVibration, signalVolume,
        morningHintEnabled, morningHintTime, remindersDeloadMode, uiKeepScreenOn, signalRestEnd, remindersSnoozeMin,
        activitiesEnabled, activitiesIntensityScale, activitiesFollowupEnabled, activitiesFollowupDelayMin, activitiesLoadConflictHint,
        activitiesTodayLowering, warnHardActivityCountsAsHeavy, activitiesPreventsRestDayFrom, activitiesLoweringFloor,
        activitiesLowerForPlanned, activitiesRecoveryHint, activitiesCountInDeload, pauseCountersMode, activitiesStopwatchKeepScreenOn,
        pauseReentrySuggestion, activitiesDistance, pauseReentryTiers, pauseReentryDurationDays, pauseReducedDefaultPct,
        pauseWarningsDuringPause,
        backupLastExportAt, backupLastReminderAt, shockDepthJumpManualUnlockAt, onboardingVersion, reliabilityBatteryPromptShownAt,
        shockLiveCounter, waveHintShownAt,
        bssSets, bssLegRule, blocksHeavy, blocksMedium, blocksLight,
    )

    private val byKey: Map<String, SettingKey<*>> = all.associateBy { it.key }

    fun find(key: String): SettingKey<*>? = byKey[key]

    fun inGroup(group: SettingGroup): List<SettingKey<*>> = all.filter { it.group == group }

    /** Satzgröße Dichteblock je eingebauter Übung (/PF7525/), null wenn kein Schlüssel existiert. */
    fun densitySetSizeKey(builtinKey: String?): NullableIntKey? = when (builtinKey) {
        "bss" -> densitySetSizeBss
        "push" -> densitySetSizePush
        "pull" -> densitySetSizePull
        "squat" -> densitySetSizeSquat
        else -> null
    }

    /** /PF7420/ zulässiger Bereich der obersten Sprosse Ziehen je Variante. */
    fun pullTopRungRange(variant: PullVariant): IntRange = if (variant == PullVariant.PULLUP) 1..3 else 1..5
    fun pullTopRungDefault(variant: PullVariant): Int = if (variant == PullVariant.PULLUP) 3 else 5

    /**
     * Feldübergreifende Validierung beim Schreiben (/PF7001/): liefert false, wenn `value` für `key`
     * in Kombination mit den aktuellen Einstellungen unzulässig ist.
     */
    fun crossValidate(settings: Settings, key: SettingKey<*>, value: Any?): Boolean = when (key) {
        gtgMinSetsFulfilled -> (value as Int) <= settings[gtgTargetSets]
        ladderPullTopRung -> (value as Int) in pullTopRungRange(settings[ladderPullVariant])
        else -> true
    }

    /**
     * Folgeänderungen beim Schreiben, z. B. /PF7420/: Wechsel der Ziehen-Variante setzt die oberste
     * Sprosse auf den neuen Default, wenn sie dem alten Default entsprach oder außerhalb des Bereichs liegt.
     */
    fun dependentUpdates(settings: Settings, key: SettingKey<*>, value: Any?): Map<SettingKey<*>, Any?> = when (key) {
        ladderPullVariant -> {
            val oldVariant = settings[ladderPullVariant]
            val newVariant = value as PullVariant
            val current = settings[ladderPullTopRung]
            if (current == pullTopRungDefault(oldVariant) || current !in pullTopRungRange(newVariant)) {
                mapOf(ladderPullTopRung to pullTopRungDefault(newVariant))
            } else emptyMap()
        }
        // „Erfüllt ab" wird mit nach unten gezogen, damit das Satzziel bis 1 senkbar ist.
        gtgTargetSets ->
            if (settings[gtgMinSetsFulfilled] > value as Int) mapOf(gtgMinSetsFulfilled to value) else emptyMap()
        else -> emptyMap()
    }

    /** /PF7003/ Tabellenwertige Einstellungen (Speicherort laut Kap. 7.1). */
    val tableSettings: List<TableSetting> = listOf(
        TableSetting("LE010", WEEK_PLAN, "week_template_day[MON].day_type"),
        TableSetting("LE020", WEEK_PLAN, "week_template_day[TUE].day_type"),
        TableSetting("LE030", WEEK_PLAN, "week_template_day[WED].day_type"),
        TableSetting("LE040", WEEK_PLAN, "week_template_day[THU].day_type"),
        TableSetting("LE050", WEEK_PLAN, "week_template_day[FRI].day_type"),
        TableSetting("LE060", WEEK_PLAN, "week_template_day[SAT].day_type"),
        TableSetting("LE070", WEEK_PLAN, "week_template_day[SUN].day_type"),
        TableSetting("LE090", WEEK_PLAN, "user_profile.program_start_date"),
        TableSetting("LE110", APPOINTMENTS, "fixed_appointment[appt-boxing].active"),
        TableSetting("LE120", APPOINTMENTS, "fixed_appointment[appt-boxing].days_mask"),
        TableSetting("LE130", APPOINTMENTS, "fixed_appointment[appt-boxing].start_min/end_min"),
        TableSetting("LE140", APPOINTMENTS, "fixed_appointment.buffer_before_min"),
        TableSetting("LE150", APPOINTMENTS, "fixed_appointment.buffer_after_min"),
        TableSetting("LE160", APPOINTMENTS, "fixed_appointment"),
        TableSetting("LE260", SET_SIZE, "exercise.set_size_override"),
        TableSetting("LE310", GTG, "exercise.gtg_enabled"),
        TableSetting("LE520", DENSITY, "week_template_day.density_mode/density_exercise_id/density_alt_exercise_id"),
        TableSetting("LE620", SHOCK, "week_template_day.shock_exercise_id"),
        TableSetting("LE710", PROGRESSION, "exercise.current_stage_id"),
        TableSetting("LE750", PROGRESSION, "exercise/exercise_stage (is_builtin = 0)"),
        TableSetting("LE930", DATA, "Aktion: Alle Daten löschen"),
        TableSetting("LE942", REMINDERS, "reminder_window"),
        TableSetting("LE944", REMINDERS, "quiet_period[kind = NIGHT]"),
        TableSetting("LE946", REMINDERS, "quiet_period[kind = CUSTOM]"),
        TableSetting("LE972", ACTIVITIES, "activity_template"),
        TableSetting("LE974", ACTIVITIES, "activity_template.load_*"),
        TableSetting("LE975", ACTIVITIES, "activity_template.typical_duration_min"),
        TableSetting("LE976", ACTIVITIES, "activity_template.buffer_before_min/buffer_after_min"),
        TableSetting("LE985", ACTIVITIES, "activity_template.lowering_steps"),
    )
}

/** Beschreibung einer tabellenwertigen Einstellung. TODO(M3/M5): eigene Editoren je Tabelle. */
data class TableSetting(val leId: String, val group: SettingGroup, val storage: String)
