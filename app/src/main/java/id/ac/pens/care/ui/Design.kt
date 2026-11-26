package id.ac.pens.care.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.ac.pens.care.R
import id.ac.pens.care.data.Condition
import id.ac.pens.care.data.Equipment
import id.ac.pens.care.data.Photos
import id.ac.pens.care.data.Report
import id.ac.pens.care.data.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val Navy = Color(0xFF112C50)
internal val Blue = Color(0xFF1265CE)
internal val Teal = Color(0xFF087D86)
internal val Green = Color(0xFF087C60)
internal val Amber = Color(0xFF925600)
internal val Red = Color(0xFFB52C3E)
internal val Muted = Color(0xFF4C6580)
internal val Canvas = Color(0xFFF4F8FC)
internal val Line = Color(0xFFDDE8F2)
internal val Ice = Color(0xFFE4F2FF)
internal val White = Color.White
internal val Shape = RoundedCornerShape(18.dp)
internal val FieldShape = RoundedCornerShape(12.dp)

@Composable
internal fun CareTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue, onPrimary = White, primaryContainer = Ice, onPrimaryContainer = Navy,
            secondary = Teal, background = Canvas, onBackground = Navy, surface = White,
            onSurface = Navy, onSurfaceVariant = Muted, outline = Color(0xFF748BA4),
            outlineVariant = Line, surfaceVariant = Ice, error = Red
        ),
        content = content
    )
}

@Composable
internal fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color(0xFF0E4878))) { append("PENS") }
                append(" ")
                withStyle(SpanStyle(color = Teal)) { append("CARE") }
            },
            fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.2.sp
        )
        Image(painterResource(R.drawable.brand_leaf), null, Modifier.size(29.dp))
    }
}

@Composable
internal fun PageHeader(title: String, onBack: () -> Unit, subtitle: String? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 3.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali", tint = Navy)
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun Panel(
    modifier: Modifier = Modifier,
    background: Color = White,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(), shape = Shape, color = background,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
internal fun Small(text: String, color: Color = Muted, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
internal fun Tag(text: String, tone: Color) {
    Surface(shape = RoundedCornerShape(50), color = tone.copy(alpha = 0.10f)) {
        Text(
            text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = tone,
            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold
        )
    }
}

internal fun Status.tone(): Color = when (this) {
    Status.SUBMITTED, Status.APPROVED -> Blue
    Status.REVIEW, Status.REPLACEMENT -> Amber
    Status.REPAIR -> Teal
    Status.COMPLETED -> Green
    Status.REJECTED -> Red
}

internal fun Condition.tone(): Color = when (this) {
    Condition.GOOD -> Green
    Condition.INSPECTION -> Amber
    Condition.DAMAGED -> Red
    Condition.REPAIR -> Blue
}

@Composable
internal fun IconTile(icon: ImageVector, tint: Color, size: Int = 38, background: Color = tint.copy(alpha = .10f)) {
    Box(
        Modifier.size(size.dp).background(background, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size((size / 2 + 2).dp), tint = tint)
    }
}

@Composable
internal fun EquipmentPhoto(item: Equipment?, modifier: Modifier = Modifier, load: ((Long) -> ByteArray?)? = null) {
    val image by produceState<ImageBitmap?>(null, item?.id, load) {
        value = null
        if (item != null && load != null) value = withContext(Dispatchers.IO) {
            try { load(item.id)?.let(Photos::thumbnail)?.asImageBitmap() } catch (_: java.io.IOException) { null }
        }
    }
    val resource = when (item?.imageKey) {
        "pruner" -> R.drawable.tool_pruner
        "hose" -> R.drawable.tool_hose
        "broom" -> R.drawable.tool_broom
        "ladder" -> R.drawable.tool_ladder
        else -> null
    }
    Box(modifier.clip(FieldShape).background(Ice), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap, "Foto peralatan", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (resource != null) Image(painterResource(resource), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Rounded.Build, null, tint = Blue)
    }
}

@Composable
internal fun Location(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.LocationOn, null, Modifier.size(14.dp), tint = Muted)
        Small(text)
    }
}

@Composable
internal fun ReportRow(report: Report, loadPhoto: (Long) -> ByteArray?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Shape).background(White).border(1.dp, Line, Shape)
            .clickable(onClick = onClick).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        ReportThumbnail(report, loadPhoto)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(report.equipmentName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Small(report.code)
            Location(report.location)
        }
        Column(horizontalAlignment = Alignment.End) {
            Tag(report.status.label, report.status.tone())
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Muted)
        }
    }
}

@Composable
private fun ReportThumbnail(report: Report, loadPhoto: (Long) -> ByteArray?) {
    val thumbnail by produceState<ImageBitmap?>(null, report.id, report.hasPhoto, loadPhoto) {
        value = null
        if (report.hasPhoto) {
            value = withContext(Dispatchers.IO) {
                try {
                    loadPhoto(report.id)?.let(Photos::thumbnail)?.asImageBitmap()
                } catch (_: java.io.IOException) {
                    null
                }
            }
        }
    }
    Box(Modifier.size(56.dp).clip(FieldShape).background(Ice), contentAlignment = Alignment.Center) {
        val image = thumbnail
        if (image != null) {
            Image(image, "Foto laporan ${report.equipmentName}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(Icons.Rounded.Build, null, tint = Blue)
        }
    }
}

@Composable
internal fun EmptyMessage(title: String, description: String, icon: ImageVector) {
    Panel {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconTile(icon, Blue, 48)
            Text(title, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(description, style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
        }
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
    .withZone(ZoneId.of("Asia/Jakarta"))

internal fun formattedDate(millis: Long): String = dateFormat.format(Instant.ofEpochMilli(millis)) + " WIB"
