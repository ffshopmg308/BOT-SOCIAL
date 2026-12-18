package com.example.automation

data class NodeBounds(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  val width: Int
    get() = (right - left).coerceAtLeast(0)

  val height: Int
    get() = (bottom - top).coerceAtLeast(0)

  fun centerX(): Int = left + width / 2

  fun centerY(): Int = top + height / 2

  fun isValid(): Boolean = width > 0 && height > 0
}

data class UiNodeSnapshot(
  val text: String = "",
  val contentDescription: String = "",
  val viewIdResourceName: String = "",
  val className: String = "",
  val bounds: NodeBounds,
  val isClickable: Boolean = false,
  val isSelected: Boolean = false,
  val isEnabled: Boolean = true,
  val isVisibleToUser: Boolean = true,
) {
  val combinedText: String
    get() = buildString {
      if (text.isNotBlank()) append(text.trim())
      if (contentDescription.isNotBlank()) {
        if (isNotEmpty()) append(' ')
        append(contentDescription.trim())
      }
    }
}
