package com.example.engine

import android.net.Uri
import org.mozilla.geckoview.GeckoSession

data class ContextMenuRequest(
    val tabId: String,
    val linkUrl: String?,
    val imageUrl: String?,
    val title: String?
)

data class SitePermissionRequest(
    val title: String,
    val host: String,
    val permissionLabel: String,
    val isPrivate: Boolean = false,
    val onDecision: (allow: Boolean, remember: Boolean) -> Unit
)

sealed interface WebPromptRequest {
    data class Alert(
        val title: String,
        val message: String,
        val onDismiss: () -> Unit
    ) : WebPromptRequest

    data class Confirm(
        val title: String,
        val message: String,
        val positiveLabel: String,
        val negativeLabel: String,
        val onResult: (Boolean) -> Unit
    ) : WebPromptRequest

    data class TextInput(
        val title: String,
        val message: String,
        val defaultValue: String,
        val onResult: (String?) -> Unit
    ) : WebPromptRequest

    data class Auth(
        val title: String,
        val message: String,
        val defaultUsername: String,
        val onlyPassword: Boolean,
        val onResult: (username: String?, password: String?) -> Unit
    ) : WebPromptRequest

    data class ChoiceOption(
        val id: String,
        val label: String,
        val selected: Boolean,
        val disabled: Boolean,
        val isHeader: Boolean
    )

    data class Choice(
        val title: String,
        val multiple: Boolean,
        val options: List<ChoiceOption>,
        val onResult: (Array<String>?) -> Unit
    ) : WebPromptRequest

    data class ColorPick(
        val title: String,
        val defaultColorHex: String,
        val onResult: (String?) -> Unit
    ) : WebPromptRequest

    data class DateTimePick(
        val title: String,
        val mode: Int,
        val defaultValue: String,
        val onResult: (String?) -> Unit
    ) : WebPromptRequest

    data class BeforeUnload(
        val onResult: (allowLeave: Boolean) -> Unit
    ) : WebPromptRequest
}

data class FileUploadRequest(
    val allowMultiple: Boolean,
    val mimeTypes: Array<String>,
    val onFilesChosen: (List<Uri>) -> Unit,
    val onCancelled: () -> Unit
)

data class AndroidPermRequest(
    val permissions: Array<String>,
    val onResult: (Boolean) -> Unit
)
