package com.fsck.k9.ui.replytemplate

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.fsck.k9.ui.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore

/**
 * Reply templates in the composer: pick one to insert its text, or create, edit and delete templates.
 */
object ReplyTemplateDialogs {
    private const val PADDING_DP = 20
    private const val BODY_MIN_LINES = 4

    /** Shows the templates; picking one calls [onPicked] with its text. */
    @JvmStatic
    fun showPicker(context: Context, store: ReplyTemplateStore, onPicked: (String) -> Unit) {
        val templates = store.getTemplates()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.reply_templates_title)
            .setItems(templates.map { it.title }.toTypedArray()) { _, which ->
                onPicked(templates[which].body)
            }
            .setMessage(if (templates.isEmpty()) context.getString(R.string.reply_templates_empty) else null)
            .setPositiveButton(R.string.reply_templates_new) { _, _ ->
                showEditor(context, store, template = null) { showPicker(context, store, onPicked) }
            }
            .setNeutralButton(R.string.reply_templates_manage) { _, _ ->
                showManager(context, store) { showPicker(context, store, onPicked) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showManager(context: Context, store: ReplyTemplateStore, onDone: () -> Unit) {
        val templates = store.getTemplates()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.reply_templates_manage)
            .setItems(templates.map { it.title }.toTypedArray()) { _, which ->
                showEditor(context, store, templates[which], onDone)
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDone() }
            .show()
    }

    private fun showEditor(
        context: Context,
        store: ReplyTemplateStore,
        template: ReplyTemplate?,
        onDone: () -> Unit,
    ) {
        val titleInput = EditText(context).apply {
            setHint(R.string.reply_templates_field_title)
            setSingleLine()
            setText(template?.title.orEmpty())
        }
        val bodyInput = EditText(context).apply {
            setHint(R.string.reply_templates_field_body)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = BODY_MIN_LINES
            setText(template?.body.orEmpty())
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(if (template == null) R.string.reply_templates_new else R.string.reply_templates_edit)
            .setView(formLayout(context, titleInput, bodyInput))
            .setPositiveButton(R.string.reply_templates_save) { _, _ ->
                val title = titleInput.text.toString().trim()
                val body = bodyInput.text.toString()
                if (title.isNotEmpty() && body.isNotBlank()) {
                    store.save(ReplyTemplate(id = template?.id ?: store.newId(), title = title, body = body))
                }
                onDone()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> onDone() }

        if (template != null) {
            builder.setNeutralButton(R.string.reply_templates_delete) { _, _ ->
                store.delete(template.id)
                onDone()
            }
        }
        builder.show()
    }

    private fun formLayout(context: Context, vararg fields: EditText): LinearLayout {
        val padding = (PADDING_DP * context.resources.displayMetrics.density).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            fields.forEach { field ->
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                addView(field, params)
            }
        }
    }
}
