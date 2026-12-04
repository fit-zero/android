package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CommsPlatform
import com.example.data.model.NewsArticle
import com.example.data.repository.NewsCategory
import com.example.ui.CloudUiState
import com.example.ui.MainViewModel

@Composable
fun FeedCommsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        ) {
            SegmentedButton(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Default.Newspaper, contentDescription = null) },
                modifier = Modifier.testTag("subtab_news")
            ) {
                Text("ข่าวล่าสุด")
            }
            SegmentedButton(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Default.Forum, contentDescription = null) },
                modifier = Modifier.testTag("subtab_comms")
            ) {
                Text("แชทและอีเมล เอไอ")
            }
        }

        if (selectedSubTab == 0) {
            NewsFeedContent(viewModel)
        } else {
            CommsHubContent(viewModel)
        }
    }
}

@Composable
private fun NewsFeedContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val category by viewModel.newsCategory.collectAsStateWithLifecycle()
    val articles by viewModel.newsArticles.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingNews.collectAsStateWithLifecycle()
    val digest by viewModel.newsDigest.collectAsStateWithLifecycle()
    val isSummarizing by viewModel.isSummarizingNews.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NewsCategory.entries.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { viewModel.fetchNews(cat) },
                    label = { Text(cat.labelTh) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { viewModel.summarizeNewsWithAi() },
                enabled = !isSummarizing && articles.isNotEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("summarize_news_button")
            ) {
                if (isSummarizing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("สรุปข่าวด้วยเอไอ")
            }
            OutlinedButton(
                onClick = { viewModel.fetchNews(category) },
                enabled = !isLoading
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "รีเฟรชข่าว", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("อัปเดต")
            }
        }

        AnimatedVisibility(visible = digest != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "สรุปข่าวประจำวันโดย คู่คิด เอไอ",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        IconButton(onClick = { viewModel.voiceController.speak(digest.orEmpty()) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "อ่านสรุปข่าวออกเสียง",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = digest.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        if (isLoading && articles.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(10.dp))
                Text("กำลังดึงข่าวล่าสุด...", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(articles, key = { it.id }) { article ->
                    NewsArticleCard(
                        article = article,
                        onOpen = {
                            if (article.link.isNotBlank()) {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(article.link))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NewsArticleCard(
    article: NewsArticle,
    onOpen: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = article.source,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = article.publishedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "เปิดอ่านข่าว",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = article.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CommsHubContent(viewModel: MainViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val incomingText by viewModel.incomingCommsText.collectAsStateWithLifecycle()
    val analysis by viewModel.commsAnalysis.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzingComms.collectAsStateWithLifecycle()
    val draftsState by viewModel.commDraftsState.collectAsStateWithLifecycle()

    var selectedPlatform by remember { mutableStateOf(CommsPlatform.LINE) }
    var senderName by remember { mutableStateOf("") }
    var editableReply by remember(analysis) { mutableStateOf(analysis?.politeReply.orEmpty()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "ศูนย์อ่าน สรุป และตอบกลับผ่านเอพีไอ",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CommsPlatform.entries.forEach { plat ->
                            FilterChip(
                                selected = selectedPlatform == plat,
                                onClick = { selectedPlatform = plat },
                                label = { Text(plat.labelTh) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (plat == CommsPlatform.EMAIL) Icons.Default.Email else Icons.Default.Forum,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                    }

                    if (selectedPlatform == CommsPlatform.MESSENGER || selectedPlatform == CommsPlatform.FACEBOOK) {
                        OutlinedButton(
                            onClick = { viewModel.fetchFacebookChats() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ดึงแชทล่าสุดจากเฟซบุ๊กเอพีไอ")
                        }
                    }

                    OutlinedTextField(
                        value = senderName,
                        onValueChange = { senderName = it },
                        label = { Text("ชื่อผู้ส่ง / หัวข้ออีเมล") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = incomingText,
                        onValueChange = { viewModel.setIncomingCommsText(it) },
                        label = { Text("ข้อความหรืออีเมลที่ต้องการให้เอไออ่านและสรุป") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("comms_incoming_input")
                    )

                    Button(
                        onClick = {
                            viewModel.analyzeAndSaveCommDraft(
                                platform = selectedPlatform,
                                senderName = senderName.ifBlank { selectedPlatform.labelTh },
                                originalText = incomingText
                            )
                        },
                        enabled = !isAnalyzing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("analyze_comms_button")
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("สรุปเนื้อหา & ร่างคำตอบ 3 สไตล์")
                    }
                }
            }
        }

        if (analysis != null) {
            val result = analysis!!
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("สรุปใจความสำคัญ", style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { viewModel.voiceController.speak(result.summaryTh) }) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "อ่านสรุปออกเสียง")
                            }
                        }
                        Text(
                            text = result.summaryTh,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text("เลือกข้อความร่างตอบกลับ:", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = editableReply == result.politeReply,
                                onClick = { editableReply = result.politeReply },
                                label = { Text("สุภาพทางการ") }
                            )
                            FilterChip(
                                selected = editableReply == result.casualReply,
                                onClick = { editableReply = result.casualReply },
                                label = { Text("เป็นกันเอง") }
                            )
                            FilterChip(
                                selected = editableReply == result.conciseReply,
                                onClick = { editableReply = result.conciseReply },
                                label = { Text("สั้นกระชับ") }
                            )
                        }

                        OutlinedTextField(
                            value = editableReply,
                            onValueChange = { editableReply = it },
                            label = { Text("แก้ไขข้อความก่อนส่ง") },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(editableReply))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("คัดลอก")
                            }
                            Button(
                                onClick = {
                                    viewModel.sendPlatformReply(
                                        context = context,
                                        platform = selectedPlatform,
                                        senderOrSubject = senderName.ifBlank { "ตอบกลับ" },
                                        replyText = editableReply
                                    )
                                },
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("send_comms_reply_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ส่งผ่าน ${selectedPlatform.labelTh}")
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "ประวัติสรุปแชทและข้อความร่าง (สำรองบนคลาวด์)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        when (val state = draftsState) {
            is CloudUiState.Loading -> {
                item { CircularProgressIndicator(modifier = Modifier.size(24.dp)) }
            }
            is CloudUiState.Error -> {
                item {
                    Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            is CloudUiState.Success -> {
                if (state.data.isEmpty()) {
                    item {
                        Text(
                            text = "ยังไม่มีประวัติข้อความร่าง กดแชร์ข้อความจากแอปอื่นหรือวางข้อความด้านบนได้เลยครับ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(state.data, key = { it.id }) { draft ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "[${draft.platformEnum.labelTh}] ${draft.senderName}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    if (draft.sentFlag) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "ส่งแล้ว",
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "สรุป: ${draft.aiSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(
                                    onClick = {
                                        selectedPlatform = draft.platformEnum
                                        senderName = draft.senderName
                                        viewModel.setIncomingCommsText(draft.originalText)
                                        editableReply = draft.draftReply
                                    }
                                ) {
                                    Text("นำกลับมาแก้ไข / ส่งซ้ำ")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
