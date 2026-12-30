/*
 * Modified for Taolu (套路) - com.taolu.app.
 */
package com.taolu.app.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.taolu.app.ui.component.LanguageList
import com.taolu.app.ui.component.TaoluButton
import com.taolu.app.ui.component.TaoluCard
import com.taolu.app.util.AppLanguages

/** Lo primero que se ve al instalar: elegir el idioma. */
@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.taolu_welcome),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.taolu_welcome_language),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TaoluCard(modifier = Modifier.weight(1f, fill = false)) {
                LanguageList(
                    onChoose = { AppLanguages.choose(it) },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
            TaoluButton(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(stringResource(R.string.taolu_continue))
            }
        }
    }
}
