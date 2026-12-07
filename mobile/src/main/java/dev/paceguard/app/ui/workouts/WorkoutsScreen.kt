package dev.paceguard.app.ui.workouts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.SOURCE_INTERVALS_ICU
import dev.paceguard.shared.model.WorkoutPlan
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun WorkoutsScreen(
    viewModel: WorkoutsViewModel,
    onEditWorkout: (String) -> Unit,
    onRunOnPhone: (String?) -> Unit = {}
) {
    val workouts by viewModel.workouts.collectAsStateWithLifecycle()
    val watchStatus by viewModel.watchStatus.collectAsStateWithLifecycle()
    val pushMessage by viewModel.pushMessage.collectAsStateWithLifecycle()
    val intervalsConfig by viewModel.intervalsConfig.collectAsStateWithLifecycle()
    val isSyncingIntervals by viewModel.isSyncingIntervals.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()

    val todayIso = remember { LocalDate.now().toString() }
    val tomorrowIso = remember { LocalDate.now().plusDays(1).toString() }

    val scheduledWorkouts = remember(workouts) {
        workouts.filter { !it.scheduledDateIso.isNullOrBlank() }
            .sortedBy { it.scheduledDateIso }
    }
    val libraryWorkouts = remember(workouts) {
        workouts.filter { it.scheduledDateIso.isNullOrBlank() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "WATCH SYNC",
                trailing = {
                    StatusPill(
                        text = watchStatus.badgeText,
                        color = if (watchStatus.isConnected) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = true) {
                AdaptiveButtonPair(
                    first = { btnMod ->
                        TacticalPrimaryButton(
                            text = "PUSH TO WATCH",
                            onClick = { viewModel.pushToWatch() },
                            modifier = btnMod
                        )
                    },
                    second = { btnMod ->
                        TacticalOutlinedButton(
                            text = "NEW WORKOUT",
                            onClick = { onEditWorkout("new") },
                            modifier = btnMod,
                            borderColor = PaceGuardColors.SignalLime,
                            contentColor = PaceGuardColors.SignalLime
                        )
                    }
                )
                if (intervalsConfig.apiKey.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TacticalOutlinedButton(
                        text = if (isSyncingIntervals) "SYNCING INTERVALS.ICU..." else "SYNC INTERVALS.ICU",
                        enabled = !isSyncingIntervals,
                        onClick = { viewModel.syncIntervalsNow() },
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = PaceGuardColors.Zone2,
                        contentColor = PaceGuardColors.Zone2
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                TacticalOutlinedButton(
                    text = "FREE RUN ON PHONE",
                    onClick = { onRunOnPhone(null) },
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = PaceGuardColors.SignalLime,
                    contentColor = PaceGuardColors.SignalLime
                )
                if (pushMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = pushMessage!!,
                        style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.SignalLime)
                    )
                }
            }
        }

        if (scheduledWorkouts.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                SectionHeader(title = "TRAINING SCHEDULE (${scheduledWorkouts.size})")
            }

            items(scheduledWorkouts, key = { "sched_${it.id}" }) { plan ->
                val isToday = plan.scheduledDateIso == todayIso
                WorkoutPlanCard(
                    plan = plan,
                    distanceUnit = distanceUnit,
                    scheduleBadge = formatScheduleBadge(plan.scheduledDateIso, todayIso, tomorrowIso),
                    highlightToday = isToday,
                    onEdit = { onEditWorkout(plan.id) },
                    onDelete = { viewModel.deleteWorkout(plan.id) },
                    onRunOnPhone = { onRunOnPhone(plan.id) }
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(title = "WORKOUT LIBRARY (${libraryWorkouts.size})")
        }

        items(libraryWorkouts, key = { "lib_${it.id}" }) { plan ->
            WorkoutPlanCard(
                plan = plan,
                distanceUnit = distanceUnit,
                scheduleBadge = null,
                highlightToday = false,
                onEdit = { onEditWorkout(plan.id) },
                onDelete = { viewModel.deleteWorkout(plan.id) },
                onRunOnPhone = { onRunOnPhone(plan.id) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutPlanCard(
    plan: WorkoutPlan,
    distanceUnit: DistanceUnit,
    scheduleBadge: String?,
    highlightToday: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRunOnPhone: () -> Unit
) {
    val flattened = WorkoutFlattener.flatten(plan)
    val totalTimedSec = flattened.sumOf {
        when (val t = it.block.trigger) {
            is BlockTrigger.DurationTrigger -> t.durationSec.toLong()
            else -> 0L
        }
    }
    val totalDistMeters = flattened.sumOf {
        when (val t = it.block.trigger) {
            is BlockTrigger.DistanceTrigger -> t.distanceMeters
            else -> 0.0
        }
    }
    val hasOpen = flattened.any { it.block.trigger is BlockTrigger.OpenTrigger }

    InstrumentCard(
        modifier = Modifier.clickable(onClick = onEdit),
        borderColor = if (highlightToday) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
    ) {
        if (scheduleBadge != null || plan.externalSource == SOURCE_INTERVALS_ICU) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (scheduleBadge != null) {
                    StatusPill(
                        text = scheduleBadge,
                        color = if (highlightToday) PaceGuardColors.SignalLime else PaceGuardColors.Zone2
                    )
                }
                if (plan.externalSource == SOURCE_INTERVALS_ICU) {
                    StatusPill(text = "INTERVALS.ICU", color = PaceGuardColors.TextSecondary)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f, fill = true)) {
                Text(
                    text = plan.name.uppercase(),
                    style = PaceGuardType.MaterialTypography.titleMedium
                )
                if (plan.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = plan.description,
                        style = PaceGuardType.MaterialTypography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            StatusPill(text = "${flattened.size} STEPS")
        }

        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            val summary = buildString {
                if (totalTimedSec > 0L) append("${totalTimedSec / 60}M TIMED")
                if (totalDistMeters > 0.0) {
                    if (isNotEmpty()) append(" + ")
                    append("${RunningAnalyticsMath.formatDistance(totalDistMeters, distanceUnit, decimals = 1)} ${RunningAnalyticsMath.unitLabel(distanceUnit)}")
                }
                if (hasOpen) {
                    if (isNotEmpty()) append(" + ")
                    append("OPEN BLOCK")
                }
                if (isEmpty()) append("DISTANCE BLOCKS")
            }
            Text(
                text = summary,
                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary),
                modifier = Modifier.weight(1f, fill = true)
            )
            TacticalOutlinedButton(
                text = "RUN",
                onClick = onRunOnPhone,
                borderColor = PaceGuardColors.SignalLime,
                contentColor = PaceGuardColors.SignalLime
            )
            TacticalOutlinedButton(text = "EDIT", onClick = onEdit)
            TacticalOutlinedButton(
                text = "DEL",
                onClick = onDelete,
                contentColor = PaceGuardColors.Zone5
            )
        }
    }
}

private fun formatScheduleBadge(iso: String?, todayIso: String, tomorrowIso: String): String? {
    if (iso.isNullOrBlank()) return null
    if (iso == todayIso) return "TODAY • $iso"
    if (iso == tomorrowIso) return "TOMORROW • $iso"
    return runCatching {
        val date = LocalDate.parse(iso)
        date.format(DateTimeFormatter.ofPattern("EEE dd MMM", Locale.getDefault())).uppercase()
    }.getOrElse { iso }
}
