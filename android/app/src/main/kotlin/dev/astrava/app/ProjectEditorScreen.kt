package dev.astrava.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.catalog.Category
import dev.astrava.catalog.ProjectRules
import dev.astrava.diagnostics.AstraLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MAX_ICON_BYTES = 256 * 1024

/** Registers a repository, or edits a draft or a published listing. */
@Composable
internal fun ProjectEditorScreen(hub: HubViewModel) {
    val editor = hub.editor ?: return
    var leaving by remember { mutableStateOf(false) }
    fun leave() {
        if (editor.dirty) leaving = true else hub.closeEditor()
    }
    BackHandler { leave() }

    if (leaving) {
        AstravaDialog(
            title = "Leave without saving?",
            icon = AstravaIcons.Alert,
            confirmLabel = "Leave",
            dismissLabel = "Keep editing",
            onConfirm = {
                leaving = false
                hub.closeEditor()
            },
            onDismiss = { leaving = false }
        ) {
            Text("Your changes to this project will be lost.",
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyLarge)
        }
    }

    val published = editor.published
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(AstravaIcons.Back, "Back to my projects", { leave() })
            Spacer(Modifier.width(4.dp))
            Text(
                published?.let { "Edit ${it.name}" } ?: "New project",
                modifier = Modifier.weight(1f).semantics { heading() },
                color = Astrava.White, style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (published == null) {
                SecondaryButton("Save draft", { hub.saveDraft() }, icon = AstravaIcons.Save, enabled = !editor.busy)
                Spacer(Modifier.width(8.dp))
            }
            PrimaryButton(
                if (published == null) "Publish" else "Save changes",
                { hub.publish {} },
                enabled = hub.connected, busy = editor.busy
            )
        }
        editor.notice?.let { NoticeBanner(it) }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                LazyColumn(
                    modifier.paneSurface(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item(key = "repository") { RepositoryFields(hub, editor) }
                    item(key = "details") { DetailFields(hub, editor) }
                    item(key = "compatibility") { CompatibilityFields(hub, editor) }
                    item(key = "screenshots") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle("Screenshots")
                            FormField(
                                editor.screenshotText, hub::changeScreenshots, "Image links",
                                problem = editor.problems["screenshots"],
                                hint = "One GitHub-hosted image address per line, up to " +
                                    "${ProjectRules.MAX_SCREENSHOTS}.",
                                singleLine = false, minLines = 2, keyboard = KeyboardType.Uri
                            )
                        }
                    }
                    if (!twoPane) item(key = "status") { PublishingStatus(hub, editor) }
                }
            },
            inspector = { modifier, _ -> Inspector(modifier) { PublishingStatus(hub, editor) } }
        )
    }
}

@Composable
private fun RepositoryFields(hub: HubViewModel, editor: Editor) {
    val published = editor.published
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Repository")
        if (published != null) {
            // A listing stays with the repository it was published from.
            DataRow("GitHub", "${published.owner}/${published.repo}", divider = false)
            return@Column
        }
        val form = editor.form
        val check = editor.check
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FormField(
                form.repositoryUrl, { hub.change(form.copy(repositoryUrl = it.take(200))) },
                "Public GitHub repository", Modifier.weight(1f),
                problem = editor.problems["repository"], hint = "github.com/owner/name",
                keyboard = KeyboardType.Uri
            )
            SecondaryButton("Check", { hub.checkRepository() }, busy = check?.running == true,
                enabled = form.repositoryUrl.isNotBlank())
        }
        if (check == null) return@Column
        check.error?.let { Text(it, color = Astrava.Danger, style = MaterialTheme.typography.bodyMedium) }
        val repository = check.repository ?: return@Column
        val files = check.releases.sumOf { release -> release.assets.count { it.supported } }
        Text(
            "${repository.ref.fullName}: ${plural(check.releases.size, "release")}, " +
                "${plural(files, "Minecraft file")}",
            color = Astrava.White, style = MaterialTheme.typography.bodyMedium
        )
        if (check.problems.isEmpty()) {
            StatusChip("This repository can be published", Tone.SUCCESS)
        } else {
            check.problems.forEach {
                Text(it, color = Astrava.Danger, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailFields(hub: HubViewModel, editor: Editor) {
    val form = editor.form
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val icon = readIcon(context.applicationContext, uri)
            hub.setIcon(icon, if (icon == null) "That picture could not be used as an icon." else null)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Details")
        Row(verticalAlignment = Alignment.CenterVertically) {
            val chosen = remember(editor.icon) {
                editor.icon?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
            if (chosen != null) {
                Image(chosen, "Chosen icon", Modifier.size(72.dp).clip(Astrava.ItemShape),
                    contentScale = ContentScale.Crop)
            } else {
                RemoteImage(editor.published?.iconUrl, 72.dp, Modifier.size(72.dp),
                    description = "Project icon")
            }
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SecondaryButton(
                    if (editor.hasIcon) "Change icon" else "Choose icon",
                    { picker.launch(arrayOf("image/*")) }, icon = AstravaIcons.Folder
                )
                val problem = editor.problems["icon"]
                Text(
                    problem ?: "A square picture. It is cropped and resized for you.",
                    color = if (problem != null) Astrava.Danger else Astrava.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        FormField(
            form.name, { hub.change(form.copy(name = it.take(ProjectRules.MAX_NAME))) }, "Project name",
            problem = editor.problems["name"]
        )
        FormField(
            form.summary, { hub.change(form.copy(summary = it.take(ProjectRules.MAX_SUMMARY))) }, "Summary",
            problem = editor.problems["summary"],
            hint = "One sentence, shown in lists. ${form.summary.length}/${ProjectRules.MAX_SUMMARY}"
        )
        FormField(
            form.description,
            { hub.change(form.copy(description = it.take(ProjectRules.MAX_DESCRIPTION))) }, "Description",
            problem = editor.problems["description"],
            hint = "Markdown headings, lists, bold and code are shown.",
            singleLine = false, minLines = 5
        )
        Text("Category", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Category.entries.forEach { category ->
                ChoiceRow(category.label, form.category == category) {
                    hub.change(form.copy(category = category))
                }
            }
        }
        editor.problems["category"]?.let {
            Text(it, color = Astrava.Danger, style = MaterialTheme.typography.bodySmall)
        }
        FormField(
            editor.tagText, hub::changeTags, "Tags", problem = editor.problems["tags"],
            hint = "Optional. Separate with commas or spaces."
        )
    }
}

@Composable
private fun CompatibilityFields(hub: HubViewModel, editor: Editor) {
    val form = editor.form
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Compatibility and license")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(
                form.minecraftMin, { hub.change(form.copy(minecraftMin = it.take(16))) }, "Oldest Minecraft",
                Modifier.weight(1f), problem = editor.problems["mc_min"], hint = "Such as 1.21.0",
                keyboard = KeyboardType.Decimal
            )
            FormField(
                form.minecraftMax, { hub.change(form.copy(minecraftMax = it.take(16))) }, "Newest tested",
                Modifier.weight(1f), problem = editor.problems["mc_max"], hint = "Optional",
                keyboard = KeyboardType.Decimal
            )
        }
        FormField(
            form.license, { hub.change(form.copy(license = it.take(60))) }, "License",
            problem = editor.problems["license"],
            hint = "Filled in from GitHub when the repository declares one."
        )
    }
}

/** What is still missing before the project can be listed, and how ownership is shown. */
@Composable
private fun PublishingStatus(hub: HubViewModel, editor: Editor) {
    val published = editor.published
    val check = editor.check
    val missing = ProjectRules.formProblems(editor.form, editor.hasIcon).keys - setOf("repository", "icon")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Publishing status")
        Column {
            Step(
                "Public repository with a release file",
                when {
                    published != null || check?.passed == true -> true
                    check?.repository != null -> false
                    else -> null
                },
                if (published == null && check?.repository == null) "Check the repository" else null
            )
            Step("Details filled in", missing.isEmpty(), null)
            Step("Project icon", editor.hasIcon, null)
        }
        if (!hub.connected) {
            Text(
                "This build has no catalog address, so publishing is unavailable. Drafts stay on this device.",
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
        if (published == null) OwnershipProof(hub, editor)
    }
}

@Composable
private fun Step(label: String, done: Boolean?, note: String?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).hairlineBelow().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            when (done) {
                true -> AstravaIcons.Check
                false -> AstravaIcons.Alert
                null -> AstravaIcons.About
            },
            contentDescription = when (done) {
                true -> "Done"
                false -> "Needs attention"
                null -> "Not checked"
            },
            tint = when (done) {
                true -> Astrava.Success
                false -> Astrava.Danger
                null -> Astrava.TextSecondary
            },
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(label, color = Astrava.White, style = MaterialTheme.typography.bodySmall)
            if (note != null) {
                Text(note, color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The line only someone who can write to the repository is able to commit. */
@Composable
private fun OwnershipProof(hub: HubViewModel, editor: Editor) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val line = remember { hub.verificationLine() }
    var copied by remember { mutableStateOf(false) }
    val repository = editor.check?.repository
    SectionTitle("Show the repository is yours")
    Text(
        "Add a file named .astra-verify to the default branch with this line. It is checked when you publish.",
        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
    )
    Text(
        line,
        modifier = Modifier.fillMaxWidth().clip(Astrava.ItemShape).background(Astrava.Deck).padding(8.dp),
        color = Astrava.Silver,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
    )
    SecondaryButton(
        if (copied) "Copied" else "Copy line",
        {
            clipboard.setText(AnnotatedString(line))
            copied = true
        },
        Modifier.fillMaxWidth(), icon = if (copied) AstravaIcons.Check else AstravaIcons.Copy
    )
    SecondaryButton(
        "Add the file on GitHub",
        { repository?.let { context.openWeb(hub.verificationUrl(it)) } },
        Modifier.fillMaxWidth(), icon = AstravaIcons.Github, enabled = repository != null
    )
}

/** A square PNG no larger than the catalog accepts, made from the picked picture. */
private suspend fun readIcon(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
    runCatching { squareIcon(context, uri) }
        .onFailure { AstraLog.error("Reading an icon failed", it) }
        .getOrNull()
}

private fun squareIcon(context: Context, uri: Uri): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    // Decoding near the target size keeps a large photo from filling memory.
    val options = BitmapFactory.Options()
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 256) sample *= 2
    options.inSampleSize = sample
    val source = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    val side = minOf(source.width, source.height)
    val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    for (size in intArrayOf(256, 192, 128)) {
        val output = ByteArrayOutputStream()
        Bitmap.createScaledBitmap(square, size, size, true).compress(Bitmap.CompressFormat.PNG, 100, output)
        if (output.size() <= MAX_ICON_BYTES) return output.toByteArray()
    }
    return null
}
