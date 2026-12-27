package com.rickphobia.deskwidget

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import java.io.File
import java.io.IOException

/** One value in one file. [restored] is applied to what an earlier process left there. */
class Store<T>(
    context: Context,
    private val name: String,
    private val serializer: KSerializer<T>,
    private val empty: T,
    private val restored: (T) -> T = { it },
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))
    private val current = MutableStateFlow(read())
    val states = current.asStateFlow()
    val state get() = current.value

    private fun read(): T =
        try {
            if (file.baseFile.exists()) {
                restored(json.decodeFromString(serializer, file.readFully().decodeToString()))
            } else {
                empty
            }
        } catch (error: IOException) {
            Log.w(TAG, "$name unavailable: ${error.javaClass.simpleName}")
            empty
        } catch (error: SerializationException) {
            Log.w(TAG, "$name unreadable: ${error.javaClass.simpleName}")
            empty
        }

    @Synchronized
    fun update(change: (T) -> T) {
        val next = change(state)
        val bytes = json.encodeToString(serializer, next).encodeToByteArray()
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
            current.value = next
        } catch (error: IOException) {
            file.failWrite(stream)
            Log.e(TAG, "$name write failed")
            throw error
        }
    }

    @Synchronized
    fun forget() {
        file.delete()
        current.value = empty
    }
}
