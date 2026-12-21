package com.echoflow.ui.screens.chat

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.echoflow.ui.components.DotLiveRow
import com.echoflow.ui.components.DotMark
import com.echoflow.ui.components.DotState

/** Reading or saving a memory: dots drawn inward while it happens, one quiet line after. */
@Composable
internal fun MemoryActivityLine(label: String, active: Boolean) {
    val announced = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    if (active) {
        DotLiveRow(DotState.Recall, label, detail = null, modifier = announced)
    } else {
        Row(announced.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            DotMark(DotState.Recall)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
