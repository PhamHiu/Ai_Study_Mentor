package com.aistudymentor.data.remote.dto.sync

import kotlinx.serialization.Serializable

/** Kết quả 1 mục push (11, Mục 2.6). */
@Serializable
data class SyncChangeResultDto(
    val entity: String,
    val uid: String,
    /** APPLIED | IGNORED | RETRY | REJECTED */
    val status: String,
    /** Khi RETRY / REJECTED: PARENT_MISSING | SERVER_ERROR | VALIDATION_ERROR | FORBIDDEN */
    val errorCode: String? = null
)
