package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CreationRecord
import com.example.data.model.CreationType
import com.example.data.model.CreditCost
import com.example.data.studio.DeckTheme
import com.example.data.studio.FileShareHelper
import com.example.data.studio.PdfTemplateStyle
import com.example.data.studio.SlideItem
import com.example.ui.PdfStudioState
import com.example.ui.PiersonViewModel
import com.example.ui.PptxStudioState
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import java.io.File

private enum class StudioTab(val label: String, val cost: Int, val icon: ImageVector) {
    PPTX("PowerPoint", CreditCost.PPTX, Icons.Rounded.Slideshow),
    PDF("PDF", CreditCost.PDF, Icons.Rounded.PictureAsPdf)
}

@Composable
fun StudioScreen(
    viewModel: PiersonViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(StudioTab.PPTX) }

    val pdfState by viewModel.pdfStudioState.collectAsStateWithLifecycle()
    val pptxState by viewModel.pptxStudioState.collectAsStateWithLifecycle()
    val creations by viewModel.creations.collectAsStateWithLifecycle()

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Document Studio",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "100% on-device PowerPoint (.pptx) and multi-page A4 PDF creation with instant export and zero quota limits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Studio Mode Switcher (PowerPoint & PDF)
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StudioTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) ChampagneGold else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (selected) ChampagneGold else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeTab = tab }
                            .testTag("studio_tab_${tab.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) ObsidianVoid else ChampagneGold,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) ObsidianVoid else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "💎 ${tab.cost} credits",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) ObsidianVoid.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Active Generator Panel
        item {
            when (activeTab) {
                StudioTab.PPTX -> PowerPointGeneratorPanel(
                    state = pptxState,
                    onGenerate = { title, topic, audience, count, theme ->
                        viewModel.generatePowerPoint(context, title, topic, audience, count, theme)
                    },
                    onShareFile = { file, title ->
                        FileShareHelper.shareFile(
                            context,
                            file,
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            title
                        )
                    },
                    onOpenFile = { file ->
                        FileShareHelper.openFile(
                            context,
                            file,
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                        )
                    }
                )

                StudioTab.PDF -> PdfGeneratorPanel(
                    state = pdfState,
                    onGenerate = { title, topic, author, template, pages ->
                        viewModel.generatePdf(context, title, topic, author, template, pages)
                    },
                    onShareFile = { file, title ->
                        FileShareHelper.shareFile(context, file, "application/pdf", title)
                    },
                    onOpenFile = { file ->
                        FileShareHelper.openFile(context, file, "application/pdf")
                    }
                )
            }
        }

        // Saved Creations Vault
        if (creations.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Studio Vault (${creations.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            items(creations.take(12), key = { it.id }) { record ->
                CreationVaultCard(
                    record = record,
                    onOpen = {
                        val file = File(record.localFilePath)
                        val mime = when (record.creationType) {
                            CreationType.IMAGE -> "image/png"
                            CreationType.PDF -> "application/pdf"
                            CreationType.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                        }
                        FileShareHelper.openFile(context, file, mime)
                    },
                    onShare = {
                        val file = File(record.localFilePath)
                        val mime = when (record.creationType) {
                            CreationType.IMAGE -> "image/png"
                            CreationType.PDF -> "application/pdf"
                            CreationType.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                        }
                        FileShareHelper.shareFile(context, file, mime, record.title)
                    },
                    onDelete = { viewModel.deleteCreation(record.id) }
                )
            }
        }
    }
}

@Composable
private fun PowerPointGeneratorPanel(
    state: PptxStudioState,
    onGenerate: (String, String, String, Int, DeckTheme) -> Unit,
    onShareFile: (File, String) -> Unit,
    onOpenFile: (File) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var audience by remember { mutableStateOf("Executive Leadership") }
    var slideCount by remember { mutableIntStateOf(6) }
    var theme by remember { mutableStateOf(DeckTheme.OBSIDIAN_GOLD) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PowerPoint (.pptx)", style = MaterialTheme.typography.titleLarge)
                Surface(shape = CircleShape, color = EmeraldVerified.copy(alpha = 0.16f)) {
                    Text(
                        text = "On-Device · 💎 4 Credits",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldVerified,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Deck Title") },
                placeholder = { Text("e.g. Q4 Global Expansion Strategy") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pptx_title_input")
            )

            OutlinedTextField(
                value = topic,
                onValueChange = { topic = it },
                label = { Text("Key Points & Topic Brief") },
                placeholder = { Text("Separate key talking points with commas or new lines…") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pptx_topic_input")
            )

            OutlinedTextField(
                value = audience,
                onValueChange = { audience = it },
                label = { Text("Target Audience") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Slides:", style = MaterialTheme.typography.labelMedium)
                listOf(5, 6, 8, 10).forEach { count ->
                    FilterChip(
                        selected = slideCount == count,
                        onClick = { slideCount = count },
                        label = { Text("$count") }
                    )
                }
            }

            Text("Deck Theme", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                DeckTheme.entries.forEach { t ->
                    FilterChip(
                        selected = theme == t,
                        onClick = { theme = t },
                        label = { Text(t.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Button(
                onClick = { onGenerate(title, topic, audience, slideCount, theme) },
                enabled = (title.isNotBlank() || topic.isNotBlank()) && state !is PptxStudioState.Generating,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold, contentColor = ObsidianVoid),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("generate_pptx_button")
            ) {
                if (state is PptxStudioState.Generating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObsidianVoid, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Packaging Slides…")
                } else {
                    Icon(Icons.Rounded.Slideshow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generate PowerPoint (💎 ${CreditCost.PPTX})")
                }
            }

            if (state is PptxStudioState.Notice) {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (state is PptxStudioState.Ready) {
                Text(
                    text = "Slide Deck Preview (${state.result.slides.size} slides · .pptx ready)",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldVerified
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.result.slides, key = { it.slideNumber }) { slide ->
                        SlidePreviewCard(slide = slide, theme = state.result.theme)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onOpenFile(state.result.file) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open .pptx")
                    }
                    Button(
                        onClick = { onShareFile(state.result.file, title.ifBlank { "PiersonGPT Deck" }) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltElectric, contentColor = ObsidianVoid),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Deck")
                    }
                }
            }
        }
    }
}

@Composable
private fun SlidePreviewCard(slide: SlideItem, theme: DeckTheme) {
    val bgColor = Color(theme.previewBgArgb)
    val accentColor = Color(theme.previewAccentArgb)
    val isLight = theme == DeckTheme.EDITORIAL_LIGHT
    val textColor = if (isLight) Color(0xFF111827) else Color(0xFFF3F5FA)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
        modifier = Modifier
            .width(260.dp)
            .height(152.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(accentColor)
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "SLIDE ${slide.slideNumber} · ${slide.kpiHighlight}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = slide.heading,
                        style = MaterialTheme.typography.titleSmall,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    slide.bullets.take(2).forEach { b ->
                        Text(
                            text = "• $b",
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = slide.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PdfGeneratorPanel(
    state: PdfStudioState,
    onGenerate: (String, String, String, PdfTemplateStyle, Int) -> Unit,
    onShareFile: (File, String) -> Unit,
    onOpenFile: (File) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var topic by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("PiersonGPT Studio") }
    var template by remember { mutableStateOf(PdfTemplateStyle.EXECUTIVE) }
    var pages by remember { mutableIntStateOf(3) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("PDF Generator", style = MaterialTheme.typography.titleLarge)
                Surface(shape = CircleShape, color = EmeraldVerified.copy(alpha = 0.16f)) {
                    Text(
                        text = "On-Device · 💎 5 Credits",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldVerified,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Document Title") },
                placeholder = { Text("e.g. 2026 Digital Economy Policy Whitepaper") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_title_input")
            )

            OutlinedTextField(
                value = topic,
                onValueChange = { topic = it },
                label = { Text("Document Brief & Notes") },
                placeholder = { Text("Enter objectives, key findings, or notes to structure into A4 PDF…") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_topic_input")
            )

            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                label = { Text("Author / Organization") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Template Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                PdfTemplateStyle.entries.forEach { style ->
                    FilterChip(
                        selected = template == style,
                        onClick = { template = style },
                        label = { Text(style.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Density:", style = MaterialTheme.typography.labelMedium)
                listOf(2 to "Concise", 3 to "Standard").forEach { (count, label) ->
                    FilterChip(
                        selected = pages == count,
                        onClick = { pages = count },
                        label = { Text(label) }
                    )
                }
            }

            Button(
                onClick = { onGenerate(title, topic, author, template, pages) },
                enabled = (title.isNotBlank() || topic.isNotBlank()) && state !is PdfStudioState.Generating,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ChampagneGold, contentColor = ObsidianVoid),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("generate_pdf_button")
            ) {
                if (state is PdfStudioState.Generating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = ObsidianVoid, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Typesetting A4 PDF…")
                } else {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generate PDF (💎 ${CreditCost.PDF})")
                }
            }

            if (state is PdfStudioState.Notice) {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (state is PdfStudioState.Ready) {
                Text(
                    text = "Rendered PDF Preview (${state.result.pageCount} A4 pages)",
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldVerified
                )
                if (state.result.previewBitmaps.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.result.previewBitmaps.indices.toList()) { idx ->
                            val bmp = state.result.previewBitmaps[idx]
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .width(190.dp)
                                    .aspectRatio(0.707f)
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "PDF Page ${idx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onOpenFile(state.result.file) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open PDF")
                    }
                    Button(
                        onClick = { onShareFile(state.result.file, title.ifBlank { "PiersonGPT Document" }) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltElectric, contentColor = ObsidianVoid),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share PDF")
                    }
                }
            }
        }
    }
}

@Composable
private fun CreationVaultCard(
    record: CreationRecord,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val icon = when (record.creationType) {
        CreationType.IMAGE -> Icons.Rounded.Image
        CreationType.PPTX -> Icons.Rounded.Slideshow
        CreationType.PDF -> Icons.Rounded.PictureAsPdf
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ChampagneGold.copy(alpha = 0.16f),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = record.creationType.label, tint = ChampagneGold)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${record.creationType.label} · ${record.engineLabel} · -💎 ${record.creditsUsed}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onShare) {
                Icon(Icons.Rounded.Share, contentDescription = "Share creation", tint = CobaltElectric)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete record", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
