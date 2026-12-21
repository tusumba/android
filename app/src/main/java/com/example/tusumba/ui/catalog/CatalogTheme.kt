package com.example.tusumba.ui.catalog

import androidx.compose.runtime.Composable
import com.example.tusumba.ui.theme.TusumbaTheme
import com.example.tusumba.ui.theme.tusumbaColorScheme

@Composable
internal fun catalogColorScheme() = tusumbaColorScheme()

@Composable
internal fun CatalogTheme(content: @Composable () -> Unit) {
    TusumbaTheme(content = content)
}
