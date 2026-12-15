package ir.mariaplayer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.mariaplayer.data.ListDisplayPrefs
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.LocalStrings

@Composable
fun ListDisplayOptionsDialog(
    prefs: ListDisplayPrefs,
    onChange: (ListDisplayPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.displayOptionsTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                DisplayToggleRow(
                    label = s.displayFullTextWrap,
                    checked = prefs.wrapText,
                    tag = "display_wrap_text_toggle",
                ) {
                    onChange(prefs.copy(wrapText = it))
                }
                DisplayToggleRow(
                    label = s.displayAlbumArt,
                    checked = prefs.showAlbumArt,
                    tag = "display_album_art_toggle",
                ) {
                    onChange(prefs.copy(showAlbumArt = it))
                }
                DisplayToggleRow(s.displayArtist, prefs.showArtist) {
                    onChange(prefs.copy(showArtist = it))
                }
                DisplayToggleRow(s.displayAlbum, prefs.showAlbum) {
                    onChange(prefs.copy(showAlbum = it))
                }
                DisplayToggleRow(s.displayFolder, prefs.showFolder) {
                    onChange(prefs.copy(showFolder = it))
                }
                DisplayToggleRow(s.displayDuration, prefs.showDuration) {
                    onChange(prefs.copy(showDuration = it))
                }
                DisplayToggleRow(s.displayFilename, prefs.showFilename) {
                    onChange(prefs.copy(showFilename = it))
                }
                DisplayToggleRow(s.displaySize, prefs.showSize) {
                    onChange(prefs.copy(showSize = it))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeLabel) }
        },
    )
}

@Composable
private fun DisplayToggleRow(
    label: String,
    checked: Boolean,
    tag: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val base = Modifier
        .fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(10.dp))
        .clickable { onCheckedChange(!checked) }
        .padding(horizontal = 6.dp, vertical = 4.dp)
    Row(
        if (tag != null) base.testTag(tag) else base,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun LanguagePickerDialog(
    currentLanguage: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.languageMenu, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                AppLanguage.entries.forEach { lang ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(lang) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = lang == currentLanguage,
                            onClick = { onSelect(lang) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            lang.nativeName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (lang == currentLanguage) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeLabel) }
        },
    )
}
