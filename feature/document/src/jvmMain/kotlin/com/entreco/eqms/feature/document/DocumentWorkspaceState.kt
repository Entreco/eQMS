package com.entreco.eqms.feature.document

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.TextFieldValue
import com.entreco.eqms.feature.search.DocumentSearch
import kotlinx.coroutines.CoroutineScope

class DocumentNavigationController {
    internal var handler: ((() -> Unit) -> Unit)? = null
    fun request(action: () -> Unit) { handler?.invoke(action) ?: action() }
}
internal class DocumentTab(
    val key: Int,
    snapshot: DocumentSnapshot?,
    val historical: Boolean = false,
) {
    var snapshot by mutableStateOf(snapshot)
    val titleField = mutableStateOf(TextFieldValue(snapshot?.title.orEmpty()))
    val bodyField = mutableStateOf(TextFieldValue(snapshot?.body.orEmpty()))
    var title: String
        get() = titleField.value.text
        set(value) { titleField.value = TextFieldValue(value) }
    var body: String
        get() = bodyField.value.text
        set(value) { bodyField.value = TextFieldValue(value) }
    var metadataError by mutableStateOf<String?>(null)
    var page by mutableStateOf(snapshot?.page ?: DocumentPageSetup())
    val dirty get() = !historical && (
        title != snapshot?.title.orEmpty() || body != snapshot?.body.orEmpty() ||
            page != (snapshot?.page ?: DocumentPageSetup())
        )
    val editable get() = !historical && (snapshot == null || snapshot?.status == DocumentStatus.Draft)
    val scroll = ScrollState(0)
    val editorScroll = ScrollState(0)
    var viewMode by mutableStateOf(DocumentViewMode.Wysiwyg)
    val editor = WysiwygEditorState(this)
    val previewScroll = androidx.compose.foundation.lazy.LazyListState()
    var splitFraction by mutableFloatStateOf(0.5f)
    var rendered by mutableStateOf<RenderedDocument?>(null)
    var renderedTitle = ""
    var renderedBody = ""
    var renderedRevision: String? = null
    var renderedTemplate: TemplateSummary? = null

    /** Preview-only style choice; never saved with the document. */
    var previewTemplate by mutableStateOf<TemplateSummary?>(null)
    var renderRequestedAt = System.nanoTime()
    var reportedRendering: RenderedDocument? = null
    var error by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    var history by mutableStateOf<List<DocumentSnapshot>>(emptyList())
    var events by mutableStateOf<List<DocumentLifecycleEvent>>(emptyList())
    var historyLoading by mutableStateOf(false)
    var historyLoaded by mutableStateOf(false)
    var historyError by mutableStateOf<String?>(null)
    var historyGeneration = 0
    var difference by mutableStateOf<String?>(null)
    var older by mutableStateOf<DocumentSnapshot?>(null)
    var newer by mutableStateOf<DocumentSnapshot?>(null)
    // Programmatic insertion must be a separate undo step, not grouped with preceding typing.
    private val undoEdits = ArrayDeque<Pair<TextFieldValue, TextFieldValue>>()
    private val redoEdits = ArrayDeque<Pair<TextFieldValue, TextFieldValue>>()

    fun recordBodyEdit(before: TextFieldValue, after: TextFieldValue) {
        if (before.text == after.text) return
        undoEdits.addLast(before to after)
        redoEdits.clear()
        while (undoEdits.size > 100 || undoEdits.sumOf { (it.first.text.length.toLong() + it.second.text.length) * 2 } > 32L * 1024 * 1024) {
            undoEdits.removeFirst()
        }
    }

    fun undoBodyEdit(redo: Boolean = false) {
        if (!editable) return
        val source = if (redo) redoEdits else undoEdits
        val target = if (redo) undoEdits else redoEdits
        val edit = source.removeLastOrNull() ?: return
        if (body != (if (redo) edit.first.text else edit.second.text)) {
            undoEdits.clear()
            redoEdits.clear()
            message = "Undo history cleared after the document buffer changed outside the editor."
            return
        }
        bodyField.value = (if (redo) edit.second else edit.first).copy(composition = null)
        target.addLast(edit)
        renderRequestedAt = System.nanoTime()
        message = null
    }

    /** Replaces the whole buffer with [newBody] as one undoable edit; used by the WYSIWYG view. */
    fun applyBodyEdit(newBody: String) {
        val before = bodyField.value
        val after = before.copy(
            text = newBody,
            selection = androidx.compose.ui.text.TextRange(minOf(before.selection.end, newBody.length)),
            composition = null,
        )
        recordBodyEdit(before, after)
        bodyField.value = after
        renderRequestedAt = System.nanoTime()
        message = null
    }

    fun insertPageBreak() {
        if (!editable || viewMode == DocumentViewMode.Preview) return
        if (viewMode == DocumentViewMode.Wysiwyg) { editor.insertPageBreakBlock(); return }
        val before = bodyField.value
        val after = insertPageBreak(before)
        recordBodyEdit(before, after)
        bodyField.value = after
        renderRequestedAt = System.nanoTime()
        message = "Page break inserted. Only standalone top-level markers affect pagination; Save persists this edit."
    }
}

internal fun insertPageBreak(value: TextFieldValue): TextFieldValue {
    val caret = value.selection.end
    val before = value.text.substring(0, caret)
    val after = value.text.substring(caret)
    val newline = if ("\r\n" in value.text) "\r\n" else "\n"
    val prefix = if (before.isEmpty() || before.endsWith(newline + newline)) ""
        else if (before.endsWith(newline)) newline else newline + newline
    val suffix = if (after.startsWith(newline + newline)) ""
        else if (after.startsWith(newline)) newline else newline + newline
    val inserted = "$prefix<!-- pagebreak -->$suffix"
    return value.copy(
        text = before + inserted + after,
        selection = androidx.compose.ui.text.TextRange(caret + inserted.length),
        composition = null,
    )
}

internal class DocumentWorkspaceState(
    val project: String,
    private val capabilities: DocumentCapabilities,
    scope: CoroutineScope,
) {
    val search = DocumentSearch(project, capabilities, scope)
    val tabs = mutableStateListOf<DocumentTab>()
    var activeKey by mutableStateOf<Int?>(null)
    val active get() = tabs.firstOrNull { it.key == activeKey }
    var documents by mutableStateOf<List<DocumentSnapshot>>(emptyList())
    var documentsLoading by mutableStateOf(true)
        private set
    var documentsError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var pendingClose by mutableStateOf<List<DocumentTab>?>(null)
        private set
    private var afterClose: (() -> Unit)? = null
    private var nextKey = 0
    private var disposed = false
    private var documentsGeneration = 0
    private var refreshGeneration = 0
    val dirty get() = tabs.any { it.dirty }

    fun dispose() { disposed = true; search.dispose() }

    fun newDocument() {
        if (busy) return
        val tab = DocumentTab(++nextKey, null)
        tabs += tab
        activeKey = tab.key
    }

    fun openSnapshot(document: DocumentSnapshot, historical: Boolean = false): DocumentTab {
        val existing = tabs.firstOrNull {
            it.snapshot?.id == document.id && it.historical == historical &&
                (!historical || it.snapshot?.revision == document.revision)
        }
        val tab = existing ?: DocumentTab(++nextKey, document, historical).also { tabs += it }
        activeKey = tab.key
        return tab
    }

    suspend fun open(id: String, revision: String? = null) {
        if (busy) return
        val existing = tabs.firstOrNull {
            it.snapshot?.id == id && it.historical == (revision != null) &&
                (revision == null || it.snapshot?.revision == revision)
        }
        if (existing != null) { activeKey = existing.key; return }
        val selectedBefore = activeKey
        operation {
            val result = if (revision == null) capabilities.showLatestDocument(project, id)
                else capabilities.showDocument(project, id, revision)
            if (!disposed) result.fold(
                onSuccess = {
                    val currentSelection = activeKey
                    openSnapshot(it, revision != null)
                    if (currentSelection != selectedBefore) activeKey = currentSelection
                },
                onFailure = { error = it.message ?: "Could not open document." },
            )
        }
    }

    suspend fun refresh() {
        if (busy || disposed) return
        documentsLoading = true
        documentsError = null
        val request = ++refreshGeneration
        val generation = documentsGeneration
        try {
            capabilities.listDocuments(project).fold(
                onSuccess = { updated ->
                    if (!disposed && request == refreshGeneration && generation == documentsGeneration) {
                        documents = updated
                        tabs.filter { !it.historical }.forEach { tab ->
                            updated.firstOrNull { it.id == tab.snapshot?.id }?.let {
                                if (!tab.dirty) applySnapshot(tab, it)
                                else if (it.revision != tab.snapshot?.revision) {
                                    tab.error = "Saved document changed. Your edits are retained; reconcile them before reloading."
                                }
                            }
                        }
                    }
                },
                onFailure = {
                    if (!disposed && request == refreshGeneration && generation == documentsGeneration) {
                        documentsError = it.message ?: "Could not list documents."
                    }
                },
            )
        } finally {
            if (request == refreshGeneration) documentsLoading = false
        }
        if (!disposed) search.refresh()
    }

    suspend fun save(tab: DocumentTab): Boolean {
        if (busy || disposed || tab !in tabs) return false
        if (!tab.editable || tab.title.isBlank()) {
            tab.error = if (tab.title.isBlank()) "Document title is required." else "This document is read-only."
            activeKey = tab.key
            return false
        }
        val invalid = tab.metadataError ?: runCatching { tab.page.validate() }.exceptionOrNull()?.message
        if (invalid != null) {
            tab.error = "Metadata is invalid: $invalid"
            activeKey = tab.key
            return false
        }
        var saved = false
        operation {
            tab.error = null
            val before = tab.snapshot
            val result = if (before == null) capabilities.createDocument(project, tab.title, tab.body, tab.page)
                else capabilities.saveDocument(project, before.id, before.revision, tab.title, tab.body, tab.page)
            if (!disposed && tab in tabs) result.fold(
                onSuccess = {
                    applySnapshot(tab, it)
                    tab.message = if (before?.revision == it.revision) "No changes to save." else "Draft saved."
                    updateList(it)
                    search.refresh()
                    saved = true
                },
                onFailure = { tab.error = it.message ?: "Save failed. Your edits are still here."; activeKey = tab.key },
            )
        }
        return saved
    }

    suspend fun transition(tab: DocumentTab, target: DocumentStatus) {
        val previous = tab.snapshot ?: return
        if (busy || tab.dirty || tab.historical || tab !in tabs) return
        operation {
            tab.error = null
            capabilities.transitionDocument(project, previous, target).fold(
                onSuccess = {
                    if (!disposed && tab in tabs) {
                        applySnapshot(tab, it)
                        updateList(it)
                        tab.message = "Document is now ${it.status.label}."
                        search.refresh()
                    }
                },
                onFailure = { if (!disposed) tab.error = it.message ?: "Lifecycle action failed." },
            )
        }
    }

    /** Opens a new Draft revision of an Effective document; the tab then shows the editor. */
    suspend fun revise(tab: DocumentTab) {
        val previous = tab.snapshot ?: return
        if (busy || tab.dirty || tab.historical || tab !in tabs || previous.status != DocumentStatus.Effective) return
        operation {
            tab.error = null
            capabilities.reviseDocument(project, previous).fold(
                onSuccess = {
                    if (!disposed && tab in tabs) {
                        applySnapshot(tab, it)
                        tab.viewMode = DocumentViewMode.Wysiwyg
                        updateList(it)
                        tab.message = "New revision opened as Draft. The Effective revision stays in history."
                        search.refresh()
                    }
                },
                onFailure = { if (!disposed) tab.error = it.message ?: "Could not request a new revision." },
            )
        }
    }

    suspend fun loadHistory(tab: DocumentTab) {
        val document = tab.snapshot ?: return
        if (busy || disposed || tab !in tabs || tab.historyLoading) return
        tab.historyLoading = true
        tab.historyError = null
        tab.historyLoaded = false
        val request = ++tab.historyGeneration
        tab.history = emptyList()
        tab.events = emptyList()
        tab.difference = null
        tab.older = null
        tab.newer = null
        try {
            capabilities.documentHistorySnapshot(project, document.id).fold(
                onSuccess = { history ->
                    if (!disposed && tab in tabs && request == tab.historyGeneration) {
                        if (tab.snapshot?.revision != document.revision) {
                            tab.historyError = "Document changed while history was loading. Refresh history."
                        } else if (history.revisions.none { it.revision == document.revision }) {
                            tab.historyError = "The selected revision is no longer in verified history. Refresh the document."
                        } else {
                            tab.history = history.revisions
                            tab.events = history.lifecycleEvents
                            tab.older = history.revisions.lastOrNull()
                            tab.newer = history.revisions.firstOrNull()
                            tab.historyLoaded = true
                        }
                    }
                },
                onFailure = {
                    if (!disposed && tab in tabs && request == tab.historyGeneration) {
                        tab.historyError = it.message ?: "Could not load history."
                    }
                },
            )
        } finally {
            if (request == tab.historyGeneration) tab.historyLoading = false
        }
    }

    suspend fun compare(tab: DocumentTab) {
        val from = tab.older ?: return
        val to = tab.newer ?: return
        if (busy) return
        operation {
            tab.error = null
            tab.difference = null
            capabilities.documentDiff(project, to.id, from.revision, to.revision).fold(
                onSuccess = { if (!disposed && tab in tabs) tab.difference = it.ifEmpty { "No differences." } },
                onFailure = { if (!disposed) tab.error = it.message ?: "Could not compare revisions." },
            )
        }

    }

    suspend fun reload(tab: DocumentTab) {
        val document = tab.snapshot ?: return
        if (busy) return
        operation {
            capabilities.showLatestDocument(project, document.id).fold(
                onSuccess = { if (!disposed && tab in tabs) {
                    applySnapshot(tab, it)
                    updateList(it)
                } },
                onFailure = { if (!disposed) tab.error = it.message ?: "Could not reload document." },
            )
        }
    }

    fun requestClose(tab: DocumentTab) = requestNavigation(listOf(tab)) {
        val index = tabs.indexOf(tab)
        tabs.remove(tab)
        if (activeKey == tab.key) activeKey = tabs.getOrNull(index.coerceAtMost(tabs.lastIndex))?.key
    }

    fun requestNavigation(action: () -> Unit) = requestNavigation(tabs.toList(), action)

    fun requestTabNavigation(tab: DocumentTab, action: () -> Unit) = requestNavigation(listOf(tab), action)

    private fun requestNavigation(affected: List<DocumentTab>, action: () -> Unit) {
        if (busy || pendingClose != null) return
        val dirty = affected.filter { it.dirty }
        if (dirty.isEmpty()) action() else { pendingClose = dirty; afterClose = action }
    }

    fun cancelClose() { pendingClose = null; afterClose = null }

    fun discardAndContinue() {
        val action = afterClose
        cancelClose()
        action?.invoke()
    }

    suspend fun saveAndContinue() {
        val pending = pendingClose ?: return
        for (tab in pending) {
            if (!save(tab)) { cancelClose(); return }
        }
        discardAndContinue()
    }

    private fun applySnapshot(tab: DocumentTab, document: DocumentSnapshot) {
        tab.snapshot = document
        tab.error = null
        tab.message = null
        if (tab.title != document.title) tab.title = document.title
        if (tab.body != document.body) tab.body = document.body
        tab.page = document.page
        tab.history = emptyList()
        tab.events = emptyList()
        tab.historyGeneration++
        tab.historyLoading = false
        tab.historyLoaded = false
        tab.historyError = null
        tab.difference = null
    }

    private fun updateList(document: DocumentSnapshot) {
        documentsGeneration++
        documentsError = null
        documents = (documents.filterNot { it.id == document.id } + document).sortedBy { it.id }
    }

    private suspend fun operation(action: suspend () -> Unit) {
        if (busy || disposed) return
        busy = true
        error = null
        try { action() } finally { busy = false }
    }
}
