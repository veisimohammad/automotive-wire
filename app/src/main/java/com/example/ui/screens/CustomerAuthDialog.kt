package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.auth.CustomerAuthBackendClient
import com.example.auth.CustomerAuthResult
import com.example.auth.CustomerSessionState
import com.example.ui.components.SelectablePill
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

private enum class AuthDialogMode {
    LOGIN,
    REGISTER,
    VERIFY_OTP,
    FORGOT_PASSWORD,
    RESET_PASSWORD
}

/**
 * Customer Authentication Dialog (Iranian Mobile + Password + SMS OTP).
 * Explicitly contains NO Google Sign-In UI and NO fake local auth bypass.
 * All requests go to the configured Node.js auth backend via CustomerAuthBackendClient.
 */
@Composable
fun CustomerAuthDialog(
    authClient: CustomerAuthBackendClient,
    onAuthenticated: (CustomerSessionState) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(AuthDialogMode.LOGIN) }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var otpRequestId by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    val title = when (mode) {
        AuthDialogMode.LOGIN -> strings.loginTab
        AuthDialogMode.REGISTER -> strings.registerTab
        AuthDialogMode.VERIFY_OTP -> strings.otpVerifyTitle
        AuthDialogMode.FORGOT_PASSWORD -> strings.forgotPasswordTitle
        AuthDialogMode.RESET_PASSWORD -> strings.resetPasswordTitle
    }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = DeepNavy
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.signInRequiredForPaymentBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (mode == AuthDialogMode.LOGIN || mode == AuthDialogMode.REGISTER) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectablePill(
                            label = strings.loginTab,
                            selected = mode == AuthDialogMode.LOGIN,
                            onClick = {
                                errorMsg = null; infoMsg = null
                                mode = AuthDialogMode.LOGIN
                            }
                        )
                        SelectablePill(
                            label = strings.registerTab,
                            selected = mode == AuthDialogMode.REGISTER,
                            onClick = {
                                errorMsg = null; infoMsg = null
                                mode = AuthDialogMode.REGISTER
                            }
                        )
                    }
                }

                when (mode) {
                    AuthDialogMode.LOGIN -> {
                        OutlinedTextField(
                            value = mobile,
                            onValueChange = { mobile = it },
                            label = { Text(strings.mobileNumberLabel) },
                            placeholder = { Text("09123456789") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_mobile_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(strings.passwordLabel) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                        )
                        TextButton(
                            onClick = {
                                errorMsg = null; infoMsg = null
                                mode = AuthDialogMode.FORGOT_PASSWORD
                            },
                            modifier = Modifier.testTag("auth_forgot_password_link")
                        ) {
                            Text(strings.forgotPasswordLink, color = IndustrialBlue)
                        }
                    }

                    AuthDialogMode.REGISTER -> {
                        OutlinedTextField(
                            value = firstName,
                            onValueChange = { firstName = it },
                            label = { Text(strings.firstNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_firstname_input")
                        )
                        OutlinedTextField(
                            value = lastName,
                            onValueChange = { lastName = it },
                            label = { Text(strings.lastNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_lastname_input")
                        )
                        OutlinedTextField(
                            value = mobile,
                            onValueChange = { mobile = it },
                            label = { Text(strings.mobileNumberLabel) },
                            placeholder = { Text("09123456789") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_mobile_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(strings.passwordLabel) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text(strings.optionalEmailLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                        )
                        Text(
                            text = strings.noNationalIdNotice,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AuthDialogMode.VERIFY_OTP -> {
                        Text(strings.otpSentSubtitle, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { otpCode = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text(strings.otpCodeLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_otp_input")
                        )
                    }

                    AuthDialogMode.FORGOT_PASSWORD -> {
                        OutlinedTextField(
                            value = mobile,
                            onValueChange = { mobile = it },
                            label = { Text(strings.mobileNumberLabel) },
                            placeholder = { Text("09123456789") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_mobile_input")
                        )
                    }

                    AuthDialogMode.RESET_PASSWORD -> {
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { otpCode = it.filter { ch -> ch.isDigit() }.take(6) },
                            label = { Text(strings.otpCodeLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_otp_input")
                        )
                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = { newPassword = it },
                            label = { Text(strings.newPasswordLabel) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("auth_new_password_input")
                        )
                    }
                }

                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }
                if (!infoMsg.isNullOrBlank()) {
                    Text(infoMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = IndustrialBlue)
                }

                Button(
                    onClick = {
                        errorMsg = null
                        infoMsg = null
                        isLoading = true
                        scope.launch {
                            when (mode) {
                                AuthDialogMode.LOGIN -> {
                                    when (val r = authClient.login(mobile, password)) {
                                        is CustomerAuthResult.Success -> onAuthenticated(r.data)
                                        is CustomerAuthResult.Failure -> errorMsg = r.message
                                    }
                                }
                                AuthDialogMode.REGISTER -> {
                                    when (val r = authClient.register(firstName, lastName, mobile, password, email)) {
                                        is CustomerAuthResult.Success -> {
                                            otpRequestId = r.data.otpRequestId
                                            infoMsg = r.data.message
                                            mode = AuthDialogMode.VERIFY_OTP
                                        }
                                        is CustomerAuthResult.Failure -> errorMsg = r.message
                                    }
                                }
                                AuthDialogMode.VERIFY_OTP -> {
                                    when (val r = authClient.verifyMobileOtp(mobile, otpRequestId, otpCode)) {
                                        is CustomerAuthResult.Success -> onAuthenticated(r.data)
                                        is CustomerAuthResult.Failure -> errorMsg = r.message
                                    }
                                }
                                AuthDialogMode.FORGOT_PASSWORD -> {
                                    when (val r = authClient.requestPasswordReset(mobile)) {
                                        is CustomerAuthResult.Success -> {
                                            otpRequestId = r.data.otpRequestId
                                            infoMsg = r.data.message
                                            mode = AuthDialogMode.RESET_PASSWORD
                                        }
                                        is CustomerAuthResult.Failure -> errorMsg = r.message
                                    }
                                }
                                AuthDialogMode.RESET_PASSWORD -> {
                                    when (val r = authClient.resetPassword(mobile, otpRequestId, otpCode, newPassword)) {
                                        is CustomerAuthResult.Success -> {
                                            infoMsg = strings.passwordResetSuccess
                                            otpCode = ""
                                            newPassword = ""
                                            mode = AuthDialogMode.LOGIN
                                        }
                                        is CustomerAuthResult.Failure -> errorMsg = r.message
                                    }
                                }
                            }
                            isLoading = false
                        }
                    },
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("auth_submit_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        val cta = when (mode) {
                            AuthDialogMode.LOGIN -> strings.loginTab
                            AuthDialogMode.REGISTER -> strings.sendOtpButton
                            AuthDialogMode.VERIFY_OTP -> strings.verifyOtpButton
                            AuthDialogMode.FORGOT_PASSWORD -> strings.sendOtpButton
                            AuthDialogMode.RESET_PASSWORD -> strings.resetPasswordButton
                        }
                        Text(cta, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) {
                Text(strings.close)
            }
        }
    )
}
