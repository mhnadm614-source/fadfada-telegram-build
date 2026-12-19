package com.fadfada.telegram

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.withContext
import java.io.File

private data class ChatTimelineEntry(
    val key: String,
    val date: Int,
    val message: org.drinkless.tdlib.TdApi.Message? = null,
    val deleted: DeletedMessageRecord? = null
)

private data class ThemePalette(
    val id: String,
    val title: String,
    val primary: Color,
    val secondary: Color,
    val background: Color,
    val surface: Color
)

private val themePalettes = listOf(
    ThemePalette("ocean", "المحيط", Color(0xFF229ED9), Color(0xFF65C8E8), Color(0xFFF3F8FC), Color.White),
    ThemePalette("mint", "النعناع", Color(0xFF159D83), Color(0xFF76B86B), Color(0xFFF1F8F4), Color.White),
    ThemePalette("sunset", "الغروب", Color(0xFFE87955), Color(0xFFB94E83), Color(0xFFFFF6F1), Color.White),
    ThemePalette("rose", "وردي", Color(0xFFD85D91), Color(0xFF9C70C9), Color(0xFFFFF3F7), Color.White),
    ThemePalette("graphite", "رمادي", Color(0xFF64748B), Color(0xFF94A3B8), Color(0xFFF3F5F7), Color.White),
    ThemePalette("midnight", "منتصف الليل", Color(0xFF63B8F2), Color(0xFF9A7CF5), Color(0xFF101827), Color(0xFF1B2940)),
    ThemePalette("syrian", "العلم السوري", Color(0xFF168447), Color(0xFFCE3038), Color(0xFFF5F7F5), Color.White),
    ThemePalette("forest", "الغابة", Color(0xFF286747), Color(0xFF9BBF78), Color(0xFFF1F6EE), Color.White),
    ThemePalette("lavender", "اللافندر", Color(0xFF8064B5), Color(0xFFB9A1D9), Color(0xFFF7F3FC), Color.White),
    ThemePalette("gold", "الأسود والذهبي", Color(0xFFC5A04B), Color(0xFFE1C878), Color(0xFF171717), Color(0xFF252525)),
    ThemePalette("pastel", "الباستيل", Color(0xFF8AA6C1), Color(0xFFE5A9B4), Color(0xFFF8F5F1), Color.White)
)

private val ink = Color(0xFF17212B)
private val muted = Color(0xFF7D8B99)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { FadfadaApp() }
    }
}

@Composable
fun FadfadaApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(context) {
        TelegramChatStore.configureMediaArchive(context)
        if (TelegramCredentialsStore.hasCredentials(context)) {
            TelegramAuthManager.start(context) { /* UI observes auth state in Settings. */ }
        }
    }
    val prefs = remember { context.getSharedPreferences("fadfada_language_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark_theme", false)) }
    var selectedThemeId by remember { mutableStateOf(prefs.getString("selected_theme", "ocean") ?: "ocean") }
    var selectedExternalThemeId by remember { mutableStateOf(prefs.getString("external_theme", "classic") ?: "classic") }
    LaunchedEffect(selectedExternalThemeId) { applyLauncherTheme(context, selectedExternalThemeId) }
    val selectedTheme = themePalettes.firstOrNull { it.id == selectedThemeId } ?: themePalettes.first()
    val colors = if (dark || selectedTheme.id == "midnight") darkColorScheme(
        primary = selectedTheme.primary,
        secondary = selectedTheme.secondary,
        background = Color(0xFF101827),
        surface = Color(0xFF1B2940),
        onBackground = Color(0xFFF4F7FB),
        onSurface = Color(0xFFF4F7FB)
    ) else lightColorScheme(
        primary = selectedTheme.primary,
        secondary = selectedTheme.secondary,
        background = selectedTheme.background,
        surface = selectedTheme.surface,
        onBackground = ink,
        onSurface = ink
    )

    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            FadfadaHome(
                dark = dark || selectedTheme.id == "midnight",
                selectedTheme = selectedTheme,
                onToggleDark = {
                    dark = !dark
                    prefs.edit().putBoolean("dark_theme", dark).apply()
                },
                onSelectTheme = { id ->
                    selectedThemeId = id
                    prefs.edit().putString("selected_theme", id).apply()
                },
                selectedExternalThemeId = selectedExternalThemeId,
                onSelectExternalTheme = { id ->
                    selectedExternalThemeId = id
                    prefs.edit().putString("external_theme", id).apply()
                    applyLauncherTheme(context, id)
                }
            )
        }
    }
}

@Composable
private fun FadfadaHome(
    dark: Boolean,
    selectedTheme: ThemePalette,
    onToggleDark: () -> Unit,
    onSelectTheme: (String) -> Unit,
    selectedExternalThemeId: String,
    onSelectExternalTheme: (String) -> Unit
) {
    var mainTab by remember { mutableIntStateOf(0) }
    var profileOpen by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("الكل") }
    var searchOpen by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var createDialogType by remember { mutableStateOf<String?>(null) }
    var createTitle by remember { mutableStateOf("") }
    var createDescription by remember { mutableStateOf("") }

    LaunchedEffect(search) {
        if (search.trim().length >= 2) {
            delay(450)
            TelegramChatStore.searchChats(search)
        }
    }

    BackHandler(enabled = profileOpen || mainTab != 0) {
        if (profileOpen) profileOpen = false else mainTab = 0
        searchOpen = false
        menuOpen = false
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
            ) {
                Row(
                    Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).clickable { profileOpen = true }
                            .background(Brush.linearGradient(listOf(selectedTheme.primary, selectedTheme.secondary))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Forum, null, tint = Color.White, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("فضفضة", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text("منصة واحدة لمحادثاتك", fontSize = 11.sp, color = muted)
                    }
                    IconButton(onClick = { searchOpen = !searchOpen; search = "" }) {
                        Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, "بحث", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, "القائمة", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (searchOpen) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        placeholder = { Text("ابحث عن محادثة أو مجموعة أو قناة") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
                if (mainTab == 0 && !profileOpen) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("الكل", "المفضلة", "غير مقروءة", "الأفراد", "مجموعات", "قنوات", "بوتات", "المؤرشفة").forEach { item ->
                            FilterChip(
                                selected = filter == item,
                                onClick = { filter = item },
                                label = { Text(item, fontSize = 13.sp) },
                                shape = RoundedCornerShape(18.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = filter == item,
                                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = .22f),
                                    selectedBorderColor = selectedTheme.primary
                                )
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (!profileOpen) NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 5.dp
            ) {
                NavigationBarItem(
                    selected = mainTab == 0, onClick = { mainTab = 0 },
                    icon = { Icon(Icons.Default.ChatBubbleOutline, null) },
                    label = { Text("الدردشات") }
                )
                NavigationBarItem(
                    selected = mainTab == 1, onClick = { mainTab = 1 },
                    icon = { Icon(Icons.Default.PeopleAlt, null) },
                    label = { Text("جهات الاتصال") }
                )
                NavigationBarItem(
                    selected = mainTab == 2, onClick = { mainTab = 2 },
                    icon = { Icon(Icons.Default.Call, null) },
                    label = { Text("المكالمات") }
                )
                NavigationBarItem(
                    selected = mainTab == 3, onClick = { mainTab = 3 },
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text("الإعدادات") }
                )
            }
        },
        floatingActionButton = {
            if (mainTab == 0 && !profileOpen) {
                FloatingActionButton(
                    onClick = { mainTab = 1 },
                    containerColor = selectedTheme.primary,
                    contentColor = Color.White,
                    shape = CircleShape
                ) { Icon(Icons.Default.Edit, "رسالة جديدة") }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().pointerInput(mainTab) {
            var dragDistance = 0f
            detectHorizontalDragGestures(
                onHorizontalDrag = { _, amount -> dragDistance += amount },
                onDragEnd = {
                    if (dragDistance < -70f) mainTab = (mainTab + 1).coerceAtMost(3)
                    else if (dragDistance > 70f) mainTab = (mainTab - 1).coerceAtLeast(0)
                    dragDistance = 0f
                }
            )
        }) {
        if (profileOpen) {
            ProfileScreen(Modifier.fillMaxSize()) { profileOpen = false }
        } else when (mainTab) {
            0 -> ChatsScreen(
                Modifier.fillMaxSize(),
                filter = filter,
                query = search,
                primary = selectedTheme.primary
            )
            1 -> ContactsScreen(Modifier.fillMaxSize()) { contact ->
                mainTab = 0
                TelegramChatStore.openPrivateChat(contact.id)
            }
            2 -> EmptyFeatureScreen(
                Modifier.fillMaxSize(),
                Icons.Default.Call,
                "المكالمات",
                "يعرض Telegram عبر TDLib حالة المكالمات الجارية، لكنه لا يوفّر سجل مكالمات سابقاً لهذه الواجهة حالياً."
            )
            else -> SettingsScreen(
                Modifier.fillMaxSize(),
                dark,
                onToggleDark,
                selectedTheme,
                onSelectTheme,
                selectedExternalThemeId,
                onSelectExternalTheme
            )
        }
        }
    }

    if (menuOpen) {
        AlertDialog(
            onDismissRequest = { menuOpen = false },
            title = { Text("فضفضة تلجرام", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuAction(Icons.Default.GroupAdd, "مجموعة جديدة") { createDialogType = "group"; createTitle = ""; createDescription = ""; menuOpen = false }
                    MenuAction(Icons.Default.Campaign, "قناة جديدة") { createDialogType = "channel"; createTitle = ""; createDescription = ""; menuOpen = false }
                    MenuAction(Icons.Default.Bookmarks, "الرسائل المحفوظة") { mainTab = 0; menuOpen = false; TelegramChatStore.openSavedMessages() }
                    MenuAction(Icons.Default.AccountCircle, "ملفي الشخصي") { profileOpen = true; menuOpen = false }
                    MenuAction(Icons.Default.Settings, "الإعدادات") { mainTab = 3; menuOpen = false }
                }
            },
            confirmButton = { TextButton(onClick = { menuOpen = false }) { Text("إغلاق") } },
            shape = RoundedCornerShape(24.dp)
        )
    }

    if (createDialogType != null) {
        val isChannel = createDialogType == "channel"
        AlertDialog(
            onDismissRequest = { createDialogType = null },
            title = { Text(if (isChannel) "إنشاء قناة جديدة" else "إنشاء مجموعة جديدة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = createTitle,
                        onValueChange = { createTitle = it.take(128) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("الاسم") },
                        singleLine = true
                    )
                    if (isChannel) {
                        OutlinedTextField(
                            value = createDescription,
                            onValueChange = { createDescription = it.take(255) },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("الوصف (اختياري)") },
                            maxLines = 3
                        )
                    } else {
                        Text("ستُنشأ المجموعة أولاً، ويمكنك إضافة الأعضاء من Telegram بعد ذلك.", color = muted, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        TelegramChatStore.createChat(createTitle, isChannel, createDescription)
                        filter = if (isChannel) "قنوات" else "مجموعات"
                        mainTab = 0
                        createDialogType = null
                    },
                    enabled = createTitle.trim().isNotEmpty()
                ) { Text("إنشاء") }
            },
            dismissButton = { TextButton(onClick = { createDialogType = null }) { Text("إلغاء") } },
            shape = RoundedCornerShape(24.dp)
        )
    }
}

@Composable
private fun MenuAction(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(title, fontSize = 15.sp)
    }
}

@Composable
private fun ChatsScreen(modifier: Modifier, filter: String, query: String, primary: Color) {
    val openedChat by TelegramChatStore.selectedChat
    val activeProfile by TelegramChatStore.currentProfile
    val accountNamespace = activeProfile?.id?.toString() ?: "signed_out"
    var draft by remember(accountNamespace) { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val favoritePreferences = remember(context, accountNamespace) {
        context.getSharedPreferences("fadfada_local_favorites_$accountNamespace", Context.MODE_PRIVATE)
    }
    var favoriteChatIds by remember(accountNamespace) {
        mutableStateOf(favoritePreferences.getStringSet("chat_ids", emptySet()).orEmpty().toSet())
    }
    fun toggleFavorite(chatId: Long) {
        val key = chatId.toString()
        val updated = if (key in favoriteChatIds) favoriteChatIds - key else favoriteChatIds + key
        favoriteChatIds = updated
        favoritePreferences.edit().putStringSet("chat_ids", updated).apply()
    }
    val draftPreferences = remember(context, accountNamespace) {
        context.getSharedPreferences("fadfada_chat_drafts_$accountNamespace", Context.MODE_PRIVATE)
    }
    var showCameraStudio by remember { mutableStateOf(false) }
    var showDocumentScanner by remember { mutableStateOf(false) }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val activeChatId = TelegramChatStore.selectedChat.value?.id
        if (uri != null) TelegramChatStore.sendAttachment(context, uri, draft) {
            draft = ""
            if (activeChatId != null) draftPreferences.edit().remove("draft_$activeChatId").apply()
        }
    }
    BackHandler(enabled = openedChat != null) { TelegramChatStore.closeChat() }

    val descriptions = when (filter) {
        "مجموعات" -> Triple(Icons.Default.Groups, "مجموعاتك ستظهر هنا", "بعد ربط حساب Telegram ستتمكن من فتح مجموعاتك ومتابعة رسائلها.")
        "قنوات" -> Triple(Icons.Default.Campaign, "قنواتك ستظهر هنا", "ستظهر القنوات التي تتابعها هنا بعد تسجيل الدخول.")
        "بوتات" -> Triple(Icons.Default.SmartToy, "لا توجد بوتات معروضة", "ستجد محادثات البوتات ضمن هذا القسم بعد ربط الحساب.")
        "المؤرشفة" -> Triple(Icons.Default.Archive, "لا توجد محادثات مؤرشفة", "ستظهر هنا المحادثات التي نقلتها إلى أرشيف Telegram.")
        "غير مقروءة" -> Triple(Icons.Default.MarkChatUnread, "لا توجد رسائل غير مقروءة", "ستظهر هنا المحادثات التي تحتوي على رسائل جديدة.")
        "المفضلة" -> Triple(Icons.Default.Star, "قائمة المفضلة فارغة", "أضف المحادثات المهمة إلى مفضلتك المحلية للوصول إليها بسرعة.")
        "الأفراد" -> Triple(Icons.Default.Person, "محادثات الأفراد", "هنا تظهر محادثاتك الخاصة مع الأشخاص، بعيداً عن المجموعات والقنوات.")
        else -> Triple(Icons.Default.ChatBubbleOutline, "مرحباً بك في فضفضة", "مكان واحد لمحادثاتك ومجموعاتك.")
    }

    if (openedChat != null) {
        val chat = openedChat!!
        val notesPreferences = remember(context, accountNamespace) {
            context.getSharedPreferences("fadfada_private_chat_notes_$accountNamespace", Context.MODE_PRIVATE)
        }
        var privateNote by remember(chat.id) {
            mutableStateOf(notesPreferences.getString("note_${chat.id}", "").orEmpty())
        }
        var showPrivateNote by remember(chat.id) { mutableStateOf(false) }
        var showChatSearch by remember(chat.id) { mutableStateOf(false) }
        var chatSearchQuery by remember(chat.id) { mutableStateOf("") }
        var showMediaOnly by remember(chat.id) { mutableStateOf(false) }
        var mediaCategoryFilter by remember(chat.id) { mutableStateOf("الكل") }
        var mediaNewestFirst by remember(chat.id) { mutableStateOf(true) }
        LaunchedEffect(chat.id) {
            draft = draftPreferences.getString("draft_${chat.id}", "").orEmpty()
        }
        val messages by TelegramChatStore.messages
        val deletedMessages by TelegramChatStore.deletedMessages
        val deletedForChat = deletedMessages.filter { it.chatId == chat.id }
        val displayedMessages = messages.asReversed()
        val allTimelineEntries = buildList {
            displayedMessages.forEach { message ->
                add(ChatTimelineEntry("message_${message.id}", message.date, message = message))
            }
            deletedForChat.forEach { record ->
                add(ChatTimelineEntry("deleted_${record.chatId}_${record.messageId}", record.date, deleted = record))
            }
        }.sortedWith(compareByDescending<ChatTimelineEntry> { it.date }
            .thenByDescending { it.message?.id ?: it.deleted?.messageId ?: 0L })
        val searchedTimelineEntries = if (chatSearchQuery.isBlank()) allTimelineEntries else
            allTimelineEntries.filter { entry ->
                val text = entry.message?.let { TelegramChatStore.messageText(it) }.orEmpty()
                text.contains(chatSearchQuery.trim(), ignoreCase = true) ||
                    (entry.deleted != null && "رسالة محذوفة".contains(chatSearchQuery.trim(), ignoreCase = true))
            }
        val timelineEntries = if (showMediaOnly) searchedTimelineEntries.filter { entry ->
            entry.message?.let { TelegramChatStore.mediaFile(it) != null } == true ||
                entry.deleted?.let { record ->
                    record.mediaAvailable && TelegramChatStore.archivedMediaFile(record)?.isFile == true
                } == true
        } else searchedTimelineEntries
        val historyStatus by TelegramChatStore.historyStatus
        val historyLoading by TelegramChatStore.historyLoading
        val sendingStatus by TelegramChatStore.sendingStatus
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { TelegramChatStore.closeChat() }) { Icon(Icons.Default.ArrowBack, "رجوع") }
                Column(Modifier.weight(1f)) {
                    Text(chat.title, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(chat.kind, color = muted, fontSize = 11.sp)
                }
                IconButton(onClick = { showChatSearch = !showChatSearch; if (!showChatSearch) chatSearchQuery = "" }) {
                    Icon(Icons.Default.Search, "بحث داخل المحادثة")
                }
                IconButton(onClick = { showMediaOnly = !showMediaOnly }) {
                    Icon(if (showMediaOnly) Icons.Default.Chat else Icons.Default.PhotoLibrary, "عرض الوسائط")
                }
                IconButton(onClick = { showPrivateNote = true }) { Icon(Icons.Default.Notes, "ملاحظتي الخاصة") }
                IconButton(onClick = { TelegramChatStore.openChat(chat) }) { Icon(Icons.Default.Refresh, "تحديث الرسائل") }
            }
            if (showChatSearch) {
                OutlinedTextField(
                    value = chatSearchQuery,
                    onValueChange = { chatSearchQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    singleLine = true,
                    placeholder = { Text("ابحث في الرسائل المحمّلة…") },
                    trailingIcon = {
                        if (chatSearchQuery.isNotEmpty()) IconButton(onClick = { chatSearchQuery = "" }) {
                            Icon(Icons.Default.Close, "مسح البحث")
                        }
                    }
                )
            }
            if ((chatSearchQuery.isNotBlank() || showMediaOnly) && timelineEntries.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        if (showMediaOnly) "لا توجد وسائط ضمن الرسائل المحمّلة حالياً." else "لا توجد نتائج ضمن الرسائل المحمّلة حالياً.",
                        color = muted, textAlign = TextAlign.Center
                    )
                }
            } else if (displayedMessages.isEmpty() && deletedForChat.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (historyLoading) CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(historyStatus.ifBlank { "لا توجد رسائل معروضة." }, color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                        if (!historyLoading) TextButton(onClick = { TelegramChatStore.openChat(chat) }) { Text("إعادة تحميل الرسائل") }
                    }
                }
            } else {
                val messageListState = rememberLazyListState()
                val loadingOlder by TelegramChatStore.loadingOlder
                LaunchedEffect(messageListState.firstVisibleItemIndex, timelineEntries.size, chatSearchQuery, showMediaOnly) {
                    if (chatSearchQuery.isBlank() && !showMediaOnly && timelineEntries.isNotEmpty() &&
                        messageListState.firstVisibleItemIndex >= timelineEntries.size - 3
                    ) TelegramChatStore.loadOlderMessages()
                }
                if (showMediaOnly) {
                    val galleryEntries = timelineEntries.filter { entry ->
                        val category = entry.message?.let { TelegramChatStore.mediaCategory(it) }
                            ?: entry.deleted?.let { TelegramChatStore.archivedMediaCategory(it) }
                            ?: "أخرى"
                        mediaCategoryFilter == "الكل" || category == mediaCategoryFilter
                    }.let { entries ->
                        if (mediaNewestFirst) entries.sortedByDescending { it.date }
                        else entries.sortedBy { it.date }
                    }
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("الكل", "صور", "فيديو", "صوت", "ملفات", "أخرى").forEach { category ->
                                FilterChip(
                                    selected = mediaCategoryFilter == category,
                                    onClick = { mediaCategoryFilter = category },
                                    label = { Text(category) }
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("عدد العناصر: ${galleryEntries.size}", color = muted, fontSize = 12.sp)
                            TextButton(onClick = { mediaNewestFirst = !mediaNewestFirst }) {
                                Icon(
                                    if (mediaNewestFirst) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (mediaNewestFirst) "الأحدث أولاً" else "الأقدم أولاً")
                            }
                        }
                        if (galleryEntries.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("لا توجد عناصر في هذا التصنيف ضمن الرسائل المحمّلة.", color = muted, textAlign = TextAlign.Center)
                            }
                        } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(galleryEntries, key = { entry -> entry.key }) { entry ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (entry.message != null) {
                                        ChatMessageMedia(message = entry.message, primary = primary)
                                        Text(
                                            TelegramChatStore.mediaLabel(entry.message),
                                            color = muted, fontSize = 11.sp, maxLines = 2
                                        )
                                        Text(
                                            android.text.format.DateFormat.format(
                                                "dd/MM/yyyy • HH:mm",
                                                java.util.Date(entry.message.date * 1000L)
                                            ).toString(),
                                            color = muted.copy(alpha = .8f), fontSize = 10.sp
                                        )
                                    } else if (entry.deleted != null) {
                                        Text(
                                            "وسائط من رسالة محذوفة • ${TelegramChatStore.archivedMediaCategory(entry.deleted)}",
                                            color = muted, fontSize = 12.sp
                                        )
                                        TelegramChatStore.archivedMediaFile(entry.deleted)?.let { archived ->
                                            DeletedArchivedMedia(file = archived, primary = primary)
                                        }
                                        Text(
                                            android.text.format.DateFormat.format(
                                                "dd/MM/yyyy • HH:mm",
                                                java.util.Date(entry.deleted.date * 1000L)
                                            ).toString(),
                                            color = muted.copy(alpha = .8f), fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                        }
                    }
                } else {
                LazyColumn(
                    state = messageListState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(timelineEntries, key = { entry -> entry.key }) { entry ->
                        val message = entry.message
                        val record = entry.deleted
                        if (message != null) {
                            // Channel posts are authored by the channel, even when TDLib marks
                            // them as outgoing for the currently connected account.
                            val appearsAsOwnMessage = message.isOutgoing && !message.isChannelPost
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (appearsAsOwnMessage) Arrangement.End else Arrangement.Start) {
                                Surface(
                                    color = if (appearsAsOwnMessage) primary.copy(alpha = .14f) else MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        Modifier.widthIn(max = 300.dp).padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        if (message.isChannelPost) {
                                            Text("منشور قناة", color = muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                        }
                                        val messageText = TelegramChatStore.messageText(message)
                                        if (messageText.isNotBlank()) {
                                            SelectionContainer {
                                                Text(messageText, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                                            }
                                            MessageTranslation(originalText = messageText, primary = primary)
                                        }
                                        if (TelegramChatStore.mediaFile(message) != null) {
                                            ChatMessageMedia(message = message, primary = primary)
                                        }
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                android.text.format.DateFormat.format("HH:mm", java.util.Date(message.date * 1000L)).toString(),
                                                color = muted,
                                                fontSize = 10.sp
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            MessageBookmarkButton(chatId = chat.id, messageId = message.id)
                                        }
                                    }
                                }
                            }
                        } else if (record != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (record.isOutgoing) Arrangement.End else Arrangement.Start) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        Modifier.widthIn(max = 300.dp).padding(horizontal = 11.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Text("هذه الرسالة محذوفة", color = muted, fontSize = 14.sp)
                                        TelegramChatStore.archivedMediaFile(record)?.let { archived ->
                                            DeletedArchivedMedia(file = archived, primary = primary)
                                        }
                                        Text(
                                            android.text.format.DateFormat.format("HH:mm", java.util.Date(record.date * 1000L)).toString(),
                                            color = muted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (loadingOlder) item { CircularProgressIndicator(Modifier.padding(10.dp).size(20.dp)) }
                }
                }
            }
            val canAttach = chat.canSendPhotos || chat.canSendVideos || chat.canSendAudios || chat.canSendDocuments
            if (!chat.permissionsResolved) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("جارٍ التحقق من صلاحيات الإرسال…", color = muted, fontSize = 13.sp)
                    }
                }
            } else if (chat.canSendMessages || canAttach) {
                Row(
                    Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (chat.canSendPhotos) {
                        IconButton(onClick = { showCameraStudio = true }) {
                            Icon(Icons.Default.CameraAlt, "فتح كاميرا فضفضة", tint = primary)
                        }
                    }
                    if (chat.canSendDocuments) {
                        IconButton(onClick = { showDocumentScanner = true }) {
                            Icon(Icons.Default.PictureAsPdf, "مسح مستند إلى PDF", tint = primary)
                        }
                    }
                    if (canAttach) {
                        IconButton(onClick = { attachmentPicker.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Default.AttachFile, "إرفاق صورة أو ملف", tint = primary)
                        }
                    }
                    if (chat.canSendMessages) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                draft = it
                                draftPreferences.edit().putString("draft_${chat.id}", it).apply()
                            },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("اكتب رسالة…") },
                            minLines = 1,
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (draft.isNotBlank()) TelegramChatStore.sendText(draft) {
                                        draft = ""
                                        draftPreferences.edit().remove("draft_${chat.id}").apply()
                                    }
                                }
                            )
                        )
                        IconButton(
                            onClick = {
                                if (draft.isNotBlank()) TelegramChatStore.sendText(draft) {
                                    draft = ""
                                    draftPreferences.edit().remove("draft_${chat.id}").apply()
                                }
                            },
                            enabled = draft.isNotBlank()
                        ) {
                            Icon(Icons.Default.Send, "إرسال", tint = primary)
                        }
                    } else {
                        Text(
                            "يمكنك إرسال الوسائط فقط",
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 14.dp),
                            color = muted,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = muted)
                        Text(
                            chat.sendRestriction.ifBlank { "لا تملك صلاحية الإرسال في هذه المحادثة." },
                            color = muted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            if (sendingStatus.isNotBlank()) Text(sendingStatus, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), color = muted, fontSize = 11.sp)
        }
        if (showCameraStudio) {
            CameraStudioDialog(
                onClose = { showCameraStudio = false },
                onSend = { uri ->
                    val activeChatId = chat.id
                    TelegramChatStore.sendAttachment(context, uri, draft) {
                        draft = ""
                        draftPreferences.edit().remove("draft_$activeChatId").apply()
                    }
                }
            )
        }
        if (showDocumentScanner) {
            DocumentScannerDialog(
                onClose = { showDocumentScanner = false },
                onSend = { uri ->
                    val activeChatId = chat.id
                    TelegramChatStore.sendAttachment(context, uri, draft) {
                        draft = ""
                        draftPreferences.edit().remove("draft_$activeChatId").apply()
                    }
                }
            )
        }
        if (showPrivateNote) {
            AlertDialog(
                onDismissRequest = { showPrivateNote = false },
                title = { Text("ملاحظتي الخاصة") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("هذه الملاحظة محفوظة على هذا الجهاز فقط، ولا تُرسل إلى Telegram أو الطرف الآخر.", color = muted, fontSize = 12.sp)
                        OutlinedTextField(value = privateNote, onValueChange = { privateNote = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("اكتب ملاحظة لنفسك عن هذه المحادثة…") }, minLines = 3, maxLines = 6)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { notesPreferences.edit().putString("note_${chat.id}", privateNote).apply(); showPrivateNote = false }) { Text("حفظ") }
                },
                dismissButton = {
                    TextButton(onClick = { privateNote = notesPreferences.getString("note_${chat.id}", "").orEmpty(); showPrivateNote = false }) { Text("إلغاء") }
                }
            )
        }
        return
    }

    Column(modifier.fillMaxSize()) {
        val liveChats by TelegramChatStore.chats
        val searchResults by TelegramChatStore.searchResults
        val searchStatus by TelegramChatStore.searchStatus
        val sourceChats = if (query.trim().length >= 2) searchResults else liveChats
        val visibleChats = sourceChats.filter { chat ->
            val matchesFilter = when (filter) {
                "مجموعات" -> chat.kind == "مجموعات"
                "قنوات" -> chat.kind == "قنوات"
                "الأفراد" -> chat.kind == "شخصية"
                "غير مقروءة" -> chat.unread > 0
                "المفضلة" -> chat.id.toString() in favoriteChatIds
                "بوتات" -> chat.isBot
                "المؤرشفة" -> chat.isArchived
                else -> true
            }
            matchesFilter && (query.isBlank() || chat.title.contains(query, ignoreCase = true) || chat.preview.contains(query, ignoreCase = true))
        }
        if (visibleChats.isNotEmpty()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(visibleChats.size) { index ->
                    val chat = visibleChats[index]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable {
                                TelegramChatStore.openChat(chat)
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).clip(CircleShape).background(primary.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                            Text(chat.title.take(1).uppercase(), color = primary, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(chat.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(chat.preview.ifBlank { chat.kind }, color = muted, fontSize = 12.sp, maxLines = 1)
                        }
                        if (chat.unread > 0) {
                            Surface(color = primary, shape = CircleShape) {
                                Text(chat.unread.toString(), Modifier.padding(horizontal = 7.dp, vertical = 3.dp), color = Color.White, fontSize = 11.sp)
                            }
                        }
                        IconButton(onClick = { toggleFavorite(chat.id) }) {
                            Icon(
                                if (chat.id.toString() in favoriteChatIds) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = if (chat.id.toString() in favoriteChatIds) "إزالة من المفضلة المحلية" else "إضافة إلى المفضلة المحلية",
                                tint = if (chat.id.toString() in favoriteChatIds) Color(0xFFE5A000) else muted
                            )
                        }
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(104.dp).clip(CircleShape).background(primary.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                        Icon(descriptions.first, null, tint = primary, modifier = Modifier.size(48.dp))
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(
                        if (query.trim().length >= 2) "لا توجد نتائج مطابقة" else descriptions.second,
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(9.dp))
                    Text(
                        if (query.trim().length >= 2) "جرّب اسماً أو كلمة مختلفة للبحث في محادثات Telegram."
                        else descriptions.third,
                        fontSize = 13.sp, lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .62f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    val syncStatus by TelegramChatStore.syncStatus
                    val visibleStatus = if (query.trim().length >= 2) searchStatus else syncStatus
                    Surface(color = primary.copy(alpha = .10f), shape = RoundedCornerShape(12.dp)) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Info, null, tint = primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(visibleStatus.ifBlank { " " }, color = primary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                            OutlinedButton(onClick = {
                                if (query.trim().length >= 2) TelegramChatStore.searchChats(query)
                                else TelegramChatStore.retry()
                            }) {
                                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (query.trim().length >= 2) "إعادة البحث" else "إعادة محاولة المزامنة")
                            }
                        }
                    }
                }
            }
        }
    }
}


private fun openDownloadedMedia(context: Context, message: org.drinkless.tdlib.TdApi.Message) {
    val file = TelegramChatStore.mediaFile(message)
    val path = file?.local?.path.orEmpty()
    if (file?.local?.isDownloadingCompleted != true || path.isBlank() || !File(path).isFile) {
        Toast.makeText(context, "لم يكتمل تنزيل الملف بعد.", Toast.LENGTH_SHORT).show()
        return
    }
    val mimeType = when (val body = message.content) {
        is org.drinkless.tdlib.TdApi.MessageVideo -> body.video.mimeType.ifBlank { "video/mp4" }
        is org.drinkless.tdlib.TdApi.MessageAnimation -> body.animation.mimeType.ifBlank { "video/mp4" }
        is org.drinkless.tdlib.TdApi.MessageAudio -> body.audio.mimeType.ifBlank { "audio/*" }
        is org.drinkless.tdlib.TdApi.MessageVoiceNote -> body.voiceNote.mimeType.ifBlank { "audio/*" }
        is org.drinkless.tdlib.TdApi.MessageDocument -> body.document.mimeType.ifBlank { "*/*" }
        is org.drinkless.tdlib.TdApi.MessageVideoNote -> "video/mp4"
        is org.drinkless.tdlib.TdApi.MessageSticker -> "image/webp"
        else -> "*/*"
    }
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
        val viewIntent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(viewIntent, "فتح الملف"))
    } catch (_: Exception) {
        Toast.makeText(context, "لا يوجد تطبيق مناسب لفتح هذا الملف.", Toast.LENGTH_LONG).show()
    }
}

private fun openArchivedMedia(context: Context, file: File) {
    if (!file.isFile) {
        Toast.makeText(context, "الملف المؤرشف غير موجود.", Toast.LENGTH_SHORT).show()
        return
    }
    val extension = file.extension.lowercase()
    val mimeType = android.webkit.MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(extension)
        ?: when (extension) {
            "mkv", "m4v", "mov", "3gp" -> "video/*"
            "opus", "amr", "flac" -> "audio/*"
            else -> "*/*"
        }
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "فتح الوسيط المؤرشف"))
    } catch (_: Exception) {
        Toast.makeText(context, "لا يوجد تطبيق مناسب لفتح هذا الملف.", Toast.LENGTH_LONG).show()
    }
}

private fun decodeChatImage(path: String): androidx.compose.ui.graphics.ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > 1280 || bounds.outHeight / sampleSize > 1280) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}

private fun savePhotoToGallery(context: Context, file: org.drinkless.tdlib.TdApi.File): String {
    val sourcePath = file.local?.path.orEmpty()
    val source = File(sourcePath)
    if (file.local?.isDownloadingCompleted != true || !source.isFile) {
        return "يجب اكتمال تنزيل الصورة أولاً."
    }
    val resolver = context.contentResolver
    val extension = source.extension.lowercase().ifBlank { "jpg" }
    val mime = when (extension) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
    val displayName = "Fadfada_${System.currentTimeMillis()}.$extension"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
        put(MediaStore.Images.Media.MIME_TYPE, mime)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Fadfada")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        } else {
            @Suppress("DEPRECATION")
            val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Fadfada")
            if (!directory.exists() && !directory.mkdirs()) return "تعذر إنشاء مجلد الصور."
            @Suppress("DEPRECATION")
            put(MediaStore.Images.Media.DATA, File(directory, displayName).absolutePath)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: return "تعذر إنشاء ملف في معرض الصور."
    return try {
        resolver.openOutputStream(uri)?.use { output -> source.inputStream().use { it.copyTo(output) } }
            ?: throw IllegalStateException("تعذر فتح ملف الوجهة")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, ready, null, null)
        }
        "تم حفظ الصورة في معرض الهاتف."
    } catch (error: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        "تعذر حفظ الصورة: ${error.localizedMessage ?: "خطأ غير معروف"}"
    }
}

@Composable
private fun FullScreenPhoto(bitmap: androidx.compose.ui.graphics.ImageBitmap, onDismiss: () -> Unit, onSave: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                bitmap = bitmap,
                contentDescription = "عرض الصورة بالحجم الكامل",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(bitmap) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
            Row(
                Modifier.align(Alignment.TopEnd).fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onSave) {
                    Icon(Icons.Default.Download, contentDescription = "حفظ الصورة", tint = Color.White)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق الصورة", tint = Color.White)
                }
            }
            Text(
                "اسحب للتكبير والتحريك • ${(scale * 100).toInt()}%",
                Modifier.align(Alignment.BottomCenter).padding(16.dp),
                color = Color.White.copy(alpha = .85f),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun MessageBookmarkButton(chatId: Long, messageId: Long) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("fadfada_saved_messages", Context.MODE_PRIVATE)
    }
    val itemKey = "$chatId:$messageId"
    var saved by remember(chatId, messageId) {
        mutableStateOf(preferences.getStringSet("items", emptySet()).orEmpty().contains(itemKey))
    }
    IconButton(
        onClick = {
            val updated = preferences.getStringSet("items", emptySet()).orEmpty().toMutableSet()
            if (saved) updated.remove(itemKey) else updated.add(itemKey)
            preferences.edit().putStringSet("items", updated).apply()
            saved = !saved
            Toast.makeText(
                context,
                if (saved) "أُضيفت الرسالة إلى المحفوظات المحلية" else "أُزيلت الرسالة من المحفوظات المحلية",
                Toast.LENGTH_SHORT
            ).show()
        },
        modifier = Modifier.size(30.dp)
    ) {
        Icon(
            if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
            contentDescription = if (saved) "إزالة من المحفوظات المحلية" else "حفظ الرسالة محلياً",
            tint = if (saved) MaterialTheme.colorScheme.primary else muted,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun MessageTranslation(originalText: String, primary: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("fadfada_settings", Context.MODE_PRIVATE)
    }
    var expanded by remember(originalText) { mutableStateOf(false) }
    var translated by remember(originalText) { mutableStateOf("") }
    var status by remember(originalText) { mutableStateOf("") }
    var translating by remember(originalText) { mutableStateOf(false) }
    val targetCode = preferences.getString("translation_target", "ar") ?: "ar"

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        TextButton(
            onClick = {
                if (translated.isNotBlank()) {
                    expanded = !expanded
                } else if (!translating) {
                    val target = TranslateLanguage.fromLanguageTag(targetCode)
                    if (target == null) {
                        status = "لغة الترجمة المختارة غير مدعومة حالياً."
                    } else {
                        translating = true
                        status = "جارٍ اكتشاف اللغة وتجهيز الترجمة…"
                        val languageIdentifier = LanguageIdentification.getClient()
                        languageIdentifier.identifyLanguage(originalText)
                            .addOnSuccessListener { detected ->
                                languageIdentifier.close()
                                val source = TranslateLanguage.fromLanguageTag(detected)
                                if (source == null || detected == "und") {
                                    translating = false
                                    status = "تعذر تحديد لغة النص."
                                } else if (source == target) {
                                    translating = false
                                    translated = originalText
                                    expanded = true
                                    status = "النص مكتوب باللغة المختارة بالفعل."
                                } else {
                                    val translator = Translation.getClient(
                                        TranslatorOptions.Builder()
                                            .setSourceLanguage(source)
                                            .setTargetLanguage(target)
                                            .build()
                                    )
                                    translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
                                        .addOnSuccessListener {
                                            translator.translate(originalText)
                                                .addOnSuccessListener { result ->
                                                    translated = result
                                                    expanded = true
                                                    status = "تمت الترجمة على الجهاز."
                                                    translating = false
                                                    translator.close()
                                                }
                                                .addOnFailureListener {
                                                    status = "تعذرت ترجمة هذه الرسالة. حاول مجدداً."
                                                    translating = false
                                                    translator.close()
                                                }
                                        }
                                        .addOnFailureListener {
                                            status = "تعذر تنزيل نموذج اللغة. تحقق من اتصال الإنترنت."
                                            translating = false
                                            translator.close()
                                        }
                                }
                            }
                            .addOnFailureListener {
                                languageIdentifier.close()
                                translating = false
                                status = "تعذر اكتشاف لغة الرسالة."
                            }
                    }
                }
            },
            enabled = !translating,
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
        ) {
            if (translating) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Icon(Icons.Default.Translate, contentDescription = null, modifier = Modifier.size(15.dp), tint = primary)
            Spacer(Modifier.width(4.dp))
            Text(if (translated.isNotBlank() && expanded) "إخفاء الترجمة" else "ترجمة الرسالة", fontSize = 11.sp)
        }
        if (expanded && translated.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .55f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    translated,
                    modifier = Modifier.fillMaxWidth().padding(9.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 13.sp
                )
            }
        }
        if (status.isNotBlank()) {
            Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
        }
    }
}

@Composable
private fun DeletedArchivedMedia(file: File, primary: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val path = file.absolutePath
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                when (file.extension.lowercase()) {
                    "jpg", "jpeg", "png", "webp", "bmp", "gif" -> decodeChatImage(path)
                    "mp4", "m4v", "mkv", "webm", "mov", "3gp" -> {
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(path)
                            val frame = if (Build.VERSION.SDK_INT >= 27) {
                                retriever.getScaledFrameAtTime(
                                    0L,
                                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                    720,
                                    720
                                )
                            } else {
                                retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            }
                            frame?.let { original ->
                                val longestSide = maxOf(original.width, original.height)
                                if (longestSide <= 720) {
                                    original.asImageBitmap()
                                } else {
                                    val scale = 720f / longestSide
                                    val scaled = android.graphics.Bitmap.createScaledBitmap(
                                        original,
                                        (original.width * scale).toInt().coerceAtLeast(1),
                                        (original.height * scale).toInt().coerceAtLeast(1),
                                        true
                                    )
                                    if (scaled !== original) original.recycle()
                                    scaled.asImageBitmap()
                                }
                            }
                        } finally {
                            retriever.release()
                        }
                    }
                    else -> null
                }
            }.getOrNull()
        }
    }
    val durationLabel by produceState<String?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            val extension = file.extension.lowercase()
            val timedMedia = extension in setOf(
                "mp4", "m4v", "mkv", "webm", "mov", "3gp",
                "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr"
            )
            if (!timedMedia) null else runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(path)
                    val durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: return@runCatching null
                    if (durationMs <= 0L) return@runCatching null
                    val totalSeconds = durationMs / 1000L
                    val hours = totalSeconds / 3600L
                    val minutes = (totalSeconds % 3600L) / 60L
                    val seconds = totalSeconds % 60L
                    if (hours > 0L) {
                        String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                    } else {
                        String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds)
                    }
                } finally {
                    retriever.release()
                }
            }.getOrNull()
        }
    }
    var savePath by remember(path) { mutableStateOf<String?>(null) }
    var showFullScreen by remember(path) { mutableStateOf(false) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val sourcePath = savePath
        savePath = null
        if (uri != null && !sourcePath.isNullOrBlank()) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val source = File(sourcePath)
                        require(source.isFile) { "النسخة المحفوظة غير موجودة." }
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("تعذر فتح موقع الحفظ.")
                        "تم حفظ الوسيط المحفوظ بنجاح."
                    }.getOrElse { "تعذر الحفظ: ${it.localizedMessage ?: "خطأ غير معروف"}" }
                }
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!,
                contentDescription = "وسيط محفوظ لرسالة محذوفة",
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                    .clip(RoundedCornerShape(12.dp)).clickable { showFullScreen = true },
                contentScale = ContentScale.Fit
            )
            FullScreenPhoto(
                bitmap = bitmap!!,
                onDismiss = { showFullScreen = false },
                onSave = {
                    savePath = path
                    saveLauncher.launch(file.name)
                }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val extension = file.extension.lowercase()
            val typeLabel = when (extension) {
                "mp4", "m4v", "mkv", "webm", "mov", "3gp" -> "🎬 فيديو محفوظ"
                "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr" -> "🎵 ملف صوتي محفوظ"
                "pdf" -> "📕 مستند PDF محفوظ"
                "zip", "rar", "7z" -> "🗜 أرشيف مضغوط محفوظ"
                else -> "📎 ملف وسائط محفوظ"
            }
            Text(typeLabel, color = primary, fontSize = 13.sp)
            Text(file.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp)
            if (durationLabel != null) {
                Text(
                    "المدة: $durationLabel",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
            Text(
                android.text.format.Formatter.formatShortFileSize(context, file.length()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
        }
        OutlinedButton(
            onClick = { openArchivedMedia(context, file) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("فتح الوسيط بتطبيق مناسب")
        }
        OutlinedButton(
            onClick = {
                savePath = path
                saveLauncher.launch(file.name)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("حفظ النسخة المحفوظة في الهاتف")
        }
    }
}

@Composable
private fun ChatMessageMedia(message: org.drinkless.tdlib.TdApi.Message, primary: Color) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Subscribe to TDLib file updates so progress, completion and retry states
    // are reflected immediately instead of waiting for an unrelated recomposition.
    val currentMediaFiles by TelegramChatStore.mediaFiles
    val isPhoto = message.content is org.drinkless.tdlib.TdApi.MessagePhoto
    val mainFile = TelegramChatStore.mediaFile(message)?.let { currentMediaFiles[it.id] ?: it }
    val previewFile = (if (isPhoto) mainFile else TelegramChatStore.mediaThumbnailFile(message))
        ?.let { currentMediaFiles[it.id] ?: it }
    val previewPath = previewFile?.local?.takeIf { it.isDownloadingCompleted }?.path.orEmpty()
    val completedMediaPath = mainFile?.local?.takeIf { it.isDownloadingCompleted }?.path.orEmpty()
    val mediaDurationLabel by produceState<String?>(initialValue = null, completedMediaPath) {
        value = if (completedMediaPath.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(completedMediaPath)
                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    durationMs?.takeIf { it > 0L }?.let { duration ->
                        val totalSeconds = duration / 1000L
                        val hours = totalSeconds / 3600L
                        val minutes = (totalSeconds % 3600L) / 60L
                        val seconds = totalSeconds % 60L
                        if (hours > 0L) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                        else String.format(java.util.Locale.ROOT, "%02d:%02d", minutes, seconds)
                    }
                } finally {
                    retriever.release()
                }
            }.getOrNull()
        }
    }
    var showFullScreen by remember(message.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var pendingMediaSavePath by remember(message.id) { mutableStateOf<String?>(null) }
    val saveMediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val sourcePath = pendingMediaSavePath
        pendingMediaSavePath = null
        if (uri != null && !sourcePath.isNullOrBlank()) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val source = File(sourcePath)
                        require(source.isFile) { "الملف الأصلي غير موجود." }
                        context.contentResolver.openOutputStream(uri)?.use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("تعذر فتح موقع الحفظ.")
                        "تم حفظ الملف بنجاح."
                    }.getOrElse { "تعذر حفظ الملف: ${it.localizedMessage ?: "خطأ غير معروف"}" }
                }
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        }
    }
    val savePhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && mainFile != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { savePhotoToGallery(context, mainFile) }
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        } else if (!granted) {
            Toast.makeText(context, "يلزم السماح بالوصول إلى الصور لحفظها على هذا الإصدار من Android.", Toast.LENGTH_LONG).show()
        }
    }
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, previewPath) {
        value = if (previewPath.isBlank()) null else withContext(Dispatchers.IO) {
            runCatching { decodeChatImage(previewPath) }.getOrNull()
        }
    }
    val savePhoto: () -> Unit = {
        if (mainFile?.local?.isDownloadingCompleted != true) {
            Toast.makeText(context, "نزّل الصورة أولاً قبل حفظها.", Toast.LENGTH_SHORT).show()
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            savePhotoLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else if (mainFile != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { savePhotoToGallery(context, mainFile) }
                Toast.makeText(context, result, Toast.LENGTH_LONG).show()
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = TelegramChatStore.mediaLabel(message),
            modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                .clip(RoundedCornerShape(12.dp)).clickable { showFullScreen = true },
            contentScale = ContentScale.Fit
        )
        if (isPhoto && mainFile?.local?.isDownloadingCompleted == true) {
            OutlinedButton(onClick = savePhoto, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("حفظ الصورة في معرض الهاتف")
            }
        }
    } else if (previewFile != null) {
        OutlinedButton(
            onClick = { TelegramChatStore.downloadMedia(message, thumbnail = !isPhoto) },
            modifier = Modifier.fillMaxWidth(),
            enabled = previewFile.local?.isDownloadingActive != true &&
                previewFile.local?.isDownloadingCompleted != true
        ) {
            Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (previewFile.local?.isDownloadingActive == true) "جارٍ تنزيل المعاينة…"
                else if (isPhoto) "عرض الصورة"
                else "تنزيل معاينة الوسائط"
            )
        }
    }

    if (!isPhoto && mainFile != null) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            OutlinedButton(
                onClick = {
                    if (mainFile.local?.isDownloadingCompleted == true) openDownloadedMedia(context, message)
                    else TelegramChatStore.downloadMedia(message)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = mainFile.local?.isDownloadingActive != true
            ) {
                Icon(
                    if (mainFile.local?.isDownloadingCompleted == true) Icons.Default.OpenInNew else Icons.Default.Download,
                    null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        mainFile.local?.isDownloadingCompleted == true -> "فتح ${TelegramChatStore.mediaLabel(message)}"
                        mainFile.local?.isDownloadingActive == true -> "جارٍ تنزيل ${TelegramChatStore.mediaLabel(message)}…"
                        else -> "تنزيل ${TelegramChatStore.mediaLabel(message)}"
                    }
                )
            }
            if (mainFile.local?.isDownloadingCompleted == true) {
                OutlinedButton(
                    onClick = {
                        val path = mainFile.local?.path.orEmpty()
                        if (path.isNotBlank()) {
                            pendingMediaSavePath = path
                            val suggestedName = File(path).name
                                .takeIf { it.isNotBlank() }
                                ?: "telegram_media"
                            saveMediaLauncher.launch(suggestedName)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("حفظ نسخة في الهاتف")
                }
            }
            if (mainFile.local?.isDownloadingCompleted == true) {
                val localPath = mainFile.local.path
                val localSize = if (localPath.isNotBlank()) File(localPath).takeIf { it.isFile }?.length() else null
                val details = buildList {
                    if (localSize != null && localSize > 0L) add("الحجم: ${formatStorageBytes(localSize)}")
                    if (mediaDurationLabel != null) add("المدة: $mediaDurationLabel")
                }
                if (details.isNotEmpty()) {
                    Text(details.joinToString("  •  "), color = muted, fontSize = 11.sp)
                }
            }
            if (mainFile.local?.isDownloadingActive == true) {
                val totalBytes = mainFile.size
                val downloadedBytes = mainFile.local.downloadedSize.coerceAtLeast(0L)
                if (totalBytes > 0L) {
                    val progress = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                    val percentage = (progress * 100f).toInt()
                    LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
                    Text(
                        "$percentage% • ${formatStorageBytes(downloadedBytes)} من ${formatStorageBytes(totalBytes)}",
                        color = muted,
                        fontSize = 10.sp
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        if (downloadedBytes > 0L) "تم تنزيل ${formatStorageBytes(downloadedBytes)}"
                        else "جارٍ تنزيل الملف…",
                        color = muted,
                        fontSize = 10.sp
                    )
                }
            }
        }
    } else if (isPhoto && mainFile?.local?.isDownloadingActive == true && bitmap == null) {
        Text("جارٍ تنزيل الصورة…", color = primary, fontSize = 11.sp)
    }

    if (showFullScreen && bitmap != null) {
        FullScreenPhoto(bitmap!!, onDismiss = { showFullScreen = false }, onSave = savePhoto)
    }
}

@Composable
private fun ProfileScreen(modifier: Modifier, onBack: () -> Unit) {
    val profile by TelegramChatStore.currentProfile
    val status by TelegramChatStore.profileStatus
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "رجوع") }
                Text("الملف الشخصي", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(104.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
                        Text(profile?.name?.firstOrNull()?.uppercase() ?: "؟", fontSize = 38.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(profile?.name ?: "ملف Telegram", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    if (!profile?.username.isNullOrBlank()) Text("@${profile?.username}", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                    if (profile?.premium == true) Text("Telegram Premium", color = Color(0xFFB68A32), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(status, color = muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
        }
        item {
            SettingsCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                    ProfileDetailRow(Icons.Default.Badge, "الاسم", profile?.name ?: "غير متاح")
                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = .15f))
                    ProfileDetailRow(Icons.Default.AlternateEmail, "اسم المستخدم", profile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "غير محدد")
                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = .15f))
                    ProfileDetailRow(Icons.Default.Phone, "رقم الهاتف", profile?.phone?.takeIf { it.isNotBlank() } ?: "غير متاح")
                    Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = .15f))
                    ProfileDetailRow(Icons.Default.Fingerprint, "معرّف Telegram", profile?.id?.toString() ?: "غير متاح")
                }
            }
        }
        item { Text("تُقرأ هذه البيانات من حساب Telegram المتصل. تعديل الاسم والصورة والنبذة سيُضاف عبر واجهات Telegram المخصصة بعد استكمال التحقق من صلاحيات التعديل.", color = muted, fontSize = 12.sp, lineHeight = 18.sp) }
    }
}

@Composable
private fun ProfileDetailRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = muted, fontSize = 11.sp)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}
@Composable
private fun ContactsScreen(modifier: Modifier, onOpen: (TelegramContactItem) -> Unit) {
    val contacts by TelegramChatStore.contacts
    val status by TelegramChatStore.contactsStatus
    var query by remember { mutableStateOf("") }
    val visible = contacts.filter {
        it.title.contains(query, true) || it.username.contains(query, true) || it.phone.contains(query)
    }
    Column(modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("جهات الاتصال", fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("الأشخاص المرتبطون بحساب Telegram", fontSize = 11.sp, color = muted)
            }
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = .09f)
            ) {
                Text(
                    contacts.size.toString(),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            placeholder = { Text("ابحث بالاسم أو اسم المستخدم أو الرقم") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (query.isNotBlank()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "مسح البحث") }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp)
        )
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        if (query.isBlank()) Icons.Default.Contacts else Icons.Default.Search,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(42.dp)
                    )
                    Text(
                        if (query.isNotBlank() && contacts.isNotEmpty()) "لا توجد نتائج تطابق بحثك."
                        else status,
                        textAlign = TextAlign.Center,
                        color = muted
                    )
                    if (query.isBlank() && contacts.isEmpty()) {
                        TextButton(onClick = { TelegramChatStore.retry() }) {
                            Text("إعادة تحميل جهات الاتصال")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 3.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                items(visible.size) { index ->
                    val contact = visible[index]
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(contact) },
                        shape = RoundedCornerShape(17.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(47.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    contact.title.trim().take(1).ifBlank { "؟" },
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(contact.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                Text(
                                    if (contact.username.isNotBlank()) "@${contact.username}" else contact.phone.ifBlank { "جهة اتصال Telegram" },
                                    color = muted,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                            Icon(
                                Icons.Default.ChatBubbleOutline,
                                null,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = .8f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyFeatureScreen(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    val profile by TelegramChatStore.currentProfile
    val isCallsPage = title == "المكالمات"
    val connected = profile != null
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)
    ) {
        item {
            Text(title, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("فضفضة تلجرام", color = muted, fontSize = 12.sp)
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Box(
                        Modifier.size(86.dp).clip(RoundedCornerShape(28.dp))
                            .background(Brush.linearGradient(listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = .18f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = .12f)
                            ))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(39.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(30.dp),
                        color = if (connected) MaterialTheme.colorScheme.primary.copy(alpha = .09f)
                            else MaterialTheme.colorScheme.error.copy(alpha = .09f)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                Modifier.size(7.dp).clip(CircleShape)
                                    .background(if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            )
                            Text(
                                if (connected) "الحساب متصل" else "بانتظار ربط الحساب",
                                color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(
                        if (isCallsPage) "سجل المكالمات السابق غير متاح في هذه الواجهة حالياً. لن نعرض سجلاً وهمياً."
                        else description,
                        textAlign = TextAlign.Center,
                        color = muted,
                        fontSize = 13.sp,
                        lineHeight = 21.sp
                    )
                }
            }
        }
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(17.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = .07f)
            ) {
                Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (isCallsPage) "ما المتاح حالياً؟" else "هذه المساحة مرتبطة بحسابك",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isCallsPage) "يمكن استخدام الدردشات وجهات الاتصال والملف الشخصي بعد تسجيل الدخول. دعم سجل المكالمات يحتاج تنفيذاً منفصلاً."
                            else "ستظهر البيانات الحقيقية التي يوفرها Telegram بعد اكتمال تسجيل الدخول والمزامنة.",
                            fontSize = 11.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
                        )
                    }
                }
            }
        }
        if (isCallsPage) {
            item {
                SettingsCard {
                    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        SettingsIcon(Icons.Default.PhoneInTalk)
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("المكالمات المباشرة", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("ستظهر حالة المكالمة عند إضافة واجهة الاتصال.", color = muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

private data class ExternalTheme(val id: String, val title: String, val primary: Color, val secondary: Color)
private val externalThemes = listOf(
    ExternalTheme("classic", "فضفضة الأصلي", Color(0xFF287E9A), Color(0xFF65C8C0)),
    ExternalTheme("syrian", "العلم السوري", Color(0xFF168447), Color(0xFFCE3038)),
    ExternalTheme("forest", "الغابة", Color(0xFF286747), Color(0xFF9BBF78)),
    ExternalTheme("lavender", "اللافندر", Color(0xFF8064B5), Color(0xFFB9A1D9)),
    ExternalTheme("gold", "الأسود والذهبي", Color(0xFFC5A04B), Color(0xFFE1C878)),
    ExternalTheme("pastel", "الباستيل", Color(0xFF8AA6C1), Color(0xFFE5A9B4))
)

private fun applyLauncherTheme(context: Context, id: String) {
    val aliases = mapOf(
        "classic" to "LauncherClassic",
        "syrian" to "LauncherSyrian",
        "forest" to "LauncherForest",
        "lavender" to "LauncherLavender",
        "gold" to "LauncherGold",
        "pastel" to "LauncherPastel"
    )
    val selected = aliases[id] ?: aliases.getValue("classic")
    aliases.values.forEach { alias ->
        val component = ComponentName(context, "${context.packageName}.$alias")
        context.packageManager.setComponentEnabledSetting(
            component,
            if (alias == selected) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    dark: Boolean,
    onToggleDark: () -> Unit,
    selectedTheme: ThemePalette,
    onSelectTheme: (String) -> Unit,
    selectedExternalThemeId: String,
    onSelectExternalTheme: (String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val languagePrefs = remember(context) { context.getSharedPreferences("fadfada_language_settings", Context.MODE_PRIVATE) }
    var page by remember { mutableStateOf("home") }
    var themeTab by remember { mutableStateOf("external") }
    var targetLanguage by remember { mutableStateOf(languagePrefs.getString("translation_target", "ar") ?: "ar") }
    var languageMenuExpanded by remember { mutableStateOf(false) }
    var cacheBytes by remember(context) { mutableStateOf(0L) }
    var archiveFileCount by remember { mutableStateOf(0) }
    var archiveBytes by remember { mutableStateOf(0L) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    val storageScope = rememberCoroutineScope()

    fun temporaryCacheFiles(): List<File> {
        val root = context.cacheDir
        val knownDirectories = listOf(File(root, "camera"), File(root, "document-scan"))
            .filter { it.exists() }
        val generatedFiles = root.listFiles().orEmpty().filter {
            it.isFile && (it.name.startsWith("fadfada_camera_") || it.name.startsWith("Fadfada_Scan_"))
        }
        return knownDirectories + generatedFiles
    }

    fun readCacheSize(): Long = temporaryCacheFiles()
        .flatMap { file -> if (file.isDirectory) file.walkTopDown().filter { it.isFile }.toList() else listOf(file) }
        .sumOf { it.length() }

    val archiveAccountId = TelegramChatStore.currentProfile.value?.id
    LaunchedEffect(context) {
        cacheBytes = withContext(Dispatchers.IO) { readCacheSize() }
    }
    LaunchedEffect(context, archiveAccountId) {
        val stats = withContext(Dispatchers.IO) { TelegramChatStore.archivedMediaStats() }
        archiveFileCount = stats.first
        archiveBytes = stats.second
    }

    BackHandler(enabled = page != "home") {
        page = "home"
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (page != "home") {
                    IconButton(onClick = { page = "home" }) { Icon(Icons.Default.ArrowBack, "رجوع") }
                }
                Column(Modifier.weight(1f)) {
                    Text(if (page == "home") "الإعدادات" else when(page) {
                        "account" -> "ربط حساب Telegram"
                        "themes" -> "المظهر والثيمات"
                        "privacy" -> "الخصوصية"
                        "features" -> "الميزات"
                        "notifications" -> "الإشعارات"
                        "chats" -> "إعدادات المحادثات"
                        "storage" -> "التنزيل والتخزين"
                        "language" -> "اللغة والترجمة"
                        "about" -> "حول التطبيق"
                        else -> "الإعدادات"
                    }, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text(if (page == "home") "خصص فضفضة بالطريقة التي تناسبك" else "إعدادات فضفضة تلجرام", color = muted, fontSize = 12.sp)
                }
            }
        }
        if (page == "home") {
            item { SettingsCategory(Icons.Default.AccountCircle, "ربط حساب Telegram", "حفظ بيانات التطبيق على هذا الهاتف بصورة مشفّرة") { page = "account" } }
            item { SettingsCategory(Icons.Default.Palette, "المظهر والثيمات", "ثيمات خارجية وداخلية مستقلة") { page = "themes" } }
            item { SettingsCategory(Icons.Default.Security, "الخصوصية", "إعدادات الظهور والحماية والوسائط") { page = "privacy" } }
            item { SettingsCategory(Icons.Default.AutoAwesome, "الميزات", "أدوات إضافية للمحادثات والرسائل") { page = "features" } }
            item { SettingsCategory(Icons.Default.Notifications, "الإشعارات", "الصوت والاهتزاز ومعاينة الرسائل") { page = "notifications" } }
            item { SettingsCategory(Icons.Default.Chat, "إعدادات المحادثات", "الخط وحجم النص وطريقة العرض") { page = "chats" } }
            item { SettingsCategory(Icons.Default.Storage, "التنزيل والتخزين", "إدارة التنزيلات ومساحة التخزين") { page = "storage" } }
            item { SettingsCategory(Icons.Default.Translate, "اللغة والترجمة", "لغة الواجهة وترجمة الرسائل والصور والصوت") { page = "language" } }
            item { SettingsCategory(Icons.Default.Info, "حول التطبيق", "معلومات النسخة والتطبيق") { page = "about" } }
        } else if (page == "account") {
            item { TelegramCredentialsSettings() }
        } else if (page == "themes") {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("external" to "الثيمات الخارجية", "internal" to "الثيمات الداخلية").forEach { (id, label) ->
                        val selected = themeTab == id
                        Surface(Modifier.weight(1f).clickable { themeTab = id }, shape = RoundedCornerShape(13.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .2f))) {
                            Text(label, Modifier.padding(vertical = 13.dp, horizontal = 5.dp), textAlign = TextAlign.Center,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (themeTab == "external") {
                item { Text("تغيّر شكل التطبيق على شاشة الهاتف، بما في ذلك أيقونة التشغيل. قد يحتاج مشغّل الهاتف إلى تحديث الأيقونة.", color = muted, fontSize = 12.sp, lineHeight = 18.sp) }
                items(externalThemes.size) { index ->
                    val theme = externalThemes[index]
                    SettingsCard(modifier = Modifier.clickable { onSelectExternalTheme(theme.id) },
                        border = if (selectedExternalThemeId == theme.id) BorderStroke(2.dp, theme.primary) else null) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(Brush.linearGradient(listOf(theme.primary, theme.secondary))), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Forum, null, tint = Color.White)
                            }
                            Spacer(Modifier.width(13.dp))
                            Text(theme.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            if (selectedExternalThemeId == theme.id) Icon(Icons.Default.CheckCircle, null, tint = theme.primary)
                        }
                    }
                }
            } else {
                item { Text("تغيّر ألوان التطبيق ومظهر المحادثات والقوائم من الداخل فقط.", color = muted, fontSize = 12.sp) }
                item {
                    SettingsCard {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            SettingsIcon(Icons.Default.DarkMode)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("الوضع الداكن", fontWeight = FontWeight.SemiBold)
                                Text("تفعيل المظهر الداكن الداخلي", color = muted, fontSize = 11.sp)
                            }
                            Switch(checked = dark, onCheckedChange = { onToggleDark() })
                        }
                    }
                }
                items(themePalettes.size) { index ->
                    val palette = themePalettes[index]
                    SettingsCard(modifier = Modifier.clickable { onSelectTheme(palette.id) },
                        border = if (selectedTheme.id == palette.id) BorderStroke(2.dp, palette.primary) else null) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(25.dp).clip(CircleShape).background(palette.primary))
                                Box(Modifier.size(25.dp).clip(CircleShape).background(palette.secondary))
                                Box(Modifier.size(25.dp).clip(CircleShape).background(palette.background))
                            }
                            Spacer(Modifier.width(13.dp))
                            Text(palette.title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            if (selectedTheme.id == palette.id) Icon(Icons.Default.CheckCircle, null, tint = palette.primary)
                        }
                    }
                }
            }
        } else if (page == "privacy") {
            item { SectionNotice("إعدادات الخصوصية التي تتطلب اتصالاً بحساب Telegram ستصبح قابلة للتطبيق بعد ربط الحساب.") }
            item { PreferenceSwitch("إخفاء حالة الظهور", "خيار واجهة محفوظ محلياً؛ يحتاج دعم Telegram بعد الربط.", "privacy_hide_status") }
            item { PreferenceSwitch("معاينة إعدادات الخصوصية", "مراجعة الخيارات قبل تطبيقها على الحساب.", "privacy_preview") }
            item { PreferenceSwitch("إدارة الوسائط المؤقتة", "لا يتجاوز هذا الخيار حماية المحتوى أو قيود Telegram.", "temporary_media") }
        } else if (page == "features") {
            item { SectionNotice("هذه تفضيلات محلية حالياً. الوظائف المرتبطة بالرسائل ستُفعّل بعد ربط Telegram وتنفيذ دعمها.") }
            item { PreferenceSwitch("وضع الشبح", "تفضيل محلي؛ لا يخفي القراءة أو الظهور فعلياً قبل الربط.", "ghost_mode") }
            item { PreferenceSwitch("أدوات إدارة الرسائل", "إعداد واجهة لأدوات الرسائل المتاحة والمسموح بها.", "message_tools") }
            item { PreferenceSwitch("حفظ الوسائط المسموح بها", "للصور والفيديوهات التي يسمح Telegram بحفظها.", "media_saving") }
        } else if (page == "notifications") {
            item { SectionNotice("خيارات الإشعارات ستتصل بإشعارات Telegram بعد ربط الحساب.") }
            item { PreferenceSwitch("الإشعارات", "تشغيل أو إيقاف إشعارات التطبيق.", "notifications_enabled") }
            item { PreferenceSwitch("معاينة نص الرسالة", "إظهار محتوى الرسالة في الإشعار بعد الربط.", "notification_preview") }
            item { PreferenceSwitch("الاهتزاز", "تفضيل الاهتزاز للإشعارات.", "notification_vibration") }
        } else if (page == "chats") {
            item { PreferenceSwitch("إظهار معاينة الرسائل", "تفضيل عرض محتوى الرسائل في القائمة.", "chat_preview") }
            item { PreferenceSwitch("ترتيب المحادثات حسب الأحدث", "تفضيل ترتيب قائمة المحادثات.", "chat_sort_recent") }
            item { SectionNotice("خيارات العرض محفوظة محلياً؛ ستؤثر على المحادثات بعد ربط Telegram.") }
        } else if (page == "storage") {
            item { PreferenceSwitch("التنزيل التلقائي للصور", "تفضيل محلي للتنزيل بعد ربط الحساب.", "auto_download_photos") }
            item { PreferenceSwitch("التنزيل التلقائي للفيديو", "تفضيل محلي للتنزيل بعد ربط الحساب.", "auto_download_videos") }
            item { PreferenceSwitch("تنزيل وأرشفة وسائط المجموعات والقنوات تلقائياً", "عند التفعيل، ينزّل التطبيق الوسائط التي يسمح Telegram بحفظها عند وصولها أو تحميل سجل المحادثة، ثم يحتفظ بنسخة محلية بعد اكتمال التنزيل. يشمل ذلك الصور والفيديوهات والرسوم المتحركة والصوتيات والملفات والملصقات. قد يستهلك بيانات ومساحة تخزين؛ ولا يحفظ المحتوى المحمي أو وسائط العرض لمرة واحدة.", "retain_downloaded_group_channel_photos") }
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsIcon(Icons.Default.Folder)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("أرشيف وسائط الحساب", fontWeight = FontWeight.SemiBold)
                                Text("الملفات المحفوظة محلياً للحساب الحالي", color = muted, fontSize = 11.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("الملفات: $archiveFileCount", fontWeight = FontWeight.Medium)
                            Text(formatStorageBytes(archiveBytes), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text("الإحصاءات تخص الحساب المتصل فقط. لا تشمل ملفات الحسابات الأخرى أو الملفات القديمة المعزولة.", color = muted, fontSize = 11.sp, lineHeight = 17.sp)
                        OutlinedButton(
                            onClick = {
                                storageScope.launch {
                                    val stats = withContext(Dispatchers.IO) { TelegramChatStore.archivedMediaStats() }
                                    archiveFileCount = stats.first
                                    archiveBytes = stats.second
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("تحديث إحصاءات الأرشيف") }
                    }
                }
            }
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsIcon(Icons.Default.Storage)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("ذاكرة التخزين المؤقت", fontWeight = FontWeight.SemiBold)
                                Text("مساحة الملفات المؤقتة داخل التطبيق", color = muted, fontSize = 11.sp)
                            }
                            Text(formatStorageBytes(cacheBytes), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                        Text("يعرض حجم ملفات استوديو الكاميرا وماسح المستندات المؤقتة. لا يشمل ملفات الإرسال الجاري أو قاعدة بيانات Telegram.", color = muted, fontSize = 11.sp, lineHeight = 17.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    storageScope.launch {
                                        cacheBytes = withContext(Dispatchers.IO) { readCacheSize() }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("تحديث الحجم") }
                            Button(
                                onClick = { showClearCacheConfirm = true },
                                enabled = cacheBytes > 0L,
                                modifier = Modifier.weight(1f)
                            ) { Text("مسح المؤقت") }
                        }
                    }
                }
            }
        } else if (page == "language") {
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("لغة واجهة التطبيق", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text("الواجهة الحالية متاحة بالعربية. تعريب الواجهات الإنجليزية والتركية جارٍ، ولن نعرض اختياراً غير مكتمل على أنه لغة مدعومة.", color = muted, fontSize = 12.sp, lineHeight = 18.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = true, onClick = {})
                            Column(Modifier.weight(1f)) {
                                Text("العربية", fontWeight = FontWeight.Medium)
                                Text("متاحة", color = muted, fontSize = 11.sp)
                            }
                            Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = false, onClick = null, enabled = false)
                            Column {
                                Text("English · Türkçe", color = muted)
                                Text("قيد الإعداد", color = muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("لغة الترجمة المفضلة", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text("تُستخدم كوجهة افتراضية عند تفعيل محرك الترجمة. يمكن تخصيص لغة مختلفة لكل محادثة لاحقاً.", color = muted, fontSize = 12.sp, lineHeight = 18.sp)
                        Box {
                            OutlinedButton(onClick = { languageMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(when (targetLanguage) {
                                    "ar" -> "العربية"
                                    "en" -> "English"
                                    "tr" -> "Türkçe"
                                    "ku" -> "الكردية"
                                    "fr" -> "Français"
                                    "de" -> "Deutsch"
                                    "ru" -> "Русский"
                                    else -> "العربية"
                                })
                                Spacer(Modifier.weight(1f))
                                Icon(Icons.Default.ExpandMore, null)
                            }
                            DropdownMenu(expanded = languageMenuExpanded, onDismissRequest = { languageMenuExpanded = false }) {
                                listOf("ar" to "العربية", "en" to "English", "tr" to "Türkçe", "fr" to "Français", "de" to "Deutsch", "ru" to "Русский").forEach { (code, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            targetLanguage = code
                                            languagePrefs.edit().putString("translation_target", code).apply()
                                            languageMenuExpanded = false
                                        },
                                        trailingIcon = { if (targetLanguage == code) Icon(Icons.Default.Check, null) }
                                    )
                                }
                            }
                        }
                        Divider(color = MaterialTheme.colorScheme.outline.copy(alpha = .15f))
                        Text("تفضيلات الترجمة", fontWeight = FontWeight.SemiBold)
                        Text("اكتشاف لغة المصدر تلقائياً — يعمل عند طلب ترجمة الرسالة", color = muted, fontSize = 12.sp)
                        Text("إظهار النص الأصلي مع الترجمة — متاح داخل المحادثة", color = muted, fontSize = 12.sp)
                        Text("الترجمة التلقائية للرسائل الواردة — غير مفعلة حالياً", color = muted, fontSize = 12.sp)
                    }
                }
            }
            item {
                SectionNotice("يمكن ترجمة الرسائل النصية من داخل المحادثة بعد تنزيل نموذج اللغة المطلوب؛ تتم الترجمة على الجهاز وتبقى الرسالة الأصلية ظاهرة. ترجمة النص داخل الصور والمستندات والتفريغ الصوتي ما زالت قيد التطوير.")
            }
        } else if (page == "about") {
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Forum, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("فضفضة تلجرام", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("الإصدار 0.5.0 · نسخة تطوير", color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("يتصل التطبيق بحساب Telegram عبر TDLib. بعض الوظائف المتقدمة ما زالت قيد التطوير.", color = muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            title = { Text("مسح الملفات المؤقتة؟") },
            text = { Text("سيحذف التطبيق ملفات الكاميرا ومسح المستندات المؤقتة التي أنشأها هذا التطبيق فقط. ستبقى ملفات الإرسال الجاري وقاعدة بيانات Telegram والرسائل السحابية دون تغيير.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearCacheConfirm = false
                    storageScope.launch {
                        val cleanup = withContext(Dispatchers.IO) {
                            val before = readCacheSize()
                            var failedTargets = 0
                            temporaryCacheFiles().forEach { file ->
                                if (file.exists() && !file.deleteRecursively() && file.exists()) {
                                    failedTargets += 1
                                }
                            }
                            val remaining = readCacheSize()
                            Triple((before - remaining).coerceAtLeast(0L), remaining, failedTargets)
                        }
                        cacheBytes = cleanup.second
                        val message = buildString {
                            append("تم تحرير ${formatStorageBytes(cleanup.first)} من الملفات المؤقتة.")
                            if (cleanup.second > 0L) append(" المتبقي: ${formatStorageBytes(cleanup.second)}.")
                            if (cleanup.third > 0) append(" تعذر حذف بعض العناصر؛ حاول مجدداً.")
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }) { Text("مسح الملفات") }
            },
            dismissButton = { TextButton(onClick = { showClearCacheConfirm = false }) { Text("إلغاء") } }
        )
    }
}


private fun formatStorageBytes(bytes: Long): String {
    if (bytes < 1024L) return "${bytes} B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = -1
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    return String.format(java.util.Locale.ROOT, "%.1f %s", value, units[unit])
}

@Composable
private fun TelegramCredentialsSettings() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var apiId by remember { mutableStateOf(TelegramCredentialsStore.readApiId(context)) }
    var storedApiId by remember { mutableStateOf(TelegramCredentialsStore.readApiId(context)) }
    var apiHash by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(TelegramCredentialsStore.hasCredentials(context)) }
    var saveMessage by remember { mutableStateOf("") }
    var authState by remember { mutableStateOf(TelegramAuthManager.currentState()) }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionNotice("أدخل بيانات تطبيق Fadfada من my.telegram.org. تُحفظ القيم على هذا الهاتف مشفّرة، ولا تُرسل إلى GitHub.")
        OutlinedTextField(
            value = apiId,
            onValueChange = { apiId = it.filter(Char::isDigit).take(12); saveMessage = "" },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API ID") },
            singleLine = true
        )
        OutlinedTextField(
            value = apiHash,
            onValueChange = { apiHash = it.filterNot(Char::isWhitespace).take(128); saveMessage = "" },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(if (saved) "API HASH (اتركه فارغاً للإبقاء على المحفوظ)" else "API HASH") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        Button(
            onClick = {
                try {
                    if (apiId.toIntOrNull()?.let { it > 0 } != true) {
                        saveMessage = "أدخل API ID صحيحاً وأكبر من الصفر."
                    } else if (saved && apiId != storedApiId && apiHash.isBlank()) {
                        saveMessage = "غيّرت API ID؛ أدخل API HASH المطابق له أيضاً."
                    } else if (apiHash.isNotBlank() && !apiHash.matches(Regex("[0-9a-fA-F]{32}"))) {
                        saveMessage = "يجب أن يتكون API HASH من 32 رمزاً سداسياً عشرياً."
                    } else if (!saved && apiHash.isBlank()) {
                        saveMessage = "أدخل API HASH أولاً."
                    } else {
                        TelegramCredentialsStore.save(context, apiId, apiHash.takeIf { it.isNotBlank() })
                        apiHash = ""
                        storedApiId = apiId
                        saved = true
                        saveMessage = "تم حفظ بيانات التطبيق على هذا الهاتف بصورة مشفّرة."
                    }
                } catch (_: Exception) {
                    saveMessage = "تعذر حفظ البيانات بأمان على هذا الجهاز. حاول مجدداً."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("حفظ البيانات بأمان") }
        if (saved) {
            Text("بيانات التطبيق محفوظة على هذا الجهاز.", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
        }
        if (saveMessage.isNotBlank()) {
            Text(saveMessage, color = if (saveMessage.startsWith("تم")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }

        HorizontalDivider()
        Text("تسجيل الدخول إلى Telegram", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            "سيُنشئ التطبيق قاعدة بيانات Telegram محلية داخل مساحة التطبيق. لا تشارك رمز الدخول أو كلمة مرور التحقق مع أي شخص.",
            color = muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
        Button(
            onClick = {
                TelegramAuthManager.start(context) { next -> authState = next }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = saved && authState.stage != TelegramAuthManager.Stage.READY &&
                authState.stage != TelegramAuthManager.Stage.INITIALIZING &&
                authState.stage != TelegramAuthManager.Stage.WAIT_PHONE &&
                authState.stage != TelegramAuthManager.Stage.WAIT_CODE &&
                authState.stage != TelegramAuthManager.Stage.WAIT_PASSWORD
        ) { Text("بدء ربط حساب Telegram") }

        if (authState.stage == TelegramAuthManager.Stage.INITIALIZING) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (authState.message.isNotBlank() && authState.stage != TelegramAuthManager.Stage.IDLE) {
            Text(
                authState.message,
                color = if (authState.stage == TelegramAuthManager.Stage.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }
        when (authState.stage) {
            TelegramAuthManager.Stage.WAIT_PHONE -> {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("رقم الهاتف مع رمز الدولة") },
                    placeholder = { Text("+49…") },
                    singleLine = true
                )
                Button(onClick = { TelegramAuthManager.submitPhone(phone) }, modifier = Modifier.fillMaxWidth()) {
                    Text("إرسال رمز الدخول")
                }
            }
            TelegramAuthManager.Stage.WAIT_CODE -> {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(10) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("رمز Telegram") },
                    singleLine = true
                )
                Button(onClick = { TelegramAuthManager.submitCode(code) }, modifier = Modifier.fillMaxWidth()) {
                    Text("تأكيد الرمز")
                }
            }
            TelegramAuthManager.Stage.WAIT_PASSWORD -> {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("كلمة مرور التحقق بخطوتين") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Button(onClick = { TelegramAuthManager.submitPassword(password) }, modifier = Modifier.fillMaxWidth()) {
                    Text("تأكيد كلمة المرور")
                }
            }
            TelegramAuthManager.Stage.READY -> {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = .10f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("حساب Telegram متصل", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            else -> Unit
        }
        Text(
            "تسجيل الدخول والمزامنة والبحث وفتح المحادثات وإرسال الرسائل النصية متاحة عند دعمها من Telegram. بعض الوظائف المتقدمة، مثل سجل المكالمات السابق والأرشفة، ما زالت قيد الاستكمال.",
            color = muted,
            fontSize = 11.sp,
            lineHeight = 17.sp
        )
    }
}

@Composable
private fun SettingsCategory(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    SettingsCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = muted, fontSize = 11.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = muted)
        }
    }
}

@Composable
private fun SectionNotice(message: String) {
    Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = .08f), shape = RoundedCornerShape(13.dp)) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(9.dp))
            Text(message, color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun PreferenceSwitch(title: String, description: String, key: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("fadfada_settings", Context.MODE_PRIVATE) }
    var enabled by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    SettingsCard {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(description, color = muted, fontSize = 10.sp, lineHeight = 15.sp)
            }
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                prefs.edit().putBoolean(key, it).apply()
            })
        }
    }
}

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) { content() }
}

@Composable
private fun SettingsIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = .11f)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
}
