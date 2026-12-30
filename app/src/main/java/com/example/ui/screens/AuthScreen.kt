package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.SessionConfig
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.ServerConfigDialog
import com.example.ui.viewmodel.AuthMode
import com.example.ui.viewmodel.AuthUiState

@Composable
fun AuthScreen(
    uiState: AuthUiState,
    session: SessionConfig,
    onSwitchMode: (AuthMode) -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onVerifyEmail: (String, String) -> Unit,
    onResendVerification: (String) -> Unit,
    onForgotPassword: (String) -> Unit,
    onResetPassword: (String, String, String) -> Unit,
    onSaveServerConfig: (String, String) -> Unit,
    onOpenVisitorMode: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable(uiState.pendingEmail) {
        mutableStateOf(uiState.pendingEmail.ifBlank { "" })
    }
    var password by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_auth_hero_1798600140508)
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Architectural Hero Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                AsyncImage(
                    model = R.drawable.img_auth_hero_1798600140508,
                    contentDescription = "Entrada inteligente TimbreQR",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0x880F172A),
                                    Color(0x440F172A),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = Color(0xCC0F172A)
                    ) {
                        Text(
                            text = "TIMBREQR",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF2DD4BF),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(
                        onClick = { showServerDialog = true },
                        modifier = Modifier.testTag("auth_server_settings_button")
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = Color(0xCC0F172A)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dns,
                                contentDescription = "Configurar servidor API",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp)
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Timbre digital inteligente",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Videollamadas 1 a 1, condominios, geovalla y QR personalizables.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Quick Visitor Mode Card (Section F public access without login)
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "¿Eres visitante?",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondary
                            )
                            Text(
                                text = "Escanea un timbre QR sin crear cuenta.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.8f)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        FilledTonalButton(
                            onClick = onOpenVisitorMode,
                            modifier = Modifier.testTag("auth_visitor_mode_button")
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Tocar QR")
                        }
                    }
                }

                // Auth Form Surface
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Mode Title
                        AnimatedContent(targetState = uiState.mode, label = "auth_mode_header") { mode ->
                            Column {
                                val (title, subtitle) = when (mode) {
                                    AuthMode.LOGIN -> "Iniciar sesión" to "Accede a tus timbres y alertas en tiempo real."
                                    AuthMode.REGISTER -> "Crear cuenta" to "Validaremos tu correo con un código de seguridad."
                                    AuthMode.VERIFY_EMAIL -> "Verificar correo" to "Ingresa el código enviado a tu bandeja."
                                    AuthMode.FORGOT_PASSWORD -> "Recuperar contraseña" to "Te enviaremos un código por correo electrónico."
                                    AuthMode.RESET_PASSWORD -> "Nueva contraseña" to "Ingresa el código recibido y define tu nueva clave."
                                }
                                Text(text = title, style = MaterialTheme.typography.headlineSmall)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        uiState.errorMessage?.let { InfoBannerCard(text = it, isError = true) }
                        uiState.infoMessage?.let { InfoBannerCard(text = it, isError = false) }

                        if (uiState.mode == AuthMode.REGISTER) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Nombre completo") },
                                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("register_name_input")
                            )
                        }

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Correo electrónico") },
                            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_email_input")
                        )

                        if (uiState.mode == AuthMode.VERIFY_EMAIL || uiState.mode == AuthMode.RESET_PASSWORD) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.trim() },
                                label = { Text("Código de verificación (email)") },
                                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_code_input")
                            )
                        }

                        if (uiState.mode == AuthMode.LOGIN || uiState.mode == AuthMode.REGISTER || uiState.mode == AuthMode.RESET_PASSWORD) {
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = {
                                    Text(if (uiState.mode == AuthMode.RESET_PASSWORD) "Nueva contraseña" else "Contraseña")
                                },
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (passwordVisible) "Ocultar contraseña" else "Mostrar contraseña"
                                        )
                                    }
                                },
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_password_input")
                            )
                        }

                        Button(
                            onClick = {
                                when (uiState.mode) {
                                    AuthMode.LOGIN -> onLogin(email, password)
                                    AuthMode.REGISTER -> onRegister(name, email, password)
                                    AuthMode.VERIFY_EMAIL -> onVerifyEmail(email, code)
                                    AuthMode.FORGOT_PASSWORD -> onForgotPassword(email)
                                    AuthMode.RESET_PASSWORD -> onResetPassword(email, code, password)
                                }
                            },
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("auth_primary_submit_button")
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.5.dp
                                )
                            } else {
                                Text(
                                    text = when (uiState.mode) {
                                        AuthMode.LOGIN -> "Iniciar sesión"
                                        AuthMode.REGISTER -> "Registrarme"
                                        AuthMode.VERIFY_EMAIL -> "Validar y entrar"
                                        AuthMode.FORGOT_PASSWORD -> "Enviar código"
                                        AuthMode.RESET_PASSWORD -> "Restablecer contraseña"
                                    }
                                )
                            }
                        }

                        // Secondary Actions
                        when (uiState.mode) {
                            AuthMode.LOGIN -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    TextButton(
                                        onClick = { onSwitchMode(AuthMode.FORGOT_PASSWORD) },
                                        modifier = Modifier.testTag("go_forgot_password_button")
                                    ) {
                                        Text("¿Olvidaste tu clave?")
                                    }
                                    TextButton(
                                        onClick = { onSwitchMode(AuthMode.VERIFY_EMAIL) },
                                        modifier = Modifier.testTag("go_verify_email_button")
                                    ) {
                                        Text("Tengo código")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onSwitchMode(AuthMode.REGISTER) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("go_register_button")
                                ) {
                                    Text("Crear cuenta nueva")
                                }
                            }
                            AuthMode.REGISTER -> {
                                TextButton(
                                    onClick = { onSwitchMode(AuthMode.LOGIN) },
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) {
                                    Text("¿Ya tienes cuenta? Inicia sesión")
                                }
                            }
                            AuthMode.VERIFY_EMAIL -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    TextButton(onClick = { onResendVerification(email) }) {
                                        Text("Reenviar código")
                                    }
                                    TextButton(onClick = { onSwitchMode(AuthMode.LOGIN) }) {
                                        Text("Volver a Login")
                                    }
                                }
                            }
                            AuthMode.FORGOT_PASSWORD, AuthMode.RESET_PASSWORD -> {
                                TextButton(
                                    onClick = { onSwitchMode(AuthMode.LOGIN) },
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) {
                                    Text("Volver a iniciar sesión")
                                }
                            }
                        }
                    }
                }

                // Active API host indicator
                Text(
                    text = "Backend: ${session.apiBaseUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showServerDialog) {
        ServerConfigDialog(
            initialApiUrl = session.apiBaseUrl,
            initialReverbUrl = session.reverbWsUrl,
            onDismiss = { showServerDialog = false },
            onSave = { api, ws ->
                onSaveServerConfig(api, ws)
                showServerDialog = false
            }
        )
    }
}
