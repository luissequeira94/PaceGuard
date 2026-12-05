package dev.paceguard.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(showBackground = true, backgroundColor = 0xFF0B0D10)
@Preview(name = "Small Font 0.85x", showBackground = true, backgroundColor = 0xFF0B0D10, fontScale = 0.85f)
@Preview(name = "Large Font 1.75x", showBackground = true, backgroundColor = 0xFF0B0D10, fontScale = 1.75f)
@Composable
fun MobileInstrumentPreview() {
    PaceGuardTheme {
        Column(
            modifier = Modifier
                .background(PaceGuardColors.Canvas)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader(
                title = "LIVE TELEMETRY SPEC",
                trailing = { ZoneBadge(text = "Z2 CAP 153 BPM", color = PaceGuardColors.Zone2) }
            )
            InstrumentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricCell(label = "AVG PACE", value = "06:42", unit = "/KM")
                    MetricCell(label = "AVG HR", value = "146", unit = "BPM", valueColor = PaceGuardColors.Zone2)
                    MetricCell(label = "CADENCE", value = "156", unit = "SPM")
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(text = "VIA OHEALTH", color = PaceGuardColors.TextSecondary)
                    StatusPill(text = "SYNC READY", color = PaceGuardColors.SignalLime)
                }
            }
            TacticalPrimaryButton(
                text = "PUSH TO WATCH",
                onClick = {},
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "EFFICIENCY FACTOR 1.02 | DRIFT +1.4%",
                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
            )
        }
    }
}
