package com.mca.csdepartment.models

data class NotificationItem(
    val id: String = "",
    val message: String = "",
    val date: String = "",
    val courseId: String? = null,
    val semester: Int? = null,
    val resourceType: String? = null,
    val subjectKey: String? = null
)
