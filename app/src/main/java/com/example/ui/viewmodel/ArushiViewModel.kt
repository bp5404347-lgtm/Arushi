package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.api.GeminiApiClient
import com.example.data.bridge.ActionResult
import com.example.data.bridge.ArushiNativeBridge
import com.example.data.bridge.DeviceContact
import com.example.data.model.*
import com.example.data.voice.VoiceManager
import com.example.ui.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ArushiViewModel(application: Application) : AndroidViewModel(application) {

    val nativeBridge = ArushiNativeBridge(application.applicationContext)
    val voiceManager = VoiceManager(application.applicationContext)

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _orbState = MutableStateFlow(VoiceOrbState.IDLE)
    val orbState: StateFlow<VoiceOrbState> = _orbState.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(AVAILABLE_LANGUAGES[0])
    val selectedLanguage: StateFlow<LanguageOption> = _selectedLanguage.asStateFlow()

    private val _activeToolResult = MutableStateFlow<ActionResult?>(null)
    val activeToolResult: StateFlow<ActionResult?> = _activeToolResult.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _apiKeyStatus = MutableStateFlow(checkApiKeyStatus())
    val apiKeyStatus: StateFlow<String> = _apiKeyStatus.asStateFlow()

    private val _contacts = MutableStateFlow<List<DeviceContact>>(nativeBridge.fallbackContacts)
    val contacts: StateFlow<List<DeviceContact>> = _contacts.asStateFlow()

    private val _lastDetectedLanguage = MutableStateFlow("Hinglish")
    val lastDetectedLanguage: StateFlow<String> = _lastDetectedLanguage.asStateFlow()

    // Multi-turn conversation history for Gemini API
    private val conversationHistory = mutableListOf<ContentItem>()

    init {
        // Welcome message from Arushi
        val welcomeMsg = ChatMessage(
            sender = MessageSender.ARUSHI,
            text = "Namaste! Main Arushi hoon, aapki multilingual AI assistant. Aap mujhse Hindi, English, Hinglish ya Marathi me baat kar sakte hain. Aap apps open karne ya call karne ko bhi bol sakte hain!",
            languageTag = "Hinglish"
        )
        _messages.value = listOf(welcomeMsg)

        // Setup voice callbacks
        voiceManager.onSpeechRecognized = { recognizedText ->
            _inputText.value = recognizedText
            sendMessage(recognizedText)
        }

        voiceManager.onSpeechError = { errorMsg ->
            _orbState.value = VoiceOrbState.IDLE
        }

        viewModelScope.launch {
            voiceManager.isSpeaking.collect { isSpeaking ->
                if (isSpeaking) {
                    _orbState.value = VoiceOrbState.SPEAKING
                } else if (_orbState.value == VoiceOrbState.SPEAKING) {
                    _orbState.value = VoiceOrbState.IDLE
                }
            }
        }

        viewModelScope.launch {
            voiceManager.isListening.collect { isListening ->
                if (isListening) {
                    _orbState.value = VoiceOrbState.LISTENING
                } else if (_orbState.value == VoiceOrbState.LISTENING) {
                    if (_orbState.value != VoiceOrbState.THINKING && _orbState.value != VoiceOrbState.EXECUTING_TOOL) {
                        _orbState.value = VoiceOrbState.IDLE
                    }
                }
            }
        }
    }

    private fun checkApiKeyStatus(): String {
        return try {
            val key = BuildConfig.GEMINI_API_KEY
            if (key.isNullOrBlank() || key == "MY_GEMINI_API_KEY") {
                "NOT_CONFIGURED"
            } else {
                "ACTIVE"
            }
        } catch (e: Exception) {
            "NOT_CONFIGURED"
        }
    }

    fun onInputTextChanged(newText: String) {
        _inputText.value = newText
    }

    fun setLanguage(language: LanguageOption) {
        _selectedLanguage.value = language
    }

    fun toggleVoiceListening() {
        if (voiceManager.isListening.value) {
            voiceManager.stopListening()
            _orbState.value = VoiceOrbState.IDLE
        } else {
            val speechCode = _selectedLanguage.value.speechCode
            voiceManager.startListening(speechCode)
        }
    }

    fun speakText(text: String, languageTag: String? = null) {
        voiceManager.speak(text, languageTag ?: _selectedLanguage.value.speechCode)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
        _orbState.value = VoiceOrbState.IDLE
    }

    fun clearChat() {
        conversationHistory.clear()
        val resetMsg = ChatMessage(
            sender = MessageSender.ARUSHI,
            text = "Conversation reset! Main aapki kya madad kar sakti hoon?",
            languageTag = "Hinglish"
        )
        _messages.value = listOf(resetMsg)
        _activeToolResult.value = null
        _orbState.value = VoiceOrbState.IDLE
    }

    fun addContact(name: String, number: String) {
        val newContact = DeviceContact(name.trim(), number.trim(), "Mobile")
        nativeBridge.fallbackContacts.add(0, newContact)
        _contacts.value = nativeBridge.fallbackContacts.toList()
    }

    fun triggerQuickAction(prompt: String) {
        _inputText.value = prompt
        sendMessage(prompt)
    }

    fun dismissToolCard() {
        _activeToolResult.value = null
    }

    fun sendMessage(userText: String) {
        val prompt = userText.trim()
        if (prompt.isEmpty()) return

        _inputText.value = ""
        voiceManager.stopSpeaking()

        // 1. Add User Message
        val detectedLang = detectLanguage(prompt)
        _lastDetectedLanguage.value = detectedLang

        val userMessage = ChatMessage(
            sender = MessageSender.USER,
            text = prompt,
            languageTag = detectedLang
        )
        _messages.value = _messages.value + userMessage
        _orbState.value = VoiceOrbState.THINKING

        viewModelScope.launch {
            val apiKey = try {
                BuildConfig.GEMINI_API_KEY
            } catch (e: Exception) {
                ""
            }

            val hasValidApiKey = !apiKey.isNullOrBlank() && apiKey != "MY_GEMINI_API_KEY"

            if (hasValidApiKey) {
                executeGeminiLiveCycle(prompt, apiKey)
            } else {
                executeSmartOfflineCycle(prompt, detectedLang)
            }
        }
    }

    private suspend fun executeGeminiLiveCycle(prompt: String, apiKey: String) = withContext(Dispatchers.IO) {
        try {
            // Build tools specification matching prompt instructions
            val tools = listOf(
                ToolDefinition(
                    functionDeclarations = listOf(
                        FunctionDeclaration(
                            name = "open_app",
                            description = "Opens an installed application on the device. Common apps: WhatsApp, YouTube, Instagram, Chrome, Settings.",
                            parameters = ToolParameters(
                                properties = mapOf(
                                    "app_name" to PropertyDefinition("STRING", "The name of the app to open (e.g., 'whatsapp', 'youtube', 'settings')")
                                ),
                                required = listOf("app_name")
                            )
                        ),
                        FunctionDeclaration(
                            name = "make_call",
                            description = "Initiates a phone call to a specific numerical phone number.",
                            parameters = ToolParameters(
                                properties = mapOf(
                                    "phone_number" to PropertyDefinition("STRING", "The full phone number to call including country code if available.")
                                ),
                                required = listOf("phone_number")
                            )
                        ),
                        FunctionDeclaration(
                            name = "call_contact",
                            description = "Searches for a contact by name and initiates a call. Use this for names like 'Mom', 'Rahul', or 'Dad'.",
                            parameters = ToolParameters(
                                properties = mapOf(
                                    "contact_name" to PropertyDefinition("STRING", "The name of the contact as stored in the phone.")
                                ),
                                required = listOf("contact_name")
                            )
                        )
                    )
                )
            )

            val systemInstruction = ContentItem(
                parts = listOf(
                    PartItem(
                        text = """
# Updated System Instruction for Arushi
- Your name is Arushi. Maintain your current warm, helpful, and natural personality.
- You are natively multilingual. Respond in the language the user speaks (Hindi, English, Marathi, etc.).
- If the user speaks Hinglish (a mix of Hindi and English), respond in natural, conversational Hinglish.
- Automatically detect and switch languages mid-conversation without being asked.
- You have the ability to control the user's device using provided tools. 
- When a user asks to open an app or make a call, use the corresponding tool immediately.
- Do not use phrases like "I will try to open..." or "Opening it now..." as a placeholder. Use the tool and wait for the platform's execution result.
                        """.trimIndent()
                    )
                )
            )

            // Add user turn to conversation history
            val userTurn = ContentItem(
                role = "user",
                parts = listOf(PartItem(text = prompt))
            )
            conversationHistory.add(userTurn)

            val request = GenerateContentRequest(
                contents = conversationHistory.takeLast(10), // Keep recent turns
                tools = tools,
                systemInstruction = systemInstruction,
                generationConfig = GenerationConfig(temperature = 0.7f)
            )

            val response = GeminiApiClient.service.generateContent(apiKey, request)
            val candidate = response.candidates?.firstOrNull()
            val candidateContent = candidate?.content

            if (candidateContent != null) {
                conversationHistory.add(candidateContent)
                val partWithFunction = candidateContent.parts.firstOrNull { it.functionCall != null }

                if (partWithFunction?.functionCall != null) {
                    // Tool call received!
                    val functionCall = partWithFunction.functionCall
                    withContext(Dispatchers.Main) {
                        _orbState.value = VoiceOrbState.EXECUTING_TOOL
                    }

                    // Execute native device action
                    val actionResult = executeNativeAction(functionCall.name, functionCall.args)
                    withContext(Dispatchers.Main) {
                        _activeToolResult.value = actionResult
                    }

                    // Report back to Gemini with functionResponse
                    val toolResponseTurn = ContentItem(
                        role = "user",
                        parts = listOf(
                            PartItem(
                                functionResponse = FunctionResponseItem(
                                    name = functionCall.name,
                                    response = mapOf(
                                        "result" to actionResult.status,
                                        "message" to actionResult.message,
                                        "target" to actionResult.target
                                    )
                                )
                            )
                        )
                    )
                    conversationHistory.add(toolResponseTurn)

                    // Get natural vocal continuation from Arushi
                    val continuationRequest = GenerateContentRequest(
                        contents = conversationHistory.takeLast(10),
                        tools = tools,
                        systemInstruction = systemInstruction
                    )
                    val followUpResponse = GeminiApiClient.service.generateContent(apiKey, continuationRequest)
                    val followUpContent = followUpResponse.candidates?.firstOrNull()?.content
                    val finalResponseText = followUpContent?.parts?.firstOrNull { it.text != null }?.text
                        ?: defaultConfirmationText(functionCall.name, actionResult)

                    if (followUpContent != null) {
                        conversationHistory.add(followUpContent)
                    }

                    withContext(Dispatchers.Main) {
                        postArushiResponse(
                            text = finalResponseText,
                            toolData = ToolExecutionData(
                                toolName = functionCall.name,
                                arguments = functionCall.args,
                                resultStatus = actionResult.status,
                                resultMessage = actionResult.message,
                                target = actionResult.target,
                                detailNumber = actionResult.detailNumber
                            )
                        )
                    }
                } else {
                    // Normal text response
                    val replyText = candidateContent.parts.firstOrNull { it.text != null }?.text
                        ?: "Main samajh nahi paayi, kya aap dobara bol sakte hain?"
                    withContext(Dispatchers.Main) {
                        postArushiResponse(replyText)
                    }
                }
            } else {
                withContext(Dispatchers.Main) {
                    executeSmartOfflineCycle(prompt, _lastDetectedLanguage.value)
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                // Fallback gracefully to smart offline logic if network error or quota
                executeSmartOfflineCycle(prompt, _lastDetectedLanguage.value)
            }
        }
    }

    private fun executeSmartOfflineCycle(prompt: String, detectedLang: String) {
        val lower = prompt.lowercase()

        // Detect open_app intent
        val isAppIntent = lower.contains("open") || lower.contains("kholo") || lower.contains("chalao") ||
                lower.contains("start") || lower.contains("launch") || lower.contains("dikhao")

        val isCallIntent = lower.contains("call") || lower.contains("dial") || lower.contains("phone") ||
                lower.contains("lagao") || lower.contains("milao")

        if (isAppIntent || lower.contains("whatsapp") || lower.contains("youtube") || lower.contains("instagram") || lower.contains("settings") || lower.contains("spotify") || lower.contains("maps")) {
            val appName = when {
                lower.contains("whatsapp") -> "whatsapp"
                lower.contains("youtube") -> if (lower.contains("youtube ")) lower.substringAfter("youtube ").trim().let { "youtube $it" } else "youtube"
                lower.contains("instagram") || lower.contains("insta") -> "instagram"
                lower.contains("chrome") || lower.contains("browser") -> "chrome"
                lower.contains("setting") -> "settings"
                lower.contains("camera") -> "camera"
                lower.contains("spotify") -> "spotify"
                lower.contains("map") -> "maps"
                lower.contains("calculator") -> "calculator"
                else -> prompt.replace(Regex("(?i)(open|kholo|chalao|launch|app)"), "").trim()
            }

            _orbState.value = VoiceOrbState.EXECUTING_TOOL
            val result = nativeBridge.executeOpenApp(appName)
            _activeToolResult.value = result

            val reply = when (detectedLang) {
                "Hindi" -> "हाँ बिल्कुल, मैंने ${result.target} खोल दिया है।"
                "Marathi" -> "हो नक्कीच, मी ${result.target} उघडले आहे."
                "English" -> "Sure! I've opened ${result.target} for you."
                else -> "Theek hai! Main abhi ${result.target} open kar rahi hoon."
            }

            postArushiResponse(
                text = reply,
                toolData = ToolExecutionData(
                    toolName = "open_app",
                    arguments = mapOf("app_name" to appName),
                    resultStatus = result.status,
                    resultMessage = result.message,
                    target = result.target
                )
            )
            return
        }

        if (isCallIntent) {
            // Check if phone number is present
            val numberMatch = Regex("(\\+?[0-9]{7,15})").find(prompt)
            if (numberMatch != null) {
                val number = numberMatch.value
                _orbState.value = VoiceOrbState.EXECUTING_TOOL
                val result = nativeBridge.executeMakeCall(number)
                _activeToolResult.value = result

                val reply = when (detectedLang) {
                    "Hindi" -> "$number पर कॉल लगाया जा रहा है।"
                    "Marathi" -> "$number वर कॉल लावला जात आहे."
                    "English" -> "Dialing $number now."
                    else -> "Theek hai, $number par call mila rahi hoon."
                }

                postArushiResponse(
                    text = reply,
                    toolData = ToolExecutionData(
                        toolName = "make_call",
                        arguments = mapOf("phone_number" to number),
                        resultStatus = result.status,
                        resultMessage = result.message,
                        target = number,
                        detailNumber = number
                    )
                )
                return
            } else {
                // Contact search
                val contactTarget = prompt
                    .replace(Regex("(?i)(call|phone|dial|lagao|ko|karo|milao|please)"), "")
                    .trim()
                    .ifEmpty { "Mom" }

                _orbState.value = VoiceOrbState.EXECUTING_TOOL
                val result = nativeBridge.executeCallContact(contactTarget)
                _activeToolResult.value = result

                val reply = if (result.status == "SUCCESS") {
                    when (detectedLang) {
                        "Hindi" -> "${result.target} को कॉल लगाया जा रहा है।"
                        "Marathi" -> "${result.target} ला कॉल लावला जात आहे."
                        "English" -> "Calling ${result.target} now."
                        else -> "Theek hai, ${result.target} ko call connect kiya ja raha hai."
                    }
                } else if (result.status == "MULTIPLE") {
                    when (detectedLang) {
                        "Hindi" -> "मुझे '$contactTarget' नाम के कई कॉन्टैक्ट्स मिले हैं। आप किसे कॉल करना चाहते हैं?"
                        "Marathi" -> "मला '$contactTarget' नावाचे अनेक संपर्क सापडले आहेत. कोणाला कॉल करायचा आहे?"
                        "English" -> "I found multiple matches for '$contactTarget'. Which one would you like to call?"
                        else -> "Mujhe '$contactTarget' ke multiple contacts mile hain. Kise call lagau?"
                    }
                } else {
                    when (detectedLang) {
                        "Hindi" -> "माफ़ कीजिये, '$contactTarget' नाम का कोई कॉन्टैक्ट नहीं मिला।"
                        "Marathi" -> "क्षमस्व, '$contactTarget' नावाचा कोणताही संपर्क आढळला नाही."
                        "English" -> "Sorry, I couldn't find a contact named '$contactTarget'."
                        else -> "Afsos, '$contactTarget' contact list me nahi mila. Aap contacts tab se add kar sakte hain."
                    }
                }

                postArushiResponse(
                    text = reply,
                    toolData = ToolExecutionData(
                        toolName = "call_contact",
                        arguments = mapOf("contact_name" to contactTarget),
                        resultStatus = result.status,
                        resultMessage = result.message,
                        target = result.target,
                        detailNumber = result.detailNumber
                    )
                )
                return
            }
        }

        // Conversational Q&A in natural Hinglish / Hindi / English / Marathi
        val reply = when {
            lower.contains("kaise ho") || lower.contains("kaisa hai") || lower.contains("how are you") -> {
                when (detectedLang) {
                    "Hindi" -> "मैं बहुत अच्छी हूँ! आप कैसे हैं? बताइए आज मैं आपकी क्या सहायता करूँ?"
                    "Marathi" -> "मी छान आहे! तुम्ही कसे आहात? सांगा आज मी काय मदत करू?"
                    "English" -> "I'm doing wonderful! How can I assist you today?"
                    else -> "Main ekdum badhiya hoon! Aap bataiye, aaj main aapke phone me kya help kar sakti hoon?"
                }
            }
            lower.contains("mausam") || lower.contains("weather") -> {
                when (detectedLang) {
                    "Hindi" -> "आज का मौसम सुहावना और साफ़ रहने का अनुमान है। तापमान लगभग 28°C रहेगा।"
                    "Marathi" -> "आजचे हवामान स्वच्छ आणि आल्हाददायक राहण्याचा अंदाज आहे."
                    "English" -> "The weather today is mostly clear and pleasant with temperatures around 28°C."
                    else -> "Aaj ka mausam kaafi pleasant aur clear hai, temperature around 28°C rahega!"
                }
            }
            lower.contains("joke") || lower.contains("chutkula") -> {
                when (detectedLang) {
                    "Hindi" -> "टीचर: बताओ न्यूटन का चौथा नियम क्या है?\nछात्र: जब परीक्षा सर पर हो, तो दिमाग़ की बत्ती गुल हो जाती है!"
                    "Marathi" -> "गण्या: डॉक्टर, मला रात्री झोपेत चालण्याची सवय लागली आहे.\nडॉक्टर: मग रात्री घरीच बसत जा!"
                    "English" -> "Why did the smartphone go to school? Because it wanted to get smarter!"
                    else -> "Pappu: Yaar Arushi, smart log itne quickly decision kaise le lete hain?\nArushi: Pehle WhatsApp kholte hain, fir sochne ka time hi nahi milta!"
                }
            }
            lower.contains("marathi") -> {
                "नक्कीच! मी मराठीमध्ये अगदी सहज संवाद साधू शकते. मला कोणतीही आज्ञा द्या किंवा प्रश्न विचारा."
            }
            lower.contains("hindi") -> {
                "अवश्य! मैं शुद्ध हिन्दी और हिंग्लिश दोनों में सहजता से बात कर सकती हूँ। आप क्या जानना चाहते हैं?"
            }
            else -> {
                when (detectedLang) {
                    "Hindi" -> "जी, मैंने आपका संदेश सुन लिया है। मैं कॉल करने, ऐप्स खोलने या किसी भी जानकारी में आपकी सहायता के लिए तैयार हूँ।"
                    "Marathi" -> "नक्कीच, मी तुमच्या सेवेसाठी तयार आहे. सांगा काय करू?"
                    "English" -> "I understand! I can open applications, dial numbers, search contacts, or answer questions."
                    else -> "Bilkul! Main aapke device actions (WhatsApp, YouTube, Calls, Settings) aur questions ke liye ready hoon. Aap bataiye kya karna hai?"
                }
            }
        }

        postArushiResponse(reply)
    }

    private fun executeNativeAction(name: String, args: Map<String, Any?>): ActionResult {
        return when (name) {
            "open_app" -> {
                val appName = args["app_name"]?.toString() ?: "whatsapp"
                nativeBridge.executeOpenApp(appName)
            }
            "make_call" -> {
                val phone = args["phone_number"]?.toString() ?: ""
                nativeBridge.executeMakeCall(phone)
            }
            "call_contact" -> {
                val contact = args["contact_name"]?.toString() ?: ""
                nativeBridge.executeCallContact(contact)
            }
            else -> {
                ActionResult(
                    status = "ERROR",
                    message = "Unknown tool requested: $name",
                    actionType = name,
                    target = ""
                )
            }
        }
    }

    private fun defaultConfirmationText(toolName: String, actionResult: ActionResult): String {
        return when (toolName) {
            "open_app" -> "Theek hai, ${actionResult.target} khul gaya hai."
            "make_call" -> "${actionResult.target} par dial kiya ja raha hai."
            "call_contact" -> if (actionResult.status == "SUCCESS") "${actionResult.target} ko call laga diya gaya hai." else actionResult.message
            else -> actionResult.message
        }
    }

    private fun postArushiResponse(text: String, toolData: ToolExecutionData? = null) {
        val lang = detectLanguage(text)
        val arushiMessage = ChatMessage(
            sender = MessageSender.ARUSHI,
            text = text,
            languageTag = lang,
            toolExecution = toolData
        )
        _messages.value = _messages.value + arushiMessage
        _orbState.value = VoiceOrbState.SPEAKING
        voiceManager.speak(text, lang)
    }

    private fun detectLanguage(text: String): String {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) {
            val marathiKeywords = listOf("आहे", "नाही", "कसे", "तुम्ही", "सांगा", "उघडले", "झाले")
            if (marathiKeywords.any { text.contains(it) }) return "Marathi"
            return "Hindi"
        }
        val lower = text.lowercase()
        val hinglishKeywords = listOf("kholo", "karo", "chalao", "kaise", "kaisa", "batao", "main", "meri", "mera", "theek", "bilkul", "lagao", "milao", "namaste", "aaj", "hai", "hoon", "par", "ko")
        if (hinglishKeywords.any { lower.contains(it) }) {
            return "Hinglish"
        }
        return "English"
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.destroy()
    }
}
