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
    start: (StartWish, StartTarget, told: CompletableFuture<*>) -> Unit,
): (StartWish, StartTarget) -> Unit {
    var asking by remember { mutableStateOf<Pair<StartWish, StartTarget>?>(null) }
    asking?.let { (wish, target) ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.rest_end)) },
            confirmButton = {
                TextButton({
                    asking = null
                    start(wish, target, breaks.back())
                }) { Text(stringResource(R.string.rest_end_yes)) }
            },
            dismissButton = { TextButton({ asking = null }) { Text(stringResource(R.string.rest_end_no)) } },
        )
    }
    return { wish, target ->
        if (breaks.isRunning) {
            asking = wish to target
        } else {
            breaks.end()
            start(wish, target, CompletableFuture.completedFuture(Unit))
        }
    }
}
