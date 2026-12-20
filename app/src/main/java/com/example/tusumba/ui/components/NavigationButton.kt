package com.example.tusumba.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.tusumba.R

@Composable
internal fun NavigationButton(onClick: () -> Unit, enabled: Boolean = true, close: Boolean = false) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = if (close) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(if (close) R.string.ui_close else R.string.auth_back),
        )
    }
}
