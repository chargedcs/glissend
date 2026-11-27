package dev.glissend.sms

import android.content.Context
import android.net.Uri
import dev.glissend.ui.Conversation

internal object MmsSend {
    fun send(context: Context, address: String, text: String, photo: Uri?, replyThread: Long?, replySubscription: Int?): Conversation =
        error("MMS sending is unavailable in this build.")

    fun reconcile(context: Context) = Unit
}
