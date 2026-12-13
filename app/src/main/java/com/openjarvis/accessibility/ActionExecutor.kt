package com.openjarvis.accessibility

import com.openjarvis.agent.Action
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList

class ActionExecutor(private val service: JarvisAccessibilityService) {

    private val screenReader = ScreenReader(service)

    suspend fun execute(actions: List<Action>): ExecutionResult = withContext(Dispatchers.IO) {
        val results = CopyOnWriteArrayList<ActionResult>()

        for (action in actions) {
            val stepResult = executeStep(action)
            results.add(stepResult)

            if (!stepResult.success) {
                return@withContext ExecutionResult(
                    partialResults = results.toList(),
                    success = false,
                    errorMessage = stepResult.errorMessage
                )
            }

            delay(450)
        }

        ExecutionResult(
            partialResults = results.toList(),
            success = true,
            errorMessage = null
        )
    }

    suspend fun executeStep(action: Action): ActionResult {
        return when (action.action) {
            Action.OPEN_APP -> {
                val packageName = action.packageName
                val label = action.label

                if (!packageName.isNullOrBlank()) {
                    val ok = service.openAppByPackage(packageName)
                    if (ok) {
                        ActionResult(action, true, null)
                    } else if (!label.isNullOrBlank()) {
                        val fallbackOk = service.openAppByLabel(label)
                        ActionResult(action, fallbackOk, if (!fallbackOk) "App not found: $label" else null)
                    } else {
                        ActionResult(action, false, "App not installed: $packageName")
                    }
                } else if (!label.isNullOrBlank()) {
                    val success = service.openAppByLabel(label)
                    ActionResult(action, success, if (!success) "App not found: $label" else null)
                } else {
                    ActionResult(action, false, "No package or label provided")
                }
            }

            Action.TAP -> {
                val text = action.text
                if (!text.isNullOrBlank()) {
                    val success = service.tapByText(text)
                    ActionResult(action, success, if (!success) "Could not tap: $text" else null)
                } else {
                    ActionResult(action, false, "No text provided for tap")
                }
            }

            Action.TAP_COORDS -> {
                val x = action.x
                val y = action.y
                if (x != null && y != null) {
                    val success = service.tapCoords(x, y)
                    ActionResult(action, success, if (!success) "Could not tap ($x,$y)" else null)
                } else {
                    ActionResult(action, false, "Coordinates missing")
                }
            }

            Action.LONG_PRESS -> {
                val text = action.text
                if (!text.isNullOrBlank()) {
                    val success = service.longPressByText(text)
                    ActionResult(action, success, if (!success) "Could not long-press: $text" else null)
                } else {
                    ActionResult(action, false, "No text provided for long_press")
                }
            }

            Action.TYPE -> {
                val value = action.value
                if (value != null) {
                    val success = service.typeText(value, clearFirst = false)
                    ActionResult(action, success, if (!success) "No editable field focused to type into" else null)
                } else {
                    ActionResult(action, false, "No value provided for type")
                }
            }

            Action.CLEAR_TYPE -> {
                val value = action.value
                if (value != null) {
                    val success = service.typeText(value, clearFirst = true)
                    ActionResult(action, success, if (!success) "No editable field focused to clear and type" else null)
                } else {
                    ActionResult(action, false, "No value provided for clear_type")
                }
            }

            Action.SWIPE -> {
                val dir = action.direction ?: "up"
                val success = service.swipe(dir, action.distance ?: "medium")
                ActionResult(action, success, if (!success) "Swipe $dir failed" else null)
            }

            Action.SCROLL -> {
                val dir = action.direction ?: "down"
                val success = service.scroll(dir)
                ActionResult(action, success, if (!success) "Scroll $dir failed" else null)
            }

            Action.WAIT_FOR -> {
                val target = action.text.orEmpty()
                if (target.isBlank()) {
                    delay(action.timeoutMs.coerceIn(200L, 5000L))
                    ActionResult(action, true, null)
                } else {
                    val found = service.waitForText(target, action.timeoutMs.coerceIn(500L, 10000L))
                    ActionResult(action, found, if (!found) "Timed out waiting for '$target'" else null)
                }
            }

            Action.READ_SCREEN, Action.EXTRACT_TEXT -> {
                val text = screenReader.extractAllText()
                ActionResult(action, true, null, outputData = text)
            }

            Action.PRESS_BACK -> {
                val ok = service.pressBack()
                ActionResult(action, ok, if (!ok) "Back action failed" else null)
            }

            Action.PRESS_HOME -> {
                val ok = service.pressHome()
                ActionResult(action, ok, if (!ok) "Home action failed" else null)
            }

            Action.PRESS_RECENTS -> {
                val ok = service.pressRecents()
                ActionResult(action, ok, if (!ok) "Recents action failed" else null)
            }

            else -> {
                ActionResult(action, false, "Unsupported action: ${action.action}")
            }
        }
    }

    data class ActionResult(
        val action: Action,
        val success: Boolean,
        val errorMessage: String?,
        val outputData: String? = null
    )

    data class ExecutionResult(
        val partialResults: List<ActionResult>,
        val success: Boolean,
        val errorMessage: String?
    )
}