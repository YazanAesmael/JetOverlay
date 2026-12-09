package com.yazan.jetoverlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yazan.jetoverlay.api.OverlaySdk

/** Switches for the optional features. Each one initialises the SDK again; overlays on screen stay. */
@Composable
fun DemoFeatureSwitches() {
    val context = LocalContext.current
    val features = DemoOverlays.features

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Features", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FeatureSwitch("Dock to edges (48 dp peek)", features.docking) {
                DemoOverlays.initialize(features = features.copy(docking = it))
            }
            FeatureSwitch("Magnet and near colour", features.magnet) {
                DemoOverlays.initialize(features = features.copy(magnet = it))
            }
            FeatureSwitch("Haptics", features.haptics) {
                DemoOverlays.initialize(features = features.copy(haptics = it))
            }
            FeatureSwitch("Remember positions", features.rememberPositions) { enabled ->
                if (!enabled) OverlaySdk.clearSavedPositions(context)
                DemoOverlays.initialize(features = features.copy(rememberPositions = enabled))
            }
            FeatureSwitch("At most 3 overlays (replace oldest)", features.limitThree) {
                DemoOverlays.initialize(features = features.copy(limitThree = it))
            }
        }
    }
}

@Composable
private fun FeatureSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
