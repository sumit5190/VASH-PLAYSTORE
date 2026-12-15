package com.max.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

data class LanguageInfo(
    val name: String,
    val nativeName: String,
    val region: String
)

private val TextDark = Color(0xFF0F172A)
private val TextMuted = Color(0xFF475569)
private val LineColor = Color(0x1F000000)
private val BoxBg = Color(0xFFF1F5F9)

val INDIAN_LANGUAGES = listOf(
    // Common / Multistate
    LanguageInfo("Hinglish", "Hinglish", "Common / Digital India"),
    LanguageInfo("English", "English", "India / Global"),
    LanguageInfo("Hindi", "हिन्दी", "North & Central India"),
    LanguageInfo("Urdu", "اردو", "Common"),
    LanguageInfo("Sanskrit", "संस्कृतम्", "Heritage Language"),

    // Madhya Pradesh
    LanguageInfo("Nimadi", "निमाड़ी", "Madhya Pradesh (Nimar)"),
    LanguageInfo("Malvi", "मालवी", "Madhya Pradesh (Malwa)"),
    LanguageInfo("Bundeli", "बुंदेली", "Madhya Pradesh / Uttar Pradesh"),
    LanguageInfo("Bagheli", "बघेली", "Madhya Pradesh (Baghelkhand)"),
    LanguageInfo("Bhili", "भीली", "MP / Gujarat / Rajasthan"),
    LanguageInfo("Gondi", "गोंडी", "MP / Chhattisgarh / Maharashtra"),

    // Chhattisgarh
    LanguageInfo("Chhattisgarhi", "छत्तीसगढ़ी", "Chhattisgarh"),
    LanguageInfo("Halbi", "हलबी", "Chhattisgarh (Bastar)"),
    LanguageInfo("Sargujia", "सरगुजिहा", "Chhattisgarh (Surguja)"),

    // Rajasthan
    LanguageInfo("Marwari", "मारवाड़ी", "Rajasthan (Marwar)"),
    LanguageInfo("Mewari", "मेवाड़ी", "Rajasthan (Mewar)"),
    LanguageInfo("Harauti", "हाड़ौती", "Rajasthan (Hadoti)"),
    LanguageInfo("Shekhawati", "शेखावाटी", "Rajasthan (Shekhawati)"),
    LanguageInfo("Mewati", "मेवाती", "Rajasthan (Mewat)"),
    LanguageInfo("Dhundhari", "ढूंढाड़ी", "Rajasthan (Jaipur)"),

    // Uttar Pradesh & Bihar & Jharkhand
    LanguageInfo("Bhojpuri", "भोजपुरी", "Bihar / Jharkhand / UP"),
    LanguageInfo("Maithili", "मैथिली", "Bihar (Mithila)"),
    LanguageInfo("Magahi", "मगही", "Bihar (Magadh)"),
    LanguageInfo("Angika", "अंगिका", "Bihar / Jharkhand"),
    LanguageInfo("Santali", "संताली", "Jharkhand / Odisha / West Bengal"),
    LanguageInfo("Kurukh", "कुरुख", "Jharkhand / Chhattisgarh"),

    // Haryana & Punjab & Himachal & Uttarakhand
    LanguageInfo("Haryanvi", "हरियाणवी", "Haryana"),
    LanguageInfo("Punjabi", "ਪੰਜਾਬੀ", "Punjab"),
    LanguageInfo("Himachali", "हिमाचली", "Himachal Pradesh"),
    LanguageInfo("Garhwali", "गढ़वाली", "Uttarakhand (Garhwal)"),
    LanguageInfo("Kumaoni", "कुमाऊनी", "Uttarakhand (Kumaon)"),
    LanguageInfo("Dogri", "डोगरी", "Jammu & Kashmir (Jammu)"),
    LanguageInfo("Kashmiri", "कॉशुर / كٲशुर", "Jammu & Kashmir (Kashmir)"),

    // Western India
    LanguageInfo("Gujarati", "ગુજરાતી", "Gujarat"),
    LanguageInfo("Marathi", "मराठी", "Maharashtra"),
    LanguageInfo("Konkani", "कोंकणी", "Goa / Konkan"),
    LanguageInfo("Kokani", "कोकणी", "Maharashtra (Konkan)"),

    // Southern India
    LanguageInfo("Tamil", "தமிழ்", "Tamil Nadu"),
    LanguageInfo("Telugu", "తెలుగు", "Andhra Pradesh / Telangana"),
    LanguageInfo("Kannada", "कನ್ನಡ", "Karnataka"),
    LanguageInfo("Malayalam", "മലയാളം", "Kerala"),
    LanguageInfo("Tulu", "ತುಳು", "Karnataka (Tulu Nadu)"),
    LanguageInfo("Kodava", "ಕೊಡವ", "Karnataka (Kodagu)"),

    // Eastern & Northeastern India
    LanguageInfo("Bengali", "বাংলা", "West Bengal / Tripura"),
    LanguageInfo("Odia", "ଓଡ଼ିଆ", "Odisha"),
    LanguageInfo("Assamese", "অસમীয়া", "Assam"),
    LanguageInfo("Bodo", "बर'", "Assam"),
    LanguageInfo("Manipuri", "মৈতৈলোন্", "Manipur"),
    LanguageInfo("Mizo", "Mizo tawng", "Mizoram"),
    LanguageInfo("Khasi", "Khasi", "Meghalaya"),
    LanguageInfo("Garo", "Garo", "Meghalaya"),
    LanguageInfo("Kokborok", "Kókborok", "Tripura"),
    LanguageInfo("Nagamese", "Nagamese", "Nagaland")
)

@Composable
fun LanguagePickerDialog(
    selectedLanguage: String,
    accentColor: Color = Color(0xFF0891B2),
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredLanguages = remember(searchQuery) {
        if (searchQuery.isBlank()) {
            INDIAN_LANGUAGES
        } else {
            INDIAN_LANGUAGES.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                        it.nativeName.contains(searchQuery, ignoreCase = true) ||
                        it.region.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .fillMaxHeight(0.8f)
                    .drawBehind {
                        val rPx = 24.dp.toPx()
                        drawRoundRect(
                            color = Color(0xFFD1D5DB).copy(alpha = 0.9f),
                            topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(rPx, rPx)
                        )
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset((-6).dp.toPx(), (-6).dp.toPx()),
                            size = size,
                            cornerRadius = CornerRadius(rPx, rPx)
                        )
                    }
                    .background(Color(0xFFECEFF3), RoundedCornerShape(24.dp))
                    .border(
                        width = 1.5.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.9f), LineColor)
                        ),
                        shape = RoundedCornerShape(24.dp)
                    )
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { /* Prevent click through */ },
                colors = CardDefaults.cardColors(containerColor = Color(0xFFECEFF3)),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "SELECT LANGUAGE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = accentColor.copy(alpha = 0.8f),
                                letterSpacing = 1.5.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Pick assistant language",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextDark
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .background(BoxBg, CircleShape)
                                .border(0.5.dp, LineColor, CircleShape)
                                .clip(CircleShape)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close",
                                tint = TextDark,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Search field
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search language or state...", fontSize = 13.sp, color = TextMuted) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor.copy(alpha = 0.5f),
                            unfocusedBorderColor = LineColor,
                            focusedTextColor = TextDark,
                            unfocusedTextColor = TextMuted,
                            cursorColor = accentColor,
                            focusedContainerColor = BoxBg,
                            unfocusedContainerColor = BoxBg
                        ),
                        shape = RoundedCornerShape(14.dp)
                    )

                    // Scrollable List
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredLanguages) { lang ->
                            val isSelected = selectedLanguage.equals(lang.name, ignoreCase = true)

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .drawBehind {
                                        val rPx = 14.dp.toPx()
                                        if (isSelected) {
                                            drawRoundRect(
                                                color = Color(0xFFD1D5DB).copy(alpha = 0.5f),
                                                topLeft = Offset(0f, 0f),
                                                size = size,
                                                cornerRadius = CornerRadius(rPx, rPx)
                                            )
                                        } else {
                                            drawRoundRect(
                                                color = Color(0xFFD1D5DB).copy(alpha = 0.9f),
                                                topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                                                size = size,
                                                cornerRadius = CornerRadius(rPx, rPx)
                                            )
                                            drawRoundRect(
                                                color = Color.White,
                                                topLeft = Offset((-4).dp.toPx(), (-4).dp.toPx()),
                                                size = size,
                                                cornerRadius = CornerRadius(rPx, rPx)
                                            )
                                        }
                                    }
                                    .background(Color(0xFFECEFF3), RoundedCornerShape(14.dp))
                                    .border(
                                        width = 1.dp,
                                        brush = Brush.verticalGradient(
                                            colors = if (isSelected) {
                                                listOf(Color(0x1F000000), Color(0x80FFFFFF))
                                            } else {
                                                listOf(Color.White.copy(alpha = 0.9f), Color(0x1F000000))
                                            }
                                        ),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                        onSelect(lang.name)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = lang.name,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) accentColor else TextDark
                                            )
                                            Text(
                                                text = lang.nativeName,
                                                fontSize = 12.sp,
                                                color = if (isSelected) accentColor.copy(alpha = 0.7f) else TextMuted
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = lang.region,
                                            fontSize = 11.sp,
                                            color = TextMuted
                                        )
                                    }
                                    if (isSelected) {
                                        Text(
                                            text = "✓",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredLanguages.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No languages found",
                                        fontSize = 13.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}