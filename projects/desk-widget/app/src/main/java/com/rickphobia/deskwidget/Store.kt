package com.rickphobia.deskwidget

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException

class Store(
    context: Context,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "state.json"))
    private val current = MutableStateFlow(read())
    val states = current.asStateFlow()
    val state get() = current.value

    private fun read(): State =
        try {
            if (file.baseFile.exists()) json.decodeFromString<State>(file.readFully().decodeToString()) else State()
        } catch (error: IOException) {
            Log.w(TAG, "State unavailable: ${error.javaClass.simpleName}")
            State()
        } catch (error: SerializationException) {
            Log.w(TAG, "State unreadable: ${error.javaClass.simpleName}")
            State()
        }

    @Synchronized
    fun update(change: (State) -> State) {
        val next = change(state)
        val bytes = json.encodeToString(next).encodeToByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
            current.value = next
        } catch (error: IOException) {
            file.failWrite(stream)
            Log.e(TAG, "State write failed")
            throw error
        }
    }

    @Synchronized
    fun forget() {
        file.delete()
        current.value = State()
    }
}
