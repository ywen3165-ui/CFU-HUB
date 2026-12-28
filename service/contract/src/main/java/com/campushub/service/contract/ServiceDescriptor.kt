package com.campushub.service.contract

data class ServiceDescriptor(
    val id: String,
    val name: String,
    val glyph: String,
    val accentArgb: Long,
    val category: String,
    val summary: String,
    val capabilities: List<Capability>,
    val sourceRefs: List<String>,
    val notes: String? = null,
) {
    val readiness: Readiness
        get() = when {
            capabilities.all { it.readiness == Readiness.REFERENCE_READY } -> Readiness.REFERENCE_READY
            capabilities.any { it.readiness == Readiness.CAPTURE_REQUIRED } -> Readiness.PARTIAL
            else -> Readiness.PARTIAL
        }

    val captureItems: List<Capability>
        get() = capabilities.filter { it.readiness == Readiness.CAPTURE_REQUIRED }
}
