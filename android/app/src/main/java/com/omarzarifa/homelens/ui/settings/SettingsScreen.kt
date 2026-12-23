package com.omarzarifa.homelens.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.local.UserSession
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repository: HomeLensRepository,
    session: UserSession,
) {
    val scope = rememberCoroutineScope()
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "الإعدادات والحساب العائلي",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = session.displayName.ifBlank { session.username },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "@${session.username}" + if (session.isAdmin) " · مدير السيرفر" else " · فرد بالعائلة",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "السيرفر: ${session.serverUrl}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SettingToggleRow(
                    title = "استخدام كاميرا النظام الأصلية",
                    subtitle = "يفتح تطبيق الكاميرا الرسمي لجهازك للحصول على معالجة الشركة 100% مع الحفظ المباشر في مجلد التطبيق الخاص ثم الرفع والحذف بعد التحقق.",
                    checked = prefs.useSystemCamera,
                    onCheckedChange = { enabled ->
                        scope.launch { repository.preferences.setUseSystemCamera(enabled) }
                    },
                )

                SettingToggleRow(
                    title = "أقصى جودة للالتقاط (CameraX)",
                    subtitle = "يعطي الأولوية لأعلى دقة وجودة ممكنة في الكاميرا المدمجة بدون أي ضغط إضافي.",
                    checked = prefs.maximizeQuality,
                    onCheckedChange = { enabled ->
                        scope.launch { repository.preferences.setMaximizeQuality(enabled) }
                    },
                )

                SettingToggleRow(
                    title = "الرفع عبر Wi-Fi فقط",
                    subtitle = "يحتفظ بالصور مؤقتاً في مجلد التطبيق الخاص حتى يتصل الهاتف بشبكة Wi-Fi.",
                    checked = prefs.wifiOnly,
                    onCheckedChange = { enabled ->
                        scope.launch { repository.preferences.setWifiOnly(enabled) }
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            onClick = { scope.launch { repository.logout() } },
        ) {
            Text("تسجيل الخروج / تبديل حساب العائلة")
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
