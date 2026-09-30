package com.example.util

object OrderIdFormatter {
    private val trailingCode = Regex("([A-Za-z0-9]{8})$")

    fun formatDisplayOrderId(orderId: String?): String {
        val raw = orderId?.trim().orEmpty()
        if (raw.isBlank()) return "—"
        val suffix = trailingCode.find(raw)?.groupValues?.getOrNull(1) ?: return raw
        return "RB-${suffix.uppercase()}"
    }
}
