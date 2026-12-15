package com.dsh.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.app.runtime.DshService
import com.dsh.app.runtime.EnginePhase
import com.dsh.app.runtime.EngineSnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineBottomSheet(
    snapshot: EngineSnapshot,
    onDismiss: () -> Unit,
    onBuildDiagnostics: () -> String,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dsh_prefs", Context.MODE_PRIVATE) }
    var autostart by remember { mutableStateOf(prefs.getBoolean("autostart_on_boot", false)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = DshSurface,
        contentColor = DshText,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("本机引擎与诊断", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = DshText)
            Text(
                text = "状态：${snapshot.statusText}  ·  端口：127.0.0.1:${snapshot.port}",
                fontSize = 13.sp,
                color = DshSubtext,
            )

            snapshot.lastFailure?.let { fail ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DshSurfaceAlt, RoundedCornerShape(10.dp))
                        .border(1.dp, DshDanger.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        .padding(12.dp),
                ) {
                    Text(
                        "上次异常：${fail.kind.label} (exit=${fail.exitCode})",
                        color = DshDanger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(fail.summary, color = DshSubtext, fontSize = 12.sp)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val running = snapshot.phase == EnginePhase.RUNNING || snapshot.phase == EnginePhase.STARTING
                Button(
                    onClick = {
                        DshService.sendAction(
                            context,
                            if (running) DshService.ACTION_STOP else DshService.ACTION_START,
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) DshSurfaceAlt else DshAccent,
                        contentColor = if (running) DshDanger else DshBg,
                    ),
                ) {
                    Text(if (running) "停止" else "启动")
                }
                OutlinedButton(
                    onClick = { DshService.sendAction(context, DshService.ACTION_RESTART) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("重启", color = DshText)
                }
                OutlinedButton(
                    onClick = { DshService.sendAction(context, DshService.ACTION_START_SAFE) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("安全模式", color = DshWarn)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("开机自动启动本机引擎", fontSize = 14.sp, color = DshText)
                Switch(
                    checked = autostart,
                    onCheckedChange = { checked ->
                        autostart = checked
                        prefs.edit().putBoolean("autostart_on_boot", checked).apply()
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("脱敏运行日志（最近 ${snapshot.logs.size} 行）", fontSize = 13.sp, color = DshSubtext)
                OutlinedButton(onClick = {
                    val report = onBuildDiagnostics()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("dsh-diagnostics", report))
                    Toast.makeText(context, "已复制脱敏诊断信息", Toast.LENGTH_SHORT).show()
                }) {
                    Text("复制诊断", fontSize = 12.sp, color = DshAccent)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 240.dp)
                    .background(DshBg, RoundedCornerShape(10.dp))
                    .border(1.dp, DshBorder, RoundedCornerShape(10.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = if (snapshot.logs.isEmpty()) "(暂无日志)" else snapshot.logs.takeLast(80).joinToString("\n"),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = DshSubtext,
                )
            }
        }
    }
}
