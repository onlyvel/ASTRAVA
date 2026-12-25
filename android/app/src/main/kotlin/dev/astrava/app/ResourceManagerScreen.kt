package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private val ResourceWhite = Color(0xFFF8F9FF)
private val ResourceSilver = Color(0xFFC1D3DB)
private val ResourceMuted = Color(0xFF8796A8)
private val ResourcePanel = Color(0xFF141F31)
private val ResourceRaised = Color(0xFF1A2940)
private val ResourceLine = Color(0xFF29394E)

@Composable
internal fun ResourceManagerScreen(resources: List<JSONObject>, importStatus: String, onImport: () -> Unit, onRefresh: () -> Unit) {
 Column(Modifier.fillMaxSize().background(ResourcePanel, RoundedCornerShape(15.dp)).border(1.dp, ResourceLine, RoundedCornerShape(15.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
   Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Text("Resource Library", color = ResourceWhite, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    Text("Manage packs stored in ASTRAVA private storage.", color = ResourceMuted, fontSize = 10.sp)
   }
   Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = ResourceRaised, contentColor = ResourceSilver)) { Text("REFRESH", fontSize = 9.sp) }
   Spacer(Modifier.width(8.dp))
   Button(onClick = onImport, colors = ButtonDefaults.buttonColors(containerColor = ResourceSilver, contentColor = Color(0xFF0B1221))) { Text("+ IMPORT .MCPACK", fontSize = 9.sp, fontWeight = FontWeight.Bold) }
  }
  Text(importStatus, color = ResourceMuted, fontSize = 9.sp)
  if (resources.isEmpty()) {
   Box(Modifier.fillMaxWidth().weight(1f).background(ResourceRaised, RoundedCornerShape(12.dp)).padding(20.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
     Text("No resource packs yet", color = ResourceWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
     Text("Import a valid .mcpack file to add it to your ASTRAVA library.", color = ResourceMuted, fontSize = 10.sp)
     Text("Only .mcpack is supported by the current import flow.", color = ResourceSilver, fontSize = 9.sp)
    }
   }
  } else {
   Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
    resources.forEach { item ->
     Row(Modifier.fillMaxWidth().background(ResourceRaised, RoundedCornerShape(9.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
       Text(item.optString("name", "Unnamed pack"), color = ResourceWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
       val version = item.optJSONArray("version")
       val versionText = if (version != null && version.length() >= 3) version.optInt(0).toString() + "." + version.optInt(1) + "." + version.optInt(2) else "Version unavailable"
       Text(item.optString("kind", "unknown") + " · v" + versionText, color = ResourceMuted, fontSize = 9.sp)
      }
      Text(if (item.optBoolean("enabled")) "ENABLED" else "DISABLED", color = ResourceSilver, fontSize = 8.sp, fontWeight = FontWeight.Bold)
     }
    }
   }
  }
  Text("Imported files remain in ASTRAVA storage. Minecraft folders are not modified.", color = ResourceMuted, fontSize = 8.sp)
 }
}
