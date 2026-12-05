package dev.paceguard.app.ui.profile

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.data.prefs.ByokConfig
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.app.ui.theme.ZoneBadge
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.TorsionalFeel
import dev.paceguard.shared.model.ZoneBound

@Composable
fun ProfileScreen(viewModel: ProfileViewModel) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val zones by viewModel.zones.collectAsStateWithLifecycle()
    val rules by viewModel.alertRules.collectAsStateWithLifecycle()
    val byok by viewModel.byokConfig.collectAsStateWithLifecycle()
    val shoes by viewModel.footwear.collectAsStateWithLifecycle()

    var ageText by remember { mutableStateOf(profile.age.toString()) }
    var heightText by remember { mutableStateOf(profile.heightCm.toString()) }
    var weightText by remember { mutableStateOf("%.1f".format(profile.weightKg)) }
    var rhrText by remember { mutableStateOf(profile.restingHr.toString()) }
    var maxHrText by remember { mutableStateOf(profile.maxHr.toString()) }
    var lthrText by remember { mutableStateOf(profile.lthrBpm?.toString() ?: "") }
    var cadenceText by remember { mutableStateOf(profile.targetCadenceFloorSpm.toString()) }
    var strideText by remember { mutableStateOf("%.2f".format(profile.strideLengthCeilingMeters)) }
    var goalText by remember { mutableStateOf(profile.primaryGoal) }
    var footstrikeText by remember { mutableStateOf(profile.footstrikeNotes) }
    var injuryText by remember { mutableStateOf(profile.injuryNotes) }

    var breachSecText by remember { mutableStateOf(rules.breachDurationSec.toString()) }
    var cooldownSecText by remember { mutableStateOf(rules.cooldownSec.toString()) }

    LaunchedEffect(profile) {
        ageText = profile.age.toString()
        heightText = profile.heightCm.toString()
        weightText = "%.1f".format(profile.weightKg)
        rhrText = profile.restingHr.toString()
        maxHrText = profile.maxHr.toString()
        lthrText = profile.lthrBpm?.toString() ?: ""
        cadenceText = profile.targetCadenceFloorSpm.toString()
        strideText = "%.2f".format(profile.strideLengthCeilingMeters)
        goalText = profile.primaryGoal
        footstrikeText = profile.footstrikeNotes
        injuryText = profile.injuryNotes
    }

    LaunchedEffect(rules) {
        breachSecText = rules.breachDurationSec.toString()
        cooldownSecText = rules.cooldownSec.toString()
    }

    var showAddShoe by remember { mutableStateOf(false) }
    var showZoneEditor by remember { mutableStateOf(false) }
    var showByok by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "ATHLETE PHYSIOLOGY",
                trailing = {
                    StatusPill(
                        text = "WT: ${profile.weightSource.name} // RHR: ${profile.restingHrSource.name}"
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileNumberField(
                        value = ageText,
                        onValueChange = { ageText = it.filter(Char::isDigit) },
                        label = "AGE",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = heightText,
                        onValueChange = { heightText = it.filter(Char::isDigit) },
                        label = "HEIGHT (CM)",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        label = "WEIGHT (KG)",
                        modifier = Modifier.weight(1f),
                        decimal = true
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileNumberField(
                        value = rhrText,
                        onValueChange = { rhrText = it.filter(Char::isDigit) },
                        label = "RESTING HR",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = maxHrText,
                        onValueChange = { maxHrText = it.filter(Char::isDigit) },
                        label = "MAX HR",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = lthrText,
                        onValueChange = { lthrText = it.filter(Char::isDigit) },
                        label = "LTHR (OPT)",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileNumberField(
                        value = cadenceText,
                        onValueChange = { cadenceText = it.filter(Char::isDigit) },
                        label = "CADENCE FLOOR",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = strideText,
                        onValueChange = { strideText = it },
                        label = "STRIDE CAP (M)",
                        modifier = Modifier.weight(1f),
                        decimal = true
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                ProfileTextField(value = goalText, onValueChange = { goalText = it }, label = "PRIMARY GOAL")
                Spacer(modifier = Modifier.height(8.dp))
                ProfileTextField(value = footstrikeText, onValueChange = { footstrikeText = it }, label = "FOOTSTRIKE NOTES")
                Spacer(modifier = Modifier.height(8.dp))
                ProfileTextField(value = injuryText, onValueChange = { injuryText = it }, label = "INJURY / TENDON NOTES")
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProfileNumberField(
                        value = breachSecText,
                        onValueChange = { breachSecText = it.filter(Char::isDigit) },
                        label = "ALERT BREACH (S)",
                        modifier = Modifier.weight(1f)
                    )
                    ProfileNumberField(
                        value = cooldownSecText,
                        onValueChange = { cooldownSecText = it.filter(Char::isDigit) },
                        label = "COOLDOWN (S)",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                TacticalPrimaryButton(
                    text = "SAVE ATHLETE PROFILE",
                    onClick = {
                        val newWeight = weightText.toDoubleOrNull() ?: profile.weightKg
                        val newRhr = rhrText.toIntOrNull() ?: profile.restingHr
                        val updated = profile.copy(
                            age = ageText.toIntOrNull() ?: profile.age,
                            heightCm = heightText.toIntOrNull() ?: profile.heightCm,
                            weightKg = newWeight,
                            weightSource = if (newWeight != profile.weightKg) DataSourceTag.MANUAL else profile.weightSource,
                            restingHr = newRhr,
                            restingHrSource = if (newRhr != profile.restingHr) DataSourceTag.MANUAL else profile.restingHrSource,
                            maxHr = maxHrText.toIntOrNull() ?: profile.maxHr,
                            lthrBpm = lthrText.toIntOrNull(),
                            targetCadenceFloorSpm = cadenceText.toIntOrNull() ?: profile.targetCadenceFloorSpm,
                            strideLengthCeilingMeters = strideText.toDoubleOrNull() ?: profile.strideLengthCeilingMeters,
                            primaryGoal = goalText,
                            footstrikeNotes = footstrikeText,
                            injuryNotes = injuryText
                        )
                        viewModel.saveProfile(updated)
                        viewModel.saveAlertRules(
                            rules.copy(
                                breachDurationSec = (breachSecText.toIntOrNull() ?: 12).coerceIn(3, 60),
                                cooldownSec = (cooldownSecText.toIntOrNull() ?: 45).coerceIn(10, 300)
                            )
                        )
                        Toast.makeText(context, "PROFILE SAVED", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Calibrated HR Zones
        item {
            SectionHeader(
                title = "HR ZONES (${if (zones.isManualOverride) "MANUAL" else "KARVONEN HRR"})",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showZoneEditor) "DONE" else "EDIT ZONES",
                        onClick = { showZoneEditor = !showZoneEditor }
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                zones.asList().forEach { bound ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ZoneBadge(
                            text = "Z${bound.zone} ${bound.label}",
                            color = PaceGuardColors.zoneColor(bound.zone)
                        )
                        Text(
                            text = "${bound.minBpm}–${bound.maxBpm} BPM",
                            style = PaceGuardType.NumericMedium
                        )
                    }
                }

                if (showZoneEditor) {
                    Spacer(modifier = Modifier.height(10.dp))
                    var z1Max by remember(zones) { mutableStateOf(zones.z1.maxBpm.toString()) }
                    var z2Max by remember(zones) { mutableStateOf(zones.z2.maxBpm.toString()) }
                    var z3Max by remember(zones) { mutableStateOf(zones.z3.maxBpm.toString()) }
                    var z4Max by remember(zones) { mutableStateOf(zones.z4.maxBpm.toString()) }
                    var z5Max by remember(zones) { mutableStateOf(zones.z5.maxBpm.toString()) }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProfileNumberField(z1Max, { z1Max = it.filter(Char::isDigit) }, "Z1 MAX", Modifier.weight(1f))
                        ProfileNumberField(z2Max, { z2Max = it.filter(Char::isDigit) }, "Z2 MAX", Modifier.weight(1f))
                        ProfileNumberField(z3Max, { z3Max = it.filter(Char::isDigit) }, "Z3 MAX", Modifier.weight(1f))
                        ProfileNumberField(z4Max, { z4Max = it.filter(Char::isDigit) }, "Z4 MAX", Modifier.weight(1f))
                        ProfileNumberField(z5Max, { z5Max = it.filter(Char::isDigit) }, "Z5 MAX", Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TacticalOutlinedButton(
                            text = "RESET KARVONEN",
                            onClick = { viewModel.resetZonesToKarvonen() },
                            modifier = Modifier.weight(1f)
                        )
                        TacticalPrimaryButton(
                            text = "APPLY MANUAL",
                            onClick = {
                                val c1 = z1Max.toIntOrNull() ?: zones.z1.maxBpm
                                val c2 = (z2Max.toIntOrNull() ?: zones.z2.maxBpm).coerceAtLeast(c1 + 1)
                                val c3 = (z3Max.toIntOrNull() ?: zones.z3.maxBpm).coerceAtLeast(c2 + 1)
                                val c4 = (z4Max.toIntOrNull() ?: zones.z4.maxBpm).coerceAtLeast(c3 + 1)
                                val c5 = (z5Max.toIntOrNull() ?: zones.z5.maxBpm).coerceAtLeast(c4 + 1)
                                viewModel.saveZones(
                                    zones.copy(
                                        z1 = ZoneBound(1, "RECOVERY", zones.z1.minBpm, c1),
                                        z2 = ZoneBound(2, "AEROBIC BASE", c1 + 1, c2),
                                        z3 = ZoneBound(3, "TEMPO", c2 + 1, c3),
                                        z4 = ZoneBound(4, "THRESHOLD", c3 + 1, c4),
                                        z5 = ZoneBound(5, "ANAEROBIC", c4 + 1, c5),
                                        isManualOverride = true
                                    )
                                )
                                showZoneEditor = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Shoe Rotation Manager
        item {
            SectionHeader(
                title = "SHOE ROTATION (${shoes.size})",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showAddShoe) "CLOSE" else "+ ADD SHOE",
                        onClick = { showAddShoe = !showAddShoe },
                        borderColor = PaceGuardColors.SignalLime,
                        contentColor = PaceGuardColors.SignalLime
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (showAddShoe) {
                var model by remember { mutableStateOf("") }
                var stack by remember { mutableStateOf("36") }
                var drop by remember { mutableStateOf("8") }
                var initKm by remember { mutableStateOf("0") }
                var feel by remember { mutableStateOf(TorsionalFeel.MODERATE) }

                InstrumentCard(elevated = true) {
                    ProfileTextField(value = model, onValueChange = { model = it }, label = "MODEL NAME")
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileNumberField(stack, { stack = it.filter(Char::isDigit) }, "STACK (MM)", Modifier.weight(1f))
                        ProfileNumberField(drop, { drop = it.filter(Char::isDigit) }, "DROP (MM)", Modifier.weight(1f))
                        ProfileNumberField(initKm, { initKm = it }, "PRIOR KM", Modifier.weight(1f), decimal = true)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("TORSIONAL FEEL", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TorsionalFeel.entries.forEach { f ->
                            Surface(
                                modifier = Modifier.clickable { feel = f },
                                shape = RoundedCornerShape(4.dp),
                                color = if (feel == f) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.SurfaceCard,
                                border = BorderStroke(1.dp, if (feel == f) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder)
                            ) {
                                Text(
                                    text = f.name,
                                    style = PaceGuardType.MetricHeader.copy(
                                        color = if (feel == f) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    TacticalPrimaryButton(
                        text = "ADD FOOTWEAR",
                        onClick = {
                            if (model.isNotBlank()) {
                                viewModel.addOrUpdateShoe(
                                    modelName = model,
                                    stackHeightMm = stack.toIntOrNull() ?: 34,
                                    heelDropMm = drop.toIntOrNull() ?: 8,
                                    torsionalFeel = feel,
                                    initialKm = initKm.toDoubleOrNull() ?: 0.0
                                )
                                showAddShoe = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shoes.forEach { shoe ->
                    InstrumentCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shoe.modelName.uppercase(),
                                    style = PaceGuardType.MaterialTypography.titleMedium
                                )
                                Text(
                                    text = "${shoe.stackHeightMm}MM STACK / ${shoe.heelDropMm}MM DROP / ${shoe.torsionalFeel}",
                                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                                )
                            }
                            Text(
                                text = "${"%.1f".format(shoe.initialKm + shoe.loggedKm)} KM",
                                style = PaceGuardType.NumericMedium.copy(
                                    color = if (shoe.isRetired) PaceGuardColors.TextMuted else PaceGuardColors.SignalLime
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TacticalOutlinedButton(
                                text = if (shoe.isRetired) "UNRETIRE" else "RETIRE",
                                onClick = { viewModel.toggleRetireShoe(shoe) }
                            )
                            TacticalOutlinedButton(
                                text = "DELETE",
                                onClick = { viewModel.deleteShoe(shoe.id) },
                                contentColor = PaceGuardColors.Zone5
                            )
                        }
                    }
                }
            }
        }

        // Optional BYOK AI API slot
        item {
            SectionHeader(
                title = "OPTIONAL BYOK API SLOT",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showByok) "HIDE" else "CONFIGURE",
                        onClick = { showByok = !showByok }
                    )
                }
            )
            if (showByok) {
                Spacer(modifier = Modifier.height(8.dp))
                var enabled by remember(byok) { mutableStateOf(byok.enabled) }
                var endpoint by remember(byok) { mutableStateOf(byok.endpoint) }
                var apiKey by remember(byok) { mutableStateOf(byok.apiKey) }
                InstrumentCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ENABLE DIRECT API", style = PaceGuardType.MetricHeader)
                        Switch(checked = enabled, onCheckedChange = { enabled = it })
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(endpoint, { endpoint = it }, "ENDPOINT URL")
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(apiKey, { apiKey = it }, "API KEY (STORED LOCALLY)")
                    Spacer(modifier = Modifier.height(10.dp))
                    TacticalOutlinedButton(
                        text = "SAVE BYOK CONFIG",
                        onClick = {
                            viewModel.saveByokConfig(ByokConfig(enabled, endpoint, apiKey))
                            Toast.makeText(context, "BYOK SAVED", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ProfileNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = PaceGuardType.MetricHeader) },
        textStyle = PaceGuardType.NumericMedium,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
        ),
        modifier = modifier,
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PaceGuardColors.SignalLime,
            unfocusedBorderColor = PaceGuardColors.HairlineBorder,
            focusedTextColor = PaceGuardColors.TextPrimary,
            unfocusedTextColor = PaceGuardColors.TextPrimary
        )
    )
}

@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = PaceGuardType.MetricHeader) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PaceGuardColors.SignalLime,
            unfocusedBorderColor = PaceGuardColors.HairlineBorder,
            focusedTextColor = PaceGuardColors.TextPrimary,
            unfocusedTextColor = PaceGuardColors.TextPrimary
        )
    )
}
