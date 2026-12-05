package dev.paceguard.app.ui.workouts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.app.ui.theme.isLargeFontScale
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.BlockType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.IntervalBlock
import dev.paceguard.shared.model.PaceWindow
import dev.paceguard.shared.model.RepeatGroup
import dev.paceguard.shared.model.WorkoutElement
import dev.paceguard.shared.model.WorkoutPlan
import java.util.UUID

@Composable
fun WorkoutEditorScreen(
    workoutId: String,
    viewModel: WorkoutsViewModel,
    onDone: () -> Unit
) {
    val distanceUnit by viewModel.distanceUnit.collectAsState()
    var loadedPlan by remember { mutableStateOf<WorkoutPlan?>(null) }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val elements = remember { mutableStateListOf<WorkoutElement>() }

    LaunchedEffect(workoutId) {
        val plan = viewModel.loadWorkout(workoutId)
        loadedPlan = plan
        name = plan.name
        description = plan.description
        elements.clear()
        elements.addAll(plan.elements)
    }

    if (loadedPlan == null) return

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AdaptiveButtonPair(
                first = { btnMod ->
                    TacticalOutlinedButton(text = "CANCEL", onClick = onDone, modifier = btnMod)
                },
                second = { btnMod ->
                    TacticalPrimaryButton(
                        text = "SAVE WORKOUT",
                        onClick = {
                            val updated = loadedPlan!!.copy(
                                name = name.ifBlank { "Untitled Workout" },
                                description = description,
                                elements = elements.toList()
                            )
                            viewModel.saveWorkout(updated)
                            onDone()
                        },
                        modifier = btnMod
                    )
                }
            )
        }

        item {
            InstrumentCard {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("WORKOUT NAME", style = PaceGuardType.MetricHeader) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = editorFieldColors(),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("DESCRIPTION", style = PaceGuardType.MetricHeader) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = editorFieldColors()
                )
            }
        }

        item {
            SectionHeader(title = "STRUCTURE (${elements.size} ELEMENTS)")
            Spacer(modifier = Modifier.height(6.dp))
            AdaptiveButtonPair(
                first = { btnMod ->
                    TacticalOutlinedButton(
                        text = "+ BLOCK",
                        onClick = {
                            elements.add(
                                IntervalBlock(
                                    id = UUID.randomUUID().toString(),
                                    type = BlockType.RUN,
                                    label = "RUN",
                                    trigger = BlockTrigger.DurationTrigger(300),
                                    targetZone = 2
                                )
                            )
                        },
                        modifier = btnMod,
                        borderColor = PaceGuardColors.SignalLime,
                        contentColor = PaceGuardColors.SignalLime
                    )
                },
                second = { btnMod ->
                    TacticalOutlinedButton(
                        text = "+ REPEAT GROUP",
                        onClick = {
                            elements.add(
                                RepeatGroup(
                                    id = UUID.randomUUID().toString(),
                                    repetitions = 4,
                                    blocks = listOf(
                                        IntervalBlock(
                                            id = UUID.randomUUID().toString(),
                                            type = BlockType.RUN,
                                            label = "RUN",
                                            trigger = BlockTrigger.DurationTrigger(180),
                                            targetZone = 2
                                        ),
                                        IntervalBlock(
                                            id = UUID.randomUUID().toString(),
                                            type = BlockType.WALK,
                                            label = "WALK",
                                            trigger = BlockTrigger.DurationTrigger(60),
                                            targetZone = 1
                                        )
                                    )
                                )
                            )
                        },
                        modifier = btnMod
                    )
                }
            )
        }

        itemsIndexed(elements, key = { _, el -> el.id }) { index, element ->
            when (element) {
                is IntervalBlock -> {
                    BlockEditorCard(
                        block = element,
                        distanceUnit = distanceUnit,
                        canMoveUp = index > 0,
                        canMoveDown = index < elements.lastIndex,
                        onMoveUp = {
                            val item = elements.removeAt(index)
                            elements.add(index - 1, item)
                        },
                        onMoveDown = {
                            val item = elements.removeAt(index)
                            elements.add(index + 1, item)
                        },
                        onUpdate = { updated -> elements[index] = updated },
                        onDelete = { elements.removeAt(index) }
                    )
                }
                is RepeatGroup -> {
                    RepeatGroupEditorCard(
                        group = element,
                        distanceUnit = distanceUnit,
                        canMoveUp = index > 0,
                        canMoveDown = index < elements.lastIndex,
                        onMoveUp = {
                            val item = elements.removeAt(index)
                            elements.add(index - 1, item)
                        },
                        onMoveDown = {
                            val item = elements.removeAt(index)
                            elements.add(index + 1, item)
                        },
                        onUpdate = { updated -> elements[index] = updated },
                        onDelete = { elements.removeAt(index) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockEditorCard(
    block: IntervalBlock,
    distanceUnit: DistanceUnit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUpdate: (IntervalBlock) -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    InstrumentCard {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f, fill = true)) {
                Text(
                    text = "${block.type.name} // ${block.label.uppercase()}",
                    style = PaceGuardType.SectionHeader.copy(color = PaceGuardColors.SignalLime)
                )
                Text(
                    text = describeTriggerAndTargets(block, distanceUnit),
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                )
            }
            if (canMoveUp) TacticalIconButton(Icons.Outlined.KeyboardArrowUp, "Move step up", onMoveUp)
            if (canMoveDown) TacticalIconButton(Icons.Outlined.KeyboardArrowDown, "Move step down", onMoveDown)
            TacticalOutlinedButton(text = if (expanded) "HIDE" else "EDIT", onClick = { expanded = !expanded })
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            Text("BLOCK TYPE", style = PaceGuardType.MetricHeader)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BlockType.entries.forEach { t ->
                    MiniChip(
                        text = t.name,
                        selected = block.type == t,
                        onClick = { onUpdate(block.copy(type = t, label = t.name)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = block.label,
                onValueChange = { onUpdate(block.copy(label = it)) },
                label = { Text("LABEL", style = PaceGuardType.MetricHeader) },
                modifier = Modifier.fillMaxWidth(),
                colors = editorFieldColors(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(8.dp))
            Text("TRIGGER", style = PaceGuardType.MetricHeader)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniChip(
                    text = "TIME",
                    selected = block.trigger is BlockTrigger.DurationTrigger,
                    onClick = { onUpdate(block.copy(trigger = BlockTrigger.DurationTrigger(300))) }
                )
                MiniChip(
                    text = "DISTANCE",
                    selected = block.trigger is BlockTrigger.DistanceTrigger,
                    onClick = { onUpdate(block.copy(trigger = BlockTrigger.DistanceTrigger(1000.0))) }
                )
                MiniChip(
                    text = "OPEN",
                    selected = block.trigger is BlockTrigger.OpenTrigger,
                    onClick = { onUpdate(block.copy(trigger = BlockTrigger.OpenTrigger)) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            when (val trig = block.trigger) {
                is BlockTrigger.DurationTrigger -> {
                    var durText by remember(block.id) {
                        mutableStateOf(RunningAnalyticsMath.formatDuration(trig.durationSec.toLong()))
                    }
                    OutlinedTextField(
                        value = durText,
                        onValueChange = { raw ->
                            durText = raw.filter { it.isDigit() || it == ':' }
                            RunningAnalyticsMath.parseMmSsToSeconds(durText)?.let { s ->
                                onUpdate(block.copy(trigger = BlockTrigger.DurationTrigger(s)))
                            }
                        },
                        label = { Text("DURATION (MM:SS — E.G. 03:00)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
                is BlockTrigger.DistanceTrigger -> {
                    var distText by remember(block.id, trig.distanceMeters) { mutableStateOf(trig.distanceMeters.toInt().toString()) }
                    OutlinedTextField(
                        value = distText,
                        onValueChange = { raw ->
                            distText = raw.filter { it.isDigit() }
                            distText.toDoubleOrNull()?.takeIf { it > 0.0 }?.let { m ->
                                onUpdate(block.copy(trigger = BlockTrigger.DistanceTrigger(m)))
                            }
                        },
                        label = { Text("DISTANCE (METERS — E.G. 1000)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
                is BlockTrigger.OpenTrigger -> Unit
            }

            Spacer(modifier = Modifier.height(8.dp))
            var hrCapText by remember(block.id) { mutableStateOf(block.hrCeilingBpm?.toString() ?: "") }
            var cadText by remember(block.id) { mutableStateOf(block.cadenceFloorSpm?.toString() ?: "") }
            val stackFields = isLargeFontScale()
            if (stackFields) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hrCapText,
                        onValueChange = { raw ->
                            hrCapText = raw.filter { it.isDigit() }
                            onUpdate(block.copy(hrCeilingBpm = hrCapText.toIntOrNull()))
                        },
                        label = { Text("HR CAP (BPM)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = cadText,
                        onValueChange = { raw ->
                            cadText = raw.filter { it.isDigit() }
                            onUpdate(block.copy(cadenceFloorSpm = cadText.toIntOrNull()))
                        },
                        label = { Text("CADENCE FLOOR", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hrCapText,
                        onValueChange = { raw ->
                            hrCapText = raw.filter { it.isDigit() }
                            onUpdate(block.copy(hrCeilingBpm = hrCapText.toIntOrNull()))
                        },
                        label = { Text("HR CAP (BPM)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = cadText,
                        onValueChange = { raw ->
                            cadText = raw.filter { it.isDigit() }
                            onUpdate(block.copy(cadenceFloorSpm = cadText.toIntOrNull()))
                        },
                        label = { Text("CADENCE FLOOR", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text("TARGET HR ZONE", style = PaceGuardType.MetricHeader)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniChip(text = "NONE", selected = block.targetZone == null, onClick = { onUpdate(block.copy(targetZone = null)) })
                (1..5).forEach { z ->
                    MiniChip(text = "Z$z", selected = block.targetZone == z, onClick = { onUpdate(block.copy(targetZone = z)) })
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            val paceUnitLbl = RunningAnalyticsMath.paceUnitLabel(distanceUnit)
            var fastPace by remember(block.id, distanceUnit) {
                mutableStateOf(
                    block.paceWindow?.let { RunningAnalyticsMath.formatPace(it.minSecPerKm, distanceUnit) } ?: ""
                )
            }
            var slowPace by remember(block.id, distanceUnit) {
                mutableStateOf(
                    block.paceWindow?.let { RunningAnalyticsMath.formatPace(it.maxSecPerKm, distanceUnit) } ?: ""
                )
            }
            fun updatePaceWindowFromInputs() {
                val fUnit = RunningAnalyticsMath.parseMmSsToSeconds(fastPace)
                val sUnit = RunningAnalyticsMath.parseMmSsToSeconds(slowPace)
                if (fUnit != null && sUnit != null) {
                    val fKm = RunningAnalyticsMath.unitSecToSecPerKm(fUnit, distanceUnit)
                    val sKm = RunningAnalyticsMath.unitSecToSecPerKm(sUnit, distanceUnit)
                    if (fKm > 0 && sKm > 0 && fKm <= sKm) {
                        onUpdate(block.copy(paceWindow = PaceWindow(fKm, sKm)))
                    }
                } else if (fastPace.isBlank() && slowPace.isBlank()) {
                    onUpdate(block.copy(paceWindow = null))
                }
            }
            if (stackFields) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fastPace,
                        onValueChange = { raw ->
                            fastPace = raw.filter { it.isDigit() || it == ':' }
                            updatePaceWindowFromInputs()
                        },
                        label = { Text("PACE MIN (MM:SS $paceUnitLbl)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = slowPace,
                        onValueChange = { raw ->
                            slowPace = raw.filter { it.isDigit() || it == ':' }
                            updatePaceWindowFromInputs()
                        },
                        label = { Text("PACE MAX (MM:SS $paceUnitLbl)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fastPace,
                        onValueChange = { raw ->
                            fastPace = raw.filter { it.isDigit() || it == ':' }
                            updatePaceWindowFromInputs()
                        },
                        label = { Text("PACE MIN (MM:SS $paceUnitLbl)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.weight(1f),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = slowPace,
                        onValueChange = { raw ->
                            slowPace = raw.filter { it.isDigit() || it == ':' }
                            updatePaceWindowFromInputs()
                        },
                        label = { Text("PACE MAX (MM:SS $paceUnitLbl)", style = PaceGuardType.MetricHeader) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.weight(1f),
                        colors = editorFieldColors(),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = block.breathingCue ?: "",
                onValueChange = { onUpdate(block.copy(breathingCue = it.ifBlank { null })) },
                label = { Text("BREATHING CUE (E.G. 3:2 RHYTHM)", style = PaceGuardType.MetricHeader) },
                modifier = Modifier.fillMaxWidth(),
                colors = editorFieldColors(),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(10.dp))
            TacticalOutlinedButton(
                text = "REMOVE BLOCK",
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth(),
                contentColor = PaceGuardColors.Zone5
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepeatGroupEditorCard(
    group: RepeatGroup,
    distanceUnit: DistanceUnit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onUpdate: (RepeatGroup) -> Unit,
    onDelete: () -> Unit
) {
    InstrumentCard(elevated = true, borderColor = PaceGuardColors.Zone2.copy(alpha = 0.5f)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(text = "REPEAT ${group.repetitions}X", color = PaceGuardColors.Zone2)
            TacticalOutlinedButton(
                text = "-",
                onClick = {
                    if (group.repetitions > 1) onUpdate(group.copy(repetitions = group.repetitions - 1))
                }
            )
            TacticalOutlinedButton(
                text = "+",
                onClick = { onUpdate(group.copy(repetitions = group.repetitions + 1)) }
            )
            Spacer(modifier = Modifier.weight(1f))
            if (canMoveUp) TacticalIconButton(Icons.Outlined.KeyboardArrowUp, "Move group up", onMoveUp)
            if (canMoveDown) TacticalIconButton(Icons.Outlined.KeyboardArrowDown, "Move group down", onMoveDown)
            TacticalOutlinedButton(text = "DEL", onClick = onDelete, contentColor = PaceGuardColors.Zone5)
        }

        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            group.blocks.forEachIndexed { bIdx, inner ->
                BlockEditorCard(
                    block = inner,
                    distanceUnit = distanceUnit,
                    canMoveUp = bIdx > 0,
                    canMoveDown = bIdx < group.blocks.lastIndex,
                    onMoveUp = {
                        val mutable = group.blocks.toMutableList()
                        val item = mutable.removeAt(bIdx)
                        mutable.add(bIdx - 1, item)
                        onUpdate(group.copy(blocks = mutable))
                    },
                    onMoveDown = {
                        val mutable = group.blocks.toMutableList()
                        val item = mutable.removeAt(bIdx)
                        mutable.add(bIdx + 1, item)
                        onUpdate(group.copy(blocks = mutable))
                    },
                    onUpdate = { updated ->
                        val mutable = group.blocks.toMutableList()
                        mutable[bIdx] = updated
                        onUpdate(group.copy(blocks = mutable))
                    },
                    onDelete = {
                        val mutable = group.blocks.toMutableList()
                        mutable.removeAt(bIdx)
                        onUpdate(group.copy(blocks = mutable))
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        TacticalOutlinedButton(
            text = "+ ADD INNER BLOCK",
            onClick = {
                val added = IntervalBlock(
                    id = UUID.randomUUID().toString(),
                    type = BlockType.RECOVERY,
                    label = "RECOVERY",
                    trigger = BlockTrigger.DurationTrigger(60),
                    targetZone = 1
                )
                onUpdate(group.copy(blocks = group.blocks + added))
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun TacticalIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp),
        contentPadding = PaddingValues(8.dp),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, PaceGuardColors.HairlineBorder),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = PaceGuardColors.TextPrimary)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = PaceGuardColors.TextPrimary
        )
    }
}

@Composable
private fun MiniChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(4.dp),
        color = if (selected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.ElevatedSurface,
        border = BorderStroke(1.dp, if (selected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder)
    ) {
        Text(
            text = text,
            style = PaceGuardType.MetricHeader.copy(
                color = if (selected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun editorFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = PaceGuardColors.SignalLime,
    unfocusedBorderColor = PaceGuardColors.HairlineBorder,
    focusedTextColor = PaceGuardColors.TextPrimary,
    unfocusedTextColor = PaceGuardColors.TextPrimary
)

private fun describeTriggerAndTargets(block: IntervalBlock, unit: DistanceUnit): String {
    val trig = when (val t = block.trigger) {
        is BlockTrigger.DurationTrigger -> RunningAnalyticsMath.formatDuration(t.durationSec.toLong())
        is BlockTrigger.DistanceTrigger -> "${t.distanceMeters.toInt()} M"
        is BlockTrigger.OpenTrigger -> "OPEN LAP"
    }
    val parts = mutableListOf(trig)
    block.targetZone?.let { parts += "Z$it" }
    block.hrCeilingBpm?.let { parts += "CAP $it BPM" }
    block.paceWindow?.let {
        parts += "${RunningAnalyticsMath.formatPace(it.minSecPerKm, unit)}-${RunningAnalyticsMath.formatPace(it.maxSecPerKm, unit)} ${RunningAnalyticsMath.paceUnitLabel(unit)}"
    }
    block.cadenceFloorSpm?.let { parts += "$it+ SPM" }
    return parts.joinToString("  |  ")
}
