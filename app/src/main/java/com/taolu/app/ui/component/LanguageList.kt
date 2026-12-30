/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.junkfood.seal.R
import com.taolu.app.util.AppLanguages
import java.util.Locale

/** El idioma del celular y, debajo, los de la app. [onChoose] recibe null para el del celular. */
@Composable
internal fun LanguageList(onChoose: (Locale?) -> Unit, modifier: Modifier = Modifier) {
    val chosen = AppLanguages.chosen()

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        LanguageRow(
            name = stringResource(R.string.taolu_language_system),
            selected = chosen == null,
            onClick = { onChoose(null) },
        )
        AppLanguages.all.forEach { language ->
            LanguageRow(
                name = language.name,
                selected = chosen?.language == language.locale.language,
                onClick = { onChoose(language.locale) },
            )
        }
    }
}

@Composable
private fun LanguageRow(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(name)
    }
}
