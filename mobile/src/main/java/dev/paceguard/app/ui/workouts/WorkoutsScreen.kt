package dev.paceguard.app.ui.workouts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.WorkoutPlan

@Composable
fun WorkoutsScreen(
    viewModel: WorkoutsViewModel,
    onEditWorkout: (String) -> Unit
) {
    val workouts by viewModel.workouts.collectAsStateWithLifecycle()
    val watchStatus by viewModel.watchStatus.collectAsStateWithLifecycle()
    val pushMessage by viewModel.pushMessage.collectAsStateWithLifecycle()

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TacticalPrimaryButton(
                        text = "PUSH TO WATCH",
                        onClick = { viewModel.pushToWatch() },
                        modifier = Modifier.weight(1f)
                    )
                    TacticalOutlinedButton(
                        text = "NEW WORKOUT",
                        onClick = { onEditWorkout("new") },
                        borderColor = PaceGuardColors.SignalLime,
                        contentColor = PaceGuardColors.SignalLime
                    )
                }
                if (pushMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = pushMessage!!,
                        style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.SignalLime)
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(title = "WORKOUT LIBRARY (${workouts.size})")
        }

        items(workouts, key = { it.id }) { plan ->
            WorkoutPlanCard(
                plan = plan,
                onEdit = { onEditWorkout(plan.id) },
                onDelete = { viewModel.deleteWorkout(plan.id) }
            )
        }
    }
}

@Composable
private fun WorkoutPlanCard(
    plan: WorkoutPlan,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val flattened = WorkoutFlattener.flatten(plan)
    val totalTimedSec = flattened.sumOf {
        when (val t = it.block.trigger) {
            is BlockTrigger.DurationTrigger -> t.durationSec.toLong()
            else -> 0L
        }
    }
    val hasOpen = flattened.any { it.block.trigger is BlockTrigger.OpenTrigger }

    InstrumentCard(
        modifier = Modifier.clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = plan.name.uppercase(),
                    style = PaceGuardType.MaterialTypography.titleMedium
                )
                if (plan.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = plan.description,
                        style = PaceGuardType.MaterialTypography.bodySmall
                    )
                }
            }
            StatusPill(text = "${flattened.size} STEPS")
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val summary = buildString {
                if (totalTimedSec > 0L) append("${totalTimedSec / 60}M TIMED")
                if (hasOpen) {
                    if (isNotEmpty()) append(" + ")
                    append("OPEN BLOCK")
                }
                if (isEmpty()) append("DISTANCE BLOCKS")
            }
            Text(
                text = summary,
                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalOutlinedButton(text = "EDIT", onClick = onEdit)
                TacticalOutlinedButton(
                    text = "DEL",
                    onClick = onDelete,
                    contentColor = PaceGuardColors.Zone5
                )
            }
        }
    }
}
