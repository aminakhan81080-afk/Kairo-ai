package com.example.ui.screens.hub

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.hub.HubViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.GlowingPrimaryButton
import com.example.ui.components.StatusBadge
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.OutlineSubtle
import com.example.ui.theme.PlasmaViolet
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HubDocsTab(viewModel: HubViewModel) {
    val context = LocalContext.current
    val loadedDoc by viewModel.loadedDoc.collectAsStateWithLifecycle()
    val docLoading by viewModel.docLoading.collectAsStateWithLifecycle()
    val docAnswer by viewModel.docAnswer.collectAsStateWithLifecycle()
    val urlLoading by viewModel.urlLoading.collectAsStateWithLifecycle()
    val urlResult by viewModel.urlResult.collectAsStateWithLifecycle()
    val previewHtml by viewModel.previewArtifactHtml.collectAsStateWithLifecycle()

    var docQuestion by rememberSaveable { mutableStateOf("") }
    var urlInput by rememberSaveable { mutableStateOf("") }
    var urlGoal by rememberSaveable { mutableStateOf("") }
    var reportTitle by rememberSaveable { mutableStateOf("Kairo Summary Report") }
    var reportBody by rememberSaveable { mutableStateOf("") }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importDocument(context, uri)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. LIVE HTML / SVG ARTIFACT PREVIEWER
        if (!previewHtml.isNullOrBlank()) {
            GlassCard(borderColor = ElectricCyan.copy(alpha = 0.6f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Preview, contentDescription = "Artifact Preview", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Text("Live Artifact Preview", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { viewModel.clearArtifactPreview() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close preview", tint = TextSecondary)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            loadDataWithBaseURL(null, previewHtml.orEmpty(), "text/html", "UTF-8", null)
                        }
                    },
                    update = { webView ->
                        webView.loadDataWithBaseURL(null, previewHtml.orEmpty(), "text/html", "UTF-8", null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
        }

        // 2. DOCUMENT & PDF RAG Q&A
        GlassCard(borderColor = PlasmaViolet.copy(alpha = 0.4f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Description, contentDescription = "Document Reader", tint = PlasmaViolet, modifier = Modifier.size(20.dp))
                Text("PDF & Document RAG Q&A", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Import any PDF or TXT file via Android picker — scanned PDFs also use page-1 Vision OCR.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { docPicker.launch(arrayOf("application/pdf", "text/plain", "text/markdown")) },
                border = BorderStroke(1.dp, PlasmaViolet),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("docs_import_button")
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = "Import PDF or text", tint = PlasmaViolet, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(if (loadedDoc == null) "Import PDF / TXT" else "Switch Document", color = PlasmaViolet, fontWeight = FontWeight.Bold)
            }

            loadedDoc?.let { doc ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(doc.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("${doc.sourceType} • ${doc.pageCount} page(s) • ${doc.charCount} chars extracted", style = MaterialTheme.typography.labelSmall, color = SignalEmerald)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = docQuestion,
                    onValueChange = { docQuestion = it },
                    placeholder = { Text("Ask anything about this file...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PlasmaViolet,
                        unfocusedBorderColor = OutlineSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("docs_question_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                GlowingPrimaryButton(
                    text = if (docLoading) "Reading..." else "Ask Document",
                    accent = PlasmaViolet,
                    enabled = !docLoading,
                    onClick = { viewModel.askLoadedDocument(docQuestion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("docs_ask_button")
                )
            }

            if (docLoading && loadedDoc == null) {
                Spacer(modifier = Modifier.height(8.dp))
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = PlasmaViolet)
            }

            if (docAnswer.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(text = "RAG ANSWER", color = SignalEmerald)
                            IconButton(onClick = { copyHubText(context, "Kairo Doc Answer", docAnswer) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy answer", tint = TextPrimary)
                            }
                        }
                        Text(docAnswer, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }

        // 3. SAFE HTTPS URL ANALYZER
        GlassCard(borderColor = ElectricCyan.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Link, contentDescription = "URL Analyzer", tint = ElectricCyan, modifier = Modifier.size(20.dp))
                Text("Safe HTTPS URL Analyzer", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Blocks private IPs/HTTP and summarizes public HTTPS pages with a trust check.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                placeholder = { Text("https://example.com/article") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("docs_url_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = urlGoal,
                onValueChange = { urlGoal = it },
                placeholder = { Text("Optional focus (e.g., extract key facts)") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = if (urlLoading) "Analyzing..." else "Analyze URL",
                enabled = !urlLoading,
                onClick = { viewModel.analyzeSafeUrl(urlInput, urlGoal) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("docs_url_analyze")
            )

            urlResult?.let { res ->
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(res.title, style = MaterialTheme.typography.titleSmall, color = ElectricCyan, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(res.summary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }

        // 4. REAL PDF REPORT EXPORTER
        GlassCard(borderColor = SignalEmerald.copy(alpha = 0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = "PDF Export", tint = SignalEmerald, modifier = Modifier.size(20.dp))
                Text("PDF Report Exporter", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = reportTitle,
                onValueChange = { reportTitle = it },
                placeholder = { Text("Report Title") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalEmerald,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = reportBody,
                onValueChange = { reportBody = it },
                placeholder = { Text("Paste notes, AI replies, or scripts to save as PDF in Downloads/Kairo...") },
                minLines = 3,
                maxLines = 6,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SignalEmerald,
                    unfocusedBorderColor = OutlineSubtle,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("docs_pdf_body")
            )
            Spacer(modifier = Modifier.height(8.dp))
            GlowingPrimaryButton(
                text = "Export PDF to Downloads",
                icon = Icons.Rounded.PictureAsPdf,
                accent = SignalEmerald,
                onClick = { viewModel.exportPdfReport(context, reportTitle, reportBody) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("docs_pdf_export")
            )
        }
    }
}
