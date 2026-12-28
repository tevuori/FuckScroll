package cz.tevuori.fuckscroll

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var settings: AppSettings
    private lateinit var usageReader: UsageReader
    private var apps by mutableStateOf<List<LaunchableApp>>(emptyList())
    private var usageMillis by mutableStateOf<Long?>(null)
    private var usageAccessEnabled by mutableStateOf(false)
    private var accessibilityEnabled by mutableStateOf(false)
    private var selectedPackages by mutableStateOf<Set<String>>(emptySet())
    private var dailyLimitMinutes by mutableIntStateOf(AppSettings.DEFAULT_DAILY_LIMIT_MINUTES)
    private var dailyLimitInput by mutableStateOf(AppSettings.DEFAULT_DAILY_LIMIT_MINUTES.toString())
    private var negotiationStats by mutableStateOf(NegotiationStats())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        usageReader = UsageReader(this)
        apps = loadLaunchableApps()
        selectedPackages = settings.selectedPackages()
        dailyLimitMinutes = settings.dailyLimitMinutes()
        dailyLimitInput = dailyLimitMinutes.toString()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HomeScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        usageAccessEnabled = hasUsageAccess()
        accessibilityEnabled = isAccessibilityServiceEnabled()
        selectedPackages = settings.selectedPackages()
        dailyLimitMinutes = settings.dailyLimitMinutes()
        dailyLimitInput = dailyLimitMinutes.toString()
        refreshUsage()
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName,
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        val componentName = android.content.ComponentName(
            this,
            cz.tevuori.fuckscroll.blocker.BlockerAccessibilityService::class.java,
        ).flattenToString()
        return enabledServices.split(':').any { it.equals(componentName, ignoreCase = true) }
    }

    private fun loadLaunchableApps(): List<LaunchableApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return packageManager.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { resolveInfo ->
                val appPackage = resolveInfo.activityInfo?.packageName ?: return@mapNotNull null
                if (appPackage == packageName) return@mapNotNull null
                LaunchableApp(
                    packageName = appPackage,
                    label = resolveInfo.loadLabel(packageManager).toString(),
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private fun refreshUsage() {
        negotiationStats = settings.negotiationStats()
        if (!usageAccessEnabled) {
            usageMillis = null
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                usageReader.todayUsageMillis(settings.selectedPackages())
            }
            usageMillis = result
        }
    }

    @Composable
    private fun HomeScreen() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("FuckScroll", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                "Víc času na učení. Méně automatického scrollování.",
                style = MaterialTheme.typography.bodyLarge,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Co aplikace vidí", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "FuckScroll čte názvy vybraných aplikací a jejich dnešní souhrnný čas. " +
                            "Blokovací služba dostává změny aktivního okna, aby poznala právě otevřenou aplikaci. " +
                            "Nečte text ani obsah obrazovky, nepořizuje snímky a nic neposílá ze zařízení.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Dnešní limit", style = MaterialTheme.typography.titleLarge)
                    Text(
                        usageMillis?.let { "${formatDuration(it)} použito z ${dailyLimitMinutes} min" }
                            ?: "Povol Usage access pro zobrazení dnešního času.",
                    )
                    OutlinedTextField(
                        value = dailyLimitInput,
                        onValueChange = { input ->
                            if (input.all(Char::isDigit)) {
                                dailyLimitInput = input
                                input.toIntOrNull()?.let { minutes ->
                                    if (minutes in AppSettings.MIN_DAILY_LIMIT_MINUTES..AppSettings.MAX_DAILY_LIMIT_MINUTES) {
                                        dailyLimitMinutes = minutes
                                        settings.setDailyLimitMinutes(minutes)
                                    }
                                }
                            }
                        },
                        label = { Text("Limit v minutách") },
                        supportingText = { Text("Platí společně pro vybrané aplikace (1–720 min).") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    TextButton(onClick = ::refreshUsage) {
                        Text("Obnovit přehled")
                    }
                }
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Dnešní vyjednávání", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Navíc ${negotiationStats.extraMinutes} z ${Negotiator.DAILY_EXTRA_CAP_MINUTES} min " +
                            "· pokusů ${negotiationStats.attempts}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (negotiationStats.log.isEmpty()) {
                        Text("Zatím sis dnes nic nepřidal.", style = MaterialTheme.typography.bodySmall)
                    }
                    negotiationStats.log.forEach { entry ->
                        Text(entry, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            PermissionCard(
                title = "Přístup k používání aplikací",
                description = if (usageAccessEnabled) {
                    "Povolen — počítám pouze vybrané aplikace."
                } else {
                    "Potřebný pro denní součet času na vybraných aplikacích."
                },
                enabled = usageAccessEnabled,
                buttonLabel = "Nastavit Usage access",
                onClick = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            )
            PermissionCard(
                title = "Blokovací služba",
                description = if (accessibilityEnabled) {
                    "Aktivní — při dosažení limitu se zobrazí lokální Check In."
                } else {
                    "Systém zobrazí obrazovku Check In po otevření vybrané aplikace nad limitem."
                },
                enabled = accessibilityEnabled,
                buttonLabel = "Zapnout blocker",
                onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Vyber rozptylující aplikace", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Používání i výběr aplikací zůstávají v telefonu. Check In zatím běží lokálně bez AI.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    apps.forEach { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = app.packageName in selectedPackages,
                                onCheckedChange = { checked ->
                                    settings.setPackageSelected(app.packageName, checked)
                                    selectedPackages = settings.selectedPackages()
                                    refreshUsage()
                                },
                            )
                            Text(app.label, fontSize = 16.sp)
                        }
                    }
                }
            }

            Text(
                "Check In: pokud vyčerpáš limit, můžeš se vrátit k učení, napsat důvod a vyjednat si pár minut " +
                    "(čím víc žádostí, tím méně minut a delší čekání), nebo si dát rychlých 10 minut. " +
                    "Vyjednávání běží offline podle jednoduchých pravidel, bez AI. Počítadlo se nuluje o půlnoci.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    @Composable
    private fun PermissionCard(
        title: String,
        description: String,
        enabled: Boolean,
        buttonLabel: String,
        onClick: () -> Unit,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodyMedium)
                if (!enabled) Button(onClick = onClick) { Text(buttonLabel) }
            }
        }
    }

    private fun formatDuration(millis: Long): String {
        val minutes = millis / 60_000
        val hours = minutes / 60
        return if (hours > 0) "${hours} h ${minutes % 60} min" else "$minutes min"
    }
}

private data class LaunchableApp(
    val packageName: String,
    val label: String,
)
