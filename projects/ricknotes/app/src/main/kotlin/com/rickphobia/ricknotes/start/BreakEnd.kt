package com.rickphobia.ricknotes.start

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.rest.Breaks
import java.util.concurrent.CompletableFuture

/**
 * What to do with a wish that is ready to [start]. With time left of a break it asks first, and then the
 * study chat hears of its end before the Start: `told` ends once it has. A break that is over just ends.
 */
@Composable
internal fun rememberBreakEnd(
    breaks: Breaks<*>,
    start: (StartWish, told: CompletableFuture<*>) -> Unit,
): (StartWish) -> Unit {
    var asking by remember { mutableStateOf<StartWish?>(null) }
    asking?.let { wish ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.rest_end)) },
            confirmButton = {
                TextButton({
                    asking = null
                    start(wish, breaks.back())
                }) { Text(stringResource(R.string.rest_end_yes)) }
            },
            dismissButton = { TextButton({ asking = null }) { Text(stringResource(R.string.rest_end_no)) } },
        )
    }
    return { wish ->
        if (breaks.isRunning) {
            asking = wish
        } else {
            breaks.end()
            start(wish, CompletableFuture.completedFuture(Unit))
        }
    }
}
