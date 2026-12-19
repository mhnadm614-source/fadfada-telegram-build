package com.fadfada.telegram

import android.content.Context
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
    private fun allowAppWindowCapture() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        allowAppWindowCapture()
        setContent { FadfadaApp() }
    }

    override fun onResume() {
        super.onResume()
        // Re-apply the app's screenshot policy whenever its only Activity resumes.
        allowAppWindowCapture()
    }
}

@Composable
fun FadfadaApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("fadfada_settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark_theme", false)) }
    var selectedThemeId by remember { mutableStateOf(prefs.getString("selected_theme", "ocean") ?: "ocean") }
    var selectedExternalThemeId by remember { mutableStateOf(prefs.getString("external_theme", "classic") ?: "classic") }
    LaunchedEffect(selectedExternalThemeId) { applyLauncherTheme(context, selectedExternalThemeId) }
    val selectedTheme = themePalettes.firstOrNull { it.id == selectedThemeId } ?: themePalettes.first()
    val isDarkPalette = selectedTheme.id == "midnight" || selectedTheme.id == "gold"
    val colors = if (dark || isDarkPalette) darkColorScheme(
        primary = selectedTheme.primary,
        secondary = selectedTheme.secondary,
        background = if (isDarkPalette) selectedTheme.background else Color(0xFF101827),
        surface = if (isDarkPalette) selectedTheme.surface else Color(0xFF1B2940),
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
                dark = dark,
                selectedTheme = selectedTheme,
                onToggleDark = { enabled ->
                    dark = enabled
                    prefs.edit().putBoolean("dark_theme", enabled).apply()
                    if (!enabled && selectedThemeId in setOf("midnight", "gold")) {
                        selectedThemeId = "ocean"
                        prefs.edit().putString("selected_theme", "ocean").apply()
                    }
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
    onToggleDark: (Boolean) -> Unit,
    onSelectTheme: (String) -> Unit,
    selectedExternalThemeId: String,
    onSelectExternalTheme: (String) -> Unit
) {
    var mainTab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("الكل") }
    var searchOpen by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = mainTab != 0 || searchOpen || menuOpen) {
        when {
            menuOpen -> menuOpen = false
            searchOpen -> {
                searchOpen = false
                search = ""
            }
            mainTab != 0 -> mainTab = 0
        }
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
                        Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                            .background(Brush.linearGradient(listOf(selectedTheme.primary, selectedTheme.secondary))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Forum, null, tint = Color.White, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("فضفضة", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        Text("رسائلك، مجموعاتك وقنواتك", fontSize = 11.sp, color = muted)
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
                if (mainTab == 0) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("الكل", "غير مقروءة", "شخصية", "مجموعات", "قنوات", "بوتات").forEach { item ->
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
            NavigationBar(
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
            if (mainTab == 0) {
                FloatingActionButton(
                    onClick = { pendingAction = "بدء محادثة" },
                    containerColor = selectedTheme.primary,
                    contentColor = Color.White,
                    shape = CircleShape
                ) { Icon(Icons.Default.Edit, "بدء محادثة") }
            }
        }
    ) { padding ->
        val pageModifier = Modifier
            .padding(padding)
            .pointerInput(mainTab) {
                var dragDistance = 0f
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, amount ->
                        dragDistance += amount
                        change.consume()
                    },
                    onDragEnd = {
                        if (dragDistance < -90f) mainTab = (mainTab + 1).coerceAtMost(3)
                        if (dragDistance > 90f) mainTab = (mainTab - 1).coerceAtLeast(0)
                        dragDistance = 0f
                    },
                    onDragCancel = { dragDistance = 0f }
                )
            }
        when (mainTab) {
            0 -> ChatsScreen(
                pageModifier,
                filter = filter,
                query = search,
                primary = selectedTheme.primary
            )
            1 -> EmptyFeatureScreen(
                pageModifier,
                Icons.Default.Contacts,
                "جهات الاتصال",
                "ستظهر جهات اتصالك هنا بعد ربط حساب Telegram."
            )
            2 -> EmptyFeatureScreen(
                pageModifier,
                Icons.Default.Call,
                "المكالمات",
                "سجل المكالمات سيظهر هنا بعد تفعيل الاتصال بحساب Telegram."
            )
            else -> SettingsScreen(
                pageModifier,
                dark,
                onToggleDark,
                selectedTheme,
                onSelectTheme,
                selectedExternalThemeId,
                onSelectExternalTheme
            )
        }
    }

    if (menuOpen) {
        AlertDialog(
            onDismissRequest = { menuOpen = false },
            title = { Text("فضفضة تلجرام", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuAction(Icons.Default.GroupAdd, "مجموعة جديدة") { menuOpen = false; pendingAction = "إنشاء مجموعة" }
                    MenuAction(Icons.Default.Campaign, "قناة جديدة") { menuOpen = false; pendingAction = "إنشاء قناة" }
                    MenuAction(Icons.Default.Bookmarks, "الرسائل المحفوظة") { menuOpen = false; pendingAction = "الرسائل المحفوظة" }
                    MenuAction(Icons.Default.Settings, "الإعدادات") { mainTab = 3; menuOpen = false }
                }
            },
            confirmButton = { TextButton(onClick = { menuOpen = false }) { Text("إغلاق") } },
            shape = RoundedCornerShape(24.dp)
        )
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(action, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    when (action) {
                        "إنشاء مجموعة" -> "إنشاء المجموعات يحتاج إلى ربط حساب Telegram وتنفيذ صلاحيات الإنشاء. لم يتم تفعيل هذه الوظيفة بعد."
                        "إنشاء قناة" -> "إنشاء القنوات يحتاج إلى ربط حساب Telegram وتنفيذ صلاحيات الإنشاء. لم يتم تفعيل هذه الوظيفة بعد."
                        "بدء محادثة" -> "بدء محادثة جديدة يحتاج إلى ربط حساب Telegram أولاً. لم يتم تفعيل إرسال الرسائل أو اختيار جهات الاتصال بعد."
                        else -> "الرسائل المحفوظة ستظهر بعد ربط حساب Telegram. هذه الشاشة حالياً لا تعرض رسائل حقيقية."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { pendingAction = null }) { Text("حسناً") }
            },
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
    val title = when {
        query.isNotBlank() -> "لا توجد نتائج حتى الآن"
        filter == "مجموعات" -> "لا توجد مجموعات للعرض"
        filter == "قنوات" -> "قنواتك ستظهر هنا"
        filter == "بوتات" -> "محادثات البوتات ستظهر هنا"
        filter == "غير مقروءة" -> "لا توجد رسائل غير مقروءة"
        filter == "شخصية" -> "محادثاتك الشخصية ستظهر هنا"
        else -> "كل محادثاتك في مكان واحد"
    }
    val subtitle = when {
        query.isNotBlank() -> "البحث الفعلي يحتاج إلى إكمال ربط Telegram ومزامنة الرسائل."
        filter == "مجموعات" -> "ستظهر مجموعاتك بعد تفعيل تسجيل الدخول ومزامنة المحادثات."
        filter == "قنوات" -> "ستظهر القنوات التي تتابعها بعد مزامنة حسابك."
        filter == "بوتات" -> "ستظهر محادثات البوتات هنا بعد تفعيل الاتصال."
        filter == "غير مقروءة" -> "سيتم عرض المحادثات غير المقروءة بعد تفعيل مزامنة الرسائل."
        filter == "شخصية" -> "ستظهر محادثاتك الفردية هنا بعد ربط الحساب."
        else -> "اربط حسابك لتظهر محادثاتك ورسائلك الحقيقية هنا."
    }
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(primary, MaterialTheme.colorScheme.secondary))),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Forum, null, tint = Color.White, modifier = Modifier.size(25.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("مساحة محادثاتك", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("فضفضة تلجرام", fontSize = 12.sp, color = muted)
                    }
                    Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.error.copy(alpha = .09f)) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                            Spacer(Modifier.width(6.dp))
                            Text("غير متصل", fontSize = 11.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .12f))
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 13.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .65f))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                        .background(primary.copy(alpha = .08f)).padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Info, null, tint = primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(9.dp))
                    Text("هذه النسخة لا تجلب المحادثات الحقيقية بعد. لن نعرض رسائل وهمية أو نُوهمك بأن الحساب متصل.",
                        fontSize = 11.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        if (filter == "الكل" && query.isBlank()) {
            Text("ما الذي سيظهر هنا؟", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple(Icons.Default.Person, "المحادثات الشخصية", "رسائلك مع الأصدقاء وجهات الاتصال"),
                    Triple(Icons.Default.Groups, "المجموعات", "مجموعاتك ومحادثاتها"),
                    Triple(Icons.Default.Campaign, "القنوات", "القنوات التي تتابعها"),
                    Triple(Icons.Default.SmartToy, "البوتات", "محادثاتك مع بوتات Telegram")
                ).forEach { item ->
                    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).clip(CircleShape).background(primary.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                                Icon(item.first, null, tint = primary, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(item.second, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.third, fontSize = 11.sp, color = muted)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text("لن تظهر أي محادثة حتى يكتمل ربط Telegram ومزامنة البيانات.",
            Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center, color = muted, fontSize = 10.sp)
    }
}

@Composable
private fun EmptyFeatureScreen(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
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
                        color = MaterialTheme.colorScheme.error.copy(alpha = .09f)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error))
                            Text("بانتظار ربط الحساب", color = MaterialTheme.colorScheme.error, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(description, textAlign = TextAlign.Center, color = muted, fontSize = 13.sp, lineHeight = 21.sp)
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
                        Text("هذه المساحة جاهزة للبيانات الحقيقية", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "لن نعرض جهات اتصال أو سجلات مكالمات تجريبية. ستظهر بيانات حسابك هنا بعد تنفيذ تسجيل الدخول ومزامنة Telegram.",
                            fontSize = 11.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
                        )
                    }
                }
            }
        }
        item {
            Text("ما الذي سيتوفر هنا؟", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                val details = if (title == "جهات الاتصال") listOf(
                    Triple(Icons.Default.Person, "جهات اتصالك", "الأسماء والصور ومعلومات الحساب"),
                    Triple(Icons.Default.Search, "البحث عن الأشخاص", "العثور على جهة اتصال بالاسم أو المعرّف"),
                    Triple(Icons.Default.ChatBubbleOutline, "بدء محادثة", "فتح محادثة حقيقية بعد إكمال الربط")
                ) else listOf(
                    Triple(Icons.Default.Call, "سجل المكالمات", "المكالمات الواردة والصادرة والفائتة"),
                    Triple(Icons.Default.History, "تفاصيل الاتصال", "تاريخ المكالمة ومدتها عند توفر البيانات"),
                    Triple(Icons.Default.Person, "الانتقال إلى جهة الاتصال", "فتح ملف الشخص المرتبط بالمكالمة")
                )
                details.forEach { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(39.dp).clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .10f)),
                                contentAlignment = Alignment.Center
                            ) { Icon(item.first, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                            Spacer(Modifier.width(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(item.second, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(item.third, fontSize = 11.sp, color = muted)
                            }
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
    onToggleDark: (Boolean) -> Unit,
    selectedTheme: ThemePalette,
    onSelectTheme: (String) -> Unit,
    selectedExternalThemeId: String,
    onSelectExternalTheme: (String) -> Unit
) {
    var page by remember { mutableStateOf("home") }
    var themeTab by remember { mutableStateOf("external") }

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
                        "themes" -> "المظهر والثيمات"
                        "privacy" -> "الخصوصية"
                        "features" -> "الميزات"
                        "notifications" -> "الإشعارات"
                        "chats" -> "إعدادات المحادثات"
                        "storage" -> "التنزيل والتخزين"
                        "about" -> "حول التطبيق"
                        else -> "الإعدادات"
                    }, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text(if (page == "home") "خصص فضفضة بالطريقة التي تناسبك" else "إعدادات فضفضة تلجرام", color = muted, fontSize = 12.sp)
                }
            }
        }
        if (page == "home") {
            item { SettingsCategory(Icons.Default.Palette, "المظهر والثيمات", "ثيمات خارجية وداخلية مستقلة") { page = "themes" } }
            item { SettingsCategory(Icons.Default.Security, "الخصوصية", "إعدادات الظهور والحماية والوسائط") { page = "privacy" } }
            item { SettingsCategory(Icons.Default.AutoAwesome, "الميزات", "أدوات إضافية للمحادثات والرسائل") { page = "features" } }
            item { SettingsCategory(Icons.Default.Notifications, "الإشعارات", "الصوت والاهتزاز ومعاينة الرسائل") { page = "notifications" } }
            item { SettingsCategory(Icons.Default.Chat, "إعدادات المحادثات", "الخط وحجم النص وطريقة العرض") { page = "chats" } }
            item { SettingsCategory(Icons.Default.Storage, "التنزيل والتخزين", "إدارة التنزيلات ومساحة التخزين") { page = "storage" } }
            item { SettingsCategory(Icons.Default.Info, "حول التطبيق", "معلومات النسخة والتطبيق") { page = "about" } }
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
                            Switch(
                                checked = dark || selectedTheme.id == "midnight" || selectedTheme.id == "gold",
                                onCheckedChange = { onToggleDark(it) }
                            )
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
            item { PreferenceSwitch("إخفاء حالة الظهور", "يحفظ تفضيلك فقط؛ لن يغيّر حالة ظهورك في Telegram قبل تنفيذ الربط.", "privacy_hide_status") }
            item { PreferenceSwitch("معاينة إعدادات الخصوصية", "يحفظ اختيارك محلياً؛ لا يطبّق إعدادات الخصوصية على حسابك حالياً.", "privacy_preview") }
            item { PreferenceSwitch("إدارة الوسائط المؤقتة", "تفضيل واجهة فقط؛ لا يحفظ الوسائط ذات العرض لمرة واحدة ولا يتجاوز حماية Telegram.", "temporary_media") }
        } else if (page == "features") {
            item { SectionNotice("هذه تفضيلات محلية حالياً. الوظائف المرتبطة بالرسائل ستُفعّل بعد ربط Telegram وتنفيذ دعمها.") }
            item { PreferenceSwitch("وضع الشبح", "تفضيل محلي؛ لا يخفي القراءة أو الظهور فعلياً قبل الربط.", "ghost_mode") }
            item { PreferenceSwitch("أدوات إدارة الرسائل", "يحفظ تفضيلك محلياً؛ أدوات الرسائل غير مفعّلة حتى ربط الحساب.", "message_tools") }
            item { PreferenceSwitch("حفظ الوسائط المسموح بها", "للصور والفيديوهات التي يسمح Telegram بحفظها.", "media_saving") }
        } else if (page == "notifications") {
            item { SectionNotice("خيارات الإشعارات ستتصل بإشعارات Telegram بعد ربط الحساب.") }
            item { PreferenceSwitch("الإشعارات", "يحفظ اختيارك محلياً؛ لا يوقف إشعارات النظام حالياً.", "notifications_enabled") }
            item { PreferenceSwitch("معاينة نص الرسالة", "إظهار محتوى الرسالة في الإشعار بعد الربط.", "notification_preview") }
            item { PreferenceSwitch("الاهتزاز", "يحفظ اختيارك محلياً؛ لا يغيّر اهتزاز إشعارات النظام حالياً.", "notification_vibration") }
        } else if (page == "chats") {
            item { PreferenceSwitch("إظهار معاينة الرسائل", "يحفظ تفضيل العرض محلياً؛ لن تتغير قائمة المحادثات قبل ربط الحساب.", "chat_preview") }
            item { PreferenceSwitch("ترتيب المحادثات حسب الأحدث", "يحفظ طريقة الترتيب المفضلة؛ لا توجد محادثات فعلية لترتيبها بعد.", "chat_sort_recent") }
            item { SectionNotice("خيارات العرض محفوظة محلياً؛ ستؤثر على المحادثات بعد ربط Telegram.") }
        } else if (page == "storage") {
            item { PreferenceSwitch("التنزيل التلقائي للصور", "يحفظ تفضيلك فقط؛ التنزيل التلقائي غير مفعّل قبل ربط Telegram.", "auto_download_photos") }
            item { PreferenceSwitch("التنزيل التلقائي للفيديو", "يحفظ تفضيلك فقط؛ التنزيل التلقائي غير مفعّل قبل ربط Telegram.", "auto_download_videos") }
            item { SectionNotice("إدارة الملفات ومسح ذاكرة التخزين ستُفعّل بعد إضافة طبقة تنزيل Telegram.") }
        } else if (page == "about") {
            item {
                SettingsCard {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Forum, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("فضفضة تلجرام", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("الإصدار 0.4 · واجهة قيد التطوير", color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("تسجيل الدخول والمحادثات الحقيقية تحتاج إكمال ربط Telegram.", color = muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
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
