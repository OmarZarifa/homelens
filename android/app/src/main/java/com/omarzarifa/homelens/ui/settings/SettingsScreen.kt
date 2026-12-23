package com.omarzarifa.homelens.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omarzarifa.homelens.camera.PixelCameraSyncManager
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.local.UserSession
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    repository: HomeLensRepository,
    session: UserSession,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())
    var syncMessage by remember { mutableStateOf<String?>(null) }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        scope.launch {
            repository.preferences.setPixelAutoSyncEnabled(granted)
            syncMessage = if (granted) {
                "تم التفعيل! أي صورة جديدة من كاميرا Pixel ستُرفع تلقائياً وتبقى على موبايلك."
            } else {
                "نحتاج إذن قراءة الصور لاكتشاف صور كاميرا Pixel الجديدة."
            }
        }
    }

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
                    title = "مزامنة كاميرا Pixel الأصلية (بدون حذف)",
                    subtitle = "يسمح لك بفتح كاميرا Pixel بكل إعداداتها وميزاتها (50MP، Night Sight، Add Me...). أي صورة جديدة تُلتقط تُرفع تلقائياً للسيرفر ضمن التصنيف المختار وتبقى النسخة الأصلية على موبايلك لتحذفها يدوياً متى شئت.",
                    checked = prefs.pixelAutoSyncEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !PixelCameraSyncManager.hasReadMediaPermission(context)) {
                            mediaPermissionLauncher.launch(PixelCameraSyncManager.requiredMediaPermission())
                        } else {
                            scope.launch {
                                repository.preferences.setPixelAutoSyncEnabled(enabled)
                                syncMessage = if (enabled) {
                                    "تم التفعيل — ستتم مزامنة الصور الجديدة فقط."
                                } else {
                                    "تم إيقاف مزامنة كاميرا Pixel."
                                }
                            }
                        }
                    },
                )

                if (prefs.pixelAutoSyncEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { PixelCameraSyncManager.openStockCameraApp(context) },
                        ) {
                            Text("فتح كاميرا Pixel")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    val count = PixelCameraSyncManager.scanAndEnqueueNewPhotos(context, repository)
                                    syncMessage = if (count > 0) {
                                        "تمت إضافة $count صورة جديدة لطابور الرفع."
                                    } else {
                                        "لا توجد صور جديدة للمزامنة حالياً."
                                    }
                                }
                            },
                        ) {
                            Text("مزامنة الآن")
                        }
                    }
                }

                syncMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                SettingToggleRow(
                    title = "استخدام كاميرا النظام الأصلية",
                    subtitle = "يفتح تطبيق الكاميرا الرسمي عند الضغط على زر التصوير بدلاً من الكاميرا المدمجة.",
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
