package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.extractPrivateUsername
import com.example.data.PulseRepository
import com.example.ui.PulseViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.PulseTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private const val TAG = "MainActivity"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "FirebaseApp initialization failed", t)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            PulseTheme {
                PulseAppRoot()
            }
        }
    }
}

private sealed interface FirebaseInitState {
    data class Ready(val auth: FirebaseAuth) : FirebaseInitState
    data class MissingConfig(val detail: String) : FirebaseInitState
    data class Failed(val detail: String) : FirebaseInitState
}

@Composable
private fun PulseAppRoot() {
    val context = LocalContext.current
    var retryKey by remember { mutableIntStateOf(0) }

    val initState = remember(retryKey) {
        try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            if (FirebaseApp.getApps(context).isEmpty()) {
                val hasAppId = try {
                    val resId = context.resources.getIdentifier(
                        "google_app_id",
                        "string",
                        context.packageName,
                    )
                    resId != 0 && context.getString(resId).isNotBlank()
                } catch (_: Throwable) {
                    false
                }
                if (!hasAppId) {
                    FirebaseInitState.MissingConfig(
                        "Missing resource: google_app_id (app/google-services.json was not bundled in this APK)."
                    )
                } else {
                    FirebaseInitState.Failed(
                        "FirebaseApp.initializeApp() returned null even though google_app_id exists."
                    )
                }
            } else {
                FirebaseInitState.Ready(Firebase.auth)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Firebase Auth", t)
            FirebaseInitState.Failed("${t::class.java.simpleName}: ${t.message ?: "Unknown error"}")
        }
    }

    when (initState) {
        is FirebaseInitState.MissingConfig -> {
            StartupIssueScreen(
                title = stringResource(R.string.startup_config_missing_title),
                body = stringResource(R.string.startup_config_missing_body),
                detail = initState.detail,
                onRetry = { retryKey++ },
            )
        }

        is FirebaseInitState.Failed -> {
            StartupIssueScreen(
                title = stringResource(R.string.startup_error_title),
                body = initState.detail,
                detail = initState.detail,
                onRetry = { retryKey++ },
            )
        }

        is FirebaseInitState.Ready -> {
            PulseAuthenticatedHost(
                auth = initState.auth,
                onRetryInit = { retryKey++ },
            )
        }
    }
}

@Composable
private fun PulseAuthenticatedHost(
    auth: FirebaseAuth,
    onRetryInit: () -> Unit,
) {
    val authFlow = remember(auth) { auth.authStateFlow() }
    val initialUser = remember(auth) { auth.currentUser }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = initialUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val context = LocalContext.current
        val firestoreResult = remember(user.uid) {
            runCatching {
                val databaseId = context.getString(R.string.firestore_database_id)
                FirebaseFirestore.getInstance(databaseId)
            }
        }
        val db = firestoreResult.getOrNull()
        if (db == null) {
            val err = firestoreResult.exceptionOrNull()
            val detail = "${err?.javaClass?.simpleName ?: "FirestoreError"}: ${err?.message ?: "Database init failed"}"
            StartupIssueScreen(
                title = stringResource(R.string.startup_error_title),
                body = detail,
                detail = detail,
                onRetry = onRetryInit,
            )
            return
        }

        key(user.uid) {
            val privateUsername = extractPrivateUsername(user.email)
            val viewModel: PulseViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        PulseViewModel(
                            repository = PulseRepository(db, auth),
                            currentUserId = user.uid,
                            initialPrivateUsername = privateUsername,
                            initialDisplayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Pulse Member",
                            initialPhotoUrl = user.photoUrl?.toString(),
                        )
                    }
                },
            )
            WorkspaceScreen(viewModel = viewModel)
        }
    }
}

@Composable
private fun StartupIssueScreen(
    title: String,
    body: String,
    detail: String,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val copiedMsg = stringResource(R.string.msg_error_copied)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .testTag("startup_issue_card"),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (detail.isNotBlank() && detail != body) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Pulse Error", "$title\n$detail"))
                            Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("startup_copy_error_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.action_copy_error))
                    }
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("startup_retry_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.action_retry))
                    }
                }
            }
        }
    }
}
