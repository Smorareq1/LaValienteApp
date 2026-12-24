package gt.lavaliente.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import gt.lavaliente.app.R
import gt.lavaliente.app.data.Release
import gt.lavaliente.app.data.Updates.Step
import gt.lavaliente.app.ui.LocalContainer
import gt.lavaliente.app.ui.kit.BigButton
import gt.lavaliente.app.ui.kit.Glyph
import gt.lavaliente.app.ui.kit.QuietButton
import gt.lavaliente.app.ui.kit.Sheet
import gt.lavaliente.app.ui.live
import gt.lavaliente.app.ui.theme.Tone
import gt.lavaliente.app.ui.theme.Type

/** «Hay una versión nueva», con su botón. Baja, revisa y abre el instalador. */
@Composable
fun UpdateNote(release: Release, modifier: Modifier = Modifier) {
    val updates = LocalContainer.current.updates
    val step by updates.step.live(updates.step.value)
    val now = step
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Tone.CieloSoft).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(R.drawable.f_celular, Tone.Cielo, 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when (now) {
                        is Step.Downloading -> "Bajando la versión nueva"
                        is Step.Failed -> "No se pudo actualizar"
                        else -> "Hay una versión nueva"
                    },
                    style = Type.Strong,
                )
                Text(
                    when (now) {
                        is Step.Downloading -> "${(now.part * 100).toInt()} %. No cerrés la app."
                        is Step.Failed -> now.text
                        else -> release.notes ?: "No se borra nada de lo que tenés."
                    },
                    style = Type.Small, color = Tone.Gris, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            if (now !is Step.Downloading) {
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.height(50.dp).clip(CircleShape).background(Tone.Cielo).clickable(role = Role.Button) { updates.start() }.padding(horizontal = 18.dp),
                    Alignment.Center,
                ) { Text(if (now is Step.Failed) "Reintentar" else "Actualizar", style = Type.Strong, color = Tone.Blanco) }
            }
        }
        if (now is Step.Downloading) {
            Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(Tone.Blanco)) {
                Box(Modifier.fillMaxWidth(now.part).fillMaxHeight().clip(CircleShape).background(Tone.Cielo))
            }
        }
    }
}

/**
 * El permiso de Android para instalar, que se da una sola vez por teléfono.
 *
 * Vive por encima de todas las pantallas: al volver de los ajustes, la
 * actualización sigue sola desde donde se quedó.
 */
@Composable
fun UpdatePermission() {
    val updates = LocalContainer.current.updates
    val step by updates.step.live(updates.step.value)
    val context = LocalContext.current
    LifecycleResumeEffect(updates) {
        updates.back()
        onPauseOrDispose {}
    }
    if (step != Step.NeedsPermission) return
    Sheet("Falta un permiso", updates::forget) {
        Text("Android pregunta una sola vez si dejás que esta app se actualice.", style = Type.Body)
        Instruction("1", "Tocá «Dar permiso».")
        Instruction("2", "Encendé el interruptor de la pantalla que se abre.")
        Instruction("3", "Volvé con la flecha de atrás. Lo demás sigue solo.")
        BigButton("Dar permiso", {
            updates.goingForPermission()
            val mine = Uri.fromParts("package", context.packageName, null)
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, mine))
            } catch (_: ActivityNotFoundException) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, mine))
            }
        })
        QuietButton("Ahora no", updates::forget, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Instruction(number: String, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.width(38.dp).height(38.dp).clip(CircleShape).background(Tone.GrisSoft), Alignment.Center) { Text(number, style = Type.Strong) }
    Spacer(Modifier.width(12.dp))
    Text(text, style = Type.Body)
}
