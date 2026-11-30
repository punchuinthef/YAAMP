package com.punchuinthef.yaamp.artwork

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun Artwork(uri: Uri?, size: Int = 48, resolution: Int = 192, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(6.dp)) {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<Bitmap?>(null, uri, resolution) {
        value = null
        if (uri != null) value = ArtworkLoader.load(context, uri, resolution)
    }
    Box(Modifier.size(size.dp).clip(shape)
        .background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), contentDescription = null,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(androidx.compose.ui.res.painterResource(com.punchuinthef.yaamp.R.drawable.ic_disc_3), contentDescription = null, modifier = Modifier.size((size / 2).coerceIn(16, 80).dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

val SquircleArtworkShape = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w / 2, 0f)
    cubicTo(w * .92f, 0f, w, h * .08f, w, h / 2)
    cubicTo(w, h * .92f, w * .92f, h, w / 2, h)
    cubicTo(w * .08f, h, 0f, h * .92f, 0f, h / 2)
    cubicTo(0f, h * .08f, w * .08f, 0f, w / 2, 0f)
    close()
}
