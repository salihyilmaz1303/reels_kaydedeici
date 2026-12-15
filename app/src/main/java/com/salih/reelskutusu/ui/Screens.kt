@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.salih.reelskutusu.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.salih.reelskutusu.data.Category
import com.salih.reelskutusu.data.Item
import com.salih.reelskutusu.data.Platform
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AppRoot(vm: MainViewModel) {
    if (!vm.configured) {
        SetupNeededScreen(); return
    }
    val user by vm.user.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val msg by vm.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) {
        msg?.let { snack.showSnackbar(it); vm.clearMessage() }
    }
    Scaffold(snackbarHost = { SnackbarHost(snack) }) { pad ->
        Box(Modifier.padding(pad)) {
            if (user == null) AuthScreen(vm) else MainScreen(vm)
        }
    }
    UpdateDialog(vm)
}

@Composable
private fun UpdateDialog(vm: MainViewModel) {
    val u by vm.update.collectAsStateWithLifecycle()
    val progress by vm.download.collectAsStateWithLifecycle()
    val up = u ?: return
    AlertDialog(
        onDismissRequest = { if (progress == null) vm.dismissUpdate() },
        title = { Text("Yeni sürüm var: ${up.versionName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    up.notes.lines().filter { it.isNotBlank() && !it.contains("ReelsKutusu.apk") && !it.startsWith("Co-Authored") && !it.startsWith("Claude-Session") }.joinToString("\n").take(600)
                        .ifBlank { "Uygulamanın yeni sürümü hazır." }
                )
                progress?.let {
                    LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth())
                    Text("İndiriliyor... %${(it * 100).toInt()}", fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.startUpdate() }, enabled = progress == null) { Text("Güncelle", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            if (progress == null) TextButton(onClick = { vm.dismissUpdate() }) { Text("Sonra") }
        },
    )
}

@Composable
private fun SetupNeededScreen() {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Kurulum gerekli", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("Bu sürümde Firebase bilgileri yok. firebase.properties dosyası doldurulup uygulama yeniden derlenmeli.")
    }
}

@Composable
private fun AuthScreen(vm: MainViewModel) {
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    val busy by vm.busy.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text("Reels Kutusu", fontSize = 40.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, lineHeight = 42.sp)
        Text(
            "Güldüğünüz videolar, film önerileri, işinize yarayanlar. İkiniz için tek kutu.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        if (register) {
            OutlinedTextField(name, { name = it }, label = { Text("Adın (arkadaşın böyle görecek)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(email, { email = it }, label = { Text("E-posta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        PasswordField(pw, { pw = it }, "Şifre (en az 6 karakter)")
        Button(
            onClick = { if (register) vm.register(name, email, pw) else vm.signIn(email, pw) },
            enabled = !busy && email.contains('@') && pw.length >= 6 && (!register || name.isNotBlank()),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (register) "Hesap oluştur" else "Giriş yap", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = { register = !register }, modifier = Modifier.fillMaxWidth()) {
            Text(if (register) "Zaten hesabın var mı? Giriş yap" else "İlk kez mi? Hesap oluştur")
        }
        if (!register) {
            TextButton(onClick = { vm.resetPassword(email) }, enabled = email.contains('@'), modifier = Modifier.fillMaxWidth()) {
                Text("Şifremi unuttum")
            }
        }
    }
}

private fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Link açılamadı", Toast.LENGTH_SHORT).show()
    }
}

private fun clipboardUrl(ctx: Context): String? = runCatching {
    val cm = ctx.getSystemService(ClipboardManager::class.java)
    val t = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
    com.salih.reelskutusu.data.extractUrl(t)
}.getOrNull()

private data class SheetReq(val editing: Item? = null, val url: String = "", val priv: Boolean = false)

@Composable
private fun MainScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var sheet by remember { mutableStateOf<SheetReq?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val pending by vm.pendingShare.collectAsStateWithLifecycle()
    val vault by vm.vault.collectAsStateWithLifecycle()

    LaunchedEffect(pending) {
        pending?.let {
            sheet = SheetReq(url = it, priv = tab == 1)
            vm.setPendingShare(null)
        }
    }

    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.backupJson().toByteArray()) }
            }.onSuccess { vm.say("Yedek kaydedildi") }.onFailure { vm.say("Yedek kaydedilemedi") }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Reels Kutusu", fontWeight = FontWeight.Black)
                        Text(if (tab == 0) "Ortak alan" else "Gizli klasör", fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Coral, titleContentColor = Color.White, actionIconContentColor = Color.White),
                actions = {
                    if (tab == 1 && vault is VaultState.Open) {
                        IconButton(onClick = { vm.lockVault() }) { Icon(Icons.Filled.Lock, "Kilitle") }
                    }
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Menü") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Yedeği kaydet (Drive vb.)") },
                            leadingIcon = { Icon(Icons.Filled.Save, null) },
                            onClick = {
                                menuOpen = false
                                val d = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
                                saveBackup.launch("reels-kutusu-yedek-$d.json")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Çıkış yap (${vm.myName})") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) },
                            onClick = { menuOpen = false; vm.signOut() },
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Filled.Group, null) }, label = { Text("Ortak") })
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1; vm.refreshVaultState() },
                    icon = { Icon(if (vault is VaultState.Open) Icons.Filled.LockOpen else Icons.Filled.Lock, null) },
                    label = { Text("Gizli") },
                )
            }
        },
        floatingActionButton = {
            if (tab == 0 || vault is VaultState.Open) {
                ExtendedFloatingActionButton(
                    onClick = { sheet = SheetReq(url = clipboardUrl(ctx) ?: "", priv = tab == 1) },
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("Ekle") },
                    containerColor = Electric, contentColor = Color.White,
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            if (tab == 0) {
                val cats by vm.categories.collectAsStateWithLifecycle()
                val items by vm.items.collectAsStateWithLifecycle()
                BrowseList(
                    vm = vm, priv = false, categories = cats, list = items,
                    onEdit = { sheet = SheetReq(editing = it, priv = false) },
                )
            } else {
                VaultTab(vm) { sheet = SheetReq(editing = it, priv = true) }
            }
        }
    }

    sheet?.let { req ->
        ItemSheet(
            vm = vm, editing = req.editing, editingPrivate = req.priv,
            initialUrl = req.url, startPrivate = req.priv, onClose = { sheet = null },
        )
    }
}

@Composable
private fun VaultTab(vm: MainViewModel, onEdit: (Item) -> Unit) {
    val vault by vm.vault.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    when (vault) {
        VaultState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        VaultState.NotCreated -> {
            var p1 by remember { mutableStateOf("") }
            var p2 by remember { mutableStateOf("") }
            LockPanel(
                title = "Gizli klasörünü kur",
                text = "Buraya kaydettiklerin şifrenle kilitlenir. Arkadaşın göremez, klasörün varlığını bile bilmez.\n\nÖnemli: Şifreyi unutursan içindekiler kurtarılamaz.",
            ) {
                PasswordField(p1, { p1 = it }, "Şifre (en az 4 karakter)")
                PasswordField(p2, { p2 = it }, "Şifre tekrar")
                if (p2.isNotEmpty() && p1 != p2) Text("Şifreler aynı değil", color = MaterialTheme.colorScheme.error)
                Button(
                    onClick = { vm.createVault(p1) },
                    enabled = !busy && p1.length >= 4 && p1 == p2,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (busy) "Kuruluyor..." else "Klasörü oluştur", fontWeight = FontWeight.Bold) }
            }
        }
        VaultState.Locked -> {
            var p by remember { mutableStateOf("") }
            LockPanel(title = "Gizli klasör kilitli", text = "Açmak için şifreni gir. Uygulamadan çıkınca yeniden kilitlenir.") {
                PasswordField(p, { p = it }, "Şifre")
                Button(
                    onClick = { vm.unlockVault(p) { p = "" } },
                    enabled = !busy && p.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (busy) "Açılıyor..." else "Kilidi aç", fontWeight = FontWeight.Bold) }
            }
        }
        is VaultState.Open -> {
            val cats by vm.vaultCategories.collectAsStateWithLifecycle()
            val items by vm.vaultItems.collectAsStateWithLifecycle()
            BrowseList(vm = vm, priv = true, categories = cats, list = items, onEdit = onEdit)
        }
    }
}

@Composable
private fun LockPanel(title: String, text: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

private enum class Who(val label: String) { ALL("Herkes"), ME("Benimkiler"), FRIEND("Arkadaşımınkiler") }

@Composable
private fun BrowseList(
    vm: MainViewModel,
    priv: Boolean,
    categories: List<Category>,
    list: List<Item>?,
    onEdit: (Item) -> Unit,
) {
    val ctx = LocalContext.current
    val me = vm.user.collectAsStateWithLifecycle().value?.uid
    var selectedCat by rememberSaveable(priv) { mutableStateOf<String?>(null) }
    var noCat by rememberSaveable(priv) { mutableStateOf(false) }
    var platform by rememberSaveable(priv) { mutableStateOf<Platform?>(null) }
    var who by rememberSaveable(priv) { mutableStateOf(Who.ALL) }
    var filmsOnly by rememberSaveable(priv) { mutableStateOf(false) }
    var query by rememberSaveable(priv) { mutableStateOf("") }
    var newCat by remember { mutableStateOf(false) }
    var editCat by remember { mutableStateOf<Category?>(null) }
    var deleteCat by remember { mutableStateOf<Category?>(null) }
    var actionsFor by remember { mutableStateOf<Item?>(null) }
    var deleteItem by remember { mutableStateOf<Item?>(null) }

    val catName = remember(categories) { categories.associate { it.id to it.name } }
    val q = query.trim().lowercase()
    val shown = list.orEmpty().filter { i ->
        (selectedCat == null || i.categoryId == selectedCat) &&
            (!noCat || i.categoryId == null || i.categoryId !in catName) &&
            (platform == null || i.platform == platform) &&
            (who == Who.ALL || (who == Who.ME) == (i.addedBy == me)) &&
            (!filmsOnly || i.filmName.isNotBlank()) &&
            (q.isEmpty() || listOf(i.note, i.title, i.filmName, i.addedByName, catName[i.categoryId] ?: "").any { it.lowercase().contains(q) })
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(158.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Ara: not, film adı, kişi...") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(selected = selectedCat == null && !noCat, onClick = { selectedCat = null; noCat = false }, label = { Text("Tümü") })
                    }
                    items(categories, key = { it.id }) { c ->
                        val sel = selectedCat == c.id
                        FilterChip(
                            selected = sel,
                            onClick = { selectedCat = if (sel) null else c.id; noCat = false },
                            label = { Text(c.name) },
                            trailingIcon = if (sel) {
                                { Icon(Icons.Filled.Edit, "Düzenle", Modifier.size(16.dp).combinedClickable(onClick = { editCat = c })) }
                            } else null,
                        )
                    }
                    item {
                        FilterChip(selected = noCat, onClick = { noCat = !noCat; selectedCat = null }, label = { Text("Kategorisiz") })
                    }
                    item {
                        AssistChip(onClick = { newCat = true }, label = { Text("Kategori") }, leadingIcon = { Icon(Icons.Filled.Add, null, Modifier.size(18.dp)) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(Platform.INSTAGRAM, Platform.TIKTOK, Platform.YOUTUBE, Platform.OTHER)) { p ->
                        FilterChip(selected = platform == p, onClick = { platform = if (platform == p) null else p }, label = { Text(p.label) })
                    }
                    item { FilterChip(selected = filmsOnly, onClick = { filmsOnly = !filmsOnly }, label = { Text("Sadece filmler") }) }
                    if (!priv) {
                        items(listOf(Who.ME, Who.FRIEND)) { w ->
                            FilterChip(selected = who == w, onClick = { who = if (who == w) Who.ALL else w }, label = { Text(w.label) })
                        }
                    }
                }
            }
        }

        when {
            list == null -> item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
            shown.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (list.isEmpty()) "Henüz bir şey yok" else "Bu filtreye uyan kayıt yok",
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (list.isEmpty()) "Instagram, TikTok veya YouTube'da bir videoda Paylaş'a dokun ve listeden Reels Kutusu'nu seç. Ya da linki kopyalayıp Ekle'ye bas."
                        else "Filtreleri temizlemeyi dene.",
                        textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> items(shown, key = { it.id }) { i ->
                ItemCard(
                    item = i,
                    categoryName = catName[i.categoryId],
                    isNew = !priv && i.addedBy != me && i.createdAt > vm.seenBefore,
                    onOpen = { openUrl(ctx, i.url) },
                    onMenu = { actionsFor = i },
                )
            }
        }
    }

    if (newCat) {
        TextPromptDialog(
            title = if (priv) "Yeni gizli kategori" else "Yeni kategori", initial = "", confirm = "Ekle",
            onConfirm = { vm.addCategory(it, priv); newCat = false }, onDismiss = { newCat = false },
        )
    }
    editCat?.let { c ->
        TextPromptDialog(
            title = "Kategoriyi düzenle", initial = c.name, confirm = "Kaydet",
            onConfirm = { vm.renameCategory(c.id, it, priv); editCat = null }, onDismiss = { editCat = null },
            extra = {
                TextButton(onClick = { deleteCat = c; editCat = null }) {
                    Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Text(" Kategoriyi sil", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
    deleteCat?.let { c ->
        ConfirmDialog(
            title = "\"${c.name}\" silinsin mi?",
            text = "İçindeki kayıtlar silinmez, Kategorisiz'e taşınır.",
            confirm = "Sil",
            onConfirm = { vm.deleteCategory(c.id, priv); if (selectedCat == c.id) selectedCat = null },
            onDismiss = { deleteCat = null },
        )
    }
    actionsFor?.let { i ->
        ItemActions(
            item = i, priv = priv,
            onDismiss = { actionsFor = null },
            onOpen = { openUrl(ctx, i.url) },
            onEdit = { onEdit(i) },
            onWatched = { vm.toggleWatched(i, priv) },
            onCopy = {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", i.url))
                vm.say("Link kopyalandı")
            },
            onToVault = { vm.copyToVault(i) },
            onDelete = { deleteItem = i },
        )
    }
    deleteItem?.let { i ->
        ConfirmDialog(
            title = "Kayıt silinsin mi?",
            text = if (priv) "Bu kayıt gizli klasörden kalıcı olarak silinir." else "Bu kayıt ikiniz için de silinir.",
            confirm = "Sil",
            onConfirm = { vm.deleteItem(i, priv) },
            onDismiss = { deleteItem = null },
        )
    }
}

@Composable
private fun ItemActions(
    item: Item,
    priv: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onWatched: () -> Unit,
    onCopy: () -> Unit,
    onToVault: () -> Unit,
    onDelete: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                item.filmName.ifBlank { item.note.ifBlank { item.title.ifBlank { item.platform.label } } },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), maxLines = 2,
            )
            HorizontalDivider()
            fun act(f: () -> Unit) = { f(); onDismiss() }
            ListItem(headlineContent = { Text("Aç") }, leadingContent = { Icon(Icons.Outlined.OpenInNew, null) }, modifier = Modifier.combinedClickable(onClick = act(onOpen)))
            ListItem(headlineContent = { Text("Düzenle (kategori, not, film adı)") }, leadingContent = { Icon(Icons.Filled.Edit, null) }, modifier = Modifier.combinedClickable(onClick = act(onEdit)))
            ListItem(
                headlineContent = { Text(if (item.watched) "İzlenmedi olarak işaretle" else "İzledim") },
                leadingContent = { Icon(Icons.Filled.CheckCircle, null) },
                modifier = Modifier.combinedClickable(onClick = act(onWatched)),
            )
            ListItem(headlineContent = { Text("Linki kopyala") }, leadingContent = { Icon(Icons.Filled.ContentCopy, null) }, modifier = Modifier.combinedClickable(onClick = act(onCopy)))
            if (!priv) {
                ListItem(headlineContent = { Text("Gizli klasörüme de kopyala") }, leadingContent = { Icon(Icons.Filled.Lock, null) }, modifier = Modifier.combinedClickable(onClick = act(onToVault)))
            }
            ListItem(
                headlineContent = { Text("Sil", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier.combinedClickable(onClick = act(onDelete)),
            )
        }
    }
}
