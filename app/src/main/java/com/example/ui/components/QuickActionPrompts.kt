package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.SaffronAccent
import com.example.ui.theme.VioletPrimaryLight

data class QuickPrompt(
    val title: String,
    val icon: ImageVector,
    val prompt: String,
    val category: String
)

val DEFAULT_QUICK_PROMPTS = listOf(
    QuickPrompt("Open WhatsApp", Icons.Default.Chat, "WhatsApp kholo", "Apps"),
    QuickPrompt("Call Mom", Icons.Default.Phone, "Call Mom", "Calling"),
    QuickPrompt("Play on YouTube", Icons.Default.PlayArrow, "YouTube par Arijit Singh ke gaane chalao", "Apps"),
    QuickPrompt("Call Rahul", Icons.Default.ContactPhone, "Rahul ko call lagao", "Calling"),
    QuickPrompt("Open Settings", Icons.Default.Settings, "Open Settings", "Device"),
    QuickPrompt("Mausam ka haal", Icons.Default.WbSunny, "Aaj ka mausam kaisa hai?", "General"),
    QuickPrompt("Hinglish Joke", Icons.Default.Mood, "Tell me a funny joke in Hinglish", "Fun"),
    QuickPrompt("मराठी संवाद", Icons.Default.Language, "मराठी मध्ये बोल ना", "Multilingual")
)

@Composable
fun QuickActionChips(
    onPromptSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = SaffronAccent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Quick Actions & Multilingual Prompts",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            DEFAULT_QUICK_PROMPTS.forEach { quickPrompt ->
                SuggestionChip(
                    onClick = { onPromptSelected(quickPrompt.prompt) },
                    label = {
                        Text(
                            text = quickPrompt.title,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp)
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = quickPrompt.icon,
                            contentDescription = null,
                            tint = VioletPrimaryLight,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
                    ),
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .testTag("quick_chip_${quickPrompt.title.replace(" ", "_").lowercase()}")
                )
            }
        }
    }
}
