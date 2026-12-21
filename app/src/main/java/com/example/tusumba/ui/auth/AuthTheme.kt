package com.example.tusumba.ui.auth

import androidx.compose.runtime.Composable
import com.example.tusumba.ui.theme.TusumbaTheme
import com.example.tusumba.ui.theme.tusumbaColorScheme

@Composable
internal fun authColorScheme() = tusumbaColorScheme()

@Composable
internal fun AuthTheme(content: @Composable () -> Unit) {
    TusumbaTheme(content = content)
}
