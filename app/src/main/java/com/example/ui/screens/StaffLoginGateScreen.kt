package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.onGoogleSignInClicked
import com.example.ui.theme.*
import com.example.viewmodel.AgencyDataSnapshot
import com.example.viewmodel.AgencyViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

/**
 * In-workspace staff switch / lock screen.
 * Allows staff to sign in using their GM-provisioned username or email + password,
 * verified locally against salted PBKDF2 hashes stored in Firestore.
 * Self-registration is strictly disabled.
 */
@Composable
fun StaffLoginGateScreen(
    data: AgencyDataSnapshot,
    isBusy: Boolean,
    viewModel: AgencyViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var loginId by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var ownerVerifying by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(BrandBlueDeep, BrandBlueStrong, BrandBlue))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, BrandGold),
                elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.alfonini_logo_mark),
                        contentDescription = "شعار وكالة الفنيني",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "دخول الموظفين المعتمدين",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = BrandBlueDeep
                    )
                    Text(
                        text = data.settings.agencyName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Admin-Only Registration Notice
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BrandGoldContainer,
                        border = BorderStroke(1.dp, BrandGold.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = OnBrandGoldContainer, modifier = Modifier.size(18.dp))
                            Text(
                                text = "التسجيل غير متاح للمستخدمين — إنشاء الحسابات وتحديد كلمات المرور مقتصر على المدير العام فقط.",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnBrandGoldContainer
                            )
                        }
                    }

                    OutlinedTextField(
                        value = loginId,
                        onValueChange = { loginId = it; errorMsg = null },
                        label = { Text("اسم المستخدم أو البريد الإلكتروني") },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("staff_gate_login_input")
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; errorMsg = null },
                        label = { Text("كلمة المرور") },
                        leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showPassword) "إخفاء" else "إظهار"
                                )
                            }
                        },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("staff_gate_password_input")
                    )

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = DebitCrimson,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = {
                            errorMsg = null
                            viewModel.loginWithStaffCredentials(data, loginId, password) { err ->
                                errorMsg = err
                            }
                        },
                        enabled = !isBusy && !ownerVerifying,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlueStrong, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("staff_gate_submit_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("دخول بالحساب المعتمد", fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    OutlinedButton(
                        onClick = {
                            errorMsg = null
                            ownerVerifying = true
                            val currentOwnerEmail = Firebase.auth.currentUser?.email.orEmpty()
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                scope = scope,
                                onAuthSuccess = {
                                    ownerVerifying = false
                                    val signedEmail = Firebase.auth.currentUser?.email.orEmpty()
                                    if (currentOwnerEmail.isBlank() || signedEmail.equals(currentOwnerEmail, ignoreCase = true)) {
                                        viewModel.unlockAsOwnerSession(signedEmail)
                                    } else {
                                        errorMsg = "هذا الحساب لا يطابق حساب المدير العام المالك للوكالة."
                                    }
                                },
                                onAuthError = { msg ->
                                    ownerVerifying = false
                                    errorMsg = msg
                                },
                                onAuthCancelled = { ownerVerifying = false }
                            )
                        },
                        enabled = !isBusy && !ownerVerifying,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BrandGoldDeep),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("owner_google_unlock_btn")
                    ) {
                        if (ownerVerifying) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = BrandGoldDeep, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("دخول المدير العام (مالك حساب Google)", color = BrandGoldDeep, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
