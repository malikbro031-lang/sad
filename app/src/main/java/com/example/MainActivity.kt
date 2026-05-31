package com.example

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.AacViewModel
import com.example.viewmodel.VisualCard
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tts: TextToSpeech? = null
    private val isSpeaking = mutableStateOf(false)
    private val activeSpeakingText = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize Text-To-Speech with Urdu PK/US Locale fallbacks
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale("ur", "PK"))
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("ur"))
                }
                
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        runOnUiThread { isSpeaking.value = true }
                    }

                    override fun onDone(utteranceId: String?) {
                        runOnUiThread { 
                            isSpeaking.value = false
                            activeSpeakingText.value = ""
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        runOnUiThread { 
                            isSpeaking.value = false
                            activeSpeakingText.value = ""
                        }
                    }
                })
            }
        }

        setContent {
            MyApplicationTheme {
                val viewModel: AacViewModel = viewModel()
                val selectedCategory by viewModel.selectedCategory.collectAsState()
                val allCards by viewModel.allCards.collectAsState()
                val phraseQueue by viewModel.phraseQueue.collectAsState()
                val activeOverlayCard by viewModel.activeOverlayCard.collectAsState()
                val speechLanguage by viewModel.speechLanguage.collectAsState()
                val speechRate by viewModel.speechRate.collectAsState()
                var subChoicesParentCard by remember { mutableStateOf<VisualCard?>(null) }

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        PhraseBuilderTray(
                            queue = phraseQueue,
                            onRemove = { idx -> viewModel.removeFromQueue(idx) },
                            onClear = { viewModel.clearQueue() },
                            onSpeakAll = {
                                if (phraseQueue.isNotEmpty()) {
                                    val textToDisplay = phraseQueue.joinToString(" • ") { 
                                        if (speechLanguage == "english") it.titleEnglish else it.titleUrdu 
                                    }
                                    activeSpeakingText.value = textToDisplay
                                    speakQueue(phraseQueue, speechLanguage, speechRate)
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xFFFBFBFD),
                                        Color(0xFFF2F4F8)
                                    )
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // High Visibility Header & Speech Controllers
                            AppHeader(
                                curLanguage = speechLanguage,
                                onLanguageChange = { viewModel.setSpeechLanguage(it) },
                                curRate = speechRate,
                                onRateChange = { viewModel.setSpeechRate(it) }
                            )

                            // Visual-Only Category Tabs (Large rounded pictorial tab rows)
                            CategoryTabSelector(
                                selectedCategory = selectedCategory,
                                onCategorySelected = { cat ->
                                    viewModel.selectCategory(cat)
                                    speakCategoryAnnounce(cat)
                                }
                            )

                            // Unified Multi-Visual Card Feed Grid
                            CardsGrid(
                                cards = allCards,
                                selectedCategory = selectedCategory,
                                onCardClick = { card ->
                                    if (card.id == "water" || card.id == "food") {
                                        subChoicesParentCard = card
                                        viewModel.incrementCardTap(card)
                                        activeSpeakingText.value = if (speechLanguage == "english") card.titleEnglish else card.titleUrdu
                                        speakCard(card, speechLanguage, speechRate)
                                    } else {
                                        viewModel.incrementCardTap(card)
                                        activeSpeakingText.value = if (speechLanguage == "english") card.titleEnglish else card.titleUrdu
                                        speakCard(card, speechLanguage, speechRate)
                                        viewModel.triggerOverlay(card)
                                    }
                                },
                                onCardLongClick = { card ->
                                    if (card.isCustom) {
                                        viewModel.deleteCustomCard(card)
                                    } else {
                                        viewModel.addToQueue(card)
                                    }
                                }
                            )
                        }

                        // Speaking wave pulsing feedback (if active overlay not showing, show standard speaking badge)
                        if (isSpeaking.value && activeOverlayCard == null) {
                            SpeakingBadgeOverlay(text = activeSpeakingText.value)
                        }

                        // Full Screen Immersive "Talk Sheet & Flashcard" Mode
                        activeOverlayCard?.let { card ->
                            FullscreenFlashcardOverlay(
                                card = card,
                                language = speechLanguage,
                                rate = speechRate,
                                isSpeaking = isSpeaking.value,
                                onDismiss = { viewModel.triggerOverlay(null) },
                                onSpeakAgain = {
                                    activeSpeakingText.value = if (speechLanguage == "english") card.titleEnglish else card.titleUrdu
                                    speakCard(card, speechLanguage, speechRate)
                                }
                            )
                        }

                        // Sub options selection overlay for Water/Food
                        subChoicesParentCard?.let { parentCard ->
                            SubChoicesDialog(
                                parentCard = parentCard,
                                language = speechLanguage,
                                rate = speechRate,
                                isSpeaking = isSpeaking,
                                activeSpeakingText = activeSpeakingText,
                                onSpeak = { subCard, lang, r ->
                                    speakCard(subCard, lang, r)
                                    // Close the sub-choices dialog and speak through the central active-speaking banner
                                    viewModel.incrementCardTap(parentCard)
                                },
                                onAddToQueue = { subCard ->
                                    viewModel.addToQueue(subCard)
                                },
                                onDismiss = { subChoicesParentCard = null }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun speakCard(card: VisualCard, language: String, rate: Float) {
        tts?.stop()
        tts?.setSpeechRate(rate)
        val speechId = "AAC_CARD_CLICK"

        when (language) {
            "urdu" -> {
                tts?.setLanguage(Locale("ur", "PK"))
                tts?.speak(card.speechUrdu, TextToSpeech.QUEUE_FLUSH, null, speechId)
            }
            "english" -> {
                tts?.setLanguage(Locale.US)
                tts?.speak(card.speechEnglish, TextToSpeech.QUEUE_FLUSH, null, speechId)
            }
            "both" -> {
                tts?.setLanguage(Locale("ur", "PK"))
                tts?.speak(card.speechUrdu, TextToSpeech.QUEUE_FLUSH, null, "Urdu_Part")
                tts?.setLanguage(Locale.US)
                tts?.speak(" . . . " + card.speechEnglish, TextToSpeech.QUEUE_ADD, null, "English_Part")
            }
        }
    }

    private fun speakQueue(cards: List<VisualCard>, language: String, rate: Float) {
        if (cards.isEmpty()) return
        tts?.stop()
        tts?.setSpeechRate(rate)

        cards.forEachIndexed { index, card ->
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val speechId = "QueuePart_${index}"

            when (language) {
                "urdu" -> {
                    tts?.setLanguage(Locale("ur", "PK"))
                    tts?.speak(card.speechUrdu, queueMode, null, speechId)
                }
                "english" -> {
                    tts?.setLanguage(Locale.US)
                    tts?.speak(card.speechEnglish, queueMode, null, speechId)
                }
                "both" -> {
                    tts?.setLanguage(Locale("ur", "PK"))
                    tts?.speak(card.speechUrdu, queueMode, null, "${speechId}_ur")
                    tts?.setLanguage(Locale.US)
                    tts?.speak(" . " + card.speechEnglish, TextToSpeech.QUEUE_ADD, null, "${speechId}_en")
                }
            }
        }
    }

    private fun speakCategoryAnnounce(category: String) {
        tts?.stop()
        tts?.setSpeechRate(0.95f)
        tts?.setLanguage(Locale("ur", "PK"))
        val speechString = when (category) {
            "needs" -> "میری ضرورتیں"
            "feelings" -> "امید اور دل کا حال"
            "answers" -> "ہاں یا نہ"
            "places" -> "جگہ اور کام"
            "custom" -> "میرے اپنے کارڈز"
            "favorites" -> "سب سے زیادہ استعمال ہونے والے کارڈ"
            else -> ""
        }
        if (speechString.isNotEmpty()) {
            tts?.speak(speechString, TextToSpeech.QUEUE_FLUSH, null, "Category_Speak")
        }
    }

    override fun onPause() {
        super.onPause()
        tts?.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.shutdown()
    }
}

// ---------------------- COMPOSABLE LOBBY COMPONENTS -------------------------

@Composable
fun AppHeader(
    curLanguage: String,
    onLanguageChange: (String) -> Unit,
    curRate: Float,
    onRateChange: (Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        tonalElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp))
            .background(Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Header Logo Left Side
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF7043)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = "Bolna Icon",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "BOLNA (بولنا)",
                            fontWeight = FontWeight.Black,
                            fontSize = 20.sp,
                            color = Color(0xFF263238),
                            letterSpacing = 1.sp
                        )
                        Text(
                            text = "بول کر بتانے والی ایپ",
                            fontSize = 11.sp,
                            color = Color(0xFF78909C)
                        )
                    }
                }

                // Header Lang Toggler (Visual)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFEEEEEE))
                        .padding(2.dp)
                ) {
                    val languages = listOf("urdu" to "اردو", "both" to "دونوں", "english" to "EN")
                    languages.forEach { (code, label) ->
                        val isSelected = curLanguage == code
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) Color(0xFFFF5722) else Color.Transparent)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLanguageChange(code)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) Color.White else Color(0xFF555555)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFFECEFF1), thickness = 1.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Speech Rate Controllers (Turtles & Rabbits visual slider)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = "Speed Icon",
                        tint = Color(0xFFFF7043),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "آواز کی رفتار (Speech Speed):",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF546E7A)
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF5F5F5))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val rates = listOf(
                        Triple(0.7f, "🐢", "دھیمی"),
                        Triple(1.0f, "👤", "عام"),
                        Triple(1.3f, "🐇", "تیز")
                    )
                    rates.forEach { (speedValue, face, desc) ->
                        val isSelected = curRate == speedValue
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) Color(0xFFE0F7FA) else Color.Transparent)
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) Color(0xFF00ACC1) else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRateChange(speedValue)
                                }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = face, fontSize = 14.sp)
                            Text(text = desc, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryTabSelector(
    selectedCategory: String,
    onCategorySelected: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val categories = listOf(
        Quad(
            "needs",
            Icons.Filled.Home,
            "ضرورتیں",
            "Needs",
            Color(0xFFE3F2FD),
            Color(0xFF1E88E5)
        ),
        Quad(
            "feelings",
            Icons.Filled.SentimentSatisfied,
            "احساسات",
            "Feelings",
            Color(0xFFE8F5E9),
            Color(0xFF43A047)
        ),
        Quad(
            "answers",
            Icons.Filled.Check,
            "ہاں یا نہ",
            "Yes / No",
            Color(0xFFFFF3E0),
            Color(0xFFFB8C00)
        ),
        Quad(
            "places",
            Icons.Filled.LocationOn,
            "جگہ / کام",
            "Places",
            Color(0xFFFFF0F5),
            Color(0xFFD81B60)
        ),
        Quad(
            "custom",
            Icons.Filled.People,
            "میرے الفاظ",
            "Mine",
            Color(0xFFF3E5F5),
            Color(0xFF8E24AA)
        ),
        Quad(
            "favorites",
            Icons.Filled.ThumbUp,
            "زیادہ استعمال",
            "Best",
            Color(0xFFFFFDE7),
            Color(0xFFF57F17)
        )
    )

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(end = 16.dp)
    ) {
        items(categories.size) { index ->
            val cat = categories[index]
            val isSelected = selectedCategory == cat.id

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) cat.activeColor else Color.White
                ),
                elevation = CardDefaults.cardElevation(
                    defaultElevation = if (isSelected) 4.dp else 1.dp
                ),
                modifier = Modifier
                    .testTag("category_tab_${cat.id}")
                    .border(
                        width = 1.dp,
                        color = if (isSelected) Color.Transparent else Color(0xFFE0E0E0),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onCategorySelected(cat.id)
                    }
                    .height(72.dp)
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) Color.White else cat.bgTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = cat.icon,
                            contentDescription = cat.titleEng,
                            tint = if (isSelected) cat.activeColor else cat.activeColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = cat.titleUrdu,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = if (isSelected) Color.White else Color(0xFF263238)
                        )
                        Text(
                            text = cat.titleEng,
                            fontSize = 9.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.8f) else Color(0xFF78909C)
                        )
                    }
                }
            }
        }
    }
}

data class Quad<A, B, C, D, E, F>(
    val id: A,
    val icon: B,
    val titleUrdu: C,
    val titleEng: D,
    val bgTint: E,
    val activeColor: F
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardsGrid(
    cards: List<VisualCard>,
    selectedCategory: String,
    onCardClick: (VisualCard) -> Unit,
    onCardLongClick: (VisualCard) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    // Filter cards based on selected category
    val filteredCards = remember(cards, selectedCategory) {
        when (selectedCategory) {
            "favorites" -> cards.filter { it.tapCount > 0 }.sortedByDescending { it.tapCount }
            else -> cards.filter { it.category == selectedCategory }
        }
    }

    if (showAddDialog) {
        CustomCardDialog(
            onDismiss = { showAddDialog = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        if (filteredCards.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 60.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selectedCategory == "custom") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "➕", fontSize = 54.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "نیا کارڈ بنائیں (Add Custom Cards)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            color = Color(0xFF546E7A)
                        )
                        Text(
                            text = "گھر والے یہاں کلک کر کے نئے کارڈ بھی شامل کر سکتے ہیں",
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            color = Color(0xFF78909C),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E24AA)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("نیا کارڈ بنائیں", color = Color.White)
                        }
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "⭐", fontSize = 48.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "یہاں ابھی کوئی کارڈ نہیں ہے",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF546E7A)
                        )
                        Text(
                            text = "آپ جس تصویر کو زیادہ چھوئیں گے، وہ یہاں خود بخود آ جائے گی",
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            color = Color(0xFF78909C),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                // Quick addition option header in My Cards
                if (selectedCategory == "custom") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "میرے خاص کارڈز (My Custom Cards)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = Color(0xFF546E7A)
                        )
                        Button(
                            onClick = { showAddDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E24AA)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add", tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("نیا بنائیں", fontSize = 11.sp, color = Color.White)
                        }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 100.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredCards) { card ->
                        CardItem(
                            card = card,
                            onClick = { onCardClick(card) },
                            onLongClick = { onCardLongClick(card) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardItem(
    card: VisualCard,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Card(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .testTag("visual_card_${card.id}")
            .fillMaxWidth()
            .height(136.dp)
            .combinedClickable(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(card.colorStart, card.colorEnd),
                        radius = 280f
                    )
                )
                .padding(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top section: Optional Dynamic Badge or Tap statistics
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (card.tapCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.5f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(text = "🔥 ${card.tapCount}", fontSize = 8.sp, color = Color(0xFFFF5722))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (card.isCustom) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(Color.Red.copy(alpha = 0.1f))
                                .clickable { onLongClick() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Delete",
                                tint = Color.Red.copy(alpha = 0.6f),
                                modifier = Modifier.size(10.dp)
                            )
                        }
                    }
                }

                // Middle section: Icon or Emoji
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (card.emoji != null) {
                        Text(
                            text = card.emoji,
                            fontSize = 32.sp
                        )
                    } else if (card.icon != null) {
                        Icon(
                            imageVector = card.icon,
                            contentDescription = card.titleEnglish,
                            tint = Color(0xFF37474F),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Bottom section: Large clear visual title
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = card.titleUrdu,
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = Color(0xFF263238),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = card.titleEnglish.uppercase(),
                        fontWeight = FontWeight.Normal,
                        fontSize = 9.sp,
                        color = Color(0xFF455A64),
                        textAlign = TextAlign.Center,
                        letterSpacing = 0.5.sp
                    )
                }
            }
        }
    }
}

@Composable
fun SpeakingBadgeOverlay(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            tonalElevation = 6.dp,
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFFE0F7FA),
            border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF0097A7)),
            modifier = Modifier.shadow(8.dp, RoundedCornerShape(20.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // Wave pulsing indicator
                WavePulseLight()
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "موبائل بول رہا ہے (Speaking):",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF00796B)
                    )
                    Text(
                        text = text,
                        fontWeight = FontWeight.Black,
                        fontSize = 15.sp,
                        color = Color(0xFF004D40)
                    )
                }
            }
        }
    }
}


@Composable
fun WavePulseLight() {
    val infiniteTransition = rememberInfiniteTransition()
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    Box(
        modifier = Modifier
            .size(22.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .clip(CircleShape)
                .background(Color(0xFF00ACC1).copy(alpha = 0.4f))
        )
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(Color(0xFF00ACC1))
        )
    }
}

@Composable
fun PhraseBuilderTray(
    queue: List<VisualCard>,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onSpeakAll: () -> Unit
) {
    if (queue.isEmpty()) return

    val haptic = LocalHapticFeedback.current

    Surface(
        tonalElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(Color(0xFFFAFAFA))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Label Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4CAF50))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "جملہ بنائیں (Sentence Builder Strip):",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color(0xFF37474F)
                    )
                }

                Text(
                    text = "سب صاف کریں",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Red,
                    modifier = Modifier
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClear()
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Scrollable tray list of selected cards
                LazyRow(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(queue) { index, card ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(card.colorStart)
                                .border(1.dp, card.colorEnd, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (card.isCustom && card.emoji != null) {
                                    Text(text = card.emoji, fontSize = 16.sp)
                                } else if (card.icon != null) {
                                    Icon(
                                        imageVector = card.icon,
                                        contentDescription = card.titleEnglish,
                                        tint = Color(0xFF37474F),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = card.titleUrdu,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color(0xFF263238)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cancel",
                                    tint = Color.Gray,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onRemove(index)
                                        }
                                )
                            }
                        }
                    }
                }

                // Giant Green Speak Button
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50))
                        .shadow(4.dp, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSpeakAll()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.VolumeUp,
                        contentDescription = "Speak Sentence",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun FullscreenFlashcardOverlay(
    card: VisualCard,
    language: String,
    rate: Float,
    isSpeaking: Boolean,
    onDismiss: () -> Unit,
    onSpeakAgain: () -> Unit
) {
    val haptic = LocalHapticFeedback.current

    // Pulsate background if speaking
    val infiniteTransition = rememberInfiniteTransition()
    val glowSize by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = Color.White,
            modifier = Modifier
                .width(320.dp)
                .height(440.dp)
                .border(6.dp, card.colorEnd, RoundedCornerShape(32.dp))
                .shadow(16.dp, RoundedCornerShape(32.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White, card.colorStart)
                        )
                    )
                    .padding(20.dp)
            ) {
                // Top Exit Cross
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEEEEEE))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.Black)
                }

                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(20.dp))

                    // Giant central card illustration
                    Box(
                        modifier = Modifier
                            .scale(if (isSpeaking) glowSize else 1f)
                            .size(150.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(6.dp, card.colorEnd, CircleShape)
                            .shadow(8.dp, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (card.emoji != null) {
                            Text(text = card.emoji, fontSize = 72.sp)
                        } else if (card.icon != null) {
                            Icon(
                                imageVector = card.icon,
                                contentDescription = card.titleEnglish,
                                tint = Color(0xFF263238),
                                modifier = Modifier.size(72.dp)
                            )
                        }
                    }

                    // Multi-lingual captions
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = card.titleUrdu,
                            fontWeight = FontWeight.Black,
                            fontSize = 32.sp,
                            color = Color(0xFF263238),
                            textAlign = TextAlign.Center,
                            lineHeight = 38.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = card.titleEnglish.uppercase(),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = Color(0xFF546E7A),
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Spoken full sentence description in speech-bubble card
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.8f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "بولا گیا (Spoken):",
                                    fontSize = 10.sp,
                                    color = Color.LightGray,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (language == "english") card.speechEnglish else card.speechUrdu,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = Color(0xFF37474F),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Audio play triggers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSpeakAgain()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = card.colorEnd),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Play Sound", tint = Color(0xFF263238))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("دوبارہ بولیں", fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color(0xFF263238))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomCardDialog(
    onDismiss: () -> Unit
) {
    val viewModel: AacViewModel = viewModel()
    val haptic = LocalHapticFeedback.current

    var titleUrdu by remember { mutableStateOf("") }
    var titleEnglish by remember { mutableStateOf("") }
    var speechUrdu by remember { mutableStateOf("") }
    var speechEnglish by remember { mutableStateOf("") }
    var selectedEmoji by remember { mutableStateOf("🍵") }
    var selectedCategory by remember { mutableStateOf("custom") }

    val presetEmojis = listOf(
        "🍵", "🍔", "🍛", "🫓", "☕", "🥛", "🧃", "💼", "🏢", "🏠", "🕌", "🏥", "🚗", "🚶", "📞", "🍎", "🛌"
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            modifier = Modifier
                .width(310.dp)
                .wrapContentHeight()
                .shadow(12.dp, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Title
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "نیا کارڈ بنائیں (Create Card)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = Color(0xFF8E24AA)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss")
                    }
                }

                // Preset Emoji Picker
                Column {
                    Text(
                        text = "کارڈ کی تصویر (Pick Card Image/Emoji):",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(presetEmojis) { _, emo ->
                            val isSelected = selectedEmoji == emo
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) Color(0xFFF3E5F5) else Color(0xFFEEEEEE))
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isSelected) Color(0xFF8E24AA) else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedEmoji = emo
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emo, fontSize = 22.sp)
                            }
                        }
                    }
                }

                // Choose Category Group
                Column {
                    Text(
                        text = "گروپ منتخب کریں (Category):",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val categoriesList = listOf(
                            "custom" to "اپنا (Custom)",
                            "needs" to "ضرورتیں (Needs)",
                            "feelings" to "احساسات (Feelings)",
                            "answers" to "ہاں/نہ (Yes/No)",
                            "places" to "جگہ/کام (Places)"
                        )
                        itemsIndexed(categoriesList) { _, (catId, catLabel) ->
                            val isSelected = selectedCategory == catId
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) Color(0xFFF3E5F5) else Color(0xFFEEEEEE))
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isSelected) Color(0xFF8E24AA) else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedCategory = catId
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = catLabel,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) Color(0xFF8E24AA) else Color.Gray
                                )
                            }
                        }
                    }
                }

                // Input card title
                OutlinedTextField(
                    value = titleUrdu,
                    onValueChange = { titleUrdu = it },
                    label = { Text("کارڈ کا نام اردو میں (e.g. چائے)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = titleEnglish,
                    onValueChange = { titleEnglish = it },
                    label = { Text("English Label (e.g. Tea)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                // Input speech script
                OutlinedTextField(
                    value = speechUrdu,
                    onValueChange = { speechUrdu = it },
                    label = { Text("موبائل کیا بولے گا؟ (e.g. مجھے چائے پینی ہے)") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = speechEnglish,
                    onValueChange = { speechEnglish = it },
                    label = { Text("What will the phone speak in English?") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Action controls
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (titleUrdu.isNotBlank() && speechUrdu.isNotBlank()) {
                            viewModel.addCustomCard(
                                titleUrdu = titleUrdu,
                                titleEnglish = if (titleEnglish.isBlank()) titleUrdu else titleEnglish,
                                speechUrdu = speechUrdu,
                                speechEnglish = if (speechEnglish.isBlank()) speechUrdu else speechEnglish,
                                emoji = selectedEmoji,
                                category = selectedCategory
                            )
                            onDismiss()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8E24AA)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("کارڈ محفوظ کریں (Save Card)", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SubChoicesDialog(
    parentCard: VisualCard,
    language: String,
    rate: Float,
    isSpeaking: MutableState<Boolean>,
    activeSpeakingText: MutableState<String>,
    onSpeak: (VisualCard, String, Float) -> Unit,
    onAddToQueue: (VisualCard) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    
    val subCards = when (parentCard.id) {
        "water" -> listOf(
            VisualCard(
                id = "water_simple", isCustom = false,
                titleUrdu = "سادہ پانی", titleEnglish = "Simple Water",
                speechUrdu = "مجھے پانی چاہیے", speechEnglish = "I need simple water, please bring water",
                emoji = "💧", category = "sub_water",
                colorStart = Color(0xFFE3F2FD), colorEnd = Color(0xFF90CAF9)
            ),
            VisualCard(
                id = "water_juice", isCustom = false,
                titleUrdu = "جوس", titleEnglish = "Juice",
                speechUrdu = "مجھے جوس چاہیے", speechEnglish = "I want to drink fresh fruit juice",
                emoji = "🧃", category = "sub_water",
                colorStart = Color(0xFFFFF3E0), colorEnd = Color(0xFFFFB74D)
            ),
            VisualCard(
                id = "water_tea", isCustom = false,
                titleUrdu = "چائے", titleEnglish = "Tea / Chaye",
                speechUrdu = "مجھے چائے چاہیے", speechEnglish = "I want a hot cup of tea, please",
                emoji = "☕", category = "sub_water",
                colorStart = Color(0xFFEFEBE9), colorEnd = Color(0xFFBCAAA4)
            ),
            VisualCard(
                id = "water_milk", isCustom = false,
                titleUrdu = "دودھ", titleEnglish = "Milk",
                speechUrdu = "مجھے دودھ چاہیے", speechEnglish = "I need a glass of warm milk",
                emoji = "🥛", category = "sub_water",
                colorStart = Color(0xFFF5F5F5), colorEnd = Color(0xFFBDBDBD)
            ),
            VisualCard(
                id = "water_lassi", isCustom = false,
                titleUrdu = "لسی", titleEnglish = "Lassi",
                speechUrdu = "مجھے لسی چاہیے", speechEnglish = "Please bring me a refreshing cold lassi",
                emoji = "🥛", category = "sub_water",
                colorStart = Color(0xFFE0F7FA), colorEnd = Color(0xFF80DEEA)
            )
        )
        "food" -> listOf(
            VisualCard(
                id = "food_simple", isCustom = false,
                titleUrdu = "سادہ کھانا", titleEnglish = "Simple Food",
                speechUrdu = "مجھے کھانا چاہیے", speechEnglish = "I am hungry, I want to eat food",
                emoji = "🍽️", category = "sub_food",
                colorStart = Color(0xFFFFF3E0), colorEnd = Color(0xFFFFB74D)
            ),
            VisualCard(
                id = "food_roti", isCustom = false,
                titleUrdu = "روٹی اور سالن", titleEnglish = "Roti & Salan",
                speechUrdu = "مجھے روٹی اور سالن چاہیے", speechEnglish = "I want to eat flatbread and curry",
                emoji = "𫛓", category = "sub_food",
                colorStart = Color(0xFFFEEBDB), colorEnd = Color(0xFFF5A623)
            ),
            VisualCard(
                id = "food_rice", isCustom = false,
                titleUrdu = "بریانی / چاول", titleEnglish = "Biryani / Rice",
                speechUrdu = "مجھے بریانی چاہیے", speechEnglish = "I want to eat rice or spicy biryani",
                emoji = "🍛", category = "sub_food",
                colorStart = Color(0xFFFFFDE7), colorEnd = Color(0xFFFFD54F)
            ),
            VisualCard(
                id = "food_fruit", isCustom = false,
                titleUrdu = "پھل", titleEnglish = "Fruits",
                speechUrdu = "مجھے پھل چاہیے", speechEnglish = "I want to eat fresh fruits",
                emoji = "🍎", category = "sub_food",
                colorStart = Color(0xFFE8F5E9), colorEnd = Color(0xFF81C784)
            ),
            VisualCard(
                id = "food_biscuit", isCustom = false,
                titleUrdu = "بسکٹ / چپس", titleEnglish = "Biscuits / Snacks",
                speechUrdu = "مجھے بسکٹ چاہیے", speechEnglish = "I need biscuits or some light snacks",
                emoji = "🍪", category = "sub_food",
                colorStart = Color(0xFFFFF8E1), colorEnd = Color(0xFFFFE082)
            ),
            VisualCard(
                id = "food_sweet", isCustom = false,
                titleUrdu = "میٹھا", titleEnglish = "Sweets / Meetha",
                speechUrdu = "مجھے میٹھا چاہیے", speechEnglish = "I want to eat something sweet",
                emoji = "🍰", category = "sub_food",
                colorStart = Color(0xFFFCE4EC), colorEnd = Color(0xFFF48FB1)
            )
        )
        else -> emptyList()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color.White,
            modifier = Modifier
                .width(320.dp)
                .wrapContentHeight()
                .shadow(16.dp, RoundedCornerShape(28.dp))
                .border(3.dp, parentCard.colorEnd, RoundedCornerShape(28.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (parentCard.id == "water") "🍵 مشروبات (Drinks)" else "🍎 کھانے (Food Dishes)",
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp,
                            color = parentCard.colorEnd
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close")
                    }
                }
                
                Text(
                    text = if (parentCard.id == "water") "پانی کے علاوہ کیا پینا پسند کریں گے؟" else "آپ کھانے میں کیا لینا پسند کریں گے؟",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )

                // Sub options grid list
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    subCards.forEach { subCard ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeSpeakingText.value = if (language == "english") subCard.titleEnglish else subCard.titleUrdu
                                    onSpeak(subCard, language, rate)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(subCard.colorStart, subCard.colorEnd.copy(alpha = 0.3f))
                                        )
                                    )
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.White),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = subCard.emoji ?: "🍽️", fontSize = 24.sp)
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = subCard.titleUrdu,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = Color(0xFF263238)
                                        )
                                        Text(
                                            text = subCard.titleEnglish,
                                            fontSize = 10.sp,
                                            color = Color(0xFF546E7A)
                                        )
                                    }
                                }
                                
                                // Mini Speak / Plus buttons
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onAddToQueue(subCard)
                                        },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.6f))
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = "Add to Queue", tint = Color(0xFF37474F), modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
