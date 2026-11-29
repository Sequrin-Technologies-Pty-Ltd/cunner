package com.sequrin.cunner

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// White, near-black text, one accent. Nothing decorative.
private val Ink = Color(0xFF1A1A1A)
private val Accent = Color(0xFF6B2D5C)
private val AccentSoft = Color(0xFFF1E4EE)
private val Line = Color(0xFFE2E2E2)
private val Muted = Color(0xFF6E6E6E)

private val Scheme = lightColorScheme(
    primary = Accent, onPrimary = Color.White, primaryContainer = AccentSoft, onPrimaryContainer = Ink,
    secondary = Accent, background = Color.White, onBackground = Ink, surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFF5F5F5), onSurfaceVariant = Muted, outline = Line,
)

const val PRIVACY_URL = "https://sequrin.com/cunner/privacy"

enum class Tab { Today, History, Settings }

@Composable
fun CunnerUi(store: Store, trigger: Trigger) {
    MaterialTheme(colorScheme = Scheme) {
        var unlocked by remember { mutableStateOf(!store.lockOn) }
        // the lock applies every time the app comes back from the background, not only on a cold start
        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
        androidx.compose.runtime.DisposableEffect(lifecycle) {
            val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP && store.lockOn) unlocked = false }
            lifecycle.lifecycle.addObserver(obs)
            onDispose { lifecycle.lifecycle.removeObserver(obs) }
        }
        val version = store.version.value  // read here so settings changes (onboarding, lock, contacts) recompose this
        if (!unlocked) { LockScreen(store) { unlocked = true }; return@MaterialTheme }
        if (!store.onboarded) { Onboarding(store); return@MaterialTheme }
        var tab by remember { mutableStateOf(Tab.Today) }
        var day by remember { mutableStateOf<LocalDate?>(null) }
        var contactsOpen by remember { mutableStateOf(false) }
        Scaffold(containerColor = Color.White, bottomBar = {
            if (day == null && !contactsOpen) NavigationBar(containerColor = Color.White) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(selected = tab == t, onClick = { tab = t }, label = { Text(t.name) },
                        icon = { Box(Modifier.size(6.dp).background(if (tab == t) Accent else Color.Transparent, CircleShape)) })
                }
            }
        }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when {
                    day != null -> DayScreen(store, day!!) { day = null }
                    contactsOpen -> ContactsScreen(store, trigger) { contactsOpen = false }
                    tab == Tab.Today -> TodayScreen(store) { day = it }
                    tab == Tab.History -> HistoryScreen(store)
                    else -> SettingsScreen(store, version) { contactsOpen = true }
                }
            }
        }
    }
}

@Composable private fun Title(text: String) = Text(text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
@Composable private fun Small(text: String, modifier: Modifier = Modifier) = Text(text, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = modifier)

// ---- Today: the cycle and the calendar ----

@Composable
fun TodayScreen(store: Store, open: (LocalDate) -> Unit) {
    val logs by store.logs
    val today = LocalDate.now()
    val cycles = remember(logs) { store.cycles(today) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), color = Muted, fontSize = 14.sp)
        val days = cycles.daysToNextPeriod
        val head = when {
            cycles.cycleDay == null -> "No periods logged yet"
            store.log(today).isPeriod -> "Period, day ${cycles.cycleDay}"
            days == null -> "Day ${cycles.cycleDay}"
            days < 0 -> "Period ${-days} ${if (days == -1) "day" else "days"} late"
            days == 0 -> "Period expected today"
            else -> "Day ${cycles.cycleDay} of your cycle"
        }
        Text(head, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        if (days != null && days > 0) Small("Next period expected in $days ${if (days == 1) "day" else "days"}, around ${cycles.nextPeriod!!.format(DateTimeFormatter.ofPattern("d MMMM"))}.")
        if (cycles.cycleDay == null) Small("Tap the days of your period on the calendar. Predictions start after your first logged period and settle after a few cycles.")
        cycles.fertileWindow?.let { w -> if (today in w) Small("Estimated fertile window. An estimate from your average cycle, not a method of contraception.", Modifier.padding(top = 4.dp)) }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { open(today) }, colors = ButtonDefaults.buttonColors(containerColor = Accent), shape = RoundedCornerShape(8.dp)) { Text("Log today") }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { month = month.minusMonths(1) }) { Text("‹", fontSize = 22.sp, color = Ink) }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            TextButton(onClick = { month = month.plusMonths(1) }) { Text("›", fontSize = 22.sp, color = Ink) }
        }
        MonthGrid(month, logs, cycles, today, open)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend(Accent, "Period")
            Legend(AccentSoft, "Predicted", border = true)
            Legend(Color.White, "Logged", dot = true)
        }
        Small("Tap a day to log it.", Modifier.padding(top = 8.dp))
    }
}

@Composable private fun Legend(color: Color, label: String, border: Boolean = false, dot: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(color, CircleShape).then(if (border) Modifier.border(1.dp, Accent, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
            if (dot) Box(Modifier.size(4.dp).background(Ink, CircleShape))
        }
        Spacer(Modifier.width(6.dp)); Small(label)
    }
}

@Composable
fun MonthGrid(month: YearMonth, logs: Map<LocalDate, DayLog>, cycles: Cycles, today: LocalDate, open: (LocalDate) -> Unit) {
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val predicted = remember(month, cycles) { cycles.predictedPeriodDays(first, month.atEndOfMonth()) }
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center, color = Muted, fontSize = 12.sp) }
    }
    val cells = lead + month.lengthOfMonth()
    for (row in 0 until (cells + 6) / 7) Row(Modifier.fillMaxWidth()) {
        for (col in 0 until 7) {
            val i = row * 7 + col - lead
            if (i < 0 || i >= month.lengthOfMonth()) { Spacer(Modifier.weight(1f)); continue }
            val d = first.plusDays(i.toLong())
            val log = logs[d]
            val period = log?.isPeriod == true
            val pred = !period && d in predicted && !d.isBefore(today)
            Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp)
                .background(if (period) Accent else if (pred) AccentSoft else Color.Transparent, CircleShape)
                .then(if (d == today) Modifier.border(1.5.dp, Ink, CircleShape) else Modifier)
                .clickable { open(d) }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${d.dayOfMonth}", color = if (period) Color.White else if (d.isAfter(today)) Muted else Ink, fontSize = 14.sp)
                    if (log != null && !period && !log.isEmpty) Box(Modifier.size(4.dp).background(Ink, CircleShape))
                }
            }
        }
    }
}

// ---- A day ----

@Composable
fun DayScreen(store: Store, date: LocalDate, back: () -> Unit) {
    var log by remember(date) { mutableStateOf(store.log(date)) }
    fun save(l: DayLog) { log = l; store.put(l) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = back, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("‹ Back", color = Ink) }
        Title(date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy")))
        Text("Flow", fontWeight = FontWeight.Medium)
        Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("None", "Light", "Medium", "Heavy").forEachIndexed { i, label ->
                FilterChip(selected = log.flow == i, onClick = { save(log.copy(flow = i)) }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Symptoms", fontWeight = FontWeight.Medium)
        Chips(Store.SYMPTOMS, log.symptoms) { s -> save(log.copy(symptoms = if (s in log.symptoms) log.symptoms - s else log.symptoms + s)) }
        Spacer(Modifier.height(12.dp))
        Text("Mood", fontWeight = FontWeight.Medium)
        Chips(Store.MOODS, setOfNotNull(log.mood.ifEmpty { null })) { m -> save(log.copy(mood = if (log.mood == m) "" else m)) }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(value = log.note, onValueChange = { save(log.copy(note = it.take(500))) }, label = { Text("Note") },
            modifier = Modifier.fillMaxWidth(), minLines = 2)
        if (!log.isEmpty) TextButton(onClick = { save(DayLog(date)) }, modifier = Modifier.padding(top = 8.dp)) { Text("Clear this day", color = Muted) }
    }
}

@Composable private fun Chips(all: List<String>, selected: Set<String>, toggle: (String) -> Unit) {
    all.chunked(3).forEach { row ->
        Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { FilterChip(selected = it in selected, onClick = { toggle(it) }, label = { Text(it) }) }
        }
    }
}

// ---- History ----

@Composable
fun HistoryScreen(store: Store) {
    val logs by store.logs
    val cycles = remember(logs) { store.cycles() }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Title("History")
        if (cycles.periods.isEmpty()) { Small("Your past periods and cycle lengths will appear here."); return }
        Row { Stat("Average cycle", "${cycles.averageCycle} days"); Spacer(Modifier.width(32.dp)); Stat("Average period", "${cycles.averagePeriod} days") }
        if (cycles.cycleLengths.size < 2) Small("Averages use the usual 28-day cycle until you have logged a few periods.", Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(16.dp)); HorizontalDivider(color = Line)
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
        LazyColumn {
            items(cycles.periods.asReversed().withIndex().toList()) { (ri, p) ->
                val idx = cycles.periods.size - 1 - ri
                val cycle = if (idx + 1 < cycles.periods.size) java.time.temporal.ChronoUnit.DAYS.between(p.start, cycles.periods[idx + 1].start).toInt() else null
                Column(Modifier.padding(vertical = 12.dp)) {
                    Text("${p.start.format(fmt)}  ·  ${p.length} ${if (p.length == 1) "day" else "days"}")
                    Small(if (cycle != null) "Cycle of $cycle days" else "Current cycle")
                }
                HorizontalDivider(color = Line)
            }
        }
    }
}

@Composable private fun Stat(label: String, value: String) = Column { Small(label); Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) }

// ---- Settings ----

@Composable
fun SettingsScreen(store: Store, version: Int, openContacts: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(store.holderName) }
    var pinDialog by remember { mutableStateOf(false) }
    var eraseDialog by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        store.remindersOn = granted; Reminders.schedule(ctx, granted)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Title("Settings")
        Text("Emergency call", fontWeight = FontWeight.Medium)
        Small("Press either volume button five times within three seconds while Cunner is open. The screen stays as it is, the phone vibrates once, and your contacts are phoned in order and told you have signalled distress. Cunner does nothing else: no location, no messages.")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = name, onValueChange = { name = it.take(60); store.holderName = it.take(60) }, label = { Text("Your name, as the call will say it") }, modifier = Modifier.fillMaxWidth())
        val n = store.contacts.size
        OutlinedButton(onClick = openContacts, modifier = Modifier.padding(top = 8.dp), shape = RoundedCornerShape(8.dp)) {
            Text(if (n == 0) "Add emergency contacts" else "Emergency contacts ($n)")
        }
        if (n == 0) Small("Without a contact, the volume buttons do nothing.", Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(24.dp)); HorizontalDivider(color = Line); Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Period reminder"); Small("A notification two days before the predicted period.") }
            Switch(checked = store.remindersOn, onCheckedChange = { on ->
                if (on && !androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled() && android.os.Build.VERSION.SDK_INT >= 33)
                    notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else { store.remindersOn = on; Reminders.schedule(ctx, on) }
            })
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("App lock"); Small(if (store.lockOn) "A PIN is asked for when the app opens." else "Ask for a PIN when the app opens.") }
            Switch(checked = store.lockOn, onCheckedChange = { on -> if (on) pinDialog = true else store.setPin(null) })
        }
        if (store.lockOn) {
            var noBiometrics by remember { mutableStateOf(false) }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Unlock with fingerprint or face")
                    Small(if (noBiometrics) "This phone has no fingerprint, face or screen lock set up." else "The PIN still works as a fallback.")
                }
                Switch(checked = store.biometricOn, onCheckedChange = { on ->
                    // Checked here, not just at unlock time, so the switch never claims something the phone cannot do.
                    if (on && !canUseBiometrics(ctx)) noBiometrics = true else { noBiometrics = false; store.biometricOn = on }
                })
            }
        }
        Spacer(Modifier.height(24.dp)); HorizontalDivider(color = Line); Spacer(Modifier.height(16.dp))
        Text("Your data", fontWeight = FontWeight.Medium)
        Small("Everything you log stays on this phone. Nothing is backed up or sent anywhere. Your contacts are sent to Cunner's server only when you trigger a call, and are deleted within two hours.")
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, store.export()), "Export"))
            }, shape = RoundedCornerShape(8.dp)) { Text("Export") }
            OutlinedButton(onClick = { eraseDialog = true }, shape = RoundedCornerShape(8.dp)) { Text("Erase everything") }
        }
        Spacer(Modifier.height(24.dp))
        Small("Cunner ${BuildConfig.VERSION_NAME}. Made by Sequrin Technologies. Source: github.com/Sequrin-Technologies-Pty-Ltd/cunner")
        TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(PRIVACY_URL))) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("Privacy policy", color = Accent, fontSize = 13.sp) }
    }
    if (pinDialog) PinDialog(onDone = { pin -> if (pin != null) store.setPin(pin); pinDialog = false })
    if (eraseDialog) AlertDialog(onDismissRequest = { eraseDialog = false }, title = { Text("Erase everything?") },
        text = { Text("All logged days, your contacts and settings on this phone are deleted. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { store.eraseAll(); eraseDialog = false }) { Text("Erase", color = Accent) } },
        dismissButton = { TextButton(onClick = { eraseDialog = false }) { Text("Cancel", color = Ink) } })
}

@Composable
fun PinDialog(onDone: (String?) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = { onDone(null) }, title = { Text("Set a PIN") }, text = {
        Column {
            OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN (4 to 8 digits)") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            OutlinedTextField(again, { again = it.filter(Char::isDigit).take(8) }, label = { Text("Again") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Small("If you forget it, the only way back in is to clear the app's data, which erases your logs.", Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton(enabled = pin.length >= 4 && pin == again, onClick = { onDone(pin) }) { Text("Set", color = Accent) } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel", color = Ink) } })
}

@Composable
fun LockScreen(store: Store, unlock: () -> Unit) {
    val ctx = LocalContext.current
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var wait by remember { mutableStateOf(store.pinWait()) }
    val biometrics = remember { store.biometricOn && canUseBiometrics(ctx) }
    if (biometrics) LaunchedEffect(Unit) { showBiometricPrompt(ctx, unlock) }  // the prompt opens by itself; the PIN field stays underneath
    if (wait > 0) LaunchedEffect(wait) { kotlinx.coroutines.delay(1000); wait = store.pinWait() }
    fun tryPin() {
        if (store.pinWait() > 0) { wait = store.pinWait(); return }
        if (store.checkPin(pin)) unlock() else { wrong = true; store.pinFailed(); wait = store.pinWait(); pin = "" }
    }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Cunner", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(8); wrong = false }, label = { Text("PIN") }, enabled = wait == 0L,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), isError = wrong,
            supportingText = { if (wait > 0) Text("Try again in ${(wait + 999) / 1000} s") else if (wrong) Text("Wrong PIN") })
        TextButton(enabled = wait == 0L && pin.length >= 4, onClick = { tryPin() }) { Text("Open", color = Accent) }
        if (biometrics) OutlinedButton(onClick = { showBiometricPrompt(ctx, unlock) }, modifier = Modifier.padding(top = 16.dp), shape = RoundedCornerShape(8.dp)) { Text("Use fingerprint or face") }
    }
}

// Weak biometrics (most face unlocks) or the phone's own screen lock. Strong-only would leave many phones with nothing.
private const val AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** True when the phone has something enrolled that the prompt can use right now. */
fun canUseBiometrics(ctx: Context) = BiometricManager.from(ctx).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

/** Opens the system prompt. Failure and cancel do nothing: the PIN field is the fallback. Needs a FragmentActivity (MainActivity is one). */
fun showBiometricPrompt(ctx: Context, onSuccess: () -> Unit) {
    var c: Context = ctx
    while (c is ContextWrapper && c !is FragmentActivity) c = c.baseContext
    val activity = c as? FragmentActivity ?: return
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
    }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Cunner").setSubtitle("Cancel to type your PIN instead.").setAllowedAuthenticators(AUTHENTICATORS).build())
}

// ---- Emergency contacts ----

@Composable
fun ContactsScreen(store: Store, trigger: Trigger, back: () -> Unit) {
    val ctx = LocalContext.current
    val version by store.version
    val contacts = remember(version) { store.contacts }
    var adding by remember { mutableStateOf(false) }
    var testDialog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = back, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("‹ Back", color = Ink) }
        Title("Emergency contacts")
        Small("Up to five people, phoned in this order. Each hears: \"This is an automated call from Cunner, for ${store.holderName.trim().ifEmpty { "you" }}, who has signalled that they are in distress. Press 1 to confirm you have this message.\" If nobody presses 1, the list is called a second time. Tell them to expect it.")
        Spacer(Modifier.height(12.dp))
        contacts.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Muted, modifier = Modifier.width(24.dp))
                Column(Modifier.weight(1f)) { Text(c.name); Small(Phone.pretty(c.phone)) }
                TextButton(enabled = i > 0, onClick = { store.contacts = contacts.toMutableList().apply { add(i - 1, removeAt(i)) } }) { Text("↑", color = if (i > 0) Ink else Line) }
                TextButton(onClick = { store.contacts = contacts.filterIndexed { j, _ -> j != i } }) { Text("Remove", color = Muted) }
            }
            HorizontalDivider(color = Line)
        }
        if (contacts.size < Store.MAX_CONTACTS) OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(top = 12.dp), shape = RoundedCornerShape(8.dp)) { Text("Add a contact") }
        Spacer(Modifier.height(24.dp))
        if (contacts.isNotEmpty()) {
            Text("Test call", fontWeight = FontWeight.Medium)
            Small("Phones your first contact once with a test message, so you both know what it sounds like. One test a day.")
            OutlinedButton(onClick = { testDialog = true }, modifier = Modifier.padding(top = 8.dp), shape = RoundedCornerShape(8.dp)) { Text("Place a test call to ${contacts[0].name}") }
        }
    }
    if (adding) ContactDialog(onDone = { c -> if (c != null) store.contacts = contacts + c; adding = false })
    if (testDialog) AlertDialog(onDismissRequest = { testDialog = false }, title = { Text("Place a test call?") },
        text = { Text("${contacts.firstOrNull()?.name ?: ""} will be phoned now with a test message.") },
        confirmButton = { TextButton(onClick = { testDialog = false; trigger.fire(test = true); Toast.makeText(ctx, "Test call requested", Toast.LENGTH_SHORT).show() }) { Text("Call", color = Accent) } },
        dismissButton = { TextButton(onClick = { testDialog = false }) { Text("Cancel", color = Ink) } })
}

@Composable
fun ContactDialog(onDone: (Contact?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    val normalised = Phone.normalise(phone)
    AlertDialog(onDismissRequest = { onDone(null) }, title = { Text("Add a contact") }, text = {
        Column {
            OutlinedTextField(name, { name = it.take(60) }, label = { Text("Name") })
            OutlinedTextField(phone, { phone = it }, label = { Text("Phone number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                isError = phone.isNotBlank() && normalised == null, supportingText = { if (phone.isNotBlank() && normalised == null) Text("Use 0XX XXX XXXX or +27...") })
        }
    }, confirmButton = { TextButton(enabled = name.isNotBlank() && normalised != null, onClick = { onDone(Contact(name.trim(), normalised!!)) }) { Text("Add", color = Accent) } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel", color = Ink) } })
}

// ---- First open ----

@Composable
fun Onboarding(store: Store) {
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text("Cunner", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        Text("A period tracker. Log your days, see your cycle and when the next period is expected. Everything stays on this phone.", lineHeight = 22.sp)
        Spacer(Modifier.height(16.dp))
        Text("It also has an emergency call. Press either volume button five times within three seconds while the app is open, and the people you choose are phoned and told you have signalled distress. The screen does not change; the phone vibrates once. Nothing else is sent, not even your location.", lineHeight = 22.sp)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Your name (for the call; optional)") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        Button(onClick = { store.holderName = name; store.onboarded = true }, colors = ButtonDefaults.buttonColors(containerColor = Accent), shape = RoundedCornerShape(8.dp)) { Text("Start") }
        Small("Add emergency contacts under Settings whenever you like.", Modifier.padding(top = 8.dp))
    }
}
