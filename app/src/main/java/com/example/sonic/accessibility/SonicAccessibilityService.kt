package com.example.sonic.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.sonic.conditions.DetectedElement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.ArrayDeque
import kotlin.coroutines.resume

data class AccessibilityScreenSnapshot(
  val serviceConnected: Boolean = false,
  val foregroundPackage: String = "",
  val elements: List<DetectedElement> = emptyList(),
  val timestamp: Long = 0L
)

class SonicAccessibilityService : AccessibilityService() {

  companion object {
    @Volatile
    var instance: SonicAccessibilityService? = null
      private set

    private val _snapshotFlow = MutableStateFlow(AccessibilityScreenSnapshot())
    val snapshotFlow: StateFlow<AccessibilityScreenSnapshot> = _snapshotFlow.asStateFlow()

    fun isServiceConnected(): Boolean = instance != null
  }

  private var lastEventTimestamp: Long = 0L
  private var lastSignature: Int = 0

  override fun onServiceConnected() {
    super.onServiceConnected()
    instance = this
    _snapshotFlow.value = _snapshotFlow.value.copy(serviceConnected = true)
    refreshSnapshotNow()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val now = System.currentTimeMillis()
    val pkg = event.packageName?.toString().orEmpty()
    val sig = (pkg.hashCode() * 31) + event.eventType + (event.contentChangeTypes shl 4)
    if (sig == lastSignature && (now - lastEventTimestamp) < 25L) {
      return // Duplicate burst event filter
    }
    lastSignature = sig
    lastEventTimestamp = now
    refreshSnapshotNow(pkgOverride = pkg.takeIf { it.isNotEmpty() })
  }

  override fun onInterrupt() {
    _snapshotFlow.value = _snapshotFlow.value.copy(serviceConnected = false)
  }

  override fun onDestroy() {
    super.onDestroy()
    if (instance === this) instance = null
    _snapshotFlow.value = AccessibilityScreenSnapshot(serviceConnected = false)
  }

  fun refreshSnapshotNow(pkgOverride: String? = null): AccessibilityScreenSnapshot {
    val root = try {
      rootInActiveWindow
    } catch (_: Throwable) {
      null
    }
    val dm = resources.displayMetrics
    val screenW = dm.widthPixels.coerceAtLeast(1).toFloat()
    val screenH = dm.heightPixels.coerceAtLeast(1).toFloat()

    val pkg = root?.packageName?.toString() ?: pkgOverride ?: _snapshotFlow.value.foregroundPackage
    val elements = if (root != null) extractElements(root, screenW, screenH) else emptyList()
    val snap = AccessibilityScreenSnapshot(
      serviceConnected = true,
      foregroundPackage = pkg,
      elements = elements,
      timestamp = System.currentTimeMillis()
    )
    _snapshotFlow.value = snap
    return snap
  }

  private fun extractElements(
    root: AccessibilityNodeInfo,
    screenW: Float,
    screenH: Float
  ): List<DetectedElement> {
    val results = ArrayList<DetectedElement>(64)
    data class NodeEntry(val node: AccessibilityNodeInfo, val containerId: String, val depth: Int)

    val queue = ArrayDeque<NodeEntry>()
    queue.add(NodeEntry(root, "root", 0))
    val rect = Rect()
    var visited = 0

    while (queue.isNotEmpty() && visited < 450) {
      val (node, containerId, depth) = queue.removeFirst()
      visited++
      if (!node.isVisibleToUser) continue

      val clsName = node.className?.toString().orEmpty()
      val isContainer = clsName.contains("RecyclerView") ||
        clsName.contains("ListView") ||
        clsName.contains("CardView") ||
        (depth in 2..5 && node.childCount >= 2 && node.isClickable)
      val nextContainer = if (isContainer) {
        "${clsName.substringAfterLast('.')}_${System.identityHashCode(node)}"
      } else containerId

      val text = node.text?.toString()?.trim().orEmpty()
      val desc = node.contentDescription?.toString()?.trim().orEmpty()
      val combined = when {
        text.isNotEmpty() && desc.isNotEmpty() && text != desc -> "$text ($desc)"
        text.isNotEmpty() -> text
        else -> desc
      }

      if (combined.isNotEmpty()) {
        node.getBoundsInScreen(rect)
        if (rect.width() > 2 && rect.height() > 2) {
          results.add(
            DetectedElement(
              text = combined,
              leftNorm = (rect.left / screenW).coerceIn(0f, 1f),
              topNorm = (rect.top / screenH).coerceIn(0f, 1f),
              rightNorm = (rect.right / screenW).coerceIn(0f, 1f),
              bottomNorm = (rect.bottom / screenH).coerceIn(0f, 1f),
              containerId = nextContainer,
              source = "ACCESSIBILITY",
              clickable = node.isClickable || hasClickableAncestor(node),
              viewId = node.viewIdResourceName
            )
          )
        }
      }

      if (depth < 32) {
        for (i in 0 until node.childCount) {
          val child = node.getChild(i) ?: continue
          queue.add(NodeEntry(child, nextContainer, depth + 1))
        }
      }
    }
    return results
  }

  private fun hasClickableAncestor(node: AccessibilityNodeInfo): Boolean {
    var parent = node.parent
    var hops = 0
    while (parent != null && hops < 4) {
      if (parent.isClickable) return true
      parent = parent.parent
      hops++
    }
    return false
  }

  /**
   * Priority click method: Finds an AccessibilityNodeInfo matching targetText (or inside target bounds)
   * and invokes AccessibilityNodeInfo.ACTION_CLICK directly on the node or its clickable parent.
   */
  fun performAccessibilityNodeClick(
    targetText: String,
    preferredCenterXNorm: Float? = null,
    preferredCenterYNorm: Float? = null
  ): Boolean {
    val root = try {
      rootInActiveWindow
    } catch (_: Throwable) {
      null
    } ?: return false

    val dm = resources.displayMetrics
    val screenW = dm.widthPixels.coerceAtLeast(1).toFloat()
    val screenH = dm.heightPixels.coerceAtLeast(1).toFloat()

    val queue = ArrayDeque<AccessibilityNodeInfo>()
    queue.add(root)
    val rect = Rect()
    var bestNode: AccessibilityNodeInfo? = null
    var bestDist = Float.MAX_VALUE

    while (queue.isNotEmpty()) {
      val node = queue.removeFirst()
      if (!node.isVisibleToUser) continue
      val txt = node.text?.toString().orEmpty()
      val desc = node.contentDescription?.toString().orEmpty()
      val matches = targetText.isBlank() ||
        txt.contains(targetText, ignoreCase = true) ||
        desc.contains(targetText, ignoreCase = true)

      if (matches && (txt.isNotBlank() || desc.isNotBlank())) {
        node.getBoundsInScreen(rect)
        val cx = rect.exactCenterX() / screenW
        val cy = rect.exactCenterY() / screenH
        val dist = if (preferredCenterXNorm != null && preferredCenterYNorm != null) {
          val dx = cx - preferredCenterXNorm
          val dy = cy - preferredCenterYNorm
          dx * dx + dy * dy
        } else 0f
        if (dist < bestDist) {
          val clickableTarget = findClickableSelfOrAncestor(node)
          if (clickableTarget != null) {
            bestDist = dist
            bestNode = clickableTarget
          }
        }
      }

      for (i in 0 until node.childCount) {
        node.getChild(i)?.let { queue.add(it) }
      }
    }

    return bestNode?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
  }

  private fun findClickableSelfOrAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var cur: AccessibilityNodeInfo? = node
    var hops = 0
    while (cur != null && hops < 5) {
      if (cur.isClickable && cur.isEnabled) return cur
      cur = cur.parent
      hops++
    }
    return null
  }

  suspend fun performGestureTap(xPx: Float, yPx: Float, durationMs: Long = 50L): Boolean {
    val path = Path().apply {
      moveTo(xPx.coerceAtLeast(1f), yPx.coerceAtLeast(1f))
    }
    val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(10L, 1000L))
    val gesture = GestureDescription.Builder().addStroke(stroke).build()

    return suspendCancellableCoroutine { cont ->
      val dispatched = dispatchGesture(
        gesture,
        object : GestureResultCallback() {
          override fun onCompleted(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(true)
          }

          override fun onCancelled(gestureDescription: GestureDescription?) {
            if (cont.isActive) cont.resume(false)
          }
        },
        null
      )
      if (!dispatched && cont.isActive) {
        cont.resume(false)
      }
    }
  }
}
