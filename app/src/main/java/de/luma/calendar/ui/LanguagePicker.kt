package de.luma.calendar.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.luma.calendar.i18n.*

@Composable fun LanguagePicker(selected: AppLanguage, onChange: (AppLanguage) -> Unit) {
    val t = texts()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        AppLanguage.entries.forEachIndexed { index, language ->
            SegmentedButton(selected == language, { onChange(language) }, SegmentedButtonDefaults.itemShape(index, AppLanguage.entries.size), colors = switchColors(), icon = {}, label = { Text(if (language == AppLanguage.SYSTEM) t("System") else t(language.label), maxLines = 1, softWrap = false) })
        }
    }
}
