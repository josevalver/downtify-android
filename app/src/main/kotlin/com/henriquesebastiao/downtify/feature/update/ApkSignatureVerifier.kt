package com.henriquesebastiao.downtify.feature.update

import java.io.File

interface ApkSignatureVerifier {
    sealed interface Result {
        data class Verified(val file: File) : Result
        data class Failed(val message: String) : Result
    }

    fun verify(file: File): Result
}
