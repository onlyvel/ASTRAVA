package dev.astrava.app

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** For sections that have no functionality yet. */
@Composable
internal fun PlannedScreen(title: String, description: String, icon: ImageVector) {
    StateView(
        title = title,
        message = description,
        icon = icon,
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        action = { StatusChip("Not available yet", Tone.NEUTRAL) }
    )
}

@Composable
internal fun AboutScreen(coreStatus: String) {
    Column(
        Modifier.fillMaxSize().astravaPanel().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AstravaEmblem(64.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text("ASTRAVA Launcher", color = Astrava.White, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "An Android-first Minecraft Bedrock launcher.",
                    color = Astrava.Muted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        SectionCard("Build information", Modifier.fillMaxWidth()) {
            DataRow("App version", BuildConfig.VERSION_NAME)
            DataRow("System Core", coreStatus)
            DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        }
    }
}
