package com.gonobot.gonofiles

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.text.Spannable
import android.text.style.BackgroundColorSpan
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.media.MediaScannerConnection
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

object TextEditorOverlay {

    val TEXT_EXTENSIONS = setOf(
        "txt", "log", "md", "json", "xml", "html", "htm", "css", "js", "ts",
        "kt", "java", "py", "c", "cpp", "h", "sh", "bat", "ini", "cfg",
        "conf", "properties", "gradle", "yaml", "yml", "toml", "csv", "sql",
        "pro", "gitignore", "php"
    )

    private const val MAX_SAFE_BYTES = 2 * 1024 * 1024L // 2 MB cap to prevent OOM on huge logs

    fun isTextFile(file: File): Boolean {
        if (file.isDirectory) return false
        val ext = file.extension.lowercase(Locale.US)
        val name = file.name.lowercase(Locale.US)
        return ext in TEXT_EXTENSIONS || name in setOf("makefile", "dockerfile", "license", "readme")
    }

    fun open(activity: Activity, file: File, onSavedOrClosed: () -> Unit) {
        val rootView = activity.findViewById<ViewGroup>(android.R.id.content)
        if (rootView.findViewById<View>(R.id.editorRoot) != null) return

        if (file.length() > MAX_SAFE_BYTES) {
            Toast.makeText(
                activity,
                "File larger than 2 MB — opening with external app",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val initialText = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            Toast.makeText(activity, "Cannot read text file", Toast.LENGTH_SHORT).show()
            return
        }

        val editorView = activity.layoutInflater.inflate(R.layout.activity_editor, rootView, false)
        rootView.addView(editorView)

        val btnBack = editorView.findViewById<ImageView>(R.id.btnEditorBack)
        val titleTv = editorView.findViewById<TextView>(R.id.editorTitle)
        val metaTv = editorView.findViewById<TextView>(R.id.editorMeta)
        val btnFind = editorView.findViewById<TextView>(R.id.btnEditorFind)
        val btnWrap = editorView.findViewById<TextView>(R.id.btnEditorWrap)
        val btnSave = editorView.findViewById<TextView>(R.id.btnEditorSave)

        val searchBar = editorView.findViewById<LinearLayout>(R.id.editorSearchBar)
        val searchInput = editorView.findViewById<EditText>(R.id.editorSearchInput)
        val searchCountTv = editorView.findViewById<TextView>(R.id.editorSearchCount)
        val btnFindPrev = editorView.findViewById<TextView>(R.id.btnEditorFindPrev)
        val btnFindNext = editorView.findViewById<TextView>(R.id.btnEditorFindNext)
        val btnCloseSearch = editorView.findViewById<TextView>(R.id.btnEditorCloseSearch)

        val verticalScroll = editorView.findViewById<ScrollView>(R.id.editorVerticalScroll)
        val horizontalScroll = editorView.findViewById<android.widget.HorizontalScrollView>(R.id.editorHorizontalScroll)
        val lineNumbersTv = editorView.findViewById<TextView>(R.id.editorLineNumbers)
        val contentEt = editorView.findViewById<EditText>(R.id.editorContent)
        val btnUndo = editorView.findViewById<ImageView>(R.id.btnEditorUndo)
        val btnRedo = editorView.findViewById<ImageView>(R.id.btnEditorRedo)
        val symbolsContainer = editorView.findViewById<LinearLayout>(R.id.editorSymbolsContainer)

        val undoStack = ArrayDeque<Pair<String, Int>>()
        val redoStack = ArrayDeque<Pair<String, Int>>()
        var lastRecordedText = initialText
        var lastRecordedCursor = initialText.length
        var lastEditTimeMs = 0L
        var isApplyingHistory = false

        fun updateUndoRedoTint() {
            btnUndo.setColorFilter(if (undoStack.isNotEmpty()) Color.parseColor("#EFEFEF") else Color.parseColor("#666666"))
            btnRedo.setColorFilter(if (redoStack.isNotEmpty()) Color.parseColor("#EFEFEF") else Color.parseColor("#666666"))
        }
        updateUndoRedoTint()

        btnUndo.setOnClickListener {
            if (undoStack.isEmpty()) return@setOnClickListener
            val currentText = contentEt.text.toString()
            val currentCursor = contentEt.selectionStart.coerceIn(0, currentText.length)
            redoStack.addLast(currentText to currentCursor)
            val (prevText, prevCursor) = undoStack.removeLast()
            isApplyingHistory = true
            contentEt.setText(prevText)
            contentEt.setSelection(prevCursor.coerceIn(0, prevText.length))
            lastRecordedText = prevText
            lastRecordedCursor = prevCursor.coerceIn(0, prevText.length)
            isApplyingHistory = false
            updateUndoRedoTint()
        }

        btnRedo.setOnClickListener {
            if (redoStack.isEmpty()) return@setOnClickListener
            val currentText = contentEt.text.toString()
            val currentCursor = contentEt.selectionStart.coerceIn(0, currentText.length)
            undoStack.addLast(currentText to currentCursor)
            val (nextText, nextCursor) = redoStack.removeLast()
            isApplyingHistory = true
            contentEt.setText(nextText)
            contentEt.setSelection(nextCursor.coerceIn(0, nextText.length))
            lastRecordedText = nextText
            lastRecordedCursor = nextCursor.coerceIn(0, nextText.length)
            isApplyingHistory = false
            updateUndoRedoTint()
        }

        val density = activity.resources.displayMetrics.density
        val quickSymbols = listOf(
            "TAB" to "    ",
            "{" to "{", "}" to "}", "(" to "(", ")" to ")", "[" to "[", "]" to "]",
            "\"" to "\"", "'" to "'", "/" to "/", "\\" to "\\",
            "&" to "&", "|" to "|", "@" to "@", "#" to "#",
            "?" to "?", "!" to "!", "<" to "<", ">" to ">",
            "=" to "=", ";" to ";", ":" to ":", "_" to "_", "-" to "-"
        )
        for ((label, insertText) in quickSymbols) {
            val chip = TextView(activity).apply {
                text = label
                textSize = 12f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(Color.parseColor("#EFEFEF"))
                gravity = android.view.Gravity.CENTER
                minWidth = (30 * density).toInt()
                val hp = (8 * density).toInt()
                setPadding(hp, 0, hp, 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT
                )
                setOnClickListener {
                    val editable = contentEt.text
                    val start = contentEt.selectionStart.coerceAtLeast(0)
                    val end = contentEt.selectionEnd.coerceAtLeast(0)
                    val minPos = minOf(start, end)
                    val maxPos = maxOf(start, end)
                    contentEt.requestFocus()
                    editable.replace(minPos, maxPos, insertText)
                    contentEt.setSelection((minPos + insertText.length).coerceAtMost(editable.length))
                }
            }
            symbolsContainer.addView(chip)
        }

        val teal = Color.parseColor("#62B1B0")
        val gray = Color.parseColor("#BDBDBD")
        var savedSnapshot = initialText
        var isModified = false
        var wordWrapEnabled = true
        var lastLineCount = -1

        fun updateHeaderAndLines() {
            val currentText = contentEt.text.toString()
            isModified = (currentText != savedSnapshot)
            titleTv.text = if (isModified) "• ${file.name}" else file.name
            btnSave.setTextColor(if (isModified) teal else gray)

            val lines = contentEt.lineCount.coerceAtLeast(1)
            metaTv.text = "UTF-8 • $lines lines • ${currentText.length} chars"
            if (lines != lastLineCount) {
                lastLineCount = lines
                val sb = StringBuilder(lines * 4)
                for (i in 1..lines) {
                    if (i > 1) sb.append('\n')
                    sb.append(i)
                }
                lineNumbersTv.text = sb.toString()
            }
        }

        fun saveFile(): Boolean {
            return try {
                val textToSave = contentEt.text.toString()
                file.writeText(textToSave, Charsets.UTF_8)
                MediaScannerConnection.scanFile(activity, arrayOf(file.absolutePath), null, null)
                savedSnapshot = textToSave
                updateHeaderAndLines()
                Toast.makeText(activity, "Saved ${file.name}", Toast.LENGTH_SHORT).show()
                true
            } catch (e: Exception) {
                Toast.makeText(activity, "Failed to save (read-only storage?)", Toast.LENGTH_SHORT).show()
                false
            }
        }

        fun closeEditorImmediate() {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val focusedToken = editorView.findFocus()?.windowToken ?: editorView.windowToken
            imm?.hideSoftInputFromWindow(focusedToken, 0)
            contentEt.clearFocus()
            searchInput.clearFocus()
            rootView.removeView(editorView)
            onSavedOrClosed()
        }

        fun handleBackRequest() {
            if (!isModified) {
                closeEditorImmediate()
                return
            }
            val dlg = AlertDialog.Builder(activity, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Unsaved Changes")
            .setMessage("Save changes to ${file.name} before closing?")
            .setNeutralButton("Discard") { _, _ -> closeEditorImmediate() }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                if (saveFile()) closeEditorImmediate()
            }
            .create()
            dlg.setOnShowListener {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(teal)
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(gray)
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(Color.parseColor("#FF6B6B"))
            }
            dlg.show()
        }

        editorView.tag = Runnable { handleBackRequest() }

        contentEt.setText(initialText)
        contentEt.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (!isApplyingHistory) {
                        val newText = s?.toString() ?: ""
                        if (newText != lastRecordedText) {
                            val now = System.currentTimeMillis()
                            val deltaLen = kotlin.math.abs(newText.length - lastRecordedText.length)
                            if (undoStack.isEmpty() || now - lastEditTimeMs > 650L || deltaLen > 1) {
                                if (undoStack.size >= 60) undoStack.removeFirst()
                                undoStack.addLast(lastRecordedText to lastRecordedCursor)
                                redoStack.clear()
                                updateUndoRedoTint()
                            }
                            lastEditTimeMs = now
                            lastRecordedText = newText
                            lastRecordedCursor = contentEt.selectionStart.coerceIn(0, newText.length)
                        }
                    }
                    updateHeaderAndLines()
                }

        })
    
        contentEt.post { updateHeaderAndLines() }

        btnBack.setOnClickListener { handleBackRequest() }
        btnSave.setOnClickListener { saveFile() }

        btnWrap.setOnClickListener {
            wordWrapEnabled = !wordWrapEnabled
            horizontalScroll.isFillViewport = wordWrapEnabled

            val lp = contentEt.layoutParams
            if (wordWrapEnabled) {
                val viewportWidth = horizontalScroll.width.takeIf { it > 0 }
                ?: (editorView.width - lineNumbersTv.width).coerceAtLeast(100)
                lp.width = viewportWidth
                contentEt.maxWidth = viewportWidth
                contentEt.setHorizontallyScrolling(false)
                horizontalScroll.scrollTo(0, 0)
            } else {
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                contentEt.maxWidth = Int.MAX_VALUE
                contentEt.setHorizontallyScrolling(true)
            }
            contentEt.layoutParams = lp

            // Force EditText
            val selStart = contentEt.selectionStart.coerceAtLeast(0)
            val selEnd = contentEt.selectionEnd.coerceAtLeast(0)
            contentEt.text = contentEt.text
            contentEt.setSelection(
                selStart.coerceAtMost(contentEt.text.length),
                selEnd.coerceAtMost(contentEt.text.length)
            )

            btnWrap.setTextColor(if (wordWrapEnabled) teal else gray)
            contentEt.requestLayout()
            horizontalScroll.requestLayout()
            contentEt.post { updateHeaderAndLines() }
        }

        // Search in file with auto-scroll to matched line (without stealing search focus while typing)
        val matchPositions = mutableListOf<Int>()
        var currentMatchIdx = -1
        var activeHighlightSpan: BackgroundColorSpan? = null

        fun clearSearchHighlight() {
            activeHighlightSpan?.let { contentEt.text.removeSpan(it) }
            activeHighlightSpan = null
        }

        fun highlightAndScrollToMatch(index: Int, queryLen: Int, stealFocus: Boolean) {
            val editable = contentEt.text
            val pos = matchPositions[index]
            val end = (pos + queryLen).coerceAtMost(editable.length)

            clearSearchHighlight()
            val span = BackgroundColorSpan(Color.parseColor("#6662B1B0"))
            editable.setSpan(span, pos, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            activeHighlightSpan = span
            searchCountTv.text = "${index + 1}/${matchPositions.size}"

            if (stealFocus) {
                contentEt.requestFocus()
                contentEt.setSelection(pos, end)
            }

            contentEt.post {
                val layout = contentEt.layout ?: return@post
                val line = layout.getLineForOffset(pos)
                val targetY = (layout.getLineTop(line) - (verticalScroll.height / 3)).coerceAtLeast(0)
                verticalScroll.smoothScrollTo(0, targetY)
                if (!wordWrapEnabled) {
                    val targetX = (layout.getPrimaryHorizontal(pos).toInt() - (horizontalScroll.width / 4)).coerceAtLeast(0)
                    horizontalScroll.smoothScrollTo(targetX, 0)
                }
            }
        }

        fun refreshSearchMatches(jumpToFirst: Boolean) {
            matchPositions.clear()
            currentMatchIdx = -1
            clearSearchHighlight()
            val query = searchInput.text.toString()
            val fullText = contentEt.text.toString()
            if (query.isEmpty()) {
                searchCountTv.text = "0/0"
                return
            }
            var idx = fullText.indexOf(query, 0, ignoreCase = true)
            while (idx >= 0) {
                matchPositions.add(idx)
                idx = fullText.indexOf(query, idx + query.length.coerceAtLeast(1), ignoreCase = true)
            }
            if (matchPositions.isEmpty()) {
                searchCountTv.text = "0/0"
            } else if (jumpToFirst) {
                currentMatchIdx = 0
                highlightAndScrollToMatch(0, query.length, stealFocus = false)
            } else {
                searchCountTv.text = "0/${matchPositions.size}"
            }
        }

        fun stepMatch(delta: Int) {
            val query = searchInput.text.toString()
            if (query.isEmpty()) return
            if (matchPositions.isEmpty()) refreshSearchMatches(jumpToFirst = false)
            if (matchPositions.isEmpty()) {
                Toast.makeText(activity, "No matches", Toast.LENGTH_SHORT).show()
                return
            }
            currentMatchIdx = (currentMatchIdx + delta + matchPositions.size) % matchPositions.size
            highlightAndScrollToMatch(currentMatchIdx, query.length, stealFocus = true)
        }

        btnFind.setOnClickListener {
            if (searchBar.visibility == View.VISIBLE) {
                clearSearchHighlight()
                searchBar.visibility = View.GONE
            } else {
                searchBar.visibility = View.VISIBLE
                searchInput.requestFocus()
            }
        }

        btnCloseSearch.setOnClickListener {
            clearSearchHighlight()
            searchBar.visibility = View.GONE
            if (currentMatchIdx in matchPositions.indices) {
                val pos = matchPositions[currentMatchIdx]
                val end = (pos + searchInput.text.length).coerceAtMost(contentEt.text.length)
                contentEt.requestFocus()
                contentEt.setSelection(pos, end)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    refreshSearchMatches(jumpToFirst = true)
                }
        })

        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                stepMatch(1)
                true
            } else {
                false
            }
        }

        btnFindPrev.setOnClickListener { stepMatch(-1) }
        btnFindNext.setOnClickListener { stepMatch(1) }
    }
}
