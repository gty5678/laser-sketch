package com.example.boschlaser

data class AnnotationState(
    val dimensions: List<DimensionMark> = emptyList(),
    val texts: List<TextMark> = emptyList(),
    val angles: List<AngleMark> = emptyList(),
    val areas: List<AreaMark> = emptyList(),
)

data class AnnotationProjectSummary(
    val id: String,
    val name: String,
    val updatedAt: Long,
)
