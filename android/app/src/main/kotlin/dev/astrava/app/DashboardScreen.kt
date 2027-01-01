package dev.astrava.app

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.astrava.platform.MinecraftIntegration

/** A pack or world in ASTRA's library, as listed on Home. */
internal data class RecentItem(
    val id: String,
    val name: String,
    val kind: String,
    val icon: ImageVector,
    val isWorld: Boolean
)

internal data class DashboardState(
    val coreStatus: String,
    val coreTone: Tone,
    val minecraft: MinecraftIntegration.Status,
    val launchNotice: Notice,
    val libraryNotice: Notice?,
    val projectCount: Int?,
    val activeProjectName: String?,
    val resourceCount: Int?,
    val worldCount: Int?,
    val recent: List<RecentItem>
)

/**
 * The command centre: the stage with the launch control, and beside it a console
 * of everything that bears on playing. Narrow screens and large text put the
 * console under the stage and scroll the two together.
 */
@Composable
internal fun HomeDashboard(
    state: DashboardState,
    onLaunch: () -> Unit,
    onNavigate: (AstravaSection) -> Unit,
    onOpenItem: (RecentItem) -> Unit,
    onImport: () -> Unit,
    onDismissNotice: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val sideBySide = maxWidth / scale >= 620.dp
        val consoleWidth = if (maxWidth >= 840.dp) 320.dp else 264.dp
        val width = maxWidth
        val height = maxHeight
        if (sideBySide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                Column(Modifier.weight(1f).fillMaxHeight().pageScroll()) {
                    Stage(state, onLaunch, height, width - consoleWidth - Astrava.Gap)
                }
                Console(
                    state, onNavigate, onOpenItem, onImport, onDismissNotice,
                    Modifier.width(consoleWidth).fillMaxHeight(), fill = true,
                    recentCount = if (height >= 460.dp) 3 else 2,
                    // The device row is the first to go; its page is also under Settings.
                    showDevice = height >= 420.dp
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().pageScroll(),
                verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                Stage(state, onLaunch, (height * 0.9f).coerceAtLeast(260.dp), width)
                Console(
                    state, onNavigate, onOpenItem, onImport, onDismissNotice,
                    Modifier.fillMaxWidth(), fill = false, recentCount = 3, showDevice = true
                )
            }
        }
    }
}

@Composable
private fun Stage(state: DashboardState, onLaunch: () -> Unit, height: Dp, width: Dp) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val roomy = height >= 340.dp && width / scale >= 560.dp

    Box(
        Modifier.fillMaxWidth().heightIn(min = height)
            .clip(Astrava.PanelShape)
            .border(1.dp, Astrava.Line, Astrava.PanelShape)
    ) {
        HeroScene(
            textWidth = (if (roomy) 352.dp else 326.dp) * scale,
            titleWidth = (if (roomy) 250.dp else 180.dp) * scale,
            launchHeight = (if (roomy) 170.dp else 140.dp) * scale,
            modifier = Modifier.matchParentSize()
        )
        Column(
            Modifier.fillMaxWidth().heightIn(min = height)
                .padding(horizontal = if (roomy) 32.dp else 20.dp, vertical = if (roomy) 28.dp else 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.entrance(0).semantics(mergeDescendants = true) { heading() }) {
                Text(
                    "ASTRA",
                    color = Astrava.White,
                    style = if (roomy) MaterialTheme.typography.displayLarge
                    else MaterialTheme.typography.displaySmall,
                    maxLines = 1
                )
                Text(
                    "LAUNCHER",
                    color = Astrava.Silver,
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = if (roomy) 11.sp else 7.sp),
                    maxLines = 1
                )
            }
            Column(Modifier.entrance(1).padding(top = 16.dp)) {
                StatusChip(minecraftLine(state.minecraft), state.minecraft.state.tone())
                LaunchMessage(state)
                Spacer(Modifier.height(10.dp))
                Launch(state, onLaunch)
            }
        }
    }
}

private fun minecraftLine(minecraft: MinecraftIntegration.Status): String = when (minecraft.state) {
    MinecraftIntegration.State.INSTALLED ->
        listOfNotNull("Minecraft", minecraft.versionName, "installed").joinToString(" ")
    MinecraftIntegration.State.NOT_INSTALLED -> "Minecraft is not installed"
    MinecraftIntegration.State.UNSUPPORTED -> "This Minecraft is not supported"
    MinecraftIntegration.State.ERROR -> "Minecraft could not be checked"
}

/** Says something only when there is something to say: a problem or a result. */
@Composable
private fun LaunchMessage(state: DashboardState) {
    val notice = state.launchNotice
    // While nothing has happened yet, say what is blocking the launch.
    val blocked = state.minecraft.state != MinecraftIntegration.State.INSTALLED && notice.tone == Tone.NEUTRAL
    val message = when {
        blocked -> state.minecraft.detail
        notice.tone != Tone.NEUTRAL -> notice.text
        else -> return
    }
    Text(
        message,
        modifier = Modifier.widthIn(max = 320.dp).padding(top = 2.dp),
        color = if (notice.tone == Tone.ERROR) Astrava.Danger else Astrava.White,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Launch(state: DashboardState, onClick: () -> Unit) {
    val minecraft = state.minecraft
    val installed = minecraft.state == MinecraftIntegration.State.INSTALLED
    val (title, caption) = when {
        installed -> "LAUNCH MINECRAFT" to null
        minecraft.state == MinecraftIntegration.State.NOT_INSTALLED -> "GET MINECRAFT" to "Opens Google Play"
        minecraft.disabled -> "ENABLE MINECRAFT" to "Opens Android app info"
        else -> "CHECK AGAIN" to "Re-reads the installed game"
    }
    LaunchControl(
        title = title,
        caption = caption,
        icon = when {
            installed -> AstravaIcons.Play
            minecraft.state == MinecraftIntegration.State.NOT_INSTALLED || minecraft.disabled -> AstravaIcons.External
            else -> AstravaIcons.Refresh
        },
        busy = state.launchNotice.tone == Tone.PROGRESS,
        onClick = onClick
    )
}

@Composable
private fun Console(
    state: DashboardState,
    onNavigate: (AstravaSection) -> Unit,
    onOpenItem: (RecentItem) -> Unit,
    onImport: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier,
    fill: Boolean,
    recentCount: Int,
    showDevice: Boolean
) {
    Column(modifier.entrance(2).paneSurface()) {
        Column(if (fill) Modifier.weight(1f).fillMaxWidth().pageScroll() else Modifier.fillMaxWidth()) {
            state.libraryNotice?.let { notice ->
                Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
            }
            val installed = state.minecraft.state == MinecraftIntegration.State.INSTALLED
            ConsoleRow(
                title = "Minecraft",
                detail = if (installed) {
                    listOfNotNull(
                        state.minecraft.versionName,
                        state.minecraft.architecture,
                        "takes packs".takeIf { state.minecraft.acceptsPacks }
                    ).joinToString(", ").ifEmpty { "Installed" }
                } else {
                    state.minecraft.state.label()
                },
                onClick = { onNavigate(AstravaSection.GAME_HOST) }
            ) { ToneIcon(state.minecraft.state.tone(), 20.dp) }
            ConsoleRow(
                title = "System Core",
                detail = state.coreStatus,
                onClick = { onNavigate(AstravaSection.ABOUT) }
            ) { ToneIcon(state.coreTone, 20.dp) }

            SectionTitle("Recently added", Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
                val counts = listOfNotNull(
                    state.resourceCount?.let { plural(it, "pack") },
                    state.worldCount?.let { plural(it, "world") }
                ).joinToString(", ")
                Text(counts, color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall,
                    maxLines = 1)
            }
            if (state.recent.isEmpty()) {
                Text(
                    if (state.resourceCount == null) "The library is unavailable."
                    else "Nothing imported yet. Packs, add-ons and worlds show up here.",
                    modifier = Modifier.fillMaxWidth().hairlineBelow()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    color = Astrava.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                state.recent.take(recentCount).forEach { item ->
                    ConsoleRow(item.name, item.kind, { onOpenItem(item) }) { RowIcon(item.icon) }
                }
            }

            ConsoleRow(
                title = state.activeProjectName ?: "No workspace open",
                detail = state.projectCount?.let { plural(it, "workspace") } ?: "Workspaces unavailable",
                onClick = { onNavigate(AstravaSection.PROJECTS) }
            ) { RowIcon(AstravaIcons.Projects) }
            if (showDevice) {
                ConsoleRow(
                    title = Build.MODEL.ifBlank { "This device" },
                    detail = "Android ${Build.VERSION.RELEASE}",
                    onClick = { onNavigate(AstravaSection.PERFORMANCE) }
                ) { RowIcon(AstravaIcons.Phone) }
            }
        }
        Column(Modifier.fillMaxWidth().hairlineAbove().padding(10.dp)) {
            SecondaryButton(
                "Import content", onImport, Modifier.fillMaxWidth(), icon = AstravaIcons.Import,
                busy = state.libraryNotice?.tone == Tone.PROGRESS
            )
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(20.dp))
}

/** One fact with somewhere to go. */
@Composable
private fun ConsoleRow(title: String, detail: String, onClick: () -> Unit, leading: @Composable () -> Unit) {
    val tick = rememberTapFeedback()
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget).hairlineBelow()
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(AstravaIcons.Chevron, contentDescription = null, tint = Astrava.TextSecondary,
            modifier = Modifier.size(12.dp))
    }
}

internal fun MinecraftIntegration.State.label(): String = when (this) {
    MinecraftIntegration.State.INSTALLED -> "Installed"
    MinecraftIntegration.State.NOT_INSTALLED -> "Not installed"
    MinecraftIntegration.State.UNSUPPORTED -> "Unsupported"
    MinecraftIntegration.State.ERROR -> "Error"
}

internal fun MinecraftIntegration.State.tone(): Tone =
    if (this == MinecraftIntegration.State.INSTALLED) Tone.SUCCESS else Tone.ERROR
