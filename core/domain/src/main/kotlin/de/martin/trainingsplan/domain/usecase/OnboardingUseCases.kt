package de.martin.trainingsplan.domain.usecase

import de.martin.trainingsplan.domain.model.ProgressionChange
import de.martin.trainingsplan.domain.model.ProgressionReason
import de.martin.trainingsplan.domain.repo.ExerciseRepository
import de.martin.trainingsplan.domain.repo.ProfileRepository
import de.martin.trainingsplan.domain.repo.SettingsRepository
import de.martin.trainingsplan.domain.settings.PullVariant
import de.martin.trainingsplan.domain.settings.SettingsCatalog
import de.martin.trainingsplan.domain.time.AppClock
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import javax.inject.Inject

/**
 * /PF6340/ Minimale Ersteinrichtung (MVP-Schnitt /PF9040/): Hinweis bestätigen, Programmstart (/LE090/),
 * Ausstattung „Klimmzugstange vorhanden?" → Ziehen-Variante (/LE415/) und Startstufe Ziehen (/PF5570/).
 * Überspringen setzt nur „abgeschlossen" (Standardwerte bleiben). Erfüllt /LB140/ (Teil), /LF506/ (Teil).
 */
class CompleteOnboardingUseCase @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val exerciseRepo: ExerciseRepository,
    private val settingsRepo: SettingsRepository,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    data class Input(
        val programStart: LocalDate,
        /** null = nicht beantwortet (Standard bleibt). */
        val hasPullupBar: Boolean?,
        val disclaimerAccepted: Boolean,
    )

    suspend operator fun invoke(input: Input): Boolean {
        if (input.programStart.isAfter(clock.today().plusDays(365))) return false
        profileRepo.setProgramStart(input.programStart)
        input.hasPullupBar?.let { applyPullVariant(if (it) PullVariant.PULLUP else PullVariant.ROW) }
        profileRepo.completeOnboarding(clock.now(), input.disclaimerAccepted)
        settingsRepo.set(SettingsCatalog.onboardingVersion, ONBOARDING_VERSION)
        bus.emit(DomainEvent.PlanChanged(null))
        return true
    }

    suspend fun skip() {
        // Ziehen-Variante an die aktuelle Stufe angleichen (Seed: Rudern → ROW), damit Leitern und GtG übereinstimmen.
        val pull = exerciseRepo.getExercise(PULL_ID)
        val stageKey = exerciseRepo.getStages(PULL_ID).firstOrNull { it.id == pull?.currentStageId }?.builtinKey
        val variant = if (stageKey == "pull.pullup") PullVariant.PULLUP else PullVariant.ROW
        if (settingsRepo.current()[SettingsCatalog.ladderPullVariant] != variant) settingsRepo.set(SettingsCatalog.ladderPullVariant, variant)
        profileRepo.completeOnboarding(clock.now(), disclaimerAccepted = false)
        settingsRepo.set(SettingsCatalog.onboardingVersion, ONBOARDING_VERSION)
    }

    /** Variante setzen (inkl. Folgeänderung oberste Sprosse /PF7420/) und Startstufe Ziehen wählen. */
    private suspend fun applyPullVariant(variant: PullVariant) {
        settingsRepo.set(SettingsCatalog.ladderPullVariant, variant)
        val pull = exerciseRepo.getExercise(PULL_ID) ?: return
        val key = if (variant == PullVariant.PULLUP) "pull.pullup" else "pull.row"
        val stage = exerciseRepo.getStages(PULL_ID).firstOrNull { it.builtinKey == key } ?: return
        if (pull.currentStageId == stage.id) return
        exerciseRepo.changeStage(
            ProgressionChange(Ids.newId(), PULL_ID, pull.currentStageId, stage.id, clock.today(), clock.now(), ProgressionReason.ONBOARDING),
        )
    }

    companion object {
        const val ONBOARDING_VERSION = 1
        const val PULL_ID = "ex-pull"
    }
}

/**
 * M7 /PF6340/ Schritt (7) der vollständigen Ersteinrichtung: Startstufe je Übung (`progression_change` ONBOARDING,
 * ohne STAGE_CHANGE-Anforderung) und Max-Test „jetzt" (Wiederholungen eingeben → `max_test` ONBOARDING) oder
 * „später" (`max_test_request` ONBOARDING, sofern noch kein Max-Test und keine offene Anforderung existiert).
 * Erfüllt /LB140/, /LF506/, /PF5570/.
 */
class OnboardingStageUseCase @Inject constructor(
    private val exerciseRepo: ExerciseRepository,
    private val maxTestRepo: de.martin.trainingsplan.domain.repo.MaxTestRepository,
    private val recordMaxTest: RecordMaxTestUseCase,
    private val clock: AppClock,
    private val bus: DomainEventBus,
) {
    suspend operator fun invoke(exerciseId: String, stageId: String?, maxReps: Int?): Boolean {
        val ex = exerciseRepo.getExercise(exerciseId) ?: return false
        val stages = exerciseRepo.getStages(exerciseId)
        val target = stageId?.let { id -> stages.firstOrNull { it.id == id } }
        if (target != null && target.id != ex.currentStageId) {
            exerciseRepo.changeStage(ProgressionChange(Ids.newId(), exerciseId, ex.currentStageId, target.id, clock.today(), clock.now(), ProgressionReason.ONBOARDING))
        }
        val stage = target?.id ?: ex.currentStageId ?: return false
        if (maxReps != null) {
            recordMaxTest(exerciseId, stage, maxReps, de.martin.trainingsplan.domain.model.InputMode.NUMBER, de.martin.trainingsplan.domain.model.MaxTestReason.ONBOARDING)
        } else if (maxTestRepo.observeMaxTests().first().none { it.exerciseId == exerciseId } && maxTestRepo.openRequests(exerciseId).isEmpty()) {
            maxTestRepo.addRequest(
                de.martin.trainingsplan.domain.model.MaxTestRequest(
                    Ids.newId(), exerciseId, de.martin.trainingsplan.domain.model.MaxTestReason.ONBOARDING, clock.today(), null, null,
                ),
            )
        }
        bus.emit(DomainEvent.ExercisesChanged)
        return true
    }
}
