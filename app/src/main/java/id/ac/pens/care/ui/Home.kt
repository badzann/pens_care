package id.ac.pens.care.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.ac.pens.care.R
import id.ac.pens.care.data.CareAccessException
import id.ac.pens.care.data.AccountProfile
import id.ac.pens.care.data.CareSession
import id.ac.pens.care.data.CareSnapshot
import id.ac.pens.care.data.Role
import id.ac.pens.care.data.Status
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun PensLogo(width: androidx.compose.ui.unit.Dp) {
    BoxWithConstraints(Modifier.width(width), contentAlignment = Alignment.Center) {
        val markSize = maxWidth * 0.22f
        val wordmarkSize = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth * 0.125f).toSp() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(maxWidth * 0.04f)
        ) {
            Image(painterResource(R.drawable.pens_logo_mark), null, Modifier.size(markSize))
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append("PENS ")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = Teal))
                    append("CARE")
                    pop()
                },
                color = Color(0xFF052D60),
                fontSize = wordmarkSize,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
internal fun LoginScreen(
    cloudEnabled: Boolean,
    signIn: (String, String) -> CareSession,
    onLogin: (CareSession) -> Unit
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var signingIn by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val errorMessage = loginError

    fun login() {
        if (signingIn || username.isBlank() || password.isEmpty()) return
        val submittedName = username
        val submittedPassword = password
        signingIn = true
        loginError = null
        scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { signIn(submittedName, submittedPassword) }
                password = ""
                onLogin(session)
            } catch (error: CancellationException) {
                throw error
            } catch (error: CareAccessException) {
                loginError = error.userMessage
            } catch (error: Exception) {
                android.util.Log.e("PensCare", "Sign in failed", error)
                loginError = "Belum bisa masuk. Periksa koneksi dan coba lagi."
            } finally {
                signingIn = false
            }
        }
    }

    Surface(color = Canvas, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                Modifier.fillMaxWidth().clip(Shape)
                    .background(Brush.linearGradient(listOf(Color(0xFFD8ECFF), Color(0xFFE0F5F4))))
            ) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    PensLogo(240.dp)
                }
            }

            Panel {
                Text("Masuk", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = username, onValueChange = { username = it; loginError = null },
                    label = { Text(if (cloudEnabled) "Email" else "Nama pengguna atau email") }, singleLine = true,
                    enabled = !signingIn,
                    leadingIcon = { Icon(Icons.Rounded.Person, null) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (cloudEnabled) KeyboardType.Email else KeyboardType.Text,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier.fillMaxWidth(), shape = FieldShape
                )
                OutlinedTextField(
                    value = password, onValueChange = { password = it; loginError = null },
                    label = { Text("Kata sandi") }, singleLine = true, enabled = !signingIn, isError = loginError != null,
                    leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            enabled = !signingIn
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                                ),
                                contentDescription = if (showPassword) "Sembunyikan kata sandi" else "Tampilkan kata sandi"
                            )
                        }
                    },
                    supportingText = if (errorMessage != null) ({ Text(errorMessage) }) else null,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { login() }),
                    modifier = Modifier.fillMaxWidth(), shape = FieldShape
                )
                Button(
                    onClick = ::login, enabled = !signingIn && username.isNotBlank() && password.isNotEmpty(),
                    shape = FieldShape, modifier = Modifier.fillMaxWidth().heightIn(min = 49.dp)
                ) { Text(if (signingIn) "Sedang masuk…" else "Masuk", fontWeight = FontWeight.Bold) }
            }

            if (!cloudEnabled) Panel(background = Ice) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.Phone, Blue)
                    Column {
                        Section("Akun demo offline")
                        Small("Kata sandi kedua akun: ${Role.DEMO_PASSWORD}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Role.entries.forEach { demo ->
                        OutlinedButton(
                            onClick = { username = demo.username; password = Role.DEMO_PASSWORD; loginError = null },
                            enabled = !signingIn, shape = FieldShape, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) { Text(demo.title) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeScreen(
    role: Role, profile: AccountProfile, snapshot: CareSnapshot, loadPhoto: (Long) -> ByteArray?, onNew: () -> Unit, onEquipment: () -> Unit,
    onReports: (ReportFilter) -> Unit, onReport: (Long) -> Unit
) {
    val admin = role == Role.ADMIN
    val active = snapshot.reports.count { !it.status.isClosed }
    val review = snapshot.reports.count { it.status == Status.SUBMITTED || it.status == Status.REVIEW }
    val complete = snapshot.reports.count { it.status == Status.COMPLETED }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PensLogo(150.dp)

        Row(
            Modifier.fillMaxWidth().clip(Shape)
                .background(Brush.horizontalGradient(listOf(Color(0xFFE1F0FF), Color(0xFFDAECF9))))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProfileAvatar(profile.photo, 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Selamat Datang, ${profile.name}!",
                    fontWeight = FontWeight.Bold
                )
                Small(profile.email.ifBlank { "Akun demo: ${role.username}" })
            }
        }

        if (admin) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Laporan Aktif", active, Icons.AutoMirrored.Rounded.List, Blue, Modifier.weight(1f)) {
                onReports(ReportFilter.ACTIVE)
            }
            Metric("Perlu Ditinjau", review, Icons.Rounded.Search, Amber, Modifier.weight(1f)) {
                onReports(ReportFilter.REVIEW)
            }
            Metric("Selesai", complete, Icons.Rounded.CheckCircle, Green, Modifier.weight(1f)) {
                onReports(ReportFilter.COMPLETED)
            }
        }

        if (!admin) {
            ActionTile(
                "Laporkan Kerusakan", "Buat laporan alat yang rusak", Icons.Rounded.Add,
                Color(0xFF0858BE), Color(0xFF1269CF), onNew
            )
            ActionTile("Cek Kondisi Alat", "Lihat kondisi dan ketersediaan alat",
                Screwdriver, Color(0xFF00605C), Color(0xFF00766F), onEquipment)
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Section("Laporan Terbaru") }
            TextButton(onClick = { onReports(ReportFilter.ALL) }) { Text("Lihat semua laporan") }
        }
        if (snapshot.reports.isEmpty()) EmptyMessage("Belum ada laporan", "Laporan baru akan muncul di sini.", Icons.AutoMirrored.Rounded.List)
        snapshot.reports.take(3).forEach { report ->
            ReportRow(report, loadPhoto) { onReport(report.id) }
        }
    }
}

@Composable
private fun Metric(
    label: String, count: Int, icon: ImageVector, tone: Color, modifier: Modifier, onClick: () -> Unit
) {
    Column(
        modifier.clip(Shape).background(White).border(1.dp, Line, Shape).clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconTile(icon, tone, 32)
        Text(label, color = Navy, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(count.toString().padStart(2, '0'), fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = tone)
    }
}

@Composable
private fun ActionTile(
    title: String, subtitle: String, icon: ImageVector, start: Color, end: Color, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(Brush.horizontalGradient(listOf(start, end)))
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(37.dp).background(White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = start)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontWeight = FontWeight.Bold)
            Small(subtitle, White)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = White)
    }
}

@Composable
internal fun SettingsScreen(
    profile: AccountProfile, demoUsername: String, onEdit: () -> Unit,
    onAbout: () -> Unit, onFeedback: () -> Unit, onLogout: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Pengaturan", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ProfileAvatar(profile.photo, 112.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                profile.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                profile.email.ifBlank { "Nama pengguna: $demoUsername" },
                style = MaterialTheme.typography.bodyLarge,
                color = Muted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (profile.pendingEmail.isNotBlank()) {
                Text(
                    "Menunggu verifikasi: ${profile.pendingEmail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
            TextButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Edit Profil")
            }
        }
        SettingsMenu("Tentang Aplikasi", Icons.Rounded.Info, onAbout)
        SettingsMenu("Kritik dan Saran", Icons.AutoMirrored.Rounded.List, onFeedback)
        SettingsMenu("Keluar", Icons.AutoMirrored.Rounded.ExitToApp, onLogout)
    }
}

@Composable
private fun SettingsMenu(title: String, icon: ImageVector, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = FieldShape, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Icon(icon, null)
        Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
}

@Composable
internal fun AboutScreen(onBack: () -> Unit) {
    PageHeader("Tentang Aplikasi", onBack)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Brand()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tentang PENS CARE", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "PENS CARE merupakan aplikasi pelaporan kerusakan dan pelacakan perbaikan atau penggantian peralatan kebersihan dan pertamanan di Politeknik Elektronika Negeri Surabaya (PENS). Aplikasi ini dikembangkan untuk membantu petugas dan administrator dalam mengelola kondisi peralatan secara terstruktur dan terdokumentasi.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Section("Tujuan Aplikasi")
            for (purpose in listOf(
                "Mempermudah pelaporan kerusakan peralatan beserta dokumentasi foto.",
                "Memantau kondisi dan ketersediaan peralatan.",
                "Memantau proses perbaikan dan penggantian peralatan.",
                "Menyediakan riwayat pemeliharaan yang terpusat.",
                "Mendukung pengelolaan peralatan dan keselamatan kerja petugas."
            )) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = Blue)
                    Text(purpose, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Section("Tim Pengembang")
                Text("Kelompok 7 – Komunikasi Teknis", style = MaterialTheme.typography.bodyMedium)
                Small("Teknik Komputer PENS")
            }
            for ((name, nrp) in listOf(
                "Ahmad Haekal Badzan" to "3224600001",
                "Alifia Nur Fadila" to "3224600010",
                "Raihan Rasyad Rahatmono" to "3224600017",
                "Ranaka Damar Fatih Sandjaya" to "3224600038",
                "Khoiry Ilham Rahmawan" to "3224600041",
                "Egarda Kurniawan" to "3224600071",
                "Hafizh Fajar Noerrohman" to "3224600077",
                "Mikhail Rendy Athala" to "3224600081"
            )) {
                Column {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                    Small(nrp)
                }
            }
        }
    }
}
