package com.openjarvis.accessibility

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

class ScreenReader private constructor(
    private val serviceProvider: () -> JarvisAccessibilityService?
) {
    constructor(service: JarvisAccessibilityService) : this({ service })
    constructor(context: Context) : this({ JarvisAccessibilityService.instance })

    fun getActivePackageName(): String {
        val service = serviceProvider() ?: return ""
        return service.getCurrentPackageName()
    }

    fun extractAllText(): String {
        val service = serviceProvider() ?: return ""
        val rootNode = service.rootInActiveWindow ?: return ""
        val builder = StringBuilder()
        extractTextRecursive(rootNode, builder)
        rootNode.recycle()
        return builder.toString().trim()
    }

    fun extractStructuredUiSummary(maxElements: Int = 30): String {
        val service = serviceProvider() ?: return ""
        val rootNode = service.rootInActiveWindow ?: return ""
        val pkg = rootNode.packageName?.toString().orEmpty()
        val elements = mutableListOf<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)

        while (queue.isNotEmpty() && elements.size < maxElements) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val hint = node.hintText?.toString()?.trim().orEmpty()
                val label = text.ifBlank { desc }.ifBlank { hint }
                if (label.isNotBlank() || node.isClickable || node.isEditable) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    val flags = buildList {
                        if (node.isClickable) add("click")
                        if (node.isEditable) add("input")
                        if (node.isScrollable) add("scroll")
                    }.joinToString(",")
                    val displayLabel = label.ifBlank { node.className?.toString()?.substringAfterLast('.') ?: "View" }
                    elements.add("[$displayLabel | $flags | (${rect.centerX()},${rect.centerY()})]")
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
            if (node !== rootNode) {
                node.recycle()
            }
        }
        rootNode.recycle()

        return if (elements.isEmpty()) "" else "App: $pkg\nElements: ${elements.joinToString("; ")}"
    }

    private fun extractTextRecursive(node: AccessibilityNodeInfo, builder: StringBuilder) {
        val text = node.text
        if (!text.isNullOrBlank()) {
            builder.append(text).append(' ')
        }

        val contentDesc = node.contentDescription
        if (!contentDesc.isNullOrBlank()) {
            builder.append(contentDesc).append(' ')
        }

        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                extractTextRecursive(child, builder)
                child.recycle()
            }
        }
    }

    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        val service = serviceProvider() ?: return null
        val rootNode = service.rootInActiveWindow ?: return null
        val result = findNodeRecursive(rootNode, text)
        rootNode.recycle()
        return result
    }

    private fun findNodeRecursive(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val normalizedText = text.lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val nodeText = current.text?.toString()?.lowercase()
            val contentDesc = current.contentDescription?.toString()?.lowercase()

            if (nodeText?.contains(normalizedText) == true || contentDesc?.contains(normalizedText) == true) {
                return current
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
            if (current !== node) {
                current.recycle()
            }
        }
        return null
    }

    fun findNodeByHint(hint: String): AccessibilityNodeInfo? {
        val service = serviceProvider() ?: return null
        val rootNode = service.rootInActiveWindow ?: return null
        val result = findHintRecursive(rootNode, hint)
        rootNode.recycle()
        return result
    }

    private fun findHintRecursive(node: AccessibilityNodeInfo, hint: String): AccessibilityNodeInfo? {
        val normalizedHint = hint.lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(node)

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val hintInfo = current.hintText?.toString()?.lowercase()
            if (hintInfo?.contains(normalizedHint) == true) {
                return current
            }

            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
            if (current !== node) {
                current.recycle()
            }
        }
        return null
    }

    fun getFocusedNode(): AccessibilityNodeInfo? {
        val service = serviceProvider() ?: return null
        val rootNode = service.rootInActiveWindow ?: return null
        val focused = rootNode.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        rootNode.recycle()
        return focused
    }
}