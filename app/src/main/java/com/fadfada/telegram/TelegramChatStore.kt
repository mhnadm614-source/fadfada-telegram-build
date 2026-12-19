package com.fadfada.telegram

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import android.content.Context
import java.io.IOException

internal data class TelegramChatItem(
    val id: Long, val title: String, val preview: String, val unread: Int,
    val order: Long, val kind: String, val isBot: Boolean = false, val isArchived: Boolean = false,
    val canSendMessages: Boolean = true, val canSendPhotos: Boolean = true,
    val canSendVideos: Boolean = true, val canSendAudios: Boolean = true,
    val canSendDocuments: Boolean = true, val sendRestriction: String = "",
    val permissionsResolved: Boolean = false
)
internal data class TelegramContactItem(val id: Long, val title: String, val username: String = "", val phone: String = "")
internal data class TelegramProfile(val id: Long, val name: String, val username: String = "", val phone: String = "", val premium: Boolean = false)
internal data class DeletedMessageRecord(val chatId: Long, val messageId: Long, val date: Int, val isOutgoing: Boolean, val mediaAvailable: Boolean = false)

internal object TelegramChatStore {
    @Volatile private var appContext: Context? = null
    @Volatile private var activeArchiveAccountId: Long? = null

    fun configureMediaArchive(context: Context) {
        appContext = context.applicationContext
        activeArchiveAccountId = null
        deletedMessages.value = emptyList()
    }

    private fun decodeDeletedMessages(saved: String): List<DeletedMessageRecord> =
        saved.lineSequence().mapNotNull { line ->
            val fields = line.split(",")
            if (fields.size !in 4..5) null else runCatching {
                DeletedMessageRecord(fields[0].toLong(), fields[1].toLong(), fields[2].toInt(),
                    fields[3].toBoolean(), fields.getOrNull(4)?.toBoolean() ?: false)
            }.getOrNull()
        }.toList().takeLast(2000)

    private fun loadDeletedMessagesForAccount(accountId: Long) {
        val context = appContext ?: return
        val preferences = context.getSharedPreferences("fadfada_deleted_messages", Context.MODE_PRIVATE)
        val accountKey = "records_account_$accountId"
        val accountData = preferences.getString(accountKey, null)
        val legacyData = preferences.getString("records", null)
        // Legacy records contain no Telegram account ID. Never assign them to
        // whichever account happens to sign in first: quarantine them instead.
        if (!legacyData.isNullOrBlank()) {
            preferences.edit()
                .putString("records_legacy_unassigned", legacyData)
                .remove("records")
                .apply()
            quarantineLegacyMedia()
        }
        deletedMessages.value = decodeDeletedMessages(accountData.orEmpty())
        activeArchiveAccountId = accountId
    }

    private fun quarantineLegacyMedia() {
        val context = appContext ?: return
        val legacy = File(context.filesDir, "media-archive/group-channel-media")
        if (!legacy.isDirectory) return
        // The old archive had no account namespace, so its ownership cannot
        // be established safely. Preserve it outside every account's gallery.
        val destination = File(context.filesDir, "media-archive/legacy-unassigned")
        if (!destination.exists() && !destination.mkdirs()) return
        legacy.listFiles()?.filter { it.isFile }?.forEach { source ->
            val target = File(destination, source.name)
            if (!target.exists()) source.renameTo(target)
        }
        legacy.delete()
    }

    private fun persistDeletedMessages() {
        val context = appContext ?: return
        val accountId = activeArchiveAccountId ?: return
        val value = deletedMessages.value.takeLast(2000).joinToString("\n") {
            "${it.chatId},${it.messageId},${it.date},${it.isOutgoing},${it.mediaAvailable}"
        }
        context.getSharedPreferences("fadfada_deleted_messages", Context.MODE_PRIVATE)
            .edit().putString("records_account_$accountId", value).apply()
    }

    private fun autoDownloadArchiveMedia(message: TdApi.Message) {
        val context = appContext ?: return
        if (!message.canBeSaved) return
        val chatKind = synchronized(this) { values[message.chatId]?.kind }
        if (chatKind != "مجموعات" && chatKind != "قنوات") return
        val enabled = context.getSharedPreferences("fadfada_settings", Context.MODE_PRIVATE)
            .getBoolean("retain_downloaded_group_channel_photos", false)
        if (!enabled || mediaFile(message) == null) return
        // The user explicitly enabled this option. Download only media TDLib
        // marks as saveable; downloadMedia applies the same guard again.
        downloadMedia(message)
    }

    private fun retainDownloadedGroupChannelMedia(message: TdApi.Message, file: TdApi.File) {
        val context = appContext ?: return
        // Keep only media Telegram explicitly marks as saveable. This is a local
        // retention copy, not a mechanism for bypassing protected-content rules.
        if (!message.canBeSaved || mediaFile(message)?.id != file.id) return
        val chatKind = synchronized(this) { values[message.chatId]?.kind }
        if (chatKind != "مجموعات" && chatKind != "قنوات") return
        val preferences = context.getSharedPreferences("fadfada_settings", Context.MODE_PRIVATE)
        if (!preferences.getBoolean("retain_downloaded_group_channel_photos", false)) return
        val sourcePath = file.local?.path?.takeIf { it.isNotBlank() } ?: return
        val accountId = activeArchiveAccountId ?: return
        ioScope.launch {
            try {
                val source = File(sourcePath)
                if (!source.isFile || !source.canRead()) return@launch
                val content = message.content
                val originalName = when (content) {
                    is TdApi.MessageDocument -> content.document.fileName
                    is TdApi.MessageAudio -> content.audio.fileName
                    else -> ""
                }
                val fallbackExtension = when (content) {
                    is TdApi.MessagePhoto -> "jpg"
                    is TdApi.MessageVideo, is TdApi.MessageVideoNote -> "mp4"
                    is TdApi.MessageAnimation -> "mp4"
                    is TdApi.MessageAudio -> "m4a"
                    is TdApi.MessageVoiceNote -> "ogg"
                    is TdApi.MessageSticker -> "webp"
                    is TdApi.MessageDocument -> File(originalName).extension.ifBlank { "bin" }
                    else -> "bin"
                }
                val extension = source.extension.takeIf { it.isNotBlank() } ?: fallbackExtension
                val safeExtension = extension.lowercase().filter { it.isLetterOrDigit() }.take(8).ifBlank { "bin" }
                val archive = File(context.filesDir, "media-archive/account_$accountId/group-channel-media")
                if (!archive.exists() && !archive.mkdirs()) return@launch
                val target = File(archive, "chat_${message.chatId}_message_${message.id}_${file.id}.$safeExtension")
                if (!target.exists()) {
                    source.inputStream().use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                // A download may finish after the user switches Telegram accounts.
                // Never let its completion mutate the newly active account's deleted-message list.
                synchronized(this@TelegramChatStore) {
                    if (activeArchiveAccountId == accountId) {
                        val recordIndex = deletedMessages.value.indexOfFirst {
                            it.chatId == message.chatId && it.messageId == message.id
                        }
                        if (recordIndex >= 0) {
                            deletedMessages.value = deletedMessages.value.toMutableList().also {
                                it[recordIndex] = it[recordIndex].copy(mediaAvailable = true)
                            }
                            persistDeletedMessages()
                        }
                    }
                }
            } catch (_: IOException) {
                // A failed local copy must not interrupt Telegram downloads or chat rendering.
            } catch (_: SecurityException) {
                // Respect Android storage restrictions; never attempt a protected-media bypass.
            }
        }
    }

    private fun retainCompletedMediaForMessage(message: TdApi.Message, fileId: Int) {
        val media = mediaFile(message) ?: return
        if (media.id == fileId) {
            val completed = mediaFiles.value[fileId] ?: media
            if (completed.local?.isDownloadingCompleted == true) retainDownloadedGroupChannelMedia(message, completed)
        }
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val chats = mutableStateOf<List<TelegramChatItem>>(emptyList())
    val syncStatus = mutableStateOf("لم تبدأ مزامنة المحادثات بعد")
    val selectedChat = mutableStateOf<TelegramChatItem?>(null)
    val messages = mutableStateOf<List<TdApi.Message>>(emptyList())
    val deletedMessages = mutableStateOf<List<DeletedMessageRecord>>(emptyList())

    internal fun archivedMediaFile(record: DeletedMessageRecord): File? {
        val context = appContext ?: return null
        val accountId = activeArchiveAccountId ?: return null
        val scopedDirectory = File(context.filesDir, "media-archive/account_$accountId/group-channel-media")
        val prefix = "chat_${record.chatId}_message_${record.messageId}_"
        return scopedDirectory.listFiles()?.firstOrNull { it.isFile && it.name.startsWith(prefix) }
    }

    internal fun archivedMediaCategory(record: DeletedMessageRecord): String {
        val extension = archivedMediaFile(record)?.extension?.lowercase().orEmpty()
        return when (extension) {
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "tgs" -> "صور"
            "mp4", "m4v", "mov", "webm", "mkv", "3gp" -> "فيديو"
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr" -> "صوت"
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "zip", "rar", "7z" -> "ملفات"
            else -> if (extension.isNotBlank() && extension != "bin") "ملفات" else "أخرى"
        }
    }

    internal fun archivedMediaStats(): Pair<Int, Long> {
        val context = appContext ?: return 0 to 0L
        val accountId = activeArchiveAccountId ?: return 0 to 0L
        val directory = File(context.filesDir, "media-archive/account_$accountId/group-channel-media")
        val files = directory.listFiles()?.filter { it.isFile } ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }
    val historyStatus = mutableStateOf("")
    val historyLoading = mutableStateOf(false)
    val loadingOlder = mutableStateOf(false)
    val historyHasMore = mutableStateOf(false)
    val contacts = mutableStateOf<List<TelegramContactItem>>(emptyList())
    val currentProfile = mutableStateOf<TelegramProfile?>(null)
    val profileStatus = mutableStateOf("لم يتم تحميل الملف الشخصي بعد")
    val contactsStatus = mutableStateOf("لم يتم تحميل جهات الاتصال بعد")
    val sendingStatus = mutableStateOf("")
    val searchResults = mutableStateOf<List<TelegramChatItem>>(emptyList())
    val searchStatus = mutableStateOf("")
    val mediaFiles = mutableStateOf<Map<Int, TdApi.File>>(emptyMap())
    private val requestedMediaIds = mutableSetOf<Int>()
    private val deletedMessageSources = linkedMapOf<Pair<Long, Long>, TdApi.Message>()
    private var searchRequestId = 0L
    private var historyRequestId = 0L
    private var syncRequestId = 0L
    private var contactsRequestId = 0L
    private var profileRequestId = 0L
    private var clientGeneration = 0L
    private var client: Client? = null
    private val values = linkedMapOf<Long, TelegramChatItem>()

    @Synchronized fun attach(active: Client?) {
        clientGeneration += 1
        syncRequestId += 1
        contactsRequestId += 1
        historyRequestId += 1
        searchRequestId += 1
        client = active
        // A newly attached TDLib client may represent a different Telegram
        // account. Clear account-owned state before any asynchronous reload.
        profileRequestId += 1
        activeArchiveAccountId = null
        deletedMessages.value = emptyList()
        deletedMessageSources.clear()
        currentProfile.value = null
        values.clear()
        chats.value = emptyList()
        selectedChat.value = null
        messages.value = emptyList()
        contacts.value = emptyList()
        searchResults.value = emptyList()
        mediaFiles.value = emptyMap()
        requestedMediaIds.clear()
        if (active == null) {
            // Drop account-scoped UI data when the TDLib session closes. This
            // prevents a later login from briefly exposing the previous account.
            values.clear()
            permissionSnapshots.clear()
            activeArchiveAccountId = null
            deletedMessages.value = emptyList()
            deletedMessageSources.clear()
            chats.value = emptyList()
            selectedChat.value = null
            messages.value = emptyList()
            historyStatus.value = ""
            historyLoading.value = false
            loadingOlder.value = false
            historyHasMore.value = false
            contacts.value = emptyList()
            currentProfile.value = null
            profileStatus.value = "اتصال Telegram غير متاح"
            searchResults.value = emptyList()
            searchStatus.value = ""
            mediaFiles.value = emptyMap()
            requestedMediaIds.clear()
            sendingStatus.value = ""
            syncStatus.value = "اتصال Telegram غير متاح"
            contactsStatus.value = "اتصال Telegram غير متاح"
            return
        }
        val requestId = synchronized(this) { syncRequestId += 1; contactsRequestId += 1; syncRequestId }
        val contactsId = synchronized(this) { contactsRequestId }
        syncStatus.value = "جارٍ مزامنة المحادثات والقائمة المؤرشفة…"
        loadChatList(active, TdApi.ChatListMain(), false, requestId)
        loadChatList(active, TdApi.ChatListArchive(), true, requestId)
        loadContacts(active, contactsId)
        loadCurrentProfile(active)
    }

    fun refreshProfile() {
        val active = client
        if (active == null) {
            profileStatus.value = "اتصال Telegram غير متاح."
            return
        }
        loadCurrentProfile(active)
    }

    private fun loadCurrentProfile(active: Client) {
        val requestId = synchronized(this) { profileRequestId += 1; profileRequestId }
        profileStatus.value = "جارٍ تحميل الملف الشخصي…"
        active.send(TdApi.GetMe()) { result ->
            if (client !== active || synchronized(this) { requestId != profileRequestId }) return@send
            if (result is TdApi.User) {
                val name = listOf(result.firstName, result.lastName).filter { it.isNotBlank() }.joinToString(" ")
                currentProfile.value = TelegramProfile(
                    id = result.id,
                    name = name.ifBlank { "مستخدم Telegram" },
                    username = result.usernames?.activeUsernames?.firstOrNull().orEmpty(),
                    phone = result.phoneNumber,
                    premium = result.isPremium
                )
                loadDeletedMessagesForAccount(result.id)
                profileStatus.value = "تم تحميل بيانات حسابك من Telegram."
            } else {
                currentProfile.value = null
                profileStatus.value = if (result is TdApi.Error) "تعذر تحميل الملف الشخصي: ${result.message}" else "تعذر تحميل بيانات الحساب."
            }
        }
    }

    fun retry() {
        val active = client
        if (active == null) {
            syncStatus.value = "اتصال Telegram غير متاح. تحقق من ربط الحساب."
            return
        }
        val requestId = synchronized(this) { syncRequestId += 1; contactsRequestId += 1; syncRequestId }
        val contactsId = synchronized(this) { contactsRequestId }
        syncStatus.value = "جارٍ إعادة مزامنة المحادثات…"
        loadChatList(active, TdApi.ChatListMain(), false, requestId)
        loadChatList(active, TdApi.ChatListArchive(), true, requestId)
        loadContacts(active, contactsId)
    }

    private fun loadChatList(active: Client, list: TdApi.ChatList, archived: Boolean, requestId: Long) {
        fun isCurrentSync() = synchronized(this) { requestId == syncRequestId }
        fun finishLoadingList() {
            active.send(TdApi.GetChats(list, 1000)) { response ->
                if (!isCurrentSync()) return@send
                when (response) {
                    is TdApi.Chats -> {
                        if (response.chatIds.isEmpty()) {
                            syncStatus.value = "تمت المزامنة: " + chats.value.size + " محادثة"
                        } else {
                            val remaining = java.util.concurrent.atomic.AtomicInteger(response.chatIds.size)
                            response.chatIds.forEach { id ->
                                active.send(TdApi.GetChat(id)) { result ->
                                    if (!isCurrentSync()) return@send
                                    when (result) {
                                        is TdApi.Chat -> put(result, archived)
                                        is TdApi.Error -> syncStatus.value = "تعذر تحميل محادثة ($id): " + result.message
                                    }
                                    if (remaining.decrementAndGet() == 0) {
                                        syncStatus.value = "اكتملت مزامنة القائمة: " + chats.value.size + " محادثة"
                                    }
                                }
                            }
                            syncStatus.value = "جارٍ تجهيز " + response.chatIds.size + " محادثة…"
                        }
                    }
                    is TdApi.Error -> syncStatus.value = "فشل جلب القائمة: " + response.message + " (" + response.code + ")"
                    else -> syncStatus.value = "استجابة غير متوقعة من Telegram."
                }
            }
        }
        fun loadNextPage(page: Int) {
            active.send(TdApi.LoadChats(list, 100)) { result ->
                if (!isCurrentSync()) return@send
                when (result) {
                    is TdApi.Error -> {
                        if (result.code == 404 || page >= 29) finishLoadingList()
                        else syncStatus.value = "تعذر تحميل المزيد من المحادثات: " + result.message
                    }
                    else -> if (page >= 29) finishLoadingList() else loadNextPage(page + 1)
                }
            }
        }
        loadNextPage(0)
    }

    private fun loadContacts(active: Client, requestId: Long) {
        fun isCurrentContacts() = synchronized(this) { requestId == contactsRequestId }
        contactsStatus.value = "جارٍ تحميل جهات الاتصال…"
        active.send(TdApi.GetContacts()) { response ->
            if (!isCurrentContacts()) return@send
            when (response) {
                is TdApi.Users -> {
                    if (response.userIds.isEmpty()) {
                        contacts.value = emptyList()
                        contactsStatus.value = "لا توجد جهات اتصال محفوظة في حساب Telegram."
                    } else {
                        val found = java.util.concurrent.ConcurrentHashMap<Long, TelegramContactItem>()
                        val remaining = java.util.concurrent.atomic.AtomicInteger(response.userIds.size)
                        response.userIds.forEach { userId ->
                            active.send(TdApi.GetUser(userId)) { userResult ->
                                if (!isCurrentContacts()) return@send
                                if (userResult is TdApi.User) {
                                    val username = userResult.usernames?.activeUsernames?.firstOrNull().orEmpty()
                                    val title = listOf(userResult.firstName, userResult.lastName)
                                        .filter { it.isNotBlank() }.joinToString(" ")
                                        .ifBlank { userResult.phoneNumber.ifBlank { "مستخدم Telegram" } }
                                    found[userId] = TelegramContactItem(userId, title, username, userResult.phoneNumber)
                                    contacts.value = found.values.sortedBy { it.title.lowercase() }
                                }
                                if (remaining.decrementAndGet() == 0) {
                                    contactsStatus.value = if (found.isEmpty()) {
                                        "تعذر تحميل بيانات جهات الاتصال."
                                    } else {
                                        "تم تحميل " + found.size + " من " + response.userIds.size + " جهة اتصال"
                                    }
                                }
                            }
                        }
                    }
                }
                is TdApi.Error -> contactsStatus.value = "تعذر تحميل جهات الاتصال: " + response.message
                else -> contactsStatus.value = "استجابة غير متوقعة عند تحميل جهات الاتصال."
            }
        }
    }

    fun searchChats(query: String) {
        val term = query.trim()
        val requestId = synchronized(this) {
            searchRequestId += 1
            searchResults.value = emptyList()
            searchStatus.value = if (term.length >= 2) "جارٍ البحث…" else ""
            searchRequestId
        }
        if (term.length < 2) return
        val active = client
        if (active == null) {
            if (requestId == synchronized(this) { searchRequestId }) {
                searchStatus.value = "اربط حساب Telegram أولاً لإجراء البحث."
            }
            return
        }
        active.send(TdApi.SearchChats(term, null, 50)) { response ->
            if (requestId != synchronized(this) { searchRequestId }) return@send
            when (response) {
                is TdApi.Chats -> {
                    if (response.chatIds.isEmpty()) {
                        searchResults.value = emptyList()
                        searchStatus.value = "لا توجد نتائج مطابقة."
                    } else {
                        val found = java.util.concurrent.ConcurrentHashMap<Long, TelegramChatItem>()
                        val remaining = java.util.concurrent.atomic.AtomicInteger(response.chatIds.size)
                        response.chatIds.forEach { id ->
                            active.send(TdApi.GetChat(id)) { chatResult ->
                                if (chatResult is TdApi.Chat) {
                                    val type = chatResult.type
                                    val kind = when (type) {
                                        is TdApi.ChatTypePrivate, is TdApi.ChatTypeSecret -> "شخصية"
                                        is TdApi.ChatTypeBasicGroup -> "مجموعات"
                                        is TdApi.ChatTypeSupergroup -> if (type.isChannel) "قنوات" else "مجموعات"
                                        else -> "قنوات"
                                    }
                                    var item = TelegramChatItem(
                                        chatResult.id, chatResult.title, preview(chatResult.lastMessage),
                                        chatResult.unreadCount,
                                        chatResult.positions.filter { it.list is TdApi.ChatListMain }.maxOfOrNull { it.order } ?: 0L,
                                        kind, false,
                                        chatResult.positions.any { it.list is TdApi.ChatListArchive && it.order > 0L }
                                    )
                                    found[id] = item
                                    if (type is TdApi.ChatTypePrivate) {
                                        active.send(TdApi.GetUser(type.userId)) { userResult ->
                                            if (userResult is TdApi.User && userResult.type is TdApi.UserTypeBot) {
                                                found[id]?.let { found[id] = it.copy(isBot = true) }
                                            }
                                            if (remaining.decrementAndGet() == 0 &&
                                                requestId == synchronized(this) { searchRequestId }
                                            ) {
                                                searchResults.value = found.values.sortedBy { it.title.lowercase() }
                                                searchStatus.value = if (found.isEmpty()) "لا توجد نتائج مطابقة." else "تم العثور على ${found.size} نتيجة."
                                            }
                                        }
                                    } else if (remaining.decrementAndGet() == 0 &&
                                        requestId == synchronized(this) { searchRequestId }
                                    ) {
                                        searchResults.value = found.values.sortedBy { it.title.lowercase() }
                                        searchStatus.value = if (found.isEmpty()) "لا توجد نتائج مطابقة." else "تم العثور على ${found.size} نتيجة."
                                    }
                                } else if (remaining.decrementAndGet() == 0 &&
                                    requestId == synchronized(this) { searchRequestId }
                                ) {
                                    searchResults.value = found.values.sortedBy { it.title.lowercase() }
                                    searchStatus.value = if (found.isEmpty()) "لا توجد نتائج مطابقة." else "تم العثور على ${found.size} نتيجة."
                                }
                            }
                        }
                    }
                }
                is TdApi.Error -> searchStatus.value = "تعذر البحث: ${response.message}"
                else -> searchStatus.value = "استجابة غير متوقعة أثناء البحث."
            }
        }
    }

    fun openChat(chat: TelegramChatItem) {
        val active = client
        val requestId = synchronized(this) {
            historyRequestId += 1
            historyRequestId
        }
        selectedChat.value?.let { previous ->
            if (previous.id != chat.id) active?.send(TdApi.CloseChat(previous.id)) { }
        }
        selectedChat.value = chat
        messages.value = emptyList()
        historyLoading.value = true
        loadingOlder.value = false
        historyHasMore.value = true
        historyStatus.value = "جارٍ تحميل الرسائل…"
        if (active == null) {
            historyLoading.value = false
            historyStatus.value = "اتصال Telegram غير متاح حالياً."
            return
        }
        refreshSendPermissions(chat, active)
        active.send(TdApi.OpenChat(chat.id)) { }
        active.send(TdApi.GetChatHistory(chat.id, 0L, 0, 100, false)) { response ->
            val isCurrent = synchronized(this) { requestId == historyRequestId } &&
                selectedChat.value?.id == chat.id
            if (!isCurrent) return@send
            historyLoading.value = false
            when (response) {
                is TdApi.Messages -> {
                    messages.value = response.messages.sortedWith(compareBy<TdApi.Message> { it.date }.thenBy { it.id })
                    response.messages.forEach { autoDownloadArchiveMedia(it) }
                    historyHasMore.value = response.messages.size >= 100
                    if (response.messages.isNotEmpty()) {
                        active.send(TdApi.ViewMessages(chat.id, response.messages.map { it.id }.toLongArray(), null, false)) { }
                    }
                    historyStatus.value = if (response.messages.isEmpty()) "لا توجد رسائل في هذه المحادثة." else "تم تحميل " + response.messages.size + " رسالة"
                }
                is TdApi.Error -> historyStatus.value = "تعذر تحميل الرسائل (" + response.code + "): " + response.message
                else -> historyStatus.value = "استجابة غير متوقعة من Telegram."
            }
        }
    }

    private fun refreshSendPermissions(chat: TelegramChatItem, active: Client) {
        if (chat.kind == "شخصية") {
            updateSendPermissions(chat.id, true, true, true, true, true, "")
            return
        }
        active.send(TdApi.GetMe()) meCallback@ { meResult ->
            if (selectedChat.value?.id != chat.id) return@meCallback
            val me = meResult as? TdApi.User
            if (me == null) {
                val channel = chat.kind == "قنوات"
                updateSendPermissions(chat.id, !channel, !channel, !channel, !channel, !channel,
                    if (channel) "هذه قناة ولا تتوفر بيانات صلاحية النشر حالياً." else "")
                return@meCallback
            }
            active.send(TdApi.GetChatMember(chat.id, TdApi.MessageSenderUser(me.id))) memberCallback@ { memberResult ->
                if (selectedChat.value?.id != chat.id) return@memberCallback
                val status = (memberResult as? TdApi.ChatMember)?.status
                val isChannel = chat.kind == "قنوات"
                val allowAll = status is TdApi.ChatMemberStatusCreator ||
                    (status is TdApi.ChatMemberStatusAdministrator &&
                        (!isChannel || status.rights.canPostMessages))
                if (allowAll) {
                    updateSendPermissions(chat.id, true, true, true, true, true, "")
                    return@memberCallback
                }
                val permissions = when (status) {
                    is TdApi.ChatMemberStatusRestricted -> status.permissions
                    is TdApi.ChatMemberStatusMember -> if (isChannel) null else chatPermissions(chat.id)
                    else -> if (isChannel) null else chatPermissions(chat.id)
                }
                if (permissions == null) {
                    updateSendPermissions(chat.id, false, false, false, false, false,
                        if (isChannel) "هذه قناة للمتابعة؛ لا تملك صلاحية نشر الرسائل فيها." else "لا تملك صلاحية الإرسال في هذه المحادثة.")
                } else {
                    val textAllowed = permissions.canSendBasicMessages
                    val photosAllowed = permissions.canSendPhotos
                    val videosAllowed = permissions.canSendVideos
                    val audiosAllowed = permissions.canSendAudios
                    val documentsAllowed = permissions.canSendDocuments
                    val anyAllowed = textAllowed || photosAllowed || videosAllowed || audiosAllowed || documentsAllowed
                    updateSendPermissions(chat.id, textAllowed, photosAllowed, videosAllowed, audiosAllowed,
                        documentsAllowed, if (anyAllowed) "" else "لا تملك صلاحية إرسال الرسائل أو الوسائط في هذه المحادثة.")
                }
            }
        }
    }

    private fun chatPermissions(chatId: Long): TdApi.ChatPermissions? =
        synchronized(this) { values[chatId] }?.let { item ->
            // The permissions are refreshed from TDLib chat updates and retained on the item.
            permissionSnapshots[chatId]
        }

    private val permissionSnapshots = mutableMapOf<Long, TdApi.ChatPermissions>()

    @Synchronized private fun updateSendPermissions(
        chatId: Long, text: Boolean, photos: Boolean, videos: Boolean, audios: Boolean,
        documents: Boolean, restriction: String
    ) {
        val current = values[chatId] ?: return
        val updated = current.copy(
            canSendMessages = text, canSendPhotos = photos, canSendVideos = videos,
            canSendAudios = audios, canSendDocuments = documents, sendRestriction = restriction,
            permissionsResolved = true
        )
        values[chatId] = updated
        if (selectedChat.value?.id == chatId) selectedChat.value = updated
        publish()
    }

    fun loadOlderMessages() {
        val chat = selectedChat.value ?: return
        val active = client ?: return
        if (!historyHasMore.value || loadingOlder.value) return
        val oldest = messages.value.firstOrNull() ?: return
        val requestId = synchronized(this) { historyRequestId }
        loadingOlder.value = true
        active.send(TdApi.GetChatHistory(chat.id, oldest.id, 0, 100, false)) { response ->
            val isCurrent = synchronized(this) { requestId == historyRequestId } &&
                selectedChat.value?.id == chat.id
            if (!isCurrent) return@send
            loadingOlder.value = false
            when (response) {
                is TdApi.Messages -> {
                    val current = messages.value
                    val knownIds = current.map { it.id }.toHashSet()
                    val older = response.messages.filterNot { it.id in knownIds }
                    if (older.isEmpty()) {
                        historyHasMore.value = false
                    } else {
                        messages.value = (older + current).sortedWith(compareBy<TdApi.Message> { it.date }.thenBy { it.id })
                        older.forEach { autoDownloadArchiveMedia(it) }
                        historyHasMore.value = response.messages.size >= 100
                        active.send(TdApi.ViewMessages(chat.id, older.map { it.id }.toLongArray(), null, false)) { }
                    }
                }
                is TdApi.Error -> historyStatus.value = "تعذر تحميل الرسائل الأقدم: " + response.message
                else -> historyStatus.value = "تعذر تحميل المزيد من الرسائل."
            }
        }
    }

    fun openPrivateChat(userId: Long, onReady: (TelegramChatItem?) -> Unit = {}) {
        val active = client
        if (active == null) {
            contactsStatus.value = "اتصال Telegram غير متاح حالياً."
            onReady(null)
            return
        }
        active.send(TdApi.CreatePrivateChat(userId, false)) { result ->
            if (result is TdApi.Chat) {
                put(result, false)
                val item = chats.value.firstOrNull { it.id == result.id }
                if (item != null) openChat(item)
                onReady(item)
            } else {
                contactsStatus.value = if (result is TdApi.Error) "تعذر فتح المحادثة: " + result.message else "تعذر فتح المحادثة."
                onReady(null)
            }
        }
    }

    fun openSavedMessages() {
        val active = client
        if (active == null) {
            syncStatus.value = "اتصال Telegram غير متاح."
            return
        }
        active.send(TdApi.GetMe()) { userResult ->
            if (userResult is TdApi.User) {
                active.send(TdApi.CreatePrivateChat(userResult.id, false)) { chatResult ->
                    if (chatResult is TdApi.Chat) {
                        put(chatResult, false)
                        val item = chats.value.firstOrNull { it.id == chatResult.id }
                        if (item != null) openChat(item)
                    } else {
                        syncStatus.value = if (chatResult is TdApi.Error) "تعذر فتح الرسائل المحفوظة: " + chatResult.message else "تعذر فتح الرسائل المحفوظة."
                    }
                }
            } else {
                syncStatus.value = if (userResult is TdApi.Error) "تعذر تحديد حسابك: " + userResult.message else "تعذر تحديد حساب Telegram."
            }
        }
    }

    fun createChat(title: String, isChannel: Boolean, description: String = "") {
        val active = client
        val name = title.trim()
        if (active == null) {
            syncStatus.value = "اتصال Telegram غير متاح."
            return
        }
        if (name.length !in 1..128) {
            syncStatus.value = "يجب أن يكون الاسم بين حرف واحد و128 حرفاً."
            return
        }
        syncStatus.value = if (isChannel) "جارٍ إنشاء القناة…" else "جارٍ إنشاء المجموعة…"
        if (isChannel) {
            active.send(TdApi.CreateNewSupergroupChat(name, false, true, description.take(255), null, 0, false)) { result ->
                when (result) {
                    is TdApi.Chat -> {
                        put(result, false)
                        syncStatus.value = "تم إنشاء القناة بنجاح."
                    }
                    is TdApi.Error -> syncStatus.value = "تعذر إنشاء القناة: " + result.message
                    else -> syncStatus.value = "استجابة غير متوقعة عند إنشاء القناة."
                }
            }
        } else {
            active.send(TdApi.CreateNewBasicGroupChat(longArrayOf(), name, 0)) { result ->
                when (result) {
                    is TdApi.CreatedBasicGroupChat -> active.send(TdApi.GetChat(result.chatId)) { chatResult ->
                        if (chatResult is TdApi.Chat) {
                            put(chatResult, false)
                            syncStatus.value = "تم إنشاء المجموعة بنجاح."
                        } else {
                            syncStatus.value = if (chatResult is TdApi.Error) "تم الإنشاء لكن تعذر تحميل المجموعة: " + chatResult.message else "تم الإنشاء لكن تعذر تحميل بيانات المجموعة."
                        }
                    }
                    is TdApi.Error -> syncStatus.value = "تعذر إنشاء المجموعة: " + result.message
                    else -> syncStatus.value = "استجابة غير متوقعة عند إنشاء المجموعة."
                }
            }
        }
    }

    fun sendAttachment(context: Context, uri: Uri, caption: String = "", onSent: () -> Unit = {}) {
        val chat = selectedChat.value
        val active = client
        if (chat == null || active == null) {
            sendingStatus.value = "افتح محادثة متصلة أولاً."
            return
        }
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val allowed = when {
            mime.startsWith("image/") -> chat.canSendPhotos
            mime.startsWith("video/") -> chat.canSendVideos
            mime.startsWith("audio/") -> chat.canSendAudios
            else -> chat.canSendDocuments
        }
        if (!allowed) {
            sendingStatus.value = "لا تملك صلاحية إرسال هذا النوع من الملفات في هذه المحادثة."
            return
        }
        val targetChatId = chat.id
        sendingStatus.value = "جارٍ تجهيز الملف للإرسال…"
        ioScope.launch {
            try {
                val resolver = context.contentResolver
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }?.takeIf { it.isNotBlank() } ?: "attachment"
                val safeName = displayName.substringAfterLast('/').substringAfterLast('\\')
                    .replace(Regex("[^A-Za-z0-9._ -]"), "_").take(100).ifBlank { "attachment" }
                val directory = File(context.cacheDir, "tdlib-outgoing").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
                directory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
                val target = File(directory, "${System.currentTimeMillis()}_${safeName}")
                val input = resolver.openInputStream(uri) ?: throw IllegalStateException("تعذر فتح الملف المحدد.")
                input.use { source -> target.outputStream().use { output -> source.copyTo(output) } }
                if (!target.isFile || target.length() == 0L) {
                    target.delete()
                    throw IllegalStateException("الملف فارغ أو تعذر قراءته.")
                }
                val formattedCaption = TdApi.FormattedText(caption.trim(), emptyArray())
                val inputFile = TdApi.InputFileLocal(target.absolutePath)
                val messageContent: TdApi.InputMessageContent = when {
                    mime.startsWith("image/") && mime != "image/gif" -> {
                        val photo = TdApi.InputPhoto(inputFile, null, null, intArrayOf(), 0, 0)
                        TdApi.InputMessagePhoto(photo, formattedCaption, false, null, false)
                    }
                    mime.startsWith("video/") -> {
                        val video = TdApi.InputVideo(
                            inputFile, null, null, 0, intArrayOf(), 0, 0, 0, true
                        )
                        TdApi.InputMessageVideo(video, formattedCaption, false, null, false)
                    }
                    mime.startsWith("audio/") -> {
                        val audio = TdApi.InputAudio(inputFile, null, 0, safeName, "")
                        TdApi.InputMessageAudio(audio, formattedCaption)
                    }
                    else -> {
                        val document = TdApi.InputDocument(inputFile, null, false)
                        TdApi.InputMessageDocument(document, formattedCaption)
                    }
                }
                active.send(TdApi.SendMessage(targetChatId, null, null, null, null, messageContent)) { result ->
                    if (selectedChat.value?.id != targetChatId) return@send
                    when (result) {
                        is TdApi.Message -> {
                            sendingStatus.value = "تم إرسال الملف"
                            messages.value = (messages.value.filterNot { it.id == result.id } + result)
                                .sortedWith(compareBy<TdApi.Message> { it.date }.thenBy { it.id })
                            onSent()
                        }
                        is TdApi.Error -> sendingStatus.value = "تعذر إرسال الملف: " + result.message
                        else -> sendingStatus.value = "لم تصل استجابة واضحة عند إرسال الملف."
                    }
                }
            } catch (error: Exception) {
                if (selectedChat.value?.id == targetChatId) {
                    sendingStatus.value = "تعذر تجهيز الملف: " + (error.message ?: "خطأ غير معروف")
                }
            }
        }
    }

    fun sendText(text: String, onSent: () -> Unit = {}) {
        val chat = selectedChat.value ?: return
        if (!chat.canSendMessages) {
            sendingStatus.value = chat.sendRestriction.ifBlank { "لا تملك صلاحية إرسال الرسائل هنا." }
            return
        }
        val body = text.trim()
        if (body.isEmpty()) return
        val active = client
        if (active == null) {
            sendingStatus.value = "اتصال Telegram غير متاح."
            return
        }
        sendingStatus.value = "جارٍ الإرسال…"
        val targetChatId = chat.id
        val content = TdApi.InputMessageText(TdApi.FormattedText(body, emptyArray()), null, true)
        active.send(TdApi.SendMessage(targetChatId, null, null, null, null, content)) { result ->
            if (selectedChat.value?.id != targetChatId) return@send
            when (result) {
                is TdApi.Message -> {
                    sendingStatus.value = "تم إرسال الرسالة"
                    messages.value = (messages.value.filterNot { it.id == result.id } + result)
                        .sortedWith(compareBy<TdApi.Message> { it.date }.thenBy { it.id })
                    onSent()
                }
                is TdApi.Error -> sendingStatus.value = "تعذر الإرسال: " + result.message
                else -> sendingStatus.value = "لم تصل استجابة واضحة من Telegram."
            }
        }
    }

    fun closeChat() {
        synchronized(this) { historyRequestId += 1 }
        selectedChat.value?.let { chat -> client?.send(TdApi.CloseChat(chat.id)) { } }
        selectedChat.value = null
        messages.value = emptyList()
        historyStatus.value = ""
        historyLoading.value = false
        loadingOlder.value = false
        historyHasMore.value = false
        sendingStatus.value = ""
        synchronized(this) {
            searchRequestId += 1
            searchResults.value = emptyList()
            searchStatus.value = ""
        }
    }

    @Synchronized fun handleUpdate(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateNewChat -> put(update.chat)
            is TdApi.UpdateChatTitle -> values[update.chatId]?.let { put(it.copy(title = update.title)) }
            is TdApi.UpdateChatLastMessage -> values[update.chatId]?.let { item ->
                val mainPosition = update.positions.filter { it.list is TdApi.ChatListMain }.maxOfOrNull { it.order } ?: item.order
                val archived = update.positions.any { it.list is TdApi.ChatListArchive && it.order > 0L }
                put(item.copy(preview = preview(update.lastMessage), order = mainPosition, isArchived = archived))
            }
            is TdApi.UpdateChatPosition -> values[update.chatId]?.let { item ->
                when (update.position.list) {
                    is TdApi.ChatListMain -> put(item.copy(order = update.position.order))
                    is TdApi.ChatListArchive -> put(item.copy(isArchived = update.position.order > 0L))
                    else -> Unit
                }
            }
            is TdApi.UpdateNewMessage -> {
                val message = update.message
                values[message.chatId]?.let { put(it.copy(preview = preview(message))) }
                autoDownloadArchiveMedia(message)
                if (selectedChat.value?.id == message.chatId) {
                    messages.value = (messages.value.filterNot { it.id == message.id } + message)
                        .sortedWith(compareBy<TdApi.Message> { it.date }.thenBy { it.id })
                    client?.send(TdApi.ViewMessages(message.chatId, longArrayOf(message.id), null, false)) { }
                }
            }
            is TdApi.UpdateDeleteMessages -> {
                val deletedIds = update.messageIds.toSet()
                val removed = messages.value.filter { it.chatId == update.chatId && it.id in deletedIds }
                if (removed.isNotEmpty()) {
                    val knownIds = deletedMessages.value.map { it.chatId to it.messageId }.toSet()
                    removed.forEach { deletedMessageSources[it.chatId to it.id] = it }
                    // Bound both in-memory indexes as well as persisted records so
                    // long-running sessions cannot grow without limit.
                    while (deletedMessageSources.size > 2000) {
                        deletedMessageSources.remove(deletedMessageSources.keys.first())
                    }
                    val additions = removed.filterNot { (it.chatId to it.id) in knownIds }
                        .map { DeletedMessageRecord(it.chatId, it.id, it.date, it.isOutgoing && !it.isChannelPost) }
                    deletedMessages.value = (deletedMessages.value + additions)
                        .sortedWith(compareBy<DeletedMessageRecord> { it.date }.thenBy { it.messageId })
                        .takeLast(2000)
                    persistDeletedMessages()
                    removed.forEach { message ->
                        val media = mediaFile(message)
                        val completed = media?.let { mediaFiles.value[it.id] ?: it }
                        if (completed?.local?.isDownloadingCompleted == true) {
                            retainDownloadedGroupChannelMedia(message, completed)
                        }
                    }
                    messages.value = messages.value.filterNot { it.chatId == update.chatId && it.id in deletedIds }
                }
            }
            is TdApi.UpdateChatReadInbox -> values[update.chatId]?.let { put(it.copy(unread = update.unreadCount)) }
            is TdApi.UpdateMessageContent -> if (selectedChat.value?.id == update.chatId) {
                val targetChatId = update.chatId
                client?.send(TdApi.GetMessage(targetChatId, update.messageId)) { result ->
                    if (result is TdApi.Message && selectedChat.value?.id == targetChatId) {
                        messages.value = messages.value.map { if (it.id == result.id) result else it }
                    }
                }
            }
            is TdApi.UpdateFile -> {
                mediaFiles.value = (mediaFiles.value + (update.file.id to update.file)).entries.toList()
                    .takeLast(100).associate { it.key to it.value }
                if (update.file.local.isDownloadingCompleted) {
                    (messages.value + deletedMessageSources.values).forEach { retainCompletedMediaForMessage(it, update.file.id) }
                }
                if (synchronized(this) { update.file.id in requestedMediaIds } &&
                    (update.file.local.isDownloadingCompleted ||
                        (!update.file.local.isDownloadingActive && !update.file.local.canBeDownloaded))
                ) {
                    synchronized(this) { requestedMediaIds.remove(update.file.id) }
                }
            }
        }
    }

    @Synchronized private fun put(chat: TdApi.Chat, archivedHint: Boolean? = null) {
        val type = chat.type
        val kind = when (type) {
            is TdApi.ChatTypePrivate, is TdApi.ChatTypeSecret -> "شخصية"
            is TdApi.ChatTypeBasicGroup -> "مجموعات"
            is TdApi.ChatTypeSupergroup -> if (type.isChannel) "قنوات" else "مجموعات"
            else -> "قنوات"
        }
        val order = chat.positions.filter { it.list is TdApi.ChatListMain }.maxOfOrNull { it.order } ?: 0L
        val archived = archivedHint ?: chat.positions.any { it.list is TdApi.ChatListArchive && it.order > 0L }
        val previous = values[chat.id]
        val permissions = chat.permissions
        permissionSnapshots[chat.id] = permissions
        val isChannel = type is TdApi.ChatTypeSupergroup && type.isChannel
        val privateChat = type is TdApi.ChatTypePrivate || type is TdApi.ChatTypeSecret
        values[chat.id] = TelegramChatItem(
            chat.id, chat.title, preview(chat.lastMessage), chat.unreadCount, order, kind,
            previous?.isBot ?: false, archived,
            canSendMessages = previous?.takeIf { it.permissionsResolved }?.canSendMessages
                ?: (privateChat || (!isChannel && permissions.canSendBasicMessages)),
            canSendPhotos = previous?.takeIf { it.permissionsResolved }?.canSendPhotos
                ?: (privateChat || (!isChannel && permissions.canSendPhotos)),
            canSendVideos = previous?.takeIf { it.permissionsResolved }?.canSendVideos
                ?: (privateChat || (!isChannel && permissions.canSendVideos)),
            canSendAudios = previous?.takeIf { it.permissionsResolved }?.canSendAudios
                ?: (privateChat || (!isChannel && permissions.canSendAudios)),
            canSendDocuments = previous?.takeIf { it.permissionsResolved }?.canSendDocuments
                ?: (privateChat || (!isChannel && permissions.canSendDocuments)),
            sendRestriction = previous?.takeIf { it.permissionsResolved }?.sendRestriction
                ?: if (isChannel) "جارٍ التحقق من صلاحية النشر…" else "",
            permissionsResolved = previous?.permissionsResolved ?: false
        )
        publish()
        if (type is TdApi.ChatTypePrivate) {
            client?.send(TdApi.GetUser(type.userId)) { result ->
                if (result is TdApi.User && result.type is TdApi.UserTypeBot) {
                    synchronized(this) {
                        values[chat.id]?.let { values[chat.id] = it.copy(isBot = true); publish() }
                    }
                }
            }
        }
    }

    @Synchronized private fun put(item: TelegramChatItem) {
        values[item.id] = item
        publish()
    }

    private fun publish() {
        chats.value = values.values.sortedWith(compareByDescending<TelegramChatItem> { it.order }.thenByDescending { it.id })
    }

    internal fun mediaFile(message: TdApi.Message): TdApi.File? {
        if (!message.canBeSaved) return null
        val original = when (val body = message.content) {
            is TdApi.MessagePhoto -> body.photo.sizes.maxByOrNull { it.width.toLong() * it.height }?.photo
            is TdApi.MessageVideo -> body.video.video
            is TdApi.MessageAnimation -> body.animation.animation
            is TdApi.MessageAudio -> body.audio.audio
            is TdApi.MessageDocument -> body.document.document
            is TdApi.MessageVoiceNote -> body.voiceNote.voice
            is TdApi.MessageVideoNote -> body.videoNote.video
            is TdApi.MessageSticker -> body.sticker.sticker
            else -> null
        } ?: return null
        return mediaFiles.value[original.id] ?: original
    }

    internal fun mediaThumbnailFile(message: TdApi.Message): TdApi.File? {
        if (!message.canBeSaved) return null
        val original = when (val body = message.content) {
            is TdApi.MessageVideo -> body.video.thumbnail?.file
            is TdApi.MessageAnimation -> body.animation.thumbnail?.file
            is TdApi.MessageAudio -> body.audio.albumCoverThumbnail?.file
            is TdApi.MessageDocument -> body.document.thumbnail?.file
            is TdApi.MessageSticker -> body.sticker.thumbnail?.file
            is TdApi.MessageVideoNote -> body.videoNote.thumbnail?.file
            else -> null
        } ?: return null
        return mediaFiles.value[original.id] ?: original
    }

    internal fun downloadMedia(message: TdApi.Message, thumbnail: Boolean = false) {
        if (!message.canBeSaved) {
            sendingStatus.value = "لا يسمح Telegram بتنزيل هذا المحتوى أو حفظه."
            return
        }
        val file = if (thumbnail) mediaThumbnailFile(message) else mediaFile(message)
        if (file == null) {
            sendingStatus.value = "لا يتوفر ملف قابل للتنزيل لهذه الرسالة."
            return
        }
        if (file.local?.isDownloadingCompleted == true && file.local.path.isNotBlank()) {
            if (!thumbnail) retainDownloadedGroupChannelMedia(message, file)
            return
        }
        val (active, generation) = synchronized(this) { client to clientGeneration }
        if (active == null) {
            sendingStatus.value = "اتصال Telegram غير متاح لتنزيل الملف."
            return
        }
        if (file.local?.isDownloadingActive == true) return
        val shouldStart = synchronized(this) { requestedMediaIds.add(file.id) }
        if (!shouldStart) return
        active.send(TdApi.DownloadFile(file.id, 32, 0L, 0L, false)) { response ->
            // Ignore callbacks from a TDLib session that has since been replaced.
            if (synchronized(this) { client !== active || clientGeneration != generation }) {
                return@send
            }
            when (response) {
                is TdApi.File -> {
                    mediaFiles.value = (mediaFiles.value + (response.id to response)).entries.toList()
                        .takeLast(100).associate { it.key to it.value }
                    if (response.local?.isDownloadingCompleted == true) {
                        synchronized(this) { requestedMediaIds.remove(response.id) }
                        if (!thumbnail) retainDownloadedGroupChannelMedia(message, response)
                    }
                }
                is TdApi.Error -> {
                    synchronized(this) { requestedMediaIds.remove(file.id) }
                    sendingStatus.value = "تعذر تنزيل الملف: " + response.message
                }
            }
        }
    }

    internal fun mediaCategory(message: TdApi.Message): String = when (message.content) {
        is TdApi.MessagePhoto, is TdApi.MessageSticker -> "صور"
        is TdApi.MessageVideo, is TdApi.MessageAnimation, is TdApi.MessageVideoNote -> "فيديو"
        is TdApi.MessageAudio, is TdApi.MessageVoiceNote -> "صوت"
        is TdApi.MessageDocument -> "ملفات"
        else -> "أخرى"
    }

    internal fun mediaLabel(message: TdApi.Message): String = when (val body = message.content) {
        is TdApi.MessagePhoto -> "صورة"
        is TdApi.MessageVideo -> "فيديو • ${body.video.duration} ثانية"
        is TdApi.MessageAnimation -> "صورة متحركة • ${body.animation.duration} ثانية"
        is TdApi.MessageAudio -> body.audio.title.ifBlank { body.audio.fileName.ifBlank { "ملف صوتي" } }
        is TdApi.MessageDocument -> body.document.fileName.ifBlank { "ملف" }
        is TdApi.MessageVoiceNote -> "رسالة صوتية • ${body.voiceNote.duration} ثانية"
        is TdApi.MessageVideoNote -> "رسالة فيديو دائرية"
        is TdApi.MessageSticker -> "ملصق ${body.sticker.emoji}"
        else -> ""
    }

    internal fun messageText(message: TdApi.Message): String {
        val content = message.content
        val isMedia = content is TdApi.MessagePhoto || content is TdApi.MessageVideo ||
            content is TdApi.MessageAnimation || content is TdApi.MessageAudio ||
            content is TdApi.MessageDocument || content is TdApi.MessageVoiceNote ||
            content is TdApi.MessageVideoNote || content is TdApi.MessageSticker
        if (isMedia && !message.canBeSaved) {
            return "لا تتيح Telegram حفظ هذا المحتوى عبر الواجهة الرسمية."
        }
        return when (val body = content) {
        is TdApi.MessageText -> body.text.text
        is TdApi.MessagePhoto -> body.caption.text.ifBlank { "📷 صورة" }
        is TdApi.MessageVideo -> body.caption.text.ifBlank { "🎬 فيديو" }
        is TdApi.MessageAnimation -> body.caption.text.ifBlank { "GIF" }
        is TdApi.MessageAudio -> body.caption.text
        is TdApi.MessageVoiceNote -> body.caption.text.ifBlank { "🎤 رسالة صوتية" }
        is TdApi.MessageDocument -> body.caption.text.ifBlank { "📎 ${body.document.fileName}" }
        is TdApi.MessageSticker -> body.sticker.emoji.ifBlank { "ملصق" }
        else -> "رسالة غير نصية"
        }
    }

    private fun preview(message: TdApi.Message?): String =
        if (message == null) "لا توجد رسائل بعد" else messageText(message).take(180)
}