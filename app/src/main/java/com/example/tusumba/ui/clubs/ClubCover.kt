package com.example.tusumba.ui.clubs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.runtime.Composable
import com.example.tusumba.R
import com.example.tusumba.ui.components.ContentCover

@Composable
internal fun ClubCover(photoUrl: String?, version: String, preview: ByteArray? = null) {
    ContentCover(
        photoUrl = photoUrl,
        version = version,
        preview = preview,
        icon = Icons.Outlined.Menu,
        defaultDescription = R.string.club_default_cover,
        photoDescription = R.string.club_photo,
        tagPrefix = "club",
    )
}
