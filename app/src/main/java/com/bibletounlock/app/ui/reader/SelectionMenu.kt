package com.bibletounlock.app.ui.reader

import android.content.ClipData
import android.graphics.Rect as ViewRect
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import com.bibletounlock.app.R
import com.bibletounlock.app.domain.Block
import com.bibletounlock.app.explain.ExplainPrompt
import com.bibletounlock.app.reading.PassageFinder
import com.bibletounlock.app.reading.SelectedPassage
import com.bibletounlock.app.reading.verses
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class SelectionActions(
    /** Null while the chatbot has no working key. */
    val onAsk: ((SelectedPassage) -> Unit)?,
    val onListen: (SelectedPassage) -> Unit,
    /** Opens the highlight and note sheet for a verse. */
    val onNote: (Int) -> Unit,
)

/** Where a block is drawn at the moment. */
class BlockPlacement {
    var layout: TextLayoutResult? = null
    var coordinates: LayoutCoordinates? = null

    /** Distance from a drawn character to a point on screen; huge for blocks scrolled out of the list. */
    fun distance(shownAt: Int, point: Offset): Float {
        val layout = layout ?: return Float.MAX_VALUE
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return Float.MAX_VALUE
        if (shownAt >= layout.layoutInput.text.length) return Float.MAX_VALUE
        val at = coordinates.localToRoot(layout.getBoundingBox(shownAt).topLeft)
        return abs(at.x - point.x) + abs(at.y - point.y)
    }
}

/**
 * Makes the scripture in [content] selectable, with this app's own menu. Compose reveals selected text only by copying it,
 * so the menu presses the built-in Copy and catches the result before it reaches the real clipboard.
 *
 * [content] receives a placement for each block, whether text is selected, and a wrapper for things that are not
 * scripture, which get the normal menus back.
 */
@Composable
fun ScripturePage(
    blocks: List<Block>,
    noteMarkers: Map<Int, String>,
    isCurrent: Boolean,
    actions: SelectionActions,
    content: @Composable (List<BlockPlacement>, isSelecting: () -> Boolean, unselectable: @Composable (@Composable () -> Unit) -> Unit) -> Unit,
) {
    val view = LocalView.current
    val clipboard = LocalClipboard.current
    val systemMenu = LocalTextContextMenuToolbarProvider.current
    val placements = remember(blocks) { blocks.map { BlockPlacement() } }
    val finder = remember(blocks, noteMarkers) { PassageFinder(blocks, noteMarkers) }
    val menu = remember(view, clipboard, finder) { SelectionMenu(view, clipboard, blocks, finder, placements) }
    val labels = SelectionMenu.Labels(
        copy = stringResource(android.R.string.copy),
        ask = stringResource(R.string.explain_ask, ExplainPrompt.NAME),
        listen = stringResource(R.string.reader_listen),
        note = stringResource(R.string.reader_select_note),
    )
    SideEffect {
        menu.labels = labels
        menu.actions = actions
    }
    LaunchedEffect(menu, isCurrent) { if (!isCurrent) menu.close() }

    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides menu, LocalClipboard provides menu.clipboard) {
        SelectionContainer {
            content(placements, { menu.isOpen }) { other ->
                CompositionLocalProvider(
                    LocalTextContextMenuToolbarProvider provides systemMenu, LocalClipboard provides clipboard,
                ) { DisableSelection(other) }
            }
        }
    }
}

private class SelectionMenu(
    private val view: View,
    private val system: Clipboard,
    private val blocks: List<Block>,
    private val finder: PassageFinder,
    private val placements: List<BlockPlacement>,
) : TextContextMenuProvider {
    class Labels(val copy: String, val ask: String, val listen: String, val note: String)

    lateinit var labels: Labels
    lateinit var actions: SelectionActions

    private var mode: ActionMode? = null
    private var bounds = Rect.Zero
    private var onSelected: ((String) -> Unit)? = null

    val isOpen get() = mode != null

    val clipboard = object : Clipboard {
        override val nativeClipboard get() = system.nativeClipboard
        override suspend fun getClipEntry() = system.getClipEntry()
        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            val text = clipEntry?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            val action = onSelected
            onSelected = null
            when {
                text == null -> system.setClipEntry(clipEntry)
                action != null -> action(text)
                // Ctrl+C on a keyboard, or Copy from the menu: without the verse numbers and footnote letters.
                else -> system.setClipEntry(ClipEntry(ClipData.newPlainText(null, passage(text)?.text ?: text)))
            }
        }
    }

    fun close() { mode?.finish() }

    private fun passage(selected: String): SelectedPassage? =
        finder.find(selected) { block, shownAt -> placements[block].distance(shownAt, bounds.topLeft) }

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) = coroutineScope {
        val closed = CompletableDeferred<Unit>()
        val session = object : TextContextMenuSession {
            override fun close() { closed.complete(Unit) }
        }
        fun currentBounds(): Rect =
            placements.firstNotNullOfOrNull { it.coordinates?.takeIf(LayoutCoordinates::isAttached) }
                ?.let { dataProvider.contentBounds(it.findRootCoordinates()) } ?: bounds

        bounds = currentBounds()
        val opened = view.startActionMode(Callback(dataProvider, session), ActionMode.TYPE_FLOATING)
        mode = opened
        val follow = launch {
            snapshotFlow { currentBounds() }.collect {
                bounds = it
                opened?.invalidateContentRect()
            }
        }
        try {
            closed.await()
        } finally {
            follow.cancel()
            if (mode === opened) mode = null
            opened?.finish()
        }
    }

    private inner class Callback(
        private val dataProvider: TextContextMenuDataProvider,
        private val session: TextContextMenuSession,
    ) : ActionMode.Callback2() {
        /** What other apps offer for selected text, such as Translate. */
        private val fromOtherApps = items().filter {
            it.key != TextContextMenuKeys.CopyKey && it.key != TextContextMenuKeys.SelectAllKey
        }

        private fun items() = dataProvider.data().components.filterIsInstance<TextContextMenuItem>()

        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val names = listOf(labels.copy, labels.ask, labels.listen, labels.note) + fromOtherApps.map { it.label }
            names.forEachIndexed { index, name ->
                val item = menu.add(Menu.NONE, index, index, name)
                item.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                // Android leaves items that are switched off out of this kind of menu.
                item.isEnabled = index != ASK || actions.onAsk != null
            }
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            when (item.itemId) {
                COPY -> takeSelection(null)
                ASK -> takeSelection { text -> actions.onAsk?.let { passage(text)?.let(it) } }
                LISTEN -> takeSelection { text -> passage(text)?.let(actions.onListen) }
                NOTE -> takeSelection { text -> passage(text)?.let(::firstVerse)?.let(actions.onNote) }
                else -> fromOtherApps.getOrNull(item.itemId - FIRST_OTHER)?.onClick?.invoke(session)
            }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = session.close()

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: ViewRect) = outRect.set(
            bounds.left.toInt(), bounds.top.toInt(), bounds.right.toInt(), bounds.bottom.toInt(),
        )

        /** The built-in Copy also clears the selection. */
        private fun takeSelection(action: ((String) -> Unit)?) {
            onSelected = action
            items().find { it.key == TextContextMenuKeys.CopyKey }?.onClick?.invoke(session) ?: session.close()
        }
    }

    /** A heading has no verse of its own, so its note goes on the verse that follows. */
    private fun firstVerse(passage: SelectedPassage): Int? =
        passage.verses?.first ?: blocks.drop(passage.start.block).firstNotNullOfOrNull { it.verses.firstOrNull() }

    private companion object {
        const val COPY = 0
        const val ASK = 1
        const val LISTEN = 2
        const val NOTE = 3
        const val FIRST_OTHER = 4
    }
}
