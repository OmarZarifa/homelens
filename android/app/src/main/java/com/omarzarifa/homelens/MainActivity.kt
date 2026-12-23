package com.omarzarifa.homelens

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omarzarifa.homelens.camera.PixelCameraSyncManager
import com.omarzarifa.homelens.data.local.AppPreferences
import com.omarzarifa.homelens.data.local.UserSession
import com.omarzarifa.homelens.data.repository.HomeLensRepository
import com.omarzarifa.homelens.ui.auth.AuthScreen
import com.omarzarifa.homelens.ui.camera.CameraScreen
import com.omarzarifa.homelens.ui.categories.CategoriesScreen
import com.omarzarifa.homelens.ui.gallery.GalleryScreen
import com.omarzarifa.homelens.ui.queue.QueueScreen
import com.omarzarifa.homelens.ui.settings.SettingsScreen
import com.omarzarifa.homelens.ui.theme.HomeLensTheme
import com.omarzarifa.homelens.worker.UploadScheduler
import kotlinx.coroutines.launch

private enum class HomeTab(val label: String) {
    CAMERA("الكاميرا"),
    GALLERY("المعرض"),
    QUEUE("الطابور"),
    CATEGORIES("التصنيفات"),
    SETTINGS("الإعدادات"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = (application as HomeLensApp).repository

        setContent {
            HomeLensTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeLensRoot(repository = repository)
                }
            }
        }
    }
}

@Composable
private fun HomeLensRoot(repository: HomeLensRepository) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val session by repository.sessionFlow.collectAsState(initial = UserSession())
    val prefs by repository.appPreferencesFlow.collectAsState(initial = AppPreferences())
    val pendingCount by repository.pendingCountFlow.collectAsState(initial = 0)
    var currentTab by rememberSaveable { mutableStateOf(HomeTab.CAMERA) }

    LaunchedEffect(session.isLoggedIn) {
        if (session.isLoggedIn) {
            PixelCameraSyncManager.scanAndEnqueueNewPhotos(context, repository)
            UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
        }
    }

    DisposableEffect(lifecycleOwner, session.isLoggedIn) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && session.isLoggedIn) {
                scope.launch {
                    PixelCameraSyncManager.scanAndEnqueueNewPhotos(context, repository)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!session.isLoggedIn) {
        AuthScreen(
            repository = repository,
            initialServerUrl = session.serverUrl,
            onAuthenticated = {
                currentTab = HomeTab.CAMERA
                UploadScheduler.enqueueImmediate(context, prefs.wifiOnly)
            },
        )
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == HomeTab.CAMERA,
                    onClick = { currentTab = HomeTab.CAMERA },
                    icon = { Icon(Icons.Default.CameraAlt, contentDescription = HomeTab.CAMERA.label) },
                    label = { Text(HomeTab.CAMERA.label) },
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.GALLERY,
                    onClick = { currentTab = HomeTab.GALLERY },
                    icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = HomeTab.GALLERY.label) },
                    label = { Text(HomeTab.GALLERY.label) },
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.QUEUE,
                    onClick = { currentTab = HomeTab.QUEUE },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (pendingCount > 0) {
                                    Badge { Text(pendingCount.toString()) }
                                }
                            }
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = HomeTab.QUEUE.label)
                        }
                    },
                    label = { Text(HomeTab.QUEUE.label) },
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.CATEGORIES,
                    onClick = { currentTab = HomeTab.CATEGORIES },
                    icon = { Icon(Icons.Default.Folder, contentDescription = HomeTab.CATEGORIES.label) },
                    label = { Text(HomeTab.CATEGORIES.label) },
                )
                NavigationBarItem(
                    selected = currentTab == HomeTab.SETTINGS,
                    onClick = { currentTab = HomeTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = HomeTab.SETTINGS.label) },
                    label = { Text(HomeTab.SETTINGS.label) },
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (currentTab) {
                HomeTab.CAMERA -> CameraScreen(
                    repository = repository,
                    pendingCount = pendingCount,
                    onOpenQueue = { currentTab = HomeTab.QUEUE },
                )
                HomeTab.GALLERY -> GalleryScreen(repository = repository)
                HomeTab.QUEUE -> QueueScreen(repository = repository)
                HomeTab.CATEGORIES -> CategoriesScreen(repository = repository)
                HomeTab.SETTINGS -> SettingsScreen(repository = repository, session = session)
            }
        }
    }
}
