package com.rickphobia.ricknotes.start

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.StartsList
import com.rickphobia.ricknotes.core.studyfolder.TreeNode

/** Asks [question] about [wish], and hands on the wish with the answer in it. */
@Composable
internal fun StartQuestionDialog(
    question: StartQuestion,
    wish: StartWish,
    list: StartsList,
    folders: List<TreeNode.Folder>,
    onAnswer: (StartWish?) -> Unit,
) {
    val cancel = { onAnswer(null) }
    when (question) {
        is StartQuestion.WhichFolder -> {
            val entry = question.entry
            val title =
                entry?.let { stringResource(R.string.start_which_folder, it.courseName) }
                    ?: stringResource(R.string.start_which_course)
            val picks = Picks(folders, { it.path }, { it.path }) { onAnswer(wish.copy(course = it.path)) }
            PickDialog(title, picks, cancel) {
                if (folders.isEmpty()) Text(stringResource(R.string.start_no_course))
                if (entry != null) Text(stringResource(R.string.start_which_folder_help, entry.title))
            }
        }

        is StartQuestion.WhichCourse -> {
            val picks = Picks(list.coursesToAsk, { it.id }, { it.name }) { onAnswer(wish.copy(courseId = it.id)) }
            PickDialog(stringResource(R.string.start_which_course_of), picks, cancel) {
                Text(stringResource(R.string.start_which_course_help, question.folder))
            }
        }

        is StartQuestion.Again -> {
            AlertDialog(
                onDismissRequest = cancel,
                title = { Text(stringResource(R.string.start_again)) },
                text = { Text(stringResource(R.string.start_again_help, ago(question.last))) },
                confirmButton = {
                    TextButton({ onAnswer(wish.copy(again = null)) }) { Text(stringResource(R.string.start_again_yes)) }
                },
                dismissButton = { TextButton(cancel) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

@Composable
private fun ago(last: LastStart): String {
    val seconds = ((System.currentTimeMillis() - last.timestamp) / MS_PER_SECOND).toInt().coerceAtLeast(1)
    val minutes = seconds / SECONDS_PER_MINUTE
    return if (minutes == 0) {
        pluralStringResource(R.plurals.start_seconds, seconds, seconds)
    } else {
        pluralStringResource(R.plurals.start_minutes, minutes, minutes)
    }
}

private const val MS_PER_SECOND = 1_000
private const val SECONDS_PER_MINUTE = 60
