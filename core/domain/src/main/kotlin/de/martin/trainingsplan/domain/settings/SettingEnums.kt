package de.martin.trainingsplan.domain.settings

/** Wertemengen der enum-Einstellungen aus Pflichtenheft Kap. 7.1. */

enum class FirstDayOfWeek(val isoDay: Int) { MONDAY(1), SUNDAY(7), SATURDAY(6) }
enum class ChangeAppliesFrom { IMMEDIATELY, NEXT_WEEK }
enum class AutoMode { AUTO, SUGGEST, OFF }
enum class Rounding { FLOOR, HALF_UP, CEIL }
enum class TechCheckMode { OFF, EVERY, EVERY_NTH }
enum class AskReps { NEVER, ALWAYS }
enum class PullVariant { PULLUP, ROW }
enum class LadderOrder { ALTERNATE, PUSH_THEN_PULL }
enum class ReductionApply { ALWAYS, NEVER, ASK }
enum class PreEndSignal { OFF, S30, M1, M2 }
enum class PushupEasing { NONE, SOFA, BENCH }
enum class DeloadQuantity { GTG_SETS, LADDER_COUNT, DENSITY_DURATION, SHOCK_SETS }
enum class JointPromptWhen { REST_DAY, DAILY, WEEKLY_REVIEW }
enum class ReviewDay { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class Handedness { LEFT, RIGHT }
enum class DayColorPalette { STANDARD, COLORBLIND, HIGH_CONTRAST }
enum class ExportFormat { JSON, CSV }
enum class ExportScope { FULL, RANGE, LOGS_ONLY }
enum class BackupReminder { OFF, WEEKLY, MONTHLY }
enum class WindowMode { SAME, WEEKDAY_WEEKEND, PER_DAY }
enum class ReminderStrategy { EVEN, FIXED_TIMES, MORNING_ONLY }
enum class VibrationMode { OFF, ON, SHORT_LONG }
enum class DeloadReminderMode { NORMAL, REDUCED, OFF }
enum class RestEndSignal { SOUND, VIBRATION, BOTH, NONE }
enum class IntensityScale { LMH, EFFORT_1_10 }
enum class PreventsRestDayFrom { NEVER, MEDIUM, HARD }
enum class LoweringFloor { LIGHT, REST }
enum class CountersMode { PAUSE, CONTINUE }
enum class DistanceUnit { OFF, KM, M }
