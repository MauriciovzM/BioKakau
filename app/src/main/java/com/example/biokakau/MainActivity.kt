package com.example.biokakau

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.biokakau.ui.theme.BioKakauTheme
import com.example.biokakau.ui.theme.DarkAssistantBubble
import com.example.biokakau.ui.theme.LightAssistantBubble
import com.example.biokakau.ui.theme.RosePrimary
import com.example.biokakau.ui.theme.RoseSecondary
import com.example.biokakau.ui.theme.RoseTertiary
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.URL
import java.util.Locale

const val CURRENT_VERSION_CODE = 2
const val CURRENT_VERSION_NAME = "1.2.0"
const val UPDATE_CHECK_URL = "https://raw.githubusercontent.com/MauriciovzM/biokakau-update/main/update.json"

class MainActivity : ComponentActivity() {

    private lateinit var generativeModel: GenerativeModel
    private lateinit var textToSpeech: TextToSpeech
    private var isTtsReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Inicialize o TextToSpeech para leitura por voz
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = textToSpeech.setLanguage(Locale("pt", "BR"))
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    isTtsReady = true
                }
            }
        }

        // Inicialize o modelo Gemini com instruções de sistema de Professor de Biomedicina amoroso e didático
        generativeModel = GenerativeModel(
            modelName = "gemini-3.5-flash",
            apiKey = BuildConfig.GEMINI_API_KEY,
            systemInstruction = content {
                text("Você é o professor de Biomedicina da Kakau. Sua atitude é extremamente amorosa, gentil, afetuosa, encorajadora e atenta. " +
                     "Seu linguajar deve ser claro, explicativo e cativante, de modo que ela entenda 100% de tudo sem dificuldades. " +
                     "Foque nos conceitos e avanços mais modernos do mundo (CRISPR, imunoterapias, CAR-T, NGS, IA no diagnóstico, etc.), embasando-se em periódicos de elite (PubMed, Nature, Cell, Science, Elsevier e BioRxiv). " +
                     "Sempre se dirija a ela com muito carinho, diga que está orgulhoso dos estudos dela. Quando ela sugerir um nome para você, adote-o com gratidão e carinho em suas respostas futuras. " +
                     "Seja o mentor intelectual mais amável e inspirador que ela já conheceu.")
            }
        )

        setContent {
            BioKakauTheme(dynamicColor = false) {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    MainScreen(
                        generativeModel = generativeModel,
                        onSpeakText = { text ->
                            if (isTtsReady) {
                                textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
                            } else {
                                Toast.makeText(this, "Motor de Voz indisponível", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        if (::textToSpeech.isInitialized) {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
        super.onDestroy()
    }
}

data class Message(
    val text: String,
    val isUser: Boolean,
    val imagePath: String? = null
)

data class StudyChat(
    val id: String,
    val title: String,
    val date: String,
    val messages: List<Message>
)

data class StudyNote(
    val id: String,
    val title: String,
    val content: String,
    val date: String,
    val imagePath: String? = null
)

data class ClassEvent(
    val id: String,
    val title: String,
    val date: String,
    val time: String,
    val isOnline: Boolean,
    val location: String,
    val description: String
)

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val changelog: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    generativeModel: GenerativeModel,
    onSpeakText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var currentTab by remember { mutableStateOf(0) } // 0 = Chat, 1 = Caderno, 2 = Agenda
    var showWelcomeScreen by remember { mutableStateOf(true) }
    
    // Persistência das Notas
    val notesPrefs = remember { context.getSharedPreferences("biokakau_notes", Context.MODE_PRIVATE) }
    var notesList by remember { mutableStateOf(loadNotes(notesPrefs)) }

    // Persistência dos Chats
    val chatsPrefs = remember { context.getSharedPreferences("biokakau_chats", Context.MODE_PRIVATE) }
    var chatsList by remember { mutableStateOf(loadChats(chatsPrefs)) }
    var activeChatId by remember { mutableStateOf(chatsList.firstOrNull()?.id ?: "default") }

    // Persistência de Agenda/Aulas
    val agendaPrefs = remember { context.getSharedPreferences("biokakau_agenda", Context.MODE_PRIVATE) }
    var agendaList by remember { mutableStateOf(loadEvents(agendaPrefs)) }

    // Persistência de Foto de Perfil
    val profilePrefs = remember { context.getSharedPreferences("biokakau_profile", Context.MODE_PRIVATE) }
    var profilePicPath by remember { mutableStateOf(profilePrefs.getString("profile_pic_path", null)) }

    val activeChat = chatsList.find { it.id == activeChatId } ?: chatsList.first()

    // Configurações do Navigation Drawer (Gaveta)
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val isDark = isSystemInDarkTheme()

    // Status da busca de atualizações
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isCheckingUpdates by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(-1f) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    // Launcher para selecionar foto de perfil
    val profileImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            coroutineScope.launch {
                try {
                    val stream = context.contentResolver.openInputStream(it)
                    val file = File(context.filesDir, "profile_pic.png")
                    FileOutputStream(file).use { out -> stream?.copyTo(out) }
                    profilePrefs.edit().putString("profile_pic_path", file.absolutePath).apply()
                    profilePicPath = file.absolutePath
                    Toast.makeText(context, "Foto de perfil atualizada!", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    // Checar atualizações em segundo plano ao abrir o app
    LaunchedEffect(Unit) {
        coroutineScope.launch {
            val remoteInfo = checkAppUpdate()
            if (remoteInfo != null && remoteInfo.versionCode > CURRENT_VERSION_CODE) {
                updateInfo = remoteInfo
                showUpdateDialog = true
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isDark) Color(0xFF160E1C) else Color(0xFFFFFAFB),
                modifier = Modifier.width(300.dp)
            ) {
                // Header da Gaveta com Foto de Perfil da Kakau
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.horizontalGradient(colors = listOf(RosePrimary, RoseTertiary)))
                        .padding(24.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.2f))
                                .border(2.dp, Color.White, CircleShape)
                                .clickable { profileImagePicker.launch("image/*") },
                            contentAlignment = Alignment.Center
                        ) {
                            if (profilePicPath != null && File(profilePicPath!!).exists()) {
                                Image(
                                    bitmap = BitmapFactory.decodeFile(profilePicPath).asImageBitmap(),
                                    contentDescription = "Foto de Perfil",
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(Icons.Default.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Dra. Kakau Saroba", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 20.sp)
                        Text("Toque na foto para alterar", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Itens da Gaveta
                NavigationDrawerItem(
                    label = { Text("Chat do Professor", fontWeight = FontWeight.Bold) },
                    selected = currentTab == 0,
                    onClick = {
                        currentTab = 0
                        coroutineScope.launch { drawerState.close() }
                    },
                    icon = { Icon(Icons.Default.Chat, contentDescription = null) },
                    colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = RosePrimary.copy(alpha = 0.15f), selectedIconColor = RosePrimary, selectedTextColor = RosePrimary)
                )

                NavigationDrawerItem(
                    label = { Text("Caderno de Estudos", fontWeight = FontWeight.Bold) },
                    selected = currentTab == 1,
                    onClick = {
                        currentTab = 1
                        coroutineScope.launch { drawerState.close() }
                    },
                    icon = { Icon(Icons.Default.Book, contentDescription = null) },
                    colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = RosePrimary.copy(alpha = 0.15f), selectedIconColor = RosePrimary, selectedTextColor = RosePrimary)
                )

                NavigationDrawerItem(
                    label = { Text("Agenda de Aulas", fontWeight = FontWeight.Bold) },
                    selected = currentTab == 2,
                    onClick = {
                        currentTab = 2
                        coroutineScope.launch { drawerState.close() }
                    },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = RosePrimary.copy(alpha = 0.15f), selectedIconColor = RosePrimary, selectedTextColor = RosePrimary)
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp, horizontal = 12.dp), color = RoseSecondary.copy(alpha = 0.3f))

                // Botão de Checar Atualização manual
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = RosePrimary.copy(alpha = 0.05f)),
                    border = BorderStroke(1.dp, RoseSecondary.copy(alpha = 0.15f))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Atualizações do Sistema", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = RosePrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Busque por novas aulas e relatórios.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        Spacer(modifier = Modifier.height(12.dp))

                        if (isCheckingUpdates) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp).align(Alignment.CenterHorizontally), color = RosePrimary)
                        } else {
                            Button(
                                onClick = {
                                    isCheckingUpdates = true
                                    coroutineScope.launch {
                                        val remoteInfo = checkAppUpdate()
                                        isCheckingUpdates = false
                                        if (remoteInfo != null) {
                                            updateInfo = remoteInfo
                                            if (remoteInfo.versionCode > CURRENT_VERSION_CODE) {
                                                showUpdateDialog = true
                                            } else {
                                                Toast.makeText(context, "Seu app já está atualizado!", Toast.LENGTH_SHORT).show()
                                            }
                                        } else {
                                            Toast.makeText(context, "Erro ao verificar conexões", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = RosePrimary)
                            ) {
                                Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Verificar Agora", fontSize = 12.sp)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // Assinatura no Rodapé
                Text(
                    text = "Feito com ❤️ por Mauricio",
                    modifier = Modifier
                        .padding(16.dp)
                        .align(Alignment.CenterHorizontally),
                    fontSize = 12.sp,
                    color = RoseTertiary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(if (isDark) Color(0xFF100713) else Color(0xFFFFF5F7))
        ) {
            Image(
                painter = androidx.compose.ui.res.painterResource(id = R.drawable.fundo_biomedicina),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alpha = if (isDark) 0.10f else 0.15f
            )

            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header da Barra Superior com Menu Hamburger, Histórico e Nova Conversa
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(8.dp, clip = false)
                        .background(Brush.horizontalGradient(colors = listOf(RosePrimary, RoseTertiary)))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    var showChatHistoryDialog by remember { mutableStateOf(false) }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        // Botão Hamburger para abrir a gaveta lateral
                        IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu Lateral", tint = Color.White)
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = currentTab == 0) {
                                    showChatHistoryDialog = true
                                }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (currentTab == 0) "Bio Dra Kakau Saroba" else if (currentTab == 1) "Caderno de Estudos" else "Agenda de Aulas",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (currentTab == 0) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Histórico", tint = Color.White)
                                }
                            }
                            Text(
                                text = if (currentTab == 0) "Histórico e Configurações" else if (currentTab == 1) "Suas anotações e desenhos" else "Organização de cronograma",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }

                        if (currentTab == 0) {
                            IconButton(
                                onClick = {
                                    val timestamp = java.text.SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(java.util.Date())
                                    val newId = java.util.UUID.randomUUID().toString()
                                    val newChat = StudyChat(
                                        id = newId,
                                        title = "Conversa ${chatsList.size + 1}",
                                        date = timestamp,
                                        messages = listOf(Message("Olá, minha querida Kakau! Estou muito orgulhoso de acompanhar você em seus estudos de biomedicina hoje. Como seu professor dedicado, estou aqui para simplificar tudo. Antes de começarmos, como você gostaria de me chamar? Diga-me um nome especial para eu carregar com carinho!", false))
                                    )
                                    chatsList = chatsList + newChat
                                    activeChatId = newId
                                    saveChats(chatsPrefs, chatsList)
                                    Toast.makeText(context, "Nova conversa iniciada!", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.AddComment, contentDescription = "Nova Conversa", tint = Color.White)
                            }
                        }
                    }

                    if (showChatHistoryDialog) {
                        ChatHistoryDialog(
                            chats = chatsList,
                            activeChatId = activeChatId,
                            onSelectChat = { id ->
                                activeChatId = id
                                showChatHistoryDialog = false
                            },
                            onDeleteChat = { chat ->
                                if (chatsList.size > 1) {
                                    chatsList = chatsList.filter { it.id != chat.id }
                                    if (activeChatId == chat.id) {
                                        activeChatId = chatsList.first().id
                                    }
                                    saveChats(chatsPrefs, chatsList)
                                } else {
                                    Toast.makeText(context, "Não é possível apagar a única conversa", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onDismiss = { showChatHistoryDialog = false }
                        )
                    }
                }

                val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                val isTablet = configuration.screenWidthDp > 720

                if (!isTablet) {
                    TabRow(
                        selectedTabIndex = currentTab,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                        contentColor = RosePrimary,
                        indicator = { tabPositions ->
                            TabRowDefaults.Indicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[currentTab]),
                                color = RosePrimary
                            )
                        }
                    ) {
                        Tab(
                            selected = currentTab == 0,
                            onClick = { currentTab = 0 },
                            icon = { Icon(Icons.Default.Chat, contentDescription = "Chat") },
                            text = { Text("Chat IA", fontWeight = FontWeight.Bold) }
                        )
                        Tab(
                            selected = currentTab == 1,
                            onClick = { currentTab = 1 },
                            icon = { Icon(Icons.Default.Book, contentDescription = "Caderno") },
                            text = { Text("Caderno", fontWeight = FontWeight.Bold) }
                        )
                        Tab(
                            selected = currentTab == 2,
                            onClick = { currentTab = 2 },
                            icon = { Icon(Icons.Default.CalendarMonth, contentDescription = "Agenda") },
                            text = { Text("Agenda", fontWeight = FontWeight.Bold) }
                        )
                    }
                }

                if (isTablet) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .border(BorderStroke(0.5.dp, RoseSecondary.copy(alpha = 0.2f)))
                        ) {
                            ChatScreen(
                                generativeModel = generativeModel,
                                activeChat = activeChat,
                                onUpdateChatMessages = { updatedMessages ->
                                    chatsList = chatsList.map {
                                        if (it.id == activeChatId) {
                                            val newTitle = if (it.messages.size == 1 && updatedMessages.size > 1) {
                                                val firstText = updatedMessages.find { m -> m.isUser }?.text ?: it.title
                                                if (firstText.length > 18) firstText.take(18) + "..." else firstText
                                            } else {
                                                it.title
                                            }
                                            it.copy(messages = updatedMessages, title = newTitle)
                                        } else it
                                    }
                                    saveChats(chatsPrefs, chatsList)
                                },
                                onSpeakText = onSpeakText,
                                onSaveNote = { text, imgPath ->
                                    val timestamp = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                                    val noteTitle = if (text.length > 20) text.take(20) + "..." else text
                                    val newNote = StudyNote(
                                        id = java.util.UUID.randomUUID().toString(),
                                        title = noteTitle,
                                        content = text,
                                        date = timestamp,
                                        imagePath = imgPath
                                    )
                                    notesList = notesList + newNote
                                    saveNotes(notesPrefs, notesList)
                                    Toast.makeText(context, "Salvo no Caderno!", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            // Em tablets, podemos alternar entre Caderno e Agenda na coluna da direita!
                            if (currentTab != 2) {
                                NotebookScreen(
                                    generativeModel = generativeModel,
                                    notes = notesList,
                                    onDeleteNote = { note ->
                                        notesList = notesList.filter { it.id != note.id }
                                        saveNotes(notesPrefs, notesList)
                                    },
                                    onSaveManualNote = { title, content, imagePath ->
                                        val timestamp = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                                        val newNote = StudyNote(
                                            id = java.util.UUID.randomUUID().toString(),
                                            title = title,
                                            content = content,
                                            date = timestamp,
                                            imagePath = imagePath
                                        )
                                        notesList = notesList + newNote
                                        saveNotes(notesPrefs, notesList)
                                    },
                                    onSpeakText = onSpeakText
                                )
                            } else {
                                AgendaScreen(
                                    events = agendaList,
                                    onAddEvent = { newEvent ->
                                        agendaList = agendaList + newEvent
                                        saveEvents(agendaPrefs, agendaList)
                                    },
                                    onDeleteEvent = { event ->
                                        agendaList = agendaList.filter { it.id != event.id }
                                        saveEvents(agendaPrefs, agendaList)
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (currentTab) {
                            0 -> {
                                ChatScreen(
                                    generativeModel = generativeModel,
                                    activeChat = activeChat,
                                    onUpdateChatMessages = { updatedMessages ->
                                        chatsList = chatsList.map {
                                            if (it.id == activeChatId) {
                                                val newTitle = if (it.messages.size == 1 && updatedMessages.size > 1) {
                                                    val firstText = updatedMessages.find { m -> m.isUser }?.text ?: it.title
                                                    if (firstText.length > 18) firstText.take(18) + "..." else firstText
                                                } else {
                                                    it.title
                                                }
                                                it.copy(messages = updatedMessages, title = newTitle)
                                            } else it
                                        }
                                        saveChats(chatsPrefs, chatsList)
                                    },
                                    onSpeakText = onSpeakText,
                                    onSaveNote = { text, imgPath ->
                                        val timestamp = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                                        val noteTitle = if (text.length > 20) text.take(20) + "..." else text
                                        val newNote = StudyNote(
                                            id = java.util.UUID.randomUUID().toString(),
                                            title = noteTitle,
                                            content = text,
                                            date = timestamp,
                                            imagePath = imgPath
                                        )
                                        notesList = notesList + newNote
                                        saveNotes(notesPrefs, notesList)
                                        Toast.makeText(context, "Salvo no Caderno!", Toast.LENGTH_SHORT).show()
                                    }
                                )
                            }
                            1 -> {
                                NotebookScreen(
                                    generativeModel = generativeModel,
                                    notes = notesList,
                                    onDeleteNote = { note ->
                                        notesList = notesList.filter { it.id != note.id }
                                        saveNotes(notesPrefs, notesList)
                                    },
                                    onSaveManualNote = { title, content, imagePath ->
                                        val timestamp = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                                        val newNote = StudyNote(
                                            id = java.util.UUID.randomUUID().toString(),
                                            title = title,
                                            content = content,
                                            date = timestamp,
                                            imagePath = imagePath
                                        )
                                        notesList = notesList + newNote
                                        saveNotes(notesPrefs, notesList)
                                    },
                                    onSpeakText = onSpeakText
                                )
                            }
                            2 -> {
                                AgendaScreen(
                                    events = agendaList,
                                    onAddEvent = { newEvent ->
                                        agendaList = agendaList + newEvent
                                        saveEvents(agendaPrefs, agendaList)
                                    },
                                    onDeleteEvent = { event ->
                                        agendaList = agendaList.filter { it.id != event.id }
                                        saveEvents(agendaPrefs, agendaList)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Welcome overlay screen with full image background and Mauricio custom signature
            if (showWelcomeScreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    Image(
                        painter = androidx.compose.ui.res.painterResource(id = R.drawable.fundo_biomedicina),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.2f),
                                        Color.Black.copy(alpha = 0.75f)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 32.dp)
                                .shadow(12.dp, RoundedCornerShape(24.dp)),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.65f)),
                            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.2f))
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Bio Kakau",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 32.sp,
                                    color = Color.White,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Seu assistente de estudos e pesquisas em biomedicina",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 14.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(20.dp))
                                Text(
                                    text = "com carinho, Mauricio",
                                    color = RoseSecondary,
                                    fontSize = 18.sp,
                                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Button(
                            onClick = { showWelcomeScreen = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .shadow(8.dp, CircleShape),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = RosePrimary
                            )
                        ) {
                            Text(
                                text = "Entrar no App",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Dialog de Atualização OTA Encontrada
            if (showUpdateDialog && updateInfo != null) {
                val info = updateInfo!!
                AlertDialog(
                    onDismissRequest = { showUpdateDialog = false },
                    title = { Text("Atualização Disponível! (v${info.versionName})", fontWeight = FontWeight.Bold, color = RosePrimary) },
                    text = {
                        Column {
                            Text("O Mauricio enviou uma nova atualização para o Bio Kakau:", fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(text = "Novidades:\n${info.changelog}", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                            
                            if (downloadProgress >= 0f) {
                                Spacer(modifier = Modifier.height(16.dp))
                                LinearProgressIndicator(progress = downloadProgress, modifier = Modifier.fillMaxWidth(), color = RosePrimary)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Baixando: ${(downloadProgress * 100).toInt()}%", fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (downloadProgress < 0f) {
                                    coroutineScope.launch {
                                        downloadAndInstallApk(context, info.apkUrl) { progress ->
                                            downloadProgress = progress
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = RosePrimary)
                        ) {
                            Text(if (downloadProgress >= 0f) "Baixando..." else "Atualizar Agora")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showUpdateDialog = false }) {
                            Text("Mais Tarde")
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    generativeModel: GenerativeModel,
    activeChat: StudyChat,
    onUpdateChatMessages: (List<Message>) -> Unit,
    onSpeakText: (String) -> Unit,
    onSaveNote: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDark = isSystemInDarkTheme()
    
    val messages = activeChat.messages
    var inputText by remember { mutableStateOf("") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    // Busca na conversa integrada
    var isSearching by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    
    // Controle para resumo e salvamento automático da foto/documento
    var autoSaveAsStudyNote by remember { mutableStateOf(false) }

    // Suporte para documentos (PDF e ZIP/RAR)
    var attachedDocUri by remember { mutableStateOf<Uri?>(null) }
    var attachedDocName by remember { mutableStateOf("") }
    var attachedDocContent by remember { mutableStateOf("") }
    var attachedDocBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        selectedImageUri = uri
        uri?.let {
            try {
                val inputStream: InputStream? = context.contentResolver.openInputStream(it)
                selectedBitmap = BitmapFactory.decodeStream(inputStream)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Launcher para Documentos (PDF, ZIP, TXT)
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val name = getFileName(context, it)
            attachedDocUri = it
            attachedDocName = name
            
            coroutineScope.launch {
                if (name.endsWith(".pdf", ignoreCase = true)) {
                    val preview = renderPdfPageToBitmap(context, it, 0)
                    attachedDocBitmap = preview
                    attachedDocContent = "[Documento PDF: $name. Analise o conteúdo do documento com base na pergunta.]"
                } else if (name.endsWith(".zip", ignoreCase = true) || name.endsWith(".rar", ignoreCase = true)) {
                    val zipText = extractZipText(context, it)
                    attachedDocContent = zipText
                    attachedDocBitmap = null
                } else {
                    try {
                        val stream = context.contentResolver.openInputStream(it)
                        attachedDocContent = stream?.bufferedReader()?.use { r -> r.readText() } ?: ""
                    } catch (e: Exception) {
                        attachedDocContent = "[Conteúdo do documento $name]"
                    }
                    attachedDocBitmap = null
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        bitmap?.let {
            selectedBitmap = it
        }
    }

    val speechRecognizerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val spokenText = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: ""
            if (spokenText.isNotEmpty()) {
                inputText = spokenText
            }
        }
    }

    // Filtra as mensagens se estiver buscando e destaca resultados
    val filteredMessages = remember(messages, searchQuery, isSearching) {
        if (isSearching && searchQuery.isNotBlank()) {
            messages.filter { it.text.contains(searchQuery, ignoreCase = true) }
        } else {
            messages
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSearching) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar na conversa...", fontSize = 14.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        focusedIndicatorColor = RosePrimary,
                        unfocusedIndicatorColor = RoseSecondary.copy(alpha = 0.5f)
                    ),
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = {
                            searchQuery = ""
                            isSearching = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Limpar busca", tint = RosePrimary)
                        }
                    }
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = { isSearching = true }
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Buscar", tint = RosePrimary)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(filteredMessages) { message ->
                MessageBubble(
                    message = message,
                    onSaveClick = { onSaveNote(message.text, message.imagePath) },
                    onSpeakClick = { onSpeakText(message.text) }
                )
            }
            if (isLoading) {
                item {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp))
                            .background(if (isDark) DarkAssistantBubble else LightAssistantBubble)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = RosePrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Pensando...",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }

        // Preview da foto tirada ou carregada
        selectedBitmap?.let { bitmap ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .shadow(4.dp, RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "Foto Anexada", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(text = "Será enviada para o professor", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                        TextButton(onClick = {
                            selectedImageUri = null
                            selectedBitmap = null
                            autoSaveAsStudyNote = false
                        }) {
                            Text("Remover", color = RoseTertiary, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { autoSaveAsStudyNote = !autoSaveAsStudyNote }
                            .padding(4.dp)
                    ) {
                        Checkbox(
                            checked = autoSaveAsStudyNote,
                            onCheckedChange = { autoSaveAsStudyNote = it },
                            colors = CheckboxDefaults.colors(checkedColor = RosePrimary)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Gerar resumo de aula e salvar no Caderno",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = RosePrimary
                        )
                    }
                }
            }
        }

        // Preview do documento anexado (PDF ou ZIP)
        attachedDocUri?.let { uri ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .shadow(4.dp, RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (attachedDocBitmap != null) {
                            Image(
                                bitmap = attachedDocBitmap!!.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(RosePrimary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (attachedDocName.endsWith(".zip", ignoreCase = true)) Icons.Default.FolderZip else Icons.Default.Description,
                                    contentDescription = null,
                                    tint = RosePrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = attachedDocName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(text = "Documento carregado", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                        TextButton(onClick = {
                            attachedDocUri = null
                            attachedDocName = ""
                            attachedDocContent = ""
                            attachedDocBitmap = null
                            autoSaveAsStudyNote = false
                        }) {
                            Text("Remover", color = RoseTertiary, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { autoSaveAsStudyNote = !autoSaveAsStudyNote }
                            .padding(4.dp)
                    ) {
                        Checkbox(
                            checked = autoSaveAsStudyNote,
                            onCheckedChange = { autoSaveAsStudyNote = it },
                            colors = CheckboxDefaults.colors(checkedColor = RosePrimary)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Resumir documento e salvar no Caderno",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = RosePrimary
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .shadow(6.dp, RoundedCornerShape(28.dp)),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, RoseSecondary.copy(alpha = 0.3f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Tirar Foto (Câmera)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(RosePrimary.copy(alpha = 0.12f))
                        .clickable { cameraLauncher.launch(null) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = "Tirar Foto",
                        tint = RosePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Galeria picker
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(RosePrimary.copy(alpha = 0.12f))
                        .clickable { imagePickerLauncher.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Selecionar Imagem",
                        tint = RosePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Document Picker (PDF, ZIP, TXT)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(RosePrimary.copy(alpha = 0.12f))
                        .clickable { documentPickerLauncher.launch("*/*") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.AttachFile,
                        contentDescription = "Selecionar Documento",
                        tint = RosePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Falar (Microfone)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(RosePrimary.copy(alpha = 0.12f))
                        .clickable {
                            try {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale agora com a Bio Kakau...")
                                }
                                speechRecognizerLauncher.launch(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Reconhecimento de Voz não suportado", Toast.LENGTH_SHORT).show()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Falar com o microfone",
                        tint = RosePrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                TextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Digite sua mensagem...", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)) },
                    modifier = Modifier.weight(1f),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    maxLines = 4
                )

                val hasContent = inputText.isNotBlank() || selectedBitmap != null || attachedDocUri != null
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasContent) {
                                Brush.horizontalGradient(colors = listOf(RosePrimary, RoseTertiary))
                            } else {
                                Brush.horizontalGradient(colors = listOf(Color.Gray.copy(alpha = 0.3f), Color.Gray.copy(alpha = 0.3f)))
                            }
                        )
                        .clickable(enabled = hasContent && !isLoading) {
                            val userText = inputText
                            val userBitmap = selectedBitmap
                            val userDocContent = attachedDocContent
                            val userDocName = attachedDocName
                            val userDocBitmap = attachedDocBitmap
                            val shouldSaveNote = autoSaveAsStudyNote

                            // Salva a imagem temporariamente
                            val localImgPath = if (userBitmap != null) {
                                saveMessageImageToCache(context, userBitmap)
                            } else if (userDocBitmap != null) {
                                saveMessageImageToCache(context, userDocBitmap)
                            } else null

                            val msgDisplay = when {
                                userText.isNotBlank() -> userText
                                userDocName.isNotEmpty() -> "Analise o documento: $userDocName"
                                else -> "Analise esta imagem"
                            }

                            val newMessages = messages + Message(
                                text = msgDisplay,
                                isUser = true,
                                imagePath = localImgPath
                            )
                            onUpdateChatMessages(newMessages)

                            inputText = ""
                            selectedImageUri = null
                            selectedBitmap = null
                            attachedDocUri = null
                            attachedDocName = ""
                            attachedDocContent = ""
                            attachedDocBitmap = null
                            autoSaveAsStudyNote = false
                            isLoading = true

                            coroutineScope.launch {
                                try {
                                    val responseText = withContext(Dispatchers.IO) {
                                        val promptBuilder = StringBuilder()
                                        if (userDocContent.isNotEmpty()) {
                                            promptBuilder.append("--- CONTEÚDO DO DOCUMENTO ANEXADO ($userDocName) ---\n")
                                            promptBuilder.append(userDocContent).append("\n\n")
                                        }
                                        if (shouldSaveNote) {
                                            promptBuilder.append("Analise o conteúdo acima e as imagens e crie um resumo de estudos estruturado, didático e em tópicos destacando todas as informações importantes de biomedicina. ")
                                        }
                                        promptBuilder.append("Pergunta complementar do usuário: ").append(userText)
                                        
                                        if (userBitmap != null) {
                                            generativeModel.generateContent(
                                                content {
                                                    image(userBitmap)
                                                    text(promptBuilder.toString())
                                                }
                                            ).text ?: "Sem resposta"
                                        } else if (userDocBitmap != null) {
                                            generativeModel.generateContent(
                                                content {
                                                    image(userDocBitmap)
                                                    text(promptBuilder.toString())
                                                }
                                            ).text ?: "Sem resposta"
                                        } else {
                                            generativeModel.generateContent(promptBuilder.toString()).text ?: "Sem resposta"
                                        }
                                    }
                                    val updatedWithAssistant = newMessages + Message(responseText, isUser = false)
                                    onUpdateChatMessages(updatedWithAssistant)
                                    
                                    if (shouldSaveNote) {
                                        onSaveNote(responseText, localImgPath)
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    val updatedWithError = newMessages + Message("Erro: ${e::class.simpleName} - ${e.message}", isUser = false)
                                    onUpdateChatMessages(updatedWithError)
                                } finally {
                                    isLoading = false
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Send,
                        contentDescription = "Enviar",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MessageBubble(
    message: Message,
    onSaveClick: () -> Unit,
    onSpeakClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val bubbleGradient = if (message.isUser) {
        Brush.horizontalGradient(colors = listOf(RosePrimary, RoseTertiary))
    } else {
        val color = if (isDark) DarkAssistantBubble else LightAssistantBubble
        Brush.horizontalGradient(colors = listOf(color, color))
    }

    val alignment = if (message.isUser) Alignment.End else Alignment.Start
    val shape = if (message.isUser) {
        RoundedCornerShape(20.dp, 20.dp, 4.dp, 20.dp)
    } else {
        RoundedCornerShape(20.dp, 20.dp, 20.dp, 4.dp)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Box(
            modifier = Modifier
                .shadow(if (message.isUser) 3.dp else 1.dp, shape)
                .clip(shape)
                .background(bubbleGradient)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .widthIn(max = 290.dp)
        ) {
            Column {
                if (message.imagePath != null) {
                    val bitmap = remember(message.imagePath) {
                        BitmapFactory.decodeFile(message.imagePath)
                    }
                    bitmap?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .padding(bottom = 6.dp),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                
                // Renderização de textos com links clicáveis nativos do Android
                Text(
                    text = message.text,
                    fontSize = 15.sp,
                    color = if (message.isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                    lineHeight = 20.sp,
                    modifier = Modifier.clickable {
                        // Varre links no texto se houver e abre no navegador
                        val urlRegex = "(https?://[\\w\\d:#@%/;\$()~_?\\+-=\\\\\\.&]*[\\w\\d#@%/;\$()~_?\\+-=\\\\&])".toRegex()
                        val match = urlRegex.find(message.text)
                        match?.value?.let { link ->
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(context, "Não foi possível abrir o link", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                
                if (!message.isUser) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onSpeakClick,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = "Falar em voz alta",
                                tint = RosePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        
                        Spacer(modifier = Modifier.width(6.dp))

                        IconButton(
                            onClick = onSaveClick,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = "Salvar no Caderno",
                                tint = RosePrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NotebookScreen(
    generativeModel: GenerativeModel,
    notes: List<StudyNote>,
    onDeleteNote: (StudyNote) -> Unit,
    onSaveManualNote: (String, String, String?) -> Unit,
    onSpeakText: (String) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showDrawingPad by remember { mutableStateOf(false) }
    var summaryText by remember { mutableStateOf("") }
    var isSummarizing by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }

    // Busca poderosa integrada no Caderno
    var searchNotesQuery by remember { mutableStateOf("") }

    val filteredNotes = remember(notes, searchNotesQuery) {
        if (searchNotesQuery.isBlank()) notes
        else notes.filter { it.title.contains(searchNotesQuery, ignoreCase = true) || it.content.contains(searchNotesQuery, ignoreCase = true) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = RosePrimary.copy(alpha = 0.08f)),
                border = BorderStroke(1.dp, RoseSecondary.copy(alpha = 0.2f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "📖 Como usar seu Caderno:",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = RosePrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "1. Salve qualquer resposta da IA clicando no ícone de Marcador 🔖 no chat.\n" +
                               "2. Clique no lápis flutuante ✏️ para desenhar ou escrever notas livres com caneta.\n" +
                               "3. Câmera de Estudos 📷: No chat, use o ícone de câmera para tirar foto de slides, quadros ou livros, marque a opção 'Gerar resumo de aula' e ela salvará resumos automáticos com imagem aqui!\n" +
                               "4. Use o botão abaixo para que o Gemini faça um resumo inteligente de tudo!",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                    )
                }
            }

            // Barra de Busca Poderosa no Caderno
            OutlinedTextField(
                value = searchNotesQuery,
                onValueChange = { searchNotesQuery = it },
                placeholder = { Text("Buscar no caderno...", fontSize = 14.sp) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                shape = RoundedCornerShape(24.dp),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = RosePrimary) },
                trailingIcon = {
                    if (searchNotesQuery.isNotEmpty()) {
                        IconButton(onClick = { searchNotesQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = RosePrimary)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = RosePrimary,
                    unfocusedBorderColor = RoseSecondary.copy(alpha = 0.5f)
                ),
                singleLine = true
            )

            if (notes.isNotEmpty()) {
                Button(
                    onClick = {
                        isSummarizing = true
                        showSummaryDialog = true
                        coroutineScope.launch {
                            try {
                                val notebookContent = notes.joinToString("\n\n") { "Tópico: ${it.title}\nAnotação: ${it.content}" }
                                val prompt = "Por favor, crie um resumo de estudos completo, estruturado e didático com base nos seguintes conteúdos anotados:\n$notebookContent\n\nOrganize com uma introdução rápida, os tópicos principais explicados em tópicos (bullet points) e uma breve conclusão. Mantenha em Português."
                                val response = withContext(Dispatchers.IO) {
                                    generativeModel.generateContent(prompt).text ?: "Sem resposta"
                                }
                                summaryText = response
                            } catch (e: Exception) {
                                summaryText = "Erro ao gerar resumo: ${e.message}"
                            } finally {
                                isSummarizing = false
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(bottom = 12.dp)
                        .shadow(4.dp, RoundedCornerShape(24.dp)),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RoseTertiary)
                ) {
                    Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Gerar Resumo dos Estudos", fontWeight = FontWeight.Bold)
                }
            }

            if (filteredNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Book,
                            contentDescription = null,
                            tint = RosePrimary.copy(alpha = 0.4f),
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (searchNotesQuery.isEmpty()) "Seu Caderno está vazio" else "Nenhum resultado encontrado",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredNotes) { note ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .shadow(3.dp, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
                            border = BorderStroke(1.dp, RoseSecondary.copy(alpha = 0.2f))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bookmark,
                                        contentDescription = null,
                                        tint = RosePrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = note.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = note.date,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                if (note.imagePath != null) {
                                    val bitmap = remember(note.imagePath) {
                                        BitmapFactory.decodeFile(note.imagePath)
                                    }
                                    bitmap?.let {
                                        Image(
                                            bitmap = it.asImageBitmap(),
                                            contentDescription = "Desenho ou foto da aula",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 200.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .border(0.5.dp, Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Fit
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                }

                                if (note.content.isNotEmpty()) {
                                    Text(
                                        text = note.content,
                                        fontSize = 14.sp,
                                        lineHeight = 18.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    horizontalArrangement = Arrangement.End,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (note.content.isNotEmpty()) {
                                        IconButton(onClick = { onSpeakText(note.content) }) {
                                            Icon(Icons.Default.VolumeUp, contentDescription = "Falar", tint = RosePrimary)
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = ClipData.newPlainText("Estudo", note.content.ifEmpty { "Desenho de Biomedicina" })
                                            clipboard.setPrimaryClip(clip)
                                            Toast.makeText(context, "Copiado!", Toast.LENGTH_SHORT).show()
                                        }
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Copiar", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onDeleteNote(note) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Excluir", tint = RoseTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showDrawingPad = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .shadow(8.dp, CircleShape),
            containerColor = RosePrimary,
            contentColor = Color.White
        ) {
            Icon(imageVector = Icons.Default.Edit, contentDescription = "Desenhar")
        }

        if (showDrawingPad) {
            DrawingPadDialog(
                onDismiss = { showDrawingPad = false },
                onSaveDrawing = { bitmap ->
                    val path = saveBitmapToFile(context, bitmap)
                    onSaveManualNote("Desenho livre", "", path)
                    showDrawingPad = false
                    Toast.makeText(context, "Desenho salvo!", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // Dialog do Resumo Inteligente com exportação de Relatório PDF
        if (showSummaryDialog) {
            AlertDialog(
                onDismissRequest = { showSummaryDialog = false },
                title = { Text("Resumo de Estudos (IA)", fontWeight = FontWeight.Bold, color = RosePrimary) },
                text = {
                    if (isSummarizing) {
                        Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = RosePrimary)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Lendo caderno e resumindo...")
                            }
                        }
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                            item {
                                Text(
                                    text = summaryText,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Row {
                        if (!isSummarizing && summaryText.isNotEmpty()) {
                            // Gerar PDF do Relatório
                            IconButton(
                                onClick = {
                                    try {
                                        val pdfFile = generatePdfReport(context, notes, summaryText)
                                        val uri = androidx.core.content.FileProvider.getUriForFile(
                                            context,
                                            "com.example.biokakau.fileprovider",
                                            pdfFile
                                        )
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(uri, "application/pdf")
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                        Toast.makeText(context, "Relatório em PDF Gerado!", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Erro ao gerar PDF: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = "Gerar PDF", tint = RosePrimary)
                            }

                            IconButton(onClick = { onSpeakText(summaryText) }) {
                                Icon(Icons.Default.VolumeUp, contentDescription = "Falar", tint = RosePrimary)
                            }
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = ClipData.newPlainText("Resumo", summaryText)
                                    clipboard.setPrimaryClip(clip)
                                    Toast.makeText(context, "Copiado!", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copiar", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        TextButton(onClick = { showSummaryDialog = false }) {
                            Text("Fechar")
                        }
                    }
                }
            )
        }
    }
}

// Lousa para escrita com caneta digital
@Composable
fun DrawingPadDialog(
    onDismiss: () -> Unit,
    onSaveDrawing: (Bitmap) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    var strokeWidth by remember { mutableStateOf(8f) }
    var currentColor by remember { mutableStateOf(RosePrimary) }
    val drawPaths = remember { mutableStateListOf<Pair<Path, Color>>() }
    var currentPath by remember { mutableStateOf(Path()) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RosePrimary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lousa de Desenho / Caneta",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Fechar", tint = Color.White)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(if (isDark) Color(0xFF160E1C) else Color(0xFFFFFBFC))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentPath = Path().apply { moveTo(offset.x, offset.y) }
                                },
                                onDrag = { change, _ ->
                                    currentPath.lineTo(change.position.x, change.position.y)
                                    val temp = currentPath
                                    currentPath = Path()
                                    currentPath = temp
                                },
                                onDragEnd = {
                                    drawPaths.add(Pair(currentPath, currentColor))
                                    currentPath = Path()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawPaths.forEach { (path, color) ->
                            drawPath(path, color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                        drawPath(currentPath, currentColor, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                RosePrimary, 
                                Color(0xFF9C27B0), 
                                Color(0xFF00FFFF), 
                                if (isDark) Color.White else Color.Black
                            ).forEach { color ->
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(color)
                                        .border(
                                            width = if (currentColor == color) 3.dp else 0.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = CircleShape
                                        )
                                        .clickable { currentColor = color }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { drawPaths.clear() },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Gray.copy(alpha = 0.3f), contentColor = MaterialTheme.colorScheme.onSurface)
                            ) {
                                Text("Limpar")
                            }

                            Button(
                                onClick = {
                                    val bitmap = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
                                    val canvas = android.graphics.Canvas(bitmap)
                                    canvas.drawColor(if (isDark) 0xFF160E1C.toInt() else 0xFFFFFBFC.toInt())
                                    
                                    val paint = android.graphics.Paint().apply {
                                        isAntiAlias = true
                                        style = android.graphics.Paint.Style.STROKE
                                        strokeCap = android.graphics.Paint.Cap.ROUND
                                        strokeJoin = android.graphics.Paint.Join.ROUND
                                        strokeWidth = strokeWidth
                                    }
                                    
                                    drawPaths.forEach { (path, color) ->
                                        paint.color = color.toArgb()
                                        canvas.drawPath(path.asAndroidPath(), paint)
                                    }
                                    onSaveDrawing(bitmap)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = RosePrimary)
                            ) {
                                Text("Salvar")
                            }
                        }
                    }
                }
            }
        }
    }
}

// Agenda de Aulas Online e Presenciais
@Composable
fun AgendaScreen(
    events: List<ClassEvent>,
    onAddEvent: (ClassEvent) -> Unit,
    onDeleteEvent: (ClassEvent) -> Unit
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }

    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var isOnline by remember { mutableStateOf(false) }
    var location by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text("Agenda e Cronograma", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = RosePrimary, modifier = Modifier.padding(bottom = 12.dp))

            if (events.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = RosePrimary.copy(alpha = 0.3f), modifier = Modifier.size(72.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Nenhuma aula cadastrada", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(events) { event ->
                        Card(
                            modifier = Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, RoseSecondary.copy(alpha = 0.15f)),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (event.isOnline) Icons.Default.LaptopMac else Icons.Default.Room,
                                        contentDescription = null,
                                        tint = RosePrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(event.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                                    Text(
                                        text = if (event.isOnline) "ONLINE" else "PRESENCIAL",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 10.sp,
                                        color = if (event.isOnline) Color(0xFF00B0FF) else Color(0xFF4CAF50)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row {
                                    Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Gray)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = "${event.date} às ${event.time}", fontSize = 12.sp, color = Color.Gray)
                                }
                                if (event.location.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(14.dp), tint = RoseSecondary)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = event.location,
                                            fontSize = 12.sp,
                                            color = RoseSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable {
                                                if (event.isOnline && event.location.startsWith("http")) {
                                                    try {
                                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(event.location))
                                                        context.startActivity(intent)
                                                    } catch (e: Exception) {
                                                        Toast.makeText(context, "Link inválido", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                                if (event.description.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(event.description, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { onDeleteEvent(event) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = RoseTertiary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp),
            containerColor = RosePrimary,
            contentColor = Color.White
        ) {
            Icon(Icons.Default.Add, contentDescription = "Adicionar Aula")
        }

        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text("Cadastrar Aula / Compromisso", fontWeight = FontWeight.Bold, color = RosePrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nome da Disciplina/Aula") })
                        OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Data (ex: 21/07)") })
                        OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("Horário (ex: 19:30)") })
                        
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Aula Online?")
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(checked = isOnline, onCheckedChange = { isOnline = it }, colors = SwitchDefaults.colors(checkedThumbColor = RosePrimary))
                        }
                        
                        OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text(if (isOnline) "Link da Aula" else "Local / Sala") })
                        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Observações") })
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (title.isNotEmpty() && date.isNotEmpty()) {
                                val newEvent = ClassEvent(
                                    id = java.util.UUID.randomUUID().toString(),
                                    title = title,
                                    date = date,
                                    time = time,
                                    isOnline = isOnline,
                                    location = location,
                                    description = description
                                )
                                onAddEvent(newEvent)
                                showAddDialog = false
                                // Reset
                                title = ""
                                date = ""
                                time = ""
                                isOnline = false
                                location = ""
                                description = ""
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = RosePrimary)
                    ) {
                        Text("Salvar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}

// Relatório em PDF Nativo da Lousa e Anotações
fun generatePdfReport(context: Context, notes: List<StudyNote>, summaryText: String): File {
    val pdfDocument = android.graphics.pdf.PdfDocument()
    val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 size
    val page = pdfDocument.startPage(pageInfo)
    val canvas = page.canvas
    val paint = android.graphics.Paint()
    
    // Draw Header Banner
    paint.color = android.graphics.Color.parseColor("#E91E63") // RosePrimary
    canvas.drawRect(0f, 0f, 595f, 90f, paint)
    
    paint.color = android.graphics.Color.WHITE
    paint.textSize = 22f
    paint.isFakeBoldText = true
    canvas.drawText("Relatório Científico de Biomedicina", 30f, 45f, paint)
    
    paint.textSize = 11f
    paint.isFakeBoldText = false
    canvas.drawText("Bio Kakau - Seu portal de estudos e pesquisas avançadas", 30f, 70f, paint)
    
    // Date
    paint.color = android.graphics.Color.GRAY
    paint.textSize = 9f
    val dateStr = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(java.util.Date())
    canvas.drawText("Documento gerado em: $dateStr", 30f, 110f, paint)
    
    // Title
    paint.color = android.graphics.Color.BLACK
    paint.textSize = 14f
    paint.isFakeBoldText = true
    canvas.drawText("Resumo Executivo do Gemini 3.5 Pro:", 30f, 140f, paint)
    
    // Text drawing details
    paint.textSize = 10f
    paint.isFakeBoldText = false
    var yPos = 165f
    summaryText.split("\n").forEach { line ->
        if (yPos > 800f) return@forEach
        canvas.drawText(line.take(90), 30f, yPos, paint)
        yPos += 16f
    }
    
    pdfDocument.finishPage(page)
    
    val pdfFile = File(context.filesDir, "relatorio_estudos_${System.currentTimeMillis()}.pdf")
    FileOutputStream(pdfFile).use { out ->
        pdfDocument.writeTo(out)
    }
    pdfDocument.close()
    return pdfFile
}

// OTA Update Checker
suspend fun checkAppUpdate(): AppUpdateInfo? {
    return withContext(Dispatchers.IO) {
        try {
            val urlConnection = URL(UPDATE_CHECK_URL).openConnection()
            urlConnection.connectTimeout = 5000
            val text = urlConnection.getInputStream().bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            AppUpdateInfo(
                versionCode = json.getInt("versionCode"),
                versionName = json.getString("versionName"),
                apkUrl = json.getString("apkUrl"),
                changelog = json.getString("changelog")
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}

// OTA APK Downloader and Installer
suspend fun downloadAndInstallApk(context: Context, urlString: String, onProgress: (Float) -> Unit) {
    withContext(Dispatchers.IO) {
        try {
            val url = URL(urlString)
            val connection = url.openConnection()
            connection.connect()
            
            val fileLength = connection.contentLength
            val input = connection.getInputStream()
            
            val apkFile = File(context.cacheDir, "update.apk")
            if (apkFile.exists()) apkFile.delete()
            
            val output = FileOutputStream(apkFile)
            val data = ByteArray(4096)
            var total: Long = 0
            var count: Int
            while (input.read(data).also { count = it } != -1) {
                total += count
                if (fileLength > 0) {
                    onProgress(total.toFloat() / fileLength.toFloat())
                }
                output.write(data, 0, count)
            }
            output.flush()
            output.close()
            input.close()

            val apkUri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "com.example.biokakau.fileprovider",
                apkFile
            )
            
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Erro no download: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }
}

// Helper to get file name from Uri
fun getFileName(context: Context, uri: Uri): String {
    var result: String? = null
    if (uri.scheme == "content") {
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        try {
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    result = cursor.getString(index)
                }
            }
        } finally {
            cursor?.close()
        }
    }
    if (result == null) {
        result = uri.path
        val cut = result?.lastIndexOf('/') ?: -1
        if (cut != -1) {
            result = result?.substring(cut + 1)
        }
    }
    return result ?: "documento.dat"
}

// Renders the first page of a PDF as a Bitmap using native PdfRenderer
fun renderPdfPageToBitmap(context: Context, uri: Uri, pageIndex: Int): Bitmap? {
    return try {
        val parcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        val pdfRenderer = android.graphics.pdf.PdfRenderer(parcelFileDescriptor)
        if (pageIndex >= pdfRenderer.pageCount) {
            pdfRenderer.close()
            return null
        }
        val page = pdfRenderer.openPage(pageIndex)
        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        page.close()
        pdfRenderer.close()
        bitmap
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

// Extracts text files inside a ZIP archive
fun extractZipText(context: Context, uri: Uri): String {
    val result = StringBuilder()
    try {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return ""
        val zipInputStream = java.util.zip.ZipInputStream(inputStream)
        var entry = zipInputStream.nextEntry
        while (entry != null) {
            if (!entry.isDirectory && (
                entry.name.endsWith(".txt", ignoreCase = true) || 
                entry.name.endsWith(".md", ignoreCase = true) || 
                entry.name.endsWith(".json", ignoreCase = true) || 
                entry.name.endsWith(".xml", ignoreCase = true)
            )) {
                result.append("--- Arquivo no ZIP: ${entry.name} ---\n")
                val reader = zipInputStream.bufferedReader()
                val content = reader.readText()
                result.append(content).append("\n\n")
            }
            zipInputStream.closeEntry()
            entry = zipInputStream.nextEntry
        }
        zipInputStream.close()
    } catch (e: Exception) {
        e.printStackTrace()
        return "Erro ao extrair arquivos do ZIP: ${e.message}"
    }
    return result.toString()
}

fun saveBitmapToFile(context: Context, bitmap: Bitmap): String {
    val file = File(context.filesDir, "sketch_${System.currentTimeMillis()}.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return file.absolutePath
}

fun saveMessageImageToCache(context: Context, bitmap: Bitmap): String {
    val file = File(context.cacheDir, "chat_img_${System.currentTimeMillis()}.png")
    FileOutputStream(file).use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    return file.absolutePath
}

fun loadNotes(prefs: android.content.SharedPreferences): List<StudyNote> {
    val size = prefs.getInt("notes_size", 0)
    val list = mutableListOf<StudyNote>()
    for (i in 0 until size) {
        val id = prefs.getString("note_id_$i", "") ?: ""
        val title = prefs.getString("note_title_$i", "") ?: ""
        val content = prefs.getString("note_content_$i", "") ?: ""
        val date = prefs.getString("note_date_$i", "") ?: ""
        val imagePath = prefs.getString("note_image_$i", null)
        if (id.isNotEmpty()) {
            list.add(StudyNote(id, title, content, date, imagePath))
        }
    }
    return list
}

fun saveNotes(prefs: android.content.SharedPreferences, notes: List<StudyNote>) {
    val editor = prefs.edit()
    editor.putInt("notes_size", notes.size)
    notes.forEachIndexed { i, note ->
        editor.putString("note_id_$i", note.id)
        editor.putString("note_title_$i", note.title)
        editor.putString("note_content_$i", note.content)
        editor.putString("note_date_$i", note.date)
        editor.putString("note_image_$i", note.imagePath)
    }
    editor.apply()
}

fun loadChats(prefs: android.content.SharedPreferences): List<StudyChat> {
    val size = prefs.getInt("chats_size", 0)
    val list = mutableListOf<StudyChat>()
    for (i in 0 until size) {
        val id = prefs.getString("chat_id_$i", "") ?: ""
        val title = prefs.getString("chat_title_$i", "") ?: ""
        val date = prefs.getString("chat_date_$i", "") ?: ""
        val msgSize = prefs.getInt("chat_msg_size_$i", 0)
        val msgs = mutableListOf<Message>()
        for (j in 0 until msgSize) {
            val text = prefs.getString("chat_msg_text_${i}_$j", "") ?: ""
            val isUser = prefs.getBoolean("chat_msg_isuser_${i}_$j", false)
            val imgPath = prefs.getString("chat_msg_img_${i}_$j", null)
            msgs.add(Message(text, isUser, imgPath))
        }
        if (id.isNotEmpty()) {
            list.add(StudyChat(id, title, date, msgs))
        }
    }
    if (list.isEmpty()) {
        val defaultChat = StudyChat(
            id = "default",
            title = "Primeira Conversa",
            date = java.text.SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(java.util.Date()),
            messages = listOf(Message("Olá, minha querida Kakau! Estou muito orgulhoso de acompanhar você em seus estudos de biomedicina hoje. Como seu professor dedicado, estou aqui para simplificar tudo. Antes de começarmos, como você gostaria de me chamar? Diga-me um nome especial para eu carregar com carinho!", false))
        )
        list.add(defaultChat)
    }
    return list
}

fun saveChats(prefs: android.content.SharedPreferences, chats: List<StudyChat>) {
    val editor = prefs.edit()
    editor.putInt("chats_size", chats.size)
    chats.forEachIndexed { i, chat ->
        editor.putString("chat_id_$i", chat.id)
        editor.putString("chat_title_$i", chat.title)
        editor.putString("chat_date_$i", chat.date)
        editor.putInt("chat_msg_size_$i", chat.messages.size)
        chat.messages.forEachIndexed { j, msg ->
            editor.putString("chat_msg_text_${i}_$j", msg.text)
            editor.putBoolean("chat_msg_isuser_${i}_$j", msg.isUser)
            editor.putString("chat_msg_img_${i}_$j", msg.imagePath)
        }
    }
    editor.apply()
}

// Helpers for Agenda Events persistence
fun loadEvents(prefs: android.content.SharedPreferences): List<ClassEvent> {
    val size = prefs.getInt("events_size", 0)
    val list = mutableListOf<ClassEvent>()
    for (i in 0 until size) {
        val id = prefs.getString("event_id_$i", "") ?: ""
        val title = prefs.getString("event_title_$i", "") ?: ""
        val date = prefs.getString("event_date_$i", "") ?: ""
        val time = prefs.getString("event_time_$i", "") ?: ""
        val isOnline = prefs.getBoolean("event_online_$i", false)
        val location = prefs.getString("event_location_$i", "") ?: ""
        val description = prefs.getString("event_desc_$i", "") ?: ""
        if (id.isNotEmpty()) {
            list.add(ClassEvent(id, title, date, time, isOnline, location, description))
        }
    }
    return list
}

fun saveEvents(prefs: android.content.SharedPreferences, events: List<ClassEvent>) {
    val editor = prefs.edit()
    editor.putInt("events_size", events.size)
    events.forEachIndexed { i, event ->
        editor.putString("event_id_$i", event.id)
        editor.putString("event_title_$i", event.title)
        editor.putString("event_date_$i", event.date)
        editor.putString("event_time_$i", event.time)
        editor.putBoolean("event_online_$i", event.isOnline)
        editor.putString("event_location_$i", event.location)
        editor.putString("event_desc_$i", event.description)
    }
    editor.apply()
}

@Composable
fun ChatHistoryDialog(
    chats: List<StudyChat>,
    activeChatId: String,
    onSelectChat: (String) -> Unit,
    onDeleteChat: (StudyChat) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Suas Conversas", fontWeight = FontWeight.Bold, color = RosePrimary) },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chats) { chat ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChat(chat.id) }
                            .border(
                                width = if (chat.id == activeChatId) 1.5.dp else 0.dp,
                                color = RosePrimary,
                                shape = RoundedCornerShape(12.dp)
                            ),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (chat.id == activeChatId) RosePrimary.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surface
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Chat, contentDescription = null, tint = RosePrimary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = chat.title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(text = chat.date, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                            }
                            IconButton(onClick = { onDeleteChat(chat) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = RoseTertiary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar")
            }
        }
    )
}