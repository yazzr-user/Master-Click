package com.example.sonic.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.sonic.automation.AutomationCoordinator
import com.example.sonic.core.AutomationRunState
import com.example.sonic.core.FloatingControlItem
import com.example.sonic.core.FloatingWidgetConfig
import com.example.sonic.core.FloatingWidgetShape
import com.example.sonic.core.TelemetrySnapshot
import kotlin.math.roundToInt

class FloatingControlOverlay(
  private val context: Context,
  private val coordinator: AutomationCoordinator,
  private val onSavePosition: (Int, Int) -> Unit,
  private val onToggleExpanded: (Boolean) -> Unit
) {
  private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
  private var rootView: LinearLayout? = null
  private var layoutParams: WindowManager.LayoutParams? = null
  private var currentConfig = FloatingWidgetConfig()
  private var currentTelemetry = TelemetrySnapshot()

  val isShowing: Boolean get() = rootView != null

  @SuppressLint("ClickableViewAccessibility")
  fun showOrUpdate(config: FloatingWidgetConfig, telemetry: TelemetrySnapshot) {
    currentConfig = config
    currentTelemetry = telemetry

    if (!config.enabled || !Settings.canDrawOverlays(context)) {
      hide()
      return
    }

    if (rootView == null) {
      val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
      } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
      }
      val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        type,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
      ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = config.posX
        y = config.posY
      }
      val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
      }
      layoutParams = lp
      rootView = container
      rebuildContents(container)
      try {
        windowManager.addView(container, lp)
      } catch (_: Throwable) {
        rootView = null
        layoutParams = null
      }
    } else {
      rootView?.let { rebuildContents(it) }
      layoutParams?.let { lp ->
        try {
          windowManager.updateViewLayout(rootView, lp)
        } catch (_: Throwable) {}
      }
    }
  }

  fun hide() {
    rootView?.let { view ->
      try {
        windowManager.removeView(view)
      } catch (_: Throwable) {}
    }
    rootView = null
    layoutParams = null
  }

  @SuppressLint("ClickableViewAccessibility")
  private fun rebuildContents(container: LinearLayout) {
    container.removeAllViews()
    val scale = currentConfig.sizeScale.coerceIn(0.75f, 1.45f)
    val pad = dp(10 * scale)
    container.setPadding(pad, pad, pad, pad)
    container.alpha = currentConfig.opacity.coerceIn(0.35f, 1.0f)

    val cornerPx = when (currentConfig.shape) {
      FloatingWidgetShape.PILL -> dp(28 * scale).toFloat()
      FloatingWidgetShape.ROUNDED_PANEL -> dp(16 * scale).toFloat()
      FloatingWidgetShape.CIRCLE -> dp(90 * scale).toFloat()
      FloatingWidgetShape.SQUARE -> dp(4 * scale).toFloat()
    }
    val bg = GradientDrawable().apply {
      setColor(currentConfig.colorHex.toInt())
      cornerRadius = cornerPx
      setStroke(dp(1.5f), currentConfig.accentHex.toInt())
    }
    container.background = bg

    // Drag Header
    val header = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    val iconGlyph = when (currentConfig.iconVariant) {
      1 -> "⌖"
      2 -> "◈"
      else -> "⚡"
    }
    val titleTv = TextView(context).apply {
      text = "$iconGlyph SONIC"
      setTextColor(currentConfig.accentHex.toInt())
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale)
      typeface = Typeface.DEFAULT_BOLD
      setPadding(0, 0, dp(8), 0)
    }
    val expandBtn = Button(context).apply {
      text = if (currentConfig.expanded) "−" else "+"
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale)
      minWidth = dp(32 * scale)
      minimumWidth = dp(32 * scale)
      minHeight = dp(30 * scale)
      minimumHeight = dp(30 * scale)
      setPadding(dp(6), 0, dp(6), 0)
      background = chipDrawable(0xFF1E293B.toInt(), dp(8).toFloat())
      setOnClickListener {
        onToggleExpanded(!currentConfig.expanded)
      }
    }
    header.addView(titleTv)
    header.addView(expandBtn)
    attachDragListener(header)
    container.addView(header)

    if (!currentConfig.expanded) {
      // Compact mode still offers immediate Emergency STOP tap
      if (FloatingControlItem.EMERGENCY_STOP in currentConfig.visibleControls) {
        container.addView(makeActionButton("STOP", 0xFFEF4444.toInt(), Color.WHITE, scale) {
          coordinator.emergencyStop()
        }.apply {
          (layoutParams as? LinearLayout.LayoutParams)?.topMargin = dp(6)
        })
      }
      return
    }

    val visible = currentConfig.visibleControls

    if (FloatingControlItem.PROFILE_BADGE in visible) {
      container.addView(infoText("${currentTelemetry.activeProfileName}", Color.WHITE, 11.5f * scale, true))
    }
    if (FloatingControlItem.DETECTION_STATUS in visible) {
      val stateColor = when (currentTelemetry.runState) {
        AutomationRunState.RUNNING -> 0xFF00E676.toInt()
        AutomationRunState.PAUSED -> 0xFFFBBF24.toInt()
        AutomationRunState.EMERGENCY_STOPPED -> 0xFFEF4444.toInt()
        else -> 0xFF94A3B8.toInt()
      }
      container.addView(infoText("${currentTelemetry.runState.label} • ${currentTelemetry.activeDetectionMode.shortName}", stateColor, 10.5f * scale))
    }
    if (FloatingControlItem.OCR_INTERVAL in visible) {
      container.addView(infoText("OCR: req ${currentTelemetry.requestedIntervalMs}ms | act ${currentTelemetry.actualAchievedIntervalMs}ms", 0xFFCBD5E1.toInt(), 10f * scale))
    }
    if (FloatingControlItem.LAST_TEXT in visible) {
      val snippet = currentTelemetry.lastDetectedText.ifBlank { "Waiting text..." }
      container.addView(infoText("Text: $snippet", 0xFF94A3B8.toInt(), 10f * scale))
    }

    // Pending consequential action confirmation right inside the overlay
    currentTelemetry.pendingConfirmation?.let { pending ->
      container.addView(infoText("Confirm: ${pending.actionName}?", 0xFFFACC15.toInt(), 11f * scale, true))
      val confirmRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
      confirmRow.addView(makeActionButton("ALLOW", 0xFF00E676.toInt(), 0xFF06120B.toInt(), scale) {
        coordinator.approvePendingConfirmation()
      })
      confirmRow.addView(makeActionButton("DENY", 0xFF475569.toInt(), Color.WHITE, scale) {
        coordinator.rejectPendingConfirmation()
      })
      container.addView(confirmRow)
    }

    val row1 = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(0, dp(6), 0, 0)
    }
    if (FloatingControlItem.MASTER_TOGGLE in visible) {
      val on = currentTelemetry.masterSwitchOn
      row1.addView(
        makeActionButton(
          if (on) "MASTER ON" else "MASTER OFF",
          if (on) 0xFF00E676.toInt() else 0xFF334155.toInt(),
          if (on) 0xFF06120B.toInt() else Color.WHITE,
          scale
        ) {
          coordinator.setMasterSwitch(!on)
        }
      )
    }
    if (FloatingControlItem.START_STOP in visible) {
      val running = currentTelemetry.runState == AutomationRunState.RUNNING || currentTelemetry.runState == AutomationRunState.IDLE_ARMED
      row1.addView(
        makeActionButton(
          if (running) "STOP" else "START",
          currentConfig.accentHex.toInt(),
          0xFF06121A.toInt(),
          scale
        ) {
          if (running) coordinator.setMasterSwitch(false) else coordinator.startAutomationLoop()
        }
      )
    }
    if (row1.childCount > 0) container.addView(row1)

    val row2 = LinearLayout(context).apply {
      orientation = LinearLayout.HORIZONTAL
      setPadding(0, dp(4), 0, 0)
    }
    if (FloatingControlItem.PAUSE_RESUME in visible) {
      val paused = currentTelemetry.runState == AutomationRunState.PAUSED
      row2.addView(
        makeActionButton(
          if (paused) "RESUME" else "PAUSE",
          0xFF334155.toInt(),
          Color.WHITE,
          scale
        ) {
          if (paused) coordinator.resumeAutomation() else coordinator.pauseAutomation()
        }
      )
    }
    if (FloatingControlItem.EMERGENCY_STOP in visible) {
      row2.addView(
        makeActionButton("E-STOP", 0xFFDC2626.toInt(), Color.WHITE, scale) {
          coordinator.emergencyStop()
        }
      )
    }
    if (row2.childCount > 0) container.addView(row2)
  }

  private fun infoText(label: String, color: Int, sp: Float, bold: Boolean = false): TextView {
    return TextView(context).apply {
      text = label
      setTextColor(color)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
      if (bold) typeface = Typeface.DEFAULT_BOLD
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      maxWidth = dp(210)
      setPadding(0, dp(2), 0, 0)
    }
  }

  private fun makeActionButton(
    label: String,
    bgColor: Int,
    fgColor: Int,
    scale: Float,
    onClick: () -> Unit
  ): Button {
    return Button(context).apply {
      text = label
      setTextColor(fgColor)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * scale)
      typeface = Typeface.DEFAULT_BOLD
      isAllCaps = false
      minHeight = dp(34 * scale)
      minimumHeight = dp(34 * scale)
      minWidth = dp(64 * scale)
      minimumWidth = dp(64 * scale)
      setPadding(dp(8), dp(2), dp(8), dp(2))
      background = chipDrawable(bgColor, dp(10 * scale).toFloat())
      layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
      ).apply {
        marginEnd = dp(4)
      }
      setOnClickListener { onClick() }
    }
  }

  private fun chipDrawable(color: Int, radius: Float): GradientDrawable =
    GradientDrawable().apply {
      setColor(color)
      cornerRadius = radius
    }

  @SuppressLint("ClickableViewAccessibility")
  private fun attachDragListener(dragHandle: View) {
    var initX = 0
    var initY = 0
    var touchX = 0f
    var touchY = 0f
    dragHandle.setOnTouchListener { _, event ->
      val lp = layoutParams ?: return@setOnTouchListener false
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          initX = lp.x
          initY = lp.y
          touchX = event.rawX
          touchY = event.rawY
          true
        }
        MotionEvent.ACTION_MOVE -> {
          lp.x = (initX + (event.rawX - touchX)).roundToInt()
          lp.y = (initY + (event.rawY - touchY)).roundToInt()
          rootView?.let {
            try { windowManager.updateViewLayout(it, lp) } catch (_: Throwable) {}
          }
          true
        }
        MotionEvent.ACTION_UP -> {
          onSavePosition(lp.x, lp.y)
          true
        }
        else -> false
      }
    }
  }

  private fun dp(v: Number): Int =
    (v.toFloat() * context.resources.displayMetrics.density).roundToInt()
}
