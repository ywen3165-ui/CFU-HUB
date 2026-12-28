package com.campushub.core.common

sealed interface CampusResult<out T> {
    data class Success<T>(val data: T) : CampusResult<T>

    data class Failure(
        val message: String,
        val cause: Throwable? = null,
        val needCapture: Boolean = false,
    ) : CampusResult<Nothing>

    val isSuccess: Boolean get() = this is Success
}

inline fun <T, R> CampusResult<T>.map(transform: (T) -> R): CampusResult<R> = when (this) {
    is CampusResult.Success -> CampusResult.Success(transform(data))
    is CampusResult.Failure -> this
}
