package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.LocalAppPreferences
import com.example.core.NetworkMonitor
import com.example.core.NotificationChannels
import com.example.core.NotificationHelper
import com.example.core.PreferencesRepository
import com.example.data.model.AiCommsAnalysis
import com.example.data.model.AssistantMessageBackup
import com.example.data.model.ChatRole
import com.example.data.model.CommMessageDraft
import com.example.data.model.CommsPlatform
import com.example.data.model.DailyTask
import com.example.data.model.DeviceFileItem
import com.example.data.model.FileFilterCategory
import com.example.data.model.FileSortOption
import com.example.data.model.InstalledAppInfo
import com.example.data.model.MediaBookmark
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaTrack
import com.example.data.model.MediaType
import com.example.data.model.NewsArticle
import com.example.data.model.TaskCategory
import com.example.data.model.TaskPriority
import com.example.data.repository.AiAssistantRepository
import com.example.data.repository.CloudBackupRepository
import com.example.data.repository.CommandAction
import com.example.data.repository.CommsApiRepository
import com.example.data.repository.DeviceHubRepository
import com.example.data.repository.MediaActionType
import com.example.data.repository.NewsCategory
import com.example.data.repository.NewsRepository
import com.example.data.repository.OfflineCommandEngine
import com.example.media.MediaPlaybackController
import com.example.media.VoiceController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "MainViewModel"

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class LocalChatItem(
    val id: String,
    val role: ChatRole,
    val content: String,
    val offlineGenerated: Boolean
)

class MainViewModel(
    private val currentUserId: String,
    private val userDisplayName: String,
    private val cloudRepo: CloudBackupRepository,
    private val aiRepo: AiAssistantRepository,
    private val offlineEngine: OfflineCommandEngine,
    private val newsRepo: NewsRepository,
    private val commsRepo: CommsApiRepository,
    private val deviceRepo: DeviceHubRepository,
    private val prefsRepo: PreferencesRepository,
    networkMonitor: NetworkMonitor,
    private val notificationHelper: NotificationHelper,
    val mediaController: MediaPlaybackController,
    val voiceController: VoiceController,
    initialSharedText: String? = null
) : ViewModel() {

    private fun <T> Flow<T>.toCloudState(errorLabel: String): StateFlow<CloudUiState<T>> =
        map<T, CloudUiState<T>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, errorLabel, rootError)
                emit(CloudUiState.Error(rootError.message ?: errorLabel))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    val preferences: StateFlow<LocalAppPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalAppPreferences())

    val isNetworkOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), networkMonitor.isCurrentlyOnline())

    val isEffectiveOffline: StateFlow<Boolean> = combine(isNetworkOnline, preferences) { online, prefs ->
        !online || prefs.offlineModeManual
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), false)

    val tasksState: StateFlow<CloudUiState<List<DailyTask>>> =
        cloudRepo.observeTasks(currentUserId).toCloudState("โหลดรายการงานไม่สำเร็จ")

    val cloudMessagesState: StateFlow<CloudUiState<List<AssistantMessageBackup>>> =
        cloudRepo.observeMessages(currentUserId).toCloudState("โหลดประวัติแชทไม่สำเร็จ")

    val mediaBookmarksState: StateFlow<CloudUiState<List<MediaBookmark>>> =
        cloudRepo.observeMediaBookmarks(currentUserId).toCloudState("โหลดรายการสื่อไม่สำเร็จ")

    val commDraftsState: StateFlow<CloudUiState<List<CommMessageDraft>>> =
        cloudRepo.observeCommDrafts(currentUserId).toCloudState("โหลดกล่องข้อความไม่สำเร็จ")

    private val _selectedTab = MutableStateFlow(0)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val _localOfflineMessages = MutableStateFlow<List<LocalChatItem>>(emptyList())
    val localOfflineMessages: StateFlow<List<LocalChatItem>> = _localOfflineMessages.asStateFlow()

    private val _newsCategory = MutableStateFlow(NewsCategory.TOP)
    val newsCategory: StateFlow<NewsCategory> = _newsCategory.asStateFlow()

    private val _newsArticles = MutableStateFlow<List<NewsArticle>>(emptyList())
    val newsArticles: StateFlow<List<NewsArticle>> = _newsArticles.asStateFlow()

    private val _isLoadingNews = MutableStateFlow(false)
    val isLoadingNews: StateFlow<Boolean> = _isLoadingNews.asStateFlow()

    private val _newsDigest = MutableStateFlow<String?>(null)
    val newsDigest: StateFlow<String?> = _newsDigest.asStateFlow()

    private val _isSummarizingNews = MutableStateFlow(false)
    val isSummarizingNews: StateFlow<Boolean> = _isSummarizingNews.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _deviceFiles = MutableStateFlow<List<DeviceFileItem>>(emptyList())
    val deviceFiles: StateFlow<List<DeviceFileItem>> = _deviceFiles.asStateFlow()

    private val _fileSortOption = MutableStateFlow(FileSortOption.DATE_DESC)
    val fileSortOption: StateFlow<FileSortOption> = _fileSortOption.asStateFlow()

    private val _fileFilterCategory = MutableStateFlow(FileFilterCategory.ALL)
    val fileFilterCategory: StateFlow<FileFilterCategory> = _fileFilterCategory.asStateFlow()

    private val _fileSearchQuery = MutableStateFlow("")
    val fileSearchQuery: StateFlow<String> = _fileSearchQuery.asStateFlow()

    val sortedFiles: StateFlow<List<DeviceFileItem>> = combine(
        _deviceFiles,
        _fileSortOption,
        _fileFilterCategory,
        _fileSearchQuery
    ) { files, sort, filter, query ->
        deviceRepo.sortAndFilterFiles(files, sort, filter, query)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _filePreviewContent = MutableStateFlow<Pair<String, String>?>(null)
    val filePreviewContent: StateFlow<Pair<String, String>?> = _filePreviewContent.asStateFlow()

    private val _commsAnalysis = MutableStateFlow<AiCommsAnalysis?>(null)
    val commsAnalysis: StateFlow<AiCommsAnalysis?> = _commsAnalysis.asStateFlow()

    private val _isAnalyzingComms = MutableStateFlow(false)
    val isAnalyzingComms: StateFlow<Boolean> = _isAnalyzingComms.asStateFlow()

    private val _incomingCommsText = MutableStateFlow(initialSharedText.orEmpty())
    val incomingCommsText: StateFlow<String> = _incomingCommsText.asStateFlow()

    private val _backupStatusMessage = MutableStateFlow("พร้อมสำรองข้อมูลอัตโนมัติบนคลาวด์")
    val backupStatusMessage: StateFlow<String> = _backupStatusMessage.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    init {
        refreshInstalledApps()
        fetchNews(NewsCategory.TOP)
        if (!initialSharedText.isNullOrBlank()) {
            _selectedTab.value = 2
        }
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collect { prefs ->
                if (prefs.savedFolderTreeUri.isNotBlank() && _deviceFiles.value.isEmpty()) {
                    loadFolderTree(prefs.savedFolderTreeUri)
                }
            }
        }
    }

    fun selectTab(index: Int) {
        _selectedTab.value = index.coerceIn(0, 4)
    }

    fun clearStatusBanner() {
        _statusBannerMessage.value = null
    }

    fun setIncomingCommsText(text: String) {
        _incomingCommsText.value = text
    }

    // --- Real-Time Voice & Text Assistant ---
    fun startVoiceConversation() {
        voiceController.startListening { spokenText ->
            sendUserPrompt(spokenText, spokenMode = true)
        }
    }

    fun stopVoiceListening() {
        voiceController.stopListening()
    }

    fun sendUserPrompt(rawPrompt: String, spokenMode: Boolean = false) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _isAiThinking.value) return

        val offlineMode = isEffectiveOffline.value
        persistChatTurn(ChatRole.USER, prompt, offlineGenerated = offlineMode)

        val action = offlineEngine.tryHandleCommand(
            rawInput = prompt,
            installedApps = _installedApps.value,
            forceOffline = offlineMode
        )

        when (action) {
            is CommandAction.RespondOnly -> {
                respondWithLocalAction(action.reply, spokenMode)
            }
            is CommandAction.LaunchApp -> {
                val launched = deviceRepo.launchApp(action.app.packageName)
                val msg = if (launched) action.reply else "ไม่สามารถเปิดแอป ${action.app.label} ได้"
                respondWithLocalAction(msg, spokenMode)
            }
            is CommandAction.AddTask -> {
                addTask(
                    title = action.taskTitle,
                    category = TaskCategory.PERSONAL,
                    priority = TaskPriority.MEDIUM,
                    dueHour = 18,
                    dueMinute = 0,
                    notes = "สร้างจากคำสั่งผู้ช่วย"
                )
                respondWithLocalAction(action.reply, spokenMode)
            }
            is CommandAction.MediaControl -> {
                when (action.action) {
                    MediaActionType.PLAY -> mediaController.play()
                    MediaActionType.PAUSE -> mediaController.pause()
                    MediaActionType.NEXT -> mediaController.playNext()
                    MediaActionType.PREVIOUS -> mediaController.playPrevious()
                }
                respondWithLocalAction(action.reply, spokenMode)
            }
            is CommandAction.NavigateTab -> {
                selectTab(action.tabIndex)
                respondWithLocalAction(action.reply, spokenMode)
            }
            CommandAction.NeedsOnlineAi -> {
                streamOnlineGeminiReply(prompt, spokenMode)
            }
        }
    }

    private fun respondWithLocalAction(reply: String, spokenMode: Boolean) {
        persistChatTurn(ChatRole.ASSISTANT, reply, offlineGenerated = true)
        if (spokenMode || preferences.value.voiceAutoLoop) {
            voiceController.speak(reply) {
                if (preferences.value.voiceAutoLoop) {
                    startVoiceConversation()
                }
            }
        }
    }

    private fun streamOnlineGeminiReply(prompt: String, spokenMode: Boolean) {
        viewModelScope.launch {
            _isAiThinking.value = true
            _streamingReply.value = ""
            val history = (cloudMessagesState.value as? CloudUiState.Success)?.data
                ?.map { it.roleEnum to it.content }
                ?: _localOfflineMessages.value.map { it.role to it.content }

            try {
                var finalReply = ""
                aiRepo.streamChatReply(history, prompt).collect { partial ->
                    finalReply = partial
                    _streamingReply.value = partial
                }
                _streamingReply.value = ""
                _isAiThinking.value = false
                if (finalReply.isNotBlank()) {
                    persistChatTurn(ChatRole.ASSISTANT, finalReply, offlineGenerated = false)
                    if (spokenMode || preferences.value.voiceAutoLoop) {
                        voiceController.speak(finalReply) {
                            if (preferences.value.voiceAutoLoop) {
                                startVoiceConversation()
                            }
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                _isAiThinking.value = false
                _streamingReply.value = ""
                _statusBannerMessage.value = "การเชื่อมต่อเอไอหมดเวลา กรุณาลองใหม่อีกครั้ง"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini streaming failed", e)
                _isAiThinking.value = false
                _streamingReply.value = ""
                _statusBannerMessage.value = e.localizedMessage ?: "เกิดข้อผิดพลาดในการเชื่อมต่อเจมิไน เอไอ"
            }
        }
    }

    private fun persistChatTurn(role: ChatRole, content: String, offlineGenerated: Boolean) {
        _localOfflineMessages.value = _localOfflineMessages.value + LocalChatItem(
            id = "${System.currentTimeMillis()}_${role.name}",
            role = role,
            content = content,
            offlineGenerated = offlineGenerated
        )
        if (!isEffectiveOffline.value && preferences.value.cloudAutoBackup) {
            viewModelScope.launch {
                val res = cloudRepo.saveChatMessage(currentUserId, role, content, offlineGenerated)
                if (res.isSuccess) markBackupSynced()
            }
        }
    }

    fun clearChatHistory() {
        _localOfflineMessages.value = emptyList()
        val ids = (cloudMessagesState.value as? CloudUiState.Success)?.data?.map { it.id }.orEmpty()
        if (ids.isNotEmpty()) {
            viewModelScope.launch {
                cloudRepo.clearChatHistory(currentUserId, ids)
            }
        }
    }

    // --- News Updates & AI Digest ---
    fun fetchNews(category: NewsCategory) {
        _newsCategory.value = category
        if (isEffectiveOffline.value) {
            _statusBannerMessage.value = "โหมดออฟไลน์: แสดงข่าวที่แคชไว้ล่าสุด"
            return
        }
        viewModelScope.launch {
            _isLoadingNews.value = true
            val res = newsRepo.fetchLatestNews(category)
            _isLoadingNews.value = false
            res.onSuccess { articles ->
                _newsArticles.value = articles
                val prefs = preferences.value
                if (prefs.notifyNews && articles.isNotEmpty()) {
                    notificationHelper.sendNotification(
                        channelId = NotificationChannels.NEWS,
                        title = "อัปเดตข่าว${category.labelTh}",
                        body = articles.first().title,
                        quietStartHour = prefs.quietStartHour,
                        quietEndHour = prefs.quietEndHour
                    )
                }
            }.onFailure { err ->
                _statusBannerMessage.value = err.localizedMessage ?: "โหลดข่าวไม่สำเร็จ"
            }
        }
    }

    fun summarizeNewsWithAi() {
        val articles = _newsArticles.value
        if (articles.isEmpty()) {
            _statusBannerMessage.value = "ยังไม่มีข่าวให้สรุป"
            return
        }
        if (isEffectiveOffline.value) {
            _statusBannerMessage.value = "การสรุปข่าวด้วยเอไอต้องเชื่อมต่ออินเทอร์เน็ต"
            return
        }
        viewModelScope.launch {
            _isSummarizingNews.value = true
            try {
                val summary = aiRepo.summarizeNewsDigest(articles)
                _newsDigest.value = summary
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBannerMessage.value = e.localizedMessage ?: "สรุปข่าวไม่สำเร็จ"
            } finally {
                _isSummarizingNews.value = false
            }
        }
    }

    // --- Comms Hub (Email, LINE, Messenger, Facebook) ---
    fun analyzeAndSaveCommDraft(
        platform: CommsPlatform,
        senderName: String,
        originalText: String
    ) {
        val cleanText = originalText.trim()
        if (cleanText.isBlank()) {
            _statusBannerMessage.value = "กรุณาวางข้อความหรือดึงข้อความจากเอพีไอก่อนสรุป"
            return
        }
        if (isEffectiveOffline.value) {
            _statusBannerMessage.value = "การสรุปแชทและร่างคำตอบด้วยเอไอต้องเชื่อมต่ออินเทอร์เน็ต"
            return
        }
        viewModelScope.launch {
            _isAnalyzingComms.value = true
            try {
                val result = aiRepo.analyzeAndDraftReply(platform, senderName, cleanText)
                _commsAnalysis.value = result
                if (preferences.value.cloudAutoBackup) {
                    cloudRepo.saveCommDraft(
                        userId = currentUserId,
                        platform = platform,
                        senderName = senderName.ifBlank { platform.labelTh },
                        originalText = cleanText,
                        aiSummary = result.summaryTh,
                        draftReply = result.politeReply,
                        sentFlag = false
                    )
                    markBackupSynced()
                }
                val prefs = preferences.value
                if (prefs.notifyComms) {
                    notificationHelper.sendNotification(
                        channelId = NotificationChannels.COMMS,
                        title = "สรุปข้อความ ${platform.labelTh} จาก $senderName",
                        body = result.summaryTh,
                        quietStartHour = prefs.quietStartHour,
                        quietEndHour = prefs.quietEndHour
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBannerMessage.value = e.localizedMessage ?: "วิเคราะห์ข้อความไม่สำเร็จ"
            } finally {
                _isAnalyzingComms.value = false
            }
        }
    }

    fun fetchFacebookChats() {
        val token = preferences.value.fbPageToken
        viewModelScope.launch {
            _isAnalyzingComms.value = true
            val res = commsRepo.fetchFacebookMessengerConversations(token)
            _isAnalyzingComms.value = false
            res.onSuccess { list ->
                val first = list.firstOrNull()
                if (first != null) {
                    _incomingCommsText.value = first.messageText
                    _statusBannerMessage.value = "ดึงข้อความล่าสุดจาก ${first.senderName} สำเร็จ (${list.size} แชท)"
                } else {
                    _statusBannerMessage.value = "ไม่พบข้อความใหม่ในเฟซบุ๊ก เมสเซนเจอร์"
                }
            }.onFailure { err ->
                _statusBannerMessage.value = err.localizedMessage ?: "ดึงแชทเฟซบุ๊กไม่สำเร็จ"
            }
        }
    }

    fun sendPlatformReply(
        context: Context,
        platform: CommsPlatform,
        senderOrSubject: String,
        replyText: String,
        draftId: String? = null
    ) {
        val cleanReply = replyText.trim()
        if (cleanReply.isBlank()) {
            _statusBannerMessage.value = "กรุณาระบุข้อความตอบกลับ"
            return
        }
        val prefs = preferences.value
        viewModelScope.launch {
            val result: Result<String> = when (platform) {
                CommsPlatform.LINE -> commsRepo.sendLinePushMessage(
                    prefs.lineChannelToken,
                    prefs.lineTargetUserId,
                    cleanReply
                )
                CommsPlatform.MESSENGER, CommsPlatform.FACEBOOK -> commsRepo.sendMessengerReply(
                    prefs.fbPageToken,
                    prefs.fbRecipientId,
                    cleanReply
                )
                CommsPlatform.EMAIL -> {
                    if (prefs.emailWebhookUrl.isNotBlank()) {
                        commsRepo.sendEmailViaWebhook(prefs.emailWebhookUrl, senderOrSubject, cleanReply)
                    } else {
                        val opened = commsRepo.openNativeEmailComposer(
                            context,
                            "ตอบกลับ: $senderOrSubject",
                            cleanReply
                        )
                        if (opened) Result.success("เปิดแอปอีเมลพร้อมข้อความร่างเรียบร้อย")
                        else Result.failure(IllegalStateException("ไม่พบแอปอีเมลบนเครื่อง"))
                    }
                }
            }
            result.onSuccess { msg ->
                _statusBannerMessage.value = msg
                if (draftId != null && prefs.cloudAutoBackup) {
                    cloudRepo.updateCommDraftReply(currentUserId, draftId, cleanReply, sentFlag = true)
                }
            }.onFailure { err ->
                _statusBannerMessage.value = err.localizedMessage ?: "ส่งข้อความไม่สำเร็จ"
            }
        }
    }

    // --- Media Player & Google Drive / Google Photos ---
    fun addMediaFromUri(
        uri: Uri,
        mediaType: MediaType,
        sourceType: MediaSourceType
    ) {
        val info = deviceRepo.inspectSingleUri(uri)
        val title = info?.name ?: if (mediaType == MediaType.VIDEO) "วิดีโอที่เลือก" else "เพลงที่เลือก"
        val track = MediaTrack(
            id = "${System.currentTimeMillis()}",
            title = title,
            artistOrSource = sourceType.labelTh,
            uriString = uri.toString(),
            mediaType = mediaType,
            sourceType = sourceType
        )
        mediaController.addAndPlayTrack(track)
        if (preferences.value.cloudAutoBackup && !isEffectiveOffline.value) {
            viewModelScope.launch {
                cloudRepo.saveMediaBookmark(
                    userId = currentUserId,
                    title = title,
                    mediaType = mediaType,
                    sourceType = sourceType,
                    uriString = uri.toString(),
                    sizeBytes = info?.sizeBytes ?: 0L,
                    lastModifiedMs = info?.lastModifiedMs ?: System.currentTimeMillis()
                )
                markBackupSynced()
            }
        }
    }

    fun addMediaFromUrl(
        title: String,
        url: String,
        mediaType: MediaType,
        sourceType: MediaSourceType
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            _statusBannerMessage.value = "กรุณาวางลิงก์ไฟล์หรือสตรีม"
            return
        }
        val normalized = if (sourceType == MediaSourceType.GOOGLE_DRIVE) {
            mediaController.normalizeGoogleDriveUrl(cleanUrl)
        } else cleanUrl
        val cleanTitle = title.trim().ifBlank { sourceType.labelTh }
        val track = MediaTrack(
            id = "${System.currentTimeMillis()}",
            title = cleanTitle,
            artistOrSource = sourceType.labelTh,
            uriString = normalized,
            mediaType = mediaType,
            sourceType = sourceType
        )
        mediaController.addAndPlayTrack(track)
        if (preferences.value.cloudAutoBackup && !isEffectiveOffline.value) {
            viewModelScope.launch {
                cloudRepo.saveMediaBookmark(
                    userId = currentUserId,
                    title = cleanTitle,
                    mediaType = mediaType,
                    sourceType = sourceType,
                    uriString = normalized,
                    sizeBytes = 0L,
                    lastModifiedMs = System.currentTimeMillis()
                )
                markBackupSynced()
            }
        }
    }

    fun playBookmark(bookmark: MediaBookmark) {
        mediaController.addAndPlayTrack(
            MediaTrack(
                id = bookmark.id,
                title = bookmark.title,
                artistOrSource = bookmark.sourceTypeEnum.labelTh,
                uriString = bookmark.uriString,
                mediaType = bookmark.mediaTypeEnum,
                sourceType = bookmark.sourceTypeEnum
            )
        )
    }

    // --- File Manager & App Launcher ---
    fun refreshInstalledApps() {
        viewModelScope.launch {
            _installedApps.value = deviceRepo.loadInstalledApps()
        }
    }

    fun launchInstalledApp(app: InstalledAppInfo) {
        val ok = deviceRepo.launchApp(app.packageName)
        if (!ok) {
            _statusBannerMessage.value = "ไม่สามารถเปิดแอป ${app.label} ได้"
        }
    }

    fun onFolderSelected(treeUri: Uri) {
        viewModelScope.launch {
            prefsRepo.saveFolderTreeUri(treeUri.toString())
            loadFolderTree(treeUri.toString())
        }
    }

    fun loadFolderTree(treeUriString: String) {
        viewModelScope.launch {
            val scanned = deviceRepo.scanFolderTree(treeUriString)
            _deviceFiles.value = scanned
        }
    }

    fun addPickedFile(uri: Uri) {
        val fileItem = deviceRepo.inspectSingleUri(uri) ?: return
        val existing = _deviceFiles.value.filterNot { it.uriString == fileItem.uriString }
        _deviceFiles.value = listOf(fileItem) + existing
    }

    fun setFileSortOption(option: FileSortOption) {
        _fileSortOption.value = option
    }

    fun setFileFilterCategory(category: FileFilterCategory) {
        _fileFilterCategory.value = category
    }

    fun setFileSearchQuery(query: String) {
        _fileSearchQuery.value = query
    }

    fun openDeviceFile(file: DeviceFileItem) {
        when (file.category) {
            FileFilterCategory.AUDIO -> {
                mediaController.addAndPlayTrack(
                    MediaTrack(
                        id = file.uriString,
                        title = file.name,
                        artistOrSource = "ไฟล์เสียงในเครื่อง",
                        uriString = file.uriString,
                        mediaType = MediaType.AUDIO,
                        sourceType = MediaSourceType.LOCAL
                    )
                )
                selectTab(3)
            }
            FileFilterCategory.VIDEO -> {
                mediaController.addAndPlayTrack(
                    MediaTrack(
                        id = file.uriString,
                        title = file.name,
                        artistOrSource = "วิดีโอในเครื่อง",
                        uriString = file.uriString,
                        mediaType = MediaType.VIDEO,
                        sourceType = MediaSourceType.LOCAL
                    )
                )
                selectTab(3)
            }
            else -> {
                val opened = deviceRepo.openFileWithSystemChooser(file)
                if (!opened) {
                    _statusBannerMessage.value = "ไม่พบแอปที่รองรับไฟล์ ${file.name}"
                }
            }
        }
    }

    fun summarizeLocalFileWithAi(file: DeviceFileItem) {
        if (isEffectiveOffline.value) {
            _statusBannerMessage.value = "การสรุปไฟล์ด้วยเอไอต้องเชื่อมต่ออินเทอร์เน็ต"
            return
        }
        viewModelScope.launch {
            val textRes = deviceRepo.readTextPreview(file.uriString)
            textRes.onSuccess { snippet ->
                try {
                    val summary = aiRepo.summarizeFileContent(file.name, snippet)
                    _filePreviewContent.value = file.name to summary
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _statusBannerMessage.value = e.localizedMessage ?: "สรุปไฟล์ไม่สำเร็จ"
                }
            }.onFailure { err ->
                _statusBannerMessage.value = err.localizedMessage ?: "ไม่สามารถอ่านข้อความจากไฟล์นี้ได้"
            }
        }
    }

    fun dismissFilePreview() {
        _filePreviewContent.value = null
    }

    // --- Daily Tasks & Cloud Auto-Backup ---
    fun addTask(
        title: String,
        category: TaskCategory,
        priority: TaskPriority,
        dueHour: Int,
        dueMinute: Int,
        notes: String? = null
    ) {
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        viewModelScope.launch {
            val res = cloudRepo.addTask(
                userId = currentUserId,
                title = title,
                category = category,
                priority = priority,
                dueHour = dueHour,
                dueMinute = dueMinute,
                dateKey = dateKey,
                notes = notes
            )
            res.onSuccess {
                markBackupSynced()
                val prefs = preferences.value
                if (prefs.notifyTasks) {
                    notificationHelper.sendNotification(
                        channelId = NotificationChannels.TASKS,
                        title = "เพิ่มงานใหม่: $title",
                        body = String.format(
                            Locale.getDefault(),
                            "กำหนดเวลา %02d:%02d น. (%s)",
                            dueHour,
                            dueMinute,
                            category.labelTh
                        ),
                        quietStartHour = prefs.quietStartHour,
                        quietEndHour = prefs.quietEndHour
                    )
                }
            }.onFailure { err ->
                _statusBannerMessage.value = err.localizedMessage ?: "บันทึกงานไม่สำเร็จ"
            }
        }
    }

    fun toggleTask(task: DailyTask) {
        viewModelScope.launch {
            val res = cloudRepo.toggleTaskCompleted(currentUserId, task.id, !task.completed)
            res.onSuccess { markBackupSynced() }
                .onFailure { err ->
                    _statusBannerMessage.value = err.localizedMessage ?: "อัปเดตสถานะงานไม่สำเร็จ"
                }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            val res = cloudRepo.deleteTask(currentUserId, taskId)
            res.onSuccess { markBackupSynced() }
                .onFailure { err ->
                    _statusBannerMessage.value = err.localizedMessage ?: "ลบงานไม่สำเร็จ"
                }
        }
    }

    // --- Settings, Notifications, API Config & Manual Cloud Backup ---
    fun toggleDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateDarkTheme(enabled) }
    }

    fun toggleOfflineMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateOfflineManual(enabled)
            syncSettingsToCloud()
        }
    }

    fun toggleVoiceAutoLoop(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateVoiceAutoLoop(enabled)
            syncSettingsToCloud()
        }
    }

    fun toggleCloudAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.updateCloudAutoBackup(enabled)
            if (enabled) syncSettingsToCloud()
        }
    }

    fun saveNotificationSettings(
        notifyTasks: Boolean,
        notifyNews: Boolean,
        notifyComms: Boolean,
        notifyBackup: Boolean,
        quietStartHour: Int,
        quietEndHour: Int
    ) {
        viewModelScope.launch {
            prefsRepo.updateNotificationSettings(
                notifyTasks, notifyNews, notifyComms, notifyBackup, quietStartHour, quietEndHour
            )
            syncSettingsToCloud()
            _statusBannerMessage.value = "บันทึกการตั้งค่าการแจ้งเตือนเรียบร้อย"
        }
    }

    fun saveCommsApiConfig(
        lineToken: String,
        lineTargetUserId: String,
        fbPageToken: String,
        fbRecipientId: String,
        emailFrom: String,
        emailWebhookUrl: String
    ) {
        viewModelScope.launch {
            prefsRepo.saveCommsApiConfig(
                lineToken, lineTargetUserId, fbPageToken, fbRecipientId, emailFrom, emailWebhookUrl
            )
            _statusBannerMessage.value = "บันทึกข้อมูลเชื่อมต่อเอพีไอเรียบร้อย"
        }
    }

    fun triggerManualCloudBackup() {
        viewModelScope.launch {
            syncSettingsToCloud(sendNotification = true)
        }
    }

    fun sendTestNotification() {
        val prefs = preferences.value
        val sent = notificationHelper.sendNotification(
            channelId = NotificationChannels.TASKS,
            title = "ทดสอบการแจ้งเตือนแบบเรียลไทม์",
            body = "ระบบแจ้งเตือนของ คู่คิด เอไอ พร้อมทำงานตามการตั้งค่าของคุณครับ",
            respectQuietHours = false,
            quietStartHour = prefs.quietStartHour,
            quietEndHour = prefs.quietEndHour
        )
        _statusBannerMessage.value = if (sent) {
            "ส่งการแจ้งเตือนทดสอบแล้ว"
        } else {
            "กรุณาอนุญาตสิทธิ์การแจ้งเตือนก่อนครับ"
        }
    }

    private fun markBackupSynced() {
        val timeStr = SimpleDateFormat("HH:mm:ss น.", Locale("th", "TH")).format(Date())
        _backupStatusMessage.value = "สำรองคลาวด์อัตโนมัติล่าสุด $timeStr"
    }

    private suspend fun syncSettingsToCloud(sendNotification: Boolean = false) {
        val prefs = preferences.value
        val timeStr = SimpleDateFormat("HH:mm น.", Locale("th", "TH")).format(Date())
        val label = "ซิงค์คลาวด์ล่าสุด $timeStr"
        val res = cloudRepo.syncUserSettings(
            userId = currentUserId,
            displayName = userDisplayName,
            offlinePreferred = prefs.offlineModeManual,
            voiceAutoLoop = prefs.voiceAutoLoop,
            notifyTasks = prefs.notifyTasks,
            notifyNews = prefs.notifyNews,
            notifyComms = prefs.notifyComms,
            notifyBackup = prefs.notifyBackup,
            quietStartHour = prefs.quietStartHour,
            quietEndHour = prefs.quietEndHour,
            lastBackupLabel = label
        )
        res.onSuccess {
            _backupStatusMessage.value = label
            if (sendNotification && prefs.notifyBackup) {
                notificationHelper.sendNotification(
                    channelId = NotificationChannels.BACKUP,
                    title = "สำรองข้อมูลคลาวด์สำเร็จ",
                    body = "บันทึกงาน แชท สื่อ และการตั้งค่าเรียบร้อย ($timeStr)",
                    quietStartHour = prefs.quietStartHour,
                    quietEndHour = prefs.quietEndHour
                )
            }
        }.onFailure { err ->
            _statusBannerMessage.value = err.localizedMessage ?: "สำรองคลาวด์ไม่สำเร็จ"
        }
    }

    override fun onCleared() {
        super.onCleared()
        mediaController.release()
        voiceController.release()
    }
}
