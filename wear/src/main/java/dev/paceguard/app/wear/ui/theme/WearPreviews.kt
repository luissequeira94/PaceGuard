package dev.paceguard.app.wear.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Text

@Preview(widthDp = 227, heightDp = 227, showBackground = true, backgroundColor = 0xFF000000)
@Composable
fun WearCockpitPreview() {
    PaceGuardWearTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(WearGuardColors.BlackCanvas)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "146 BPM  Z2",
                    style = WearGuardType.CockpitSmall.copy(color = WearGuardColors.Zone2)
                )
                Text(
                    text = "06:42",
                    style = WearGuardType.CockpitPrimary
                )
                Text(
                    text = "154 SPM",
                    style = WearGuardType.MetricHeader
                )
            }
        }
    }
}
