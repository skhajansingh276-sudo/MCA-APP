package com.mca.csdepartment.models

data class DocumentModel(
    val title: String,
    val fileUrl: String,
    val uploadedAt: Long,
    val resourceType: String = ""
)
