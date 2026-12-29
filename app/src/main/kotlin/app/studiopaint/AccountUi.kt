// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.studiopaint.account.AccountController
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

@Composable
fun accountStatusText(s: AccountController.Status): String? = when (s) {
    AccountController.Status.Idle -> null
    AccountController.Status.Working -> stringResource(R.string.signing_in)
    is AccountController.Status.Failed -> stringResource(R.string.signin_failed, when (s.kind) {
        AccountController.ErrorKind.SETUP -> stringResource(R.string.err_setup)
        AccountController.ErrorKind.PLAY -> stringResource(R.string.err_play)
        AccountController.ErrorKind.CANCELLED -> stringResource(R.string.err_cancelled)
        AccountController.ErrorKind.NETWORK -> stringResource(R.string.err_network)
        AccountController.ErrorKind.OTHER -> stringResource(R.string.err_other, s.detail)
    } + if (s.detail.isNotBlank() && s.kind != AccountController.ErrorKind.OTHER) " [" + s.detail + "]" else "")
}

/** First screen when there is no open session: sign in with Google, or stay on this tablet. */
@Composable
fun WelcomeScreen(account: AccountController, onLanguage: (String?) -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var showLang by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(c.bg).systemBarsPadding().padding(32.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).background(c.surface, RoundedCornerShape(24.dp)).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.welcome_title), color = c.text, style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(if (account.googleAvailable) R.string.welcome_text else R.string.welcome_text_local), color = c.textMuted, style = MaterialTheme.typography.bodyLarge)
            if (account.googleAvailable) Button(onClick = { account.signInGoogle() }, enabled = account.status != AccountController.Status.Working,
                modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.sign_in_google)) }
            OutlinedButton(onClick = { account.useLocal() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                Text(stringResource(R.string.use_local))
            }
            accountStatusText(account.status)?.let { Text(it, color = c.textMuted) }
            OutlinedButton(onClick = { showLang = true }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                Text(stringResource(R.string.language))
            }
        }
    }
    if (showLang) LanguageDialog(onLanguage) { showLang = false }
}

@Composable
fun LanguageDialog(onPick: (String?) -> Unit, onClose: () -> Unit) {
    val d = LocalSpDims.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val current = LocaleHelper.saved(ctx)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<LocaleHelper.Lang?>(null) + LocaleHelper.supported).forEach { l ->
                    val label = l?.nativeName ?: stringResource(R.string.language_system)
                    val selected = l?.tag == current
                    val m = Modifier.fillMaxWidth().heightIn(min = d.minTarget)
                    if (selected) Button({ onPick(l?.tag); onClose() }, m) { Text(label) }
                    else OutlinedButton({ onPick(l?.tag); onClose() }, m) { Text(label) }
                }
            }
        },
        confirmButton = { OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun SettingsDialog(account: AccountController, onLanguage: (String?) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var tick by remember { mutableIntStateOf(0) }
    var showLang by remember { mutableStateOf(false) }
    val u = account.user
    val google = u?.provider == "google"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.account), style = MaterialTheme.typography.titleMedium)
                if (google) {
                    Text(stringResource(R.string.signed_in_as, u!!.displayName.ifBlank { u.email }))
                    if (u.displayName.isNotBlank() && u.email.isNotBlank()) Text(u.email, color = c.textMuted)
                } else {
                    Text(stringResource(R.string.account_local), color = c.textMuted)
                    if (account.googleAvailable) Button(onClick = { account.signInGoogle() }, enabled = account.status != AccountController.Status.Working,
                        modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.sign_in_google)) }
                }
                accountStatusText(account.status)?.let { Text(it, color = c.text) }
                OutlinedButton(onClick = { account.signOut(); onClose() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.sign_out)) }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { showLang = true }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                    val tag = LocaleHelper.saved(androidx.compose.ui.platform.LocalContext.current)
                    Text(LocaleHelper.supported.firstOrNull { it.tag == tag }?.nativeName ?: stringResource(R.string.language_system))
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.diag_title), style = MaterialTheme.typography.titleMedium)
                val ls = app.studiopaint.input.LatencyStats.global
                if (tick >= 0 && ls.count() > 0)
                    Text(stringResource(R.string.latency_fmt, ls.percentile(50), ls.percentile(95), ls.count()), color = c.textMuted,
                        style = MaterialTheme.typography.bodySmall)
                else Text(stringResource(R.string.latency_none), color = c.textMuted, style = MaterialTheme.typography.bodySmall)
                val ctx = androidx.compose.ui.platform.LocalContext.current
                OutlinedButton(onClick = { shareDiagnostics(ctx) }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                    Text(stringResource(R.string.share_diag))
                }
                OutlinedButton(onClick = { ls.clear(); tick++ }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                    Text(stringResource(R.string.latency_reset))
                }
            }
        },
        confirmButton = { OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
    if (showLang) LanguageDialog(onLanguage) { showLang = false }
}

/** Shares a plain-text report (version, device, pen latency) through Android's share sheet. No personal data is included. */
fun shareDiagnostics(ctx: android.content.Context) {
    val ls = app.studiopaint.input.LatencyStats.global
    val ver = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    val text = buildString {
        appendLine("StudioPaint $ver")
        appendLine("Android ${android.os.Build.VERSION.SDK_INT}, ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        val dm = ctx.resources.displayMetrics
        appendLine("Screen ${dm.widthPixels}x${dm.heightPixels} px, density ${dm.density}")
        if (ls.count() > 0) appendLine("Pen latency (software side): median ${ls.percentile(50)} ms, p95 ${ls.percentile(95)} ms, ${ls.count()} samples")
        else appendLine("Pen latency: no samples yet")
    }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"; putExtra(android.content.Intent.EXTRA_SUBJECT, "StudioPaint diagnostics"); putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    ctx.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}
