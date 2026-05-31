package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.SentimentVeryDissatisfied
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wc
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CardDatabase
import com.example.data.CustomCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VisualCard(
    val id: String,
    val isCustom: Boolean,
    val dbId: Int = 0,
    val titleUrdu: String,
    val titleEnglish: String,
    val speechUrdu: String,
    val speechEnglish: String,
    val emoji: String? = null,
    val icon: ImageVector? = null,
    val category: String,
    val colorStart: Color,
    val colorEnd: Color,
    val tapCount: Int = 0
)

class AacViewModel(application: Application) : AndroidViewModel(application) {
    private val db = CardDatabase.getDatabase(application)
    private val dao = db.customCardDao()
    private val prefs = application.getSharedPreferences("aac_stats", Context.MODE_PRIVATE)

    // Speech preference states
    private val _speechLanguage = MutableStateFlow("urdu") // "urdu", "english", "both"
    val speechLanguage: StateFlow<String> = _speechLanguage.asStateFlow()

    private val _speechRate = MutableStateFlow(1.0f) // 0.7f (slow turtle), 1.0f (normal), 1.3f (fast rabbit)
    val speechRate: StateFlow<Float> = _speechRate.asStateFlow()

    // Screen selected category
    private val _selectedCategory = MutableStateFlow("needs") // "needs", "feelings", "answers", "custom", "favorites"
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    // Composite custom card adding helper flows
    private val _customCardsFlow = dao.getAllCards()

    // Dynamic state flow mapping default usage counts
    private val _defaultCardCounts = MutableStateFlow<Map<String, Int>>(emptyMap())

    init {
        loadDefaultCardCounts()
    }

    private fun loadDefaultCardCounts() {
        val counts = mutableMapOf<String, Int>()
        defaultCards.forEach { card ->
            counts[card.id] = prefs.getInt("count_${card.id}", 0)
        }
        _defaultCardCounts.value = counts
    }

    // Full list of combined cards
    val allCards: StateFlow<List<VisualCard>> = combine(
        _customCardsFlow,
        _defaultCardCounts
    ) { dbCards, counts ->
        val mappedDefaults = defaultCards.map { card ->
            card.copy(tapCount = counts[card.id] ?: 0)
        }

        val mappedCustoms = dbCards.map { dbCard ->
            val colorPair = when (dbCard.category) {
                "needs" -> Pair(Color(0xFFE3F2FD), Color(0xFF90CAF9))
                "feelings" -> Pair(Color(0xFFE8F5E9), Color(0xFF81C784))
                "answers" -> Pair(Color(0xFFFFF3E0), Color(0xFFFFB74D))
                "places" -> Pair(Color(0xFFFFF0F5), Color(0xFFF8BBD0))
                else -> Pair(Color(0xFFF1F8E9), Color(0xFFDCEDC8))
            }
            VisualCard(
                id = "custom_${dbCard.id}",
                isCustom = true,
                dbId = dbCard.id,
                titleUrdu = dbCard.titleUrdu,
                titleEnglish = dbCard.titleEnglish,
                speechUrdu = dbCard.speechUrdu,
                speechEnglish = dbCard.speechEnglish,
                emoji = dbCard.emoji,
                category = dbCard.category,
                colorStart = colorPair.first,
                colorEnd = colorPair.second,
                tapCount = dbCard.usageCount
            )
        }

        mappedDefaults + mappedCustoms
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = defaultCards
    )

    // Speak Queue / Phrase tray builder
    private val _phraseQueue = MutableStateFlow<List<VisualCard>>(emptyList())
    val phraseQueue: StateFlow<List<VisualCard>> = _phraseQueue.asStateFlow()

    // Active full screen talking overlay card
    private val _activeOverlayCard = MutableStateFlow<VisualCard?>(null)
    val activeOverlayCard: StateFlow<VisualCard?> = _activeOverlayCard.asStateFlow()

    fun selectCategory(category: String) {
        _selectedCategory.value = category
    }

    fun setSpeechLanguage(lang: String) {
        _speechLanguage.value = lang
    }

    fun setSpeechRate(rate: Float) {
        _speechRate.value = rate
    }

    fun triggerOverlay(card: VisualCard?) {
        _activeOverlayCard.value = card
    }

    fun incrementCardTap(card: VisualCard) {
        viewModelScope.launch {
            if (card.isCustom) {
                dao.incrementUsage(card.dbId)
            } else {
                val current = prefs.getInt("count_${card.id}", 0)
                prefs.edit().putInt("count_${card.id}", current + 1).apply()
                loadDefaultCardCounts()
            }
        }
    }

    fun addToQueue(card: VisualCard) {
        _phraseQueue.value = _phraseQueue.value + card
    }

    fun removeFromQueue(index: Int) {
        val current = _phraseQueue.value.toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            _phraseQueue.value = current
        }
    }

    fun clearQueue() {
        _phraseQueue.value = emptyList()
    }

    fun addCustomCard(titleUrdu: String, titleEnglish: String, speechUrdu: String, speechEnglish: String, emoji: String, category: String = "custom") {
        viewModelScope.launch {
            dao.insertCard(
                CustomCard(
                    titleUrdu = titleUrdu,
                    titleEnglish = titleEnglish,
                    speechUrdu = speechUrdu,
                    speechEnglish = speechEnglish,
                    emoji = emoji,
                    category = category
                )
            )
        }
    }

    fun deleteCustomCard(card: VisualCard) {
        if (card.isCustom) {
            viewModelScope.launch {
                dao.deleteCard(
                    CustomCard(
                        id = card.dbId,
                        titleUrdu = card.titleUrdu,
                        titleEnglish = card.titleEnglish,
                        speechUrdu = card.speechUrdu,
                        speechEnglish = card.speechEnglish,
                        emoji = card.emoji ?: "🗣️",
                        category = card.category
                    )
                )
            }
        }
    }

    companion object {
        val defaultCards = listOf(
            // Category: Needs
            VisualCard(
                id = "water", isCustom = false,
                titleUrdu = "پانی", titleEnglish = "Water",
                speechUrdu = "مجھے پانی چاہیے", speechEnglish = "I need water, please bring water",
                icon = Icons.Filled.LocalDrink, category = "needs",
                colorStart = Color(0xFFE3F2FD), colorEnd = Color(0xFF90CAF9)
            ),
            VisualCard(
                id = "food", isCustom = false,
                titleUrdu = "کھانا", titleEnglish = "Food",
                speechUrdu = "مجھے کھانا چاہیے", speechEnglish = "I am hungry, I want to eat food",
                icon = Icons.Filled.Restaurant, category = "needs",
                colorStart = Color(0xFFFFF3E0), colorEnd = Color(0xFFFFB74D)
            ),
            VisualCard(
                id = "toilet", isCustom = false,
                titleUrdu = "واش روم", titleEnglish = "Toilet",
                speechUrdu = "مجھے واش روم جانا ہے", speechEnglish = "I need to go to the bathroom",
                icon = Icons.Filled.Wc, category = "needs",
                colorStart = Color(0xFFF3E5F5), colorEnd = Color(0xFFCE93D8)
            ),
            VisualCard(
                id = "pain", isCustom = false,
                titleUrdu = "تکلیف / درد", titleEnglish = "Pain",
                speechUrdu = "میری طبیعت ٹھیک نہیں ہے، مجھے تکلیف ہو رہی ہے", speechEnglish = "I am not feeling well, I am in pain",
                icon = Icons.Filled.Favorite, category = "needs",
                colorStart = Color(0xFFFFEBEE), colorEnd = Color(0xFFEF9A9A)
            ),
            VisualCard(
                id = "sleep", isCustom = false,
                titleUrdu = "سونا", titleEnglish = "Sleep",
                speechUrdu = "میں تھک گیا ہوں، میں نے سونا ہے", speechEnglish = "I am tired, I need to sleep",
                icon = Icons.Filled.Home, category = "needs",
                colorStart = Color(0xFFE8EAF6), colorEnd = Color(0xFF9FA8DA)
            ),
            VisualCard(
                id = "help", isCustom = false,
                titleUrdu = "مدد", titleEnglish = "Help",
                speechUrdu = "میری مدد کریں، ہنگامی صورتحال ہے", speechEnglish = "Please help me, there is an emergency",
                icon = Icons.Filled.Warning, category = "needs",
                colorStart = Color(0xFFFFF0F0), colorEnd = Color(0xFFFF8A80)
            ),

            // Category: Feelings
            VisualCard(
                id = "happy", isCustom = false,
                titleUrdu = "خوش / ٹھیک", titleEnglish = "Happy",
                speechUrdu = "الحمدللہ میں ٹھیک ہوں اور خوش ہوں", speechEnglish = "By the grace of God, I am doing fine and happy",
                icon = Icons.Filled.SentimentSatisfied, category = "feelings",
                colorStart = Color(0xFFE8F5E9), colorEnd = Color(0xFF81C784)
            ),
            VisualCard(
                id = "sad", isCustom = false,
                titleUrdu = "اداس / پریشان", titleEnglish = "Sad",
                speechUrdu = "میں تھوڑا پریشان اور اداس ہوں", speechEnglish = "I am feeling a bit worried and sad",
                icon = Icons.Filled.SentimentVeryDissatisfied, category = "feelings",
                colorStart = Color(0xFFECEFF1), colorEnd = Color(0xFFB0BEC5)
            ),
            VisualCard(
                id = "hot", isCustom = false,
                titleUrdu = "گرمی", titleEnglish = "Hot",
                speechUrdu = "مجھے گرمی لگ رہی ہے، پنکھا چلائیں", speechEnglish = "I feel hot, please turn on the fan",
                icon = Icons.Filled.WbSunny, category = "feelings",
                colorStart = Color(0xFFFFFDE7), colorEnd = Color(0xFFFFE082)
            ),
            VisualCard(
                id = "cold", isCustom = false,
                titleUrdu = "سردی", titleEnglish = "Cold",
                speechUrdu = "مجھے سردی لگ رہی ہے، کمبل دیں", speechEnglish = "I feel very cold, please give me a blanket",
                icon = Icons.Filled.AcUnit, category = "feelings",
                colorStart = Color(0xFFE0F7FA), colorEnd = Color(0xFF80DEEA)
            ),

            // Category: Answers
            VisualCard(
                id = "yes", isCustom = false,
                titleUrdu = "ہاں", titleEnglish = "Yes",
                speechUrdu = "جی ہاں، بالکل", speechEnglish = "Yes, absolutely correct",
                icon = Icons.Filled.Check, category = "answers",
                colorStart = Color(0xFFEBFDF0), colorEnd = Color(0xFF66BB6A)
            ),
            VisualCard(
                id = "no", isCustom = false,
                titleUrdu = "نہیں", titleEnglish = "No",
                speechUrdu = "جی نہیں، ایسا نہیں ہے", speechEnglish = "No, that is not correct",
                icon = Icons.Filled.Close, category = "answers",
                colorStart = Color(0xFFFFECEB), colorEnd = Color(0xFFEF5350)
            ),
            VisualCard(
                id = "thanks", isCustom = false,
                titleUrdu = "شکریہ", titleEnglish = "Thanks",
                speechUrdu = "آپ کا بہت بہت شکریہ", speechEnglish = "Thank you very much indeed",
                icon = Icons.Filled.ThumbUp, category = "answers",
                colorStart = Color(0xFFFFFDF2), colorEnd = Color(0xFFFFD54F)
            ),
            VisualCard(
                id = "family", isCustom = false,
                titleUrdu = "گھر والے", titleEnglish = "Family",
                speechUrdu = "میرے گھر کے لوگوں کو بلائیں", speechEnglish = "Please call our family members",
                icon = Icons.Filled.People, category = "answers",
                colorStart = Color(0xFFFDF0FF), colorEnd = Color(0xFFE040FB)
            ),
            VisualCard(
                id = "call", isCustom = false,
                titleUrdu = "فون", titleEnglish = "Phone",
                speechUrdu = "مجھے mobile فون پر بات کرنی ہے", speechEnglish = "I need to speak on the phone",
                icon = Icons.Filled.Call, category = "answers",
                colorStart = Color(0xFFE0F7FA), colorEnd = Color(0xFF26C6DA)
            ),

            // Category: Places
            VisualCard(
                id = "office", isCustom = false,
                titleUrdu = "دفتر / کام", titleEnglish = "Office / Work",
                speechUrdu = "مجھے دفتر یعنی کام پر جانا ہے", speechEnglish = "I need to go to work in the office",
                icon = Icons.Filled.Business, category = "places",
                colorStart = Color(0xFFECEFF1), colorEnd = Color(0xFF90A4AE)
            ),
            VisualCard(
                id = "home_places", isCustom = false,
                titleUrdu = "گھر", titleEnglish = "Home",
                speechUrdu = "مجھے گھر واپس جانا ہے", speechEnglish = "I want to go back to my home",
                icon = Icons.Filled.Home, category = "places",
                colorStart = Color(0xFFFFF3E0), colorEnd = Color(0xFFFFB74D)
            ),
            VisualCard(
                id = "masjid", isCustom = false,
                titleUrdu = "مسجد / نماز", titleEnglish = "Mosque / Prayer",
                speechUrdu = "مجھے نماز پڑھنے کے لیے مسجد جانا ہے", speechEnglish = "I need to go to the mosque for prayer",
                icon = Icons.Filled.LocationCity, category = "places",
                colorStart = Color(0xFFE8F5E9), colorEnd = Color(0xFF81C784)
            ),
            VisualCard(
                id = "doctor", isCustom = false,
                titleUrdu = "ڈاکٹر / کلینک", titleEnglish = "Doctor / Clinic",
                speechUrdu = "مجھے طبیعت کی خرابی کے باعث ڈاکٹر کے پاس جانا ہے", speechEnglish = "I need to go to the doctor clinic",
                icon = Icons.Filled.Favorite, category = "places",
                colorStart = Color(0xFFFFEBEE), colorEnd = Color(0xFFEF9A9A)
            ),
            VisualCard(
                id = "market", isCustom = false,
                titleUrdu = "بازار / دکان", titleEnglish = "Market",
                speechUrdu = "مجھے دکان یا بازار سے سامان لانا ہے", speechEnglish = "I need to go to the market shop to buy something",
                icon = Icons.Filled.ShoppingCart, category = "places",
                colorStart = Color(0xFFE0F7FA), colorEnd = Color(0xFF80DEEA)
            )
        )
    }
}
